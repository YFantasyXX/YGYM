package com.fgym

import android.app.Application
import android.content.Context
import com.fgym.data.WorkoutRepository
import com.fgym.data.db.AppDatabase
import com.fgym.data.prefs.SettingsRepository
import com.fgym.sync.BackupManager
import com.fgym.sync.WebDavClient
import com.fgym.update.UpdateRepository
import com.fgym.util.CrashLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FGymApplication : Application() {

    lateinit var container: AppContainer
        private set

    /**
     * 进程级作用域：**不随 Activity 销毁而取消**。
     *
     * 安全模式的「活过 4 秒算健康」必须用它。之前挂在 Activity 的 lifecycleScope 上，
     * 用户 4 秒内按返回退出时协程被取消、markHealthy 没跑，pending 留在 true ——
     * 连续快速开关三次就被判成崩溃循环，直接进安全模式。注释写着「打开看一眼就退
     * 不会被误判」，实际正好相反。
     *
     * 换成进程级后语义才对：只要进程还活着就标记健康；真崩溃/被杀时协程不执行，
     * pending 保留，判定不受影响。
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        // 崩溃日志要最早装上：安全模式判定本身也可能出意外，得留痕
        CrashLogger.install(this)
        // 桌面入口按系统夜间模式换组件（mipmap-night-* 对桌面图标无效，见 LauncherIconSync）。
        // 只记一笔：这一波启动可能正走在这个 alias 上，等退到后台再真正切换。
        com.fgym.util.LauncherIconSync.markPending()
        // 必须在任何界面、数据库、网络初始化之前：判断上一次是不是没活下来。
        // 这一步只读一个 SharedPreferences 布尔量，不会抛异常，也不会碰渲染。
        val safeMode = com.fgym.util.SafeModeGuard.recordLaunch(this)

        container = AppContainer(this)
        com.fgym.util.AppVisibility.install(this)
        // 读回测试工具上次拨的时间偏移（正式版没有入口，永远是 0）
        com.fgym.util.Clock.install(this)

        // 安全模式只保留日志能力：不建库、不灌内置动作库、不查更新。
        // 连 Room 打不开这类启动崩溃也能绕过去——用户至少能进到诊断界面。
        if (safeMode) return

        // 首次启动写入内置动作库；清理异常退出留下的重复草稿
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            container.workoutRepository.seedIfEmpty()
            container.workoutRepository.cleanupStaleDrafts()
            // 静默查一次新版本：内部会自己看开关和 6 小时节流，失败也不打扰用户
            container.updateRepository.autoCheck()
        }
    }

    /**
     * 系统切夜间模式时同步桌面图标。
     *
     * 进程活着时这里一定会回调（uiMode 是全局配置变化，Application 也收）；
     * 进程没活着就等下次启动的 [onCreate] 补上。
     */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        runCatching { com.fgym.util.LauncherIconSync.requestSync(this, newConfig) }
    }
}

/**
 * 手动依赖容器（不引 Hilt，保持轻量）
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    /**
     * 应用级协程作用域，活到进程结束。
     *
     * 设置流做成进程内单例（见 SettingsRepository.settings），必须有个
     * 生命周期够长的作用域来跑；用 viewModelScope 会在页面销毁时把流停掉。
     */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var database: AppDatabase? = null

    fun db(): AppDatabase = database ?: synchronized(this) {
        database ?: createDatabaseSafely().also { database = it }
    }

    /**
     * 建库失败时先留证据再重建。
     *
     * 以前这里挂着 `fallbackToDestructiveMigration`：缺迁移、或者用户装了旧版
     * 去打新库时，Room 会**静默**把表全删了重建。界面一切正常，数据没了，
     * 用户只看到「历史变成空的」。
     *
     * 现在去掉那条兜底：真打不开就把整个 .db 复制到 `files/backup/unopenable-*.db`
     * 再删库重建。App 仍然能起来，但原始数据至少还在设备上，
     * 而不是被 Room 直接抹掉。
     */
    private fun createDatabaseSafely(): AppDatabase {
        // 注意：`build()` 只是构建，**不会打开数据库**；迁移是在第一次真正访问
        // （DAO 调用 / openHelper.writableDatabase）时才跑。不主动触发一次，
        // 这里的 runCatching 永远接不到「缺迁移 / 库比 App 新」的异常。
        val candidate = runCatching { createDatabase() }.getOrNull()
        if (candidate != null) {
            if (runCatching { candidate.openHelper.writableDatabase }.isSuccess) {
                return candidate
            }
            runCatching { candidate.close() }
        }

        runCatching {
            val src = appContext.getDatabasePath(AppDatabase.NAME)
            if (src.exists()) {
                val dir = java.io.File(appContext.filesDir, "backup").apply { mkdirs() }
                val dst = java.io.File(dir, "unopenable-${System.currentTimeMillis()}.db")
                src.copyTo(dst, overwrite = true)
                android.util.Log.e(
                    "FGYM",
                    "数据库无法打开，已保留副本：${dst.absolutePath}（${dst.length()} 字节）",
                )
            }
        }
        // 副本已经落盘，才允许删原库；删不掉就让异常往上抛，
        // 至少不会出现「删了一半又重建」的中间态
        runCatching {
            appContext.getDatabasePath(AppDatabase.NAME).delete()
            appContext.getDatabasePath("${AppDatabase.NAME}-wal").delete()
            appContext.getDatabasePath("${AppDatabase.NAME}-shm").delete()
        }
        return createDatabase()
    }

    /** 建库：迁移链集中在一处，db() 与 rebuildDatabase() 才不会走偏 */
    private fun createDatabase(): AppDatabase = androidx.room.Room
        .databaseBuilder(appContext, AppDatabase::class.java, AppDatabase.NAME)
        .addMigrations(
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6,
            AppDatabase.MIGRATION_6_7,
            AppDatabase.MIGRATION_7_8,
            AppDatabase.MIGRATION_8_9,
            AppDatabase.MIGRATION_9_10,
            AppDatabase.MIGRATION_10_11,
            AppDatabase.MIGRATION_11_12,
            AppDatabase.MIGRATION_12_13,
            AppDatabase.MIGRATION_13_14,
            AppDatabase.MIGRATION_14_15,
            AppDatabase.MIGRATION_15_16,
            AppDatabase.MIGRATION_16_17,
            AppDatabase.MIGRATION_17_18,
            AppDatabase.MIGRATION_18_19,
            AppDatabase.MIGRATION_19_20,
            AppDatabase.MIGRATION_20_21,
            AppDatabase.MIGRATION_21_22,
            AppDatabase.MIGRATION_22_23,
            AppDatabase.MIGRATION_23_24,
            AppDatabase.MIGRATION_24_25,
            AppDatabase.MIGRATION_25_26,
        )
        // 迁移链已验证到 v22。
        //
        // 这里**不能**再挂 `fallbackToDestructiveMigration`：它会在缺迁移 /
        // 库比 App 新时静默清空所有表，而界面只会显示「没有记录」。
        // 打不开的情况交给 [createDatabaseSafely]：先留一份原始文件再重建。
        .build()

    /** 恢复备份后需要重建数据库实例 */
    fun rebuildDatabase(): AppDatabase = synchronized(this) {
        database?.close()
        createDatabase().also { database = it }
    }

    /**
     * 仓库不再持有 DAO 实例，而是每次按当前库取。
     *
     * 恢复备份会 close() 旧库并重建，如果 DAO 是构造时缓存的字段，
     * 之后所有写入都会打在已关闭的库上（`attempt to re-open an already-closed object`）。
     */
    val workoutRepository: WorkoutRepository by lazy { WorkoutRepository { db() } }

    /** 有氧记录：和力量训练完全独立的一套读写 */
    val cardioRepository: com.fgym.data.CardioRepository by lazy {
        com.fgym.data.CardioRepository { db() }
    }

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext, appScope) }

    /**
     * 软件内更新：检查 GitHub Release、下载 APK、调起安装器。
     *
     * 必须挂在应用级作用域上：下载要能跨页面继续，页面销毁不能把进度带走。
     */
    val updateRepository: UpdateRepository by lazy {
        UpdateRepository(appContext, appScope, settingsRepository)
    }

    val backupManager: BackupManager by lazy {
        BackupManager(
            context = appContext,
            dbProvider = { db() },
            // 恢复失败时旧库已经 close 过，必须在这里换一个能打开的实例，
            // 否则后面每个 DAO 调用都会抛 already-closed
            onDatabaseInvalidated = { rebuildDatabase() },
            // 设置也一起备份：数据库只装训练数据，主题 / 底栏毛玻璃 / 模块顺序
            // 都在 DataStore，不带上就等于换机后要重新调一遍
            settingsSnapshot = { settingsRepository.exportSnapshot() },
            applySettingsSnapshot = { settingsRepository.applySnapshot(it) },
        )
    }

    /**
     * 补做上次没完成的自动备份。
     *
     * 训练完成后那次备份跑在独立协程里，进程被系统杀掉就断了；用户看到的只是
     * 「练完了」，不会知道云端少了一场。所以完成时先落一个标记，
     * 冷启动在这里补传一次，成功才清掉。
     *
     * 用应用级作用域，不阻塞启动：网络慢的时候界面照常进。
     */
    fun runPendingAutoBackup() {
        appScope.launch(Dispatchers.IO) {
            val s = settingsRepository.awaitSettings()
            if (!s.pendingAutoBackup) return@launch
            // 开关被关掉、配置被清空：标记已经没有意义，清掉，别每次启动都进来
            if (!s.autoBackup || s.webdavUrl.isBlank() || s.webdavUsername.isBlank()) {
                settingsRepository.setPendingAutoBackup(false)
                return@launch
            }
            runCatching {
                val client = WebDavClient(s.webdavUrl, s.webdavUsername, s.webdavPassword)
                val result = backupManager.backup(client, waitForGate = true)
                if (result.isSuccess) {
                    settingsRepository.setLastBackupTime(System.currentTimeMillis())
                    settingsRepository.setPendingAutoBackup(false)
                }
            }
        }
    }
}
