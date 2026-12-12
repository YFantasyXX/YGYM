package com.fgym.sync

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.fgym.data.db.AppDatabase
import com.fgym.util.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class BackupState(
    val running: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    /** 远端备份列表（**最新的在前**） */
    val remoteBackups: List<RemoteBackupFile> = emptyList(),
    val lastBackupTime: Long? = null,
    /** 当前 App 的 schema 版本；用来在列表里标出「这份备份比 App 新，恢复不了」 */
    val appSchemaVersion: Int = -1,
    /** 上一次恢复前留下的整库副本时间；null = 没有可回滚副本 */
    val localRollbackTime: Long? = null,
)

/**
 * 备份管理器：将 Room 数据库整库备份到 WebDAV，或从 WebDAV 恢复。
 *
 * @param onDatabaseInvalidated 恢复失败时通知容器「当前库实例不可用」，
 *   让它重建一个能打开的实例；不传则不做补偿。
 */
class BackupManager(
    private val context: Context,
    private val dbProvider: () -> AppDatabase,
    private val onDatabaseInvalidated: () -> Unit = {},
    /**
     * 备份时附带一份设置快照。
     *
     * 数据库里只有训练数据；主题、底栏毛玻璃、自定义模块、休息时长这些都在 DataStore。
     * 不带上的话，换设备或换包名之后恢复备份，数据回来了、设置全丢，
     * 用户还得把每一项重新调一遍。
     */
    private val settingsSnapshot: suspend () -> String? = { null },
    /** 恢复备份后把设置写回去；返回 false 表示这段快照解析失败，不影响数据恢复 */
    private val applySettingsSnapshot: suspend (String) -> Boolean = { false },
) {
    private val _state = MutableStateFlow(BackupState())
    val state: StateFlow<BackupState> = _state.asStateFlow()

    /**
     * 备份 / 恢复互斥。
     *
     * 两条协程同时 checkpoint + 读文件时，拷到的可能是「写了一半」的库；
     * 备份进行中恢复更糟：close() 正好插在 readBytes() 中间。
     */
    private val gate = Mutex()

    private val dbFile: File
        get() = context.getDatabasePath(AppDatabase.NAME)

    /**
     * 恢复前副本。以前每次恢复成功都会把 `.bak` 删掉，注释里也直说
     * 「界面上没有任何入口能用它回滚」；现在保留最近一份，放到 filesDir 下，
     * 不跟数据库目录混在一起，升级/重装数据库时不会被误当 sidecar 清掉。
     */
    private val rollbackFile: File
        get() = File(context.filesDir, "backup/rollback-before-restore.db")

    init {
        refreshLocalRollback()
    }

    /** 有没有可回滚副本，以及它是哪一刻的 */
    fun refreshLocalRollback() {
        val time = rollbackFile.takeIf { it.isFile && it.length() > 0L }?.lastModified()
        _state.update { it.copy(localRollbackTime = time) }
    }

    /**
     * 立即备份到 WebDAV。
     *
     * @param waitForGate 门被占着时是排队等待（自动备份用）还是立刻失败（手动点按用）。
     *   手动点按要的是「马上给个说法」，不能让它默默排在那儿；
     *   训练完成后的自动备份则会连着触发（练完一场接着练下一场），
     *   立刻失败就会弹一句莫名其妙的「已有任务在进行」。
     */
    suspend fun backup(
        client: RemoteStore,
        waitForGate: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (waitForGate) {
            gate.lock()
        } else if (!gate.tryLock()) {
            return@withContext Result.failure(IOException("已有备份或恢复任务在进行，请稍候"))
        }
        try {
        _state.update { it.copy(running = true, message = null, isError = false) }
        runCatching {
            client.ensureDirectory(RemoteStore.BACKUP_DIRECTORY).getOrThrow()
            val bytes = withSettingsSnapshot(checkpointAndReadDb())
            // 文件名带上 schema 版本，列表里一眼能看出是哪一版写的
            val schema = currentSchemaVersion()
            val name = backupFileName(schema)
            val receipt = client
                .upload("${RemoteStore.BACKUP_DIRECTORY}/$name", bytes)
                .getOrThrow()
            // 清理旧备份：绝不能失手删掉刚传上去的这份，失败也只提示不影响本次
            val pruneNote = pruneOldBackups(client, name)
            _state.value = _state.value.copy(
                running = false,
                appSchemaVersion = schema,
                message = buildString {
                    append("备份成功（")
                    append(SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date()))
                    append(" · ")
                    append(formatSize(receipt.bytes))
                    if (!receipt.verified) append(" · 服务器未回报校验")
                    append("）")
                    if (pruneNote != null) {
                        append('\n')
                        append(pruneNote)
                    }
                },
                lastBackupTime = System.currentTimeMillis(),
            )
            name
        }.onFailure { e ->
            // 协程被取消不是「备份失败」：必须原样抛出去。
            // runCatching 会把 CancellationException 一起接住，吞掉之后
            // 调用方的 viewModelScope 已经取消、这里还在写状态、发提示。
            if (e is CancellationException) throw e
            _state.value = _state.value.copy(
                running = false,
                message = "备份失败：${e.message ?: "未知错误"}",
                isError = true,
            )
        }
        } finally {
            gate.unlock()
        }
    }

    /** 列出远端备份（按时间倒序，最新的在前） */
    suspend fun refreshRemoteBackups(client: RemoteStore) = withContext(Dispatchers.IO) {
        val result = client.listBackupFiles(RemoteStore.BACKUP_DIRECTORY)
        // 改名前的旧目录也扫一遍：列不到就等于告诉用户「备份没了」，
        // 旧目录读失败（通常是 404）忽略即可，不影响新目录的结果
        val legacy = client.listBackupFiles(RemoteStore.LEGACY_BACKUP_DIRECTORY)
        val merged = (result.getOrDefault(emptyList()) + legacy.getOrDefault(emptyList()))
            .distinctBy { it.name }
        // 新目录可能还没建（改名后还没备份过），这时的 404 不是错：
        // 只要有一边能列出东西，就不该弹「获取备份列表失败」
        val error = when {
            merged.isNotEmpty() -> null
            result.isFailure -> result.exceptionOrNull()
            legacy.isFailure -> legacy.exceptionOrNull()
            else -> null
        }
        _state.value = _state.value.copy(
            remoteBackups = sortByTimeDesc(merged),
            message = error?.let { "获取备份列表失败：${it.message}" },
            isError = error != null,
            appSchemaVersion = currentSchemaVersion(),
        )
        result
    }

    /**
     * 备份文件在哪个远端目录。
     *
     * 改名后同一个列表里既有 FGYM/ 下的新备份，也有 YFantasyXX/ 下的旧备份，
     * 下载和删除必须按列表里带的目录走，否则旧备份会 404。
     */
    private fun directoryOf(fileName: String): String =
        _state.value.remoteBackups.firstOrNull { it.name == fileName }?.directory
            ?.takeIf { it.isNotBlank() }
            ?: RemoteStore.BACKUP_DIRECTORY

    /**
     * 从 WebDAV 恢复指定备份。
     * 恢复成功后需要重启应用进程才能让 Room 读到新文件。
     *
     * 写盘顺序是「临时文件 + fsync → 备份旧库 → 关库 → 替换」：
     * 以前是「先关库再 writeBytes」，只要写文件这一步失败（空间不足、
     * 权限、断电），App 就永远拿着一个已关闭的数据库，进任何页面都崩，
     * 连「再恢复一次」都做不到。
     */
    suspend fun restore(client: RemoteStore, fileName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!gate.tryLock()) {
                return@withContext Result.failure(IOException("已有备份或恢复任务在进行，请稍候"))
            }
            try {
                _state.value = _state.value.copy(running = true, message = null, isError = false)
                val bytes = try {
                    client.download("${directoryOf(fileName)}/$fileName").getOrThrow()
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    _state.value = _state.value.copy(
                        running = false,
                        message = "恢复失败：${e.message ?: "下载备份失败"}",
                        isError = true,
                    )
                    return@withContext Result.failure(e)
                }
                restoreBytesLocked(bytes, sourceLabel = "云端备份")
            } finally {
                gate.unlock()
            }
        }

    // ---------- 本地备份 / 回滚 ----------

    /**
     * 导出整库到用户选的文件。
     *
     * 和 WebDAV 共用 [checkpointAndReadDb]：VACUUM 出来的快照天然一致，
     * 不会把「正在写一半的库」交给用户。
     */
    suspend fun exportLocal(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        if (!gate.tryLock()) {
            return@withContext Result.failure(IOException("已有备份或恢复任务在进行，请稍候"))
        }
        try {
            _state.value = _state.value.copy(running = true, message = null, isError = false)
            runCatching {
                val bytes = withSettingsSnapshot(checkpointAndReadDb())
                val out = context.contentResolver.openOutputStream(uri, "wt")
                    ?: throw IOException("无法打开目标文件，可能没有写入权限")
                out.use {
                    it.write(bytes)
                    it.flush()
                }
                _state.value = _state.value.copy(
                    running = false,
                    message = "本地备份已导出（${formatSize(bytes.size.toLong())}）",
                )
                "已导出 ${formatSize(bytes.size.toLong())}"
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(
                    running = false,
                    message = "导出失败：${e.message ?: "未知错误"}",
                    isError = true,
                )
            }
        } finally {
            gate.unlock()
        }
    }

    /** 从用户选的文件恢复整库；恢复前会自动保留当前库作为回滚副本。 */
    suspend fun restoreLocal(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        if (!gate.tryLock()) {
            return@withContext Result.failure(IOException("已有备份或恢复任务在进行，请稍候"))
        }
        try {
            _state.value = _state.value.copy(running = true, message = null, isError = false)
            val bytes = try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IOException("无法读取这个文件")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(
                    running = false,
                    message = "恢复失败：${e.message ?: "读取文件失败"}",
                    isError = true,
                )
                return@withContext Result.failure(e)
            }
            restoreBytesLocked(bytes, sourceLabel = "本地备份")
        } finally {
            gate.unlock()
        }
    }

    /** 回滚到上一次恢复之前的状态；内部副本，允许没有训练记录（原库为空也算有效状态）。 */
    suspend fun restoreRollback(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!gate.tryLock()) {
            return@withContext Result.failure(IOException("已有备份或恢复任务在进行，请稍候"))
        }
        try {
            _state.value = _state.value.copy(running = true, message = null, isError = false)
            val file = rollbackFile
            if (!file.isFile || file.length() <= 0L) {
                val e = IOException("还没有可回滚的副本")
                _state.value = _state.value.copy(
                    running = false,
                    message = "回滚失败：${e.message}",
                    isError = true,
                )
                return@withContext Result.failure(e)
            }
            restoreBytesLocked(file.readBytes(), sourceLabel = "回滚副本", allowEmpty = true)
        } finally {
            gate.unlock()
        }
    }

    /**
     * `createDatabaseSafely` 留下的「打不开的旧库」副本。
     *
     * 建库失败时会把原库整份复制到 `files/backup/unopenable-*.db` 再重建。
     * 但在此之前**没有任何地方能读到这些副本**——数据还在设备上，用户却拿不回来，
     * 表现就是「更新完 App，历史记录全空了」。这里列出来给设置页的找回入口用。
     */
    fun unopenableCopies(): List<File> {
        val dir = File(context.filesDir, "backup")
        return dir.listFiles { f ->
            f.isFile && f.name.startsWith("unopenable-") && f.name.endsWith(".db")
        }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    /**
     * 从「打不开的旧库」副本恢复。
     *
     * 走和回滚完全相同的覆盖逻辑（含版本校验、恢复前留副本），
     * 区别只是数据来源是那份自动留存的证据文件。
     * 允许空库：副本可能是建库失败时的半成品，用户明确点了「找回」，不该被空库拦截挡住。
     */
    suspend fun restoreUnopenable(file: File): Result<Unit> = withContext(Dispatchers.IO) {
        if (!gate.tryLock()) {
            return@withContext Result.failure(IOException("已有备份或恢复任务在进行，请稍候"))
        }
        try {
            _state.value = _state.value.copy(running = true, message = null, isError = false)
            if (!file.isFile || file.length() <= 0L) {
                val e = IOException("这份副本是空的，无法恢复")
                _state.value = _state.value.copy(
                    running = false,
                    message = "恢复失败：${e.message}",
                    isError = true,
                )
                return@withContext Result.failure(e)
            }
            restoreBytesLocked(
                file.readBytes(),
                sourceLabel = "无法打开的旧库副本",
                allowEmpty = true,
            )
        } finally {
            gate.unlock()
        }
    }

    /**
     * 真正的覆盖逻辑。调用方必须已经持有 [gate]。
     *
     * 写盘顺序仍是「临时文件 + fsync → 备份旧库 → 关库 → 替换」，
     * 区别是旧库副本不再删：它被保留成回滚文件，用户点一次「回滚」就能回来。
     */
    private suspend fun restoreBytesLocked(
        bytes: ByteArray,
        sourceLabel: String,
        allowEmpty: Boolean = false,
    ): Result<Unit> {
        var dbClosed = false
        // 设置快照在替换数据库前读出来：替换后原文件就没了
        val settingsJson = settingsSnapshotOf(bytes)
        var settingsApplied = false
        // 恢复前本地有多少次训练；用来提示「这份备份比你现在少」。
        // 两台设备各自备份、互相恢复时，最危险的就是拿一份旧的覆盖掉新的，
        // 而界面上又只写「恢复成功」，用户以为数据都在。
        var localSessions = 0
        return runCatching {
            // 覆盖本地库前先验一下，避免把 HTML 错误页 / 半个文件写进去导致应用起不来
            if (!looksLikeSqlite(bytes)) {
                throw IOException(
                    "这份备份不是有效的数据库（${formatSize(bytes.size.toLong())}），未执行恢复"
                )
            }
            // 版本对不上必须拦下来：Room 遇到「库比 App 新」会走销毁式兜底，
            // 表全被清空重建 —— 表现就是「恢复成功但数据是空的」，本地原有数据也一起没了
            val backupVersion = schemaVersionOf(bytes)
            val appVersion = currentSchemaVersion()
            if (backupVersion > 0 && appVersion > 0 && backupVersion > appVersion) {
                throw IOException(
                    "这份备份来自更新的版本（数据库 v$backupVersion，当前 App 是 v$appVersion）。" +
                        "旧版 App 打不开新库，硬恢复会把数据清空，已拦下。" +
                        "请先升级 App，或改用同版本客户端备份的文件。"
                )
            }
            // 空库拦截：lite 和正式版是两个独立 App（包名不同），
            // 新装的那个备份出来就是空库；恢复回去会把当前数据清空。
            // 回滚副本是内部已知状态，允许为空。
            val sessions = countSessions(bytes)
            if (!allowEmpty && sessions == 0) {
                throw IOException(
                    "这份备份里没有任何训练记录（是个空库），恢复会把你现在的数据清空，已拦下。" +
                        "要备份当前数据请先在当前版本里点「立即备份」。"
                )
            }

            dbFile.parentFile?.mkdirs()
            // 1) 先写临时文件并 fsync：这一步失败时本地库一个字节都没动
            val tmp = File(dbFile.parentFile, "${AppDatabase.NAME}.restore-tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(bytes)
                    out.flush()
                    out.fd.sync()
                }
            } catch (t: Throwable) {
                runCatching { tmp.delete() }
                throw IOException("写入临时文件失败（可能是空间不足），未改动现有数据", t)
            }

            // 2) 先把当前库复制成回滚副本，再关库替换。
            // 副本写失败就中止，绝不能让用户失去「恢复前」这个退路。
            val rollback = rollbackFile
            rollback.parentFile?.mkdirs()
            if (dbFile.exists()) {
                try {
                    // 不能直接 copyTo：WAL 里可能还有没写回主库的帧，
                    // 只拷 .db 会得到一份「恢复前但缺最近几组」的副本。
                    // 用和备份同一条 VACUUM 快照路径，保证副本自包含。
                    val rollbackBytes = checkpointAndReadDb()
                    // 顺手数一下本地有多少次训练，成功消息里要和备份比一比
                    localSessions = countSessions(rollbackBytes)
                    // 先写临时文件再原子替换：写到一半失败时不能把上一份
                    // 可用的回滚副本也毁掉
                    val rollbackTmp = File(rollback.parentFile, "${rollback.name}.tmp")
                    FileOutputStream(rollbackTmp).use { out ->
                        out.write(rollbackBytes)
                        out.flush()
                        out.fd.sync()
                    }
                    if (!rollbackTmp.renameTo(rollback)) {
                        runCatching { rollbackTmp.delete() }
                        throw IOException("替换回滚副本失败")
                    }
                } catch (t: Throwable) {
                    runCatching { tmp.delete() }
                    runCatching { File(rollback.parentFile, "${rollback.name}.tmp").delete() }
                    throw IOException("写入回滚副本失败（可能是空间不足），未改动现有数据", t)
                }
            }

            // 3) 关库、替换。任何一步失败都要能回到可用状态
            dbProvider().close()
            dbClosed = true
            try {
                deleteSidecars()
                if (!tmp.renameTo(dbFile)) throw IOException("替换数据库文件失败")
            } catch (t: Throwable) {
                runCatching { tmp.delete() }
                if (!dbFile.exists() && rollback.exists()) {
                    runCatching { rollback.copyTo(dbFile, overwrite = true) }
                }
                throw t
            }

            refreshLocalRollback()
            // 设置跟着备份一起回来。写失败不能推翻已经成功的数据恢复，
            // 顶多让用户手动再调一遍设置
            if (settingsJson != null) {
                settingsApplied = runCatching { applySettingsSnapshot(settingsJson) }
                    .getOrDefault(false)
            }
            _state.value = _state.value.copy(
                running = false,
                message = buildString {
                    append("恢复成功")
                    if (sourceLabel.isNotBlank()) append("（$sourceLabel）")
                    if (sessions > 0) append("（$sessions 次训练）")
                    if (settingsApplied) append("，设置已恢复")
                    if (backupVersion in 1 until appVersion) {
                        append("，表结构已从 v$backupVersion 升到 v$appVersion")
                    }
                    // 少了多少要写出来：多设备互传备份时最常见的坑就是
                    // 「从旧设备恢复了一份旧备份」，数据没坏，但最近几次训练没了
                    if (localSessions > sessions) {
                        append("。注意：这份备份比恢复前少 ${localSessions - sessions} 次训练")
                    }
                    append("，已保留恢复前副本，可在本地备份里回滚，即将重启应用")
                },
            )
        }.onFailure { e ->
            // 取消要原样抛（见 backup 里同样的说明），不能当成恢复失败弹提示
            if (e is CancellationException) throw e
            // 关过库就必须给容器一个能用的实例，否则后续每个 DAO 调用都会
            // 抛 already-closed，用户连设置页都进不去
            if (dbClosed) runCatching { onDatabaseInvalidated() }
            _state.value = _state.value.copy(
                running = false,
                message = "恢复失败：${e.message ?: "未知错误"}",
                isError = true,
            )
        }
    }

    /**
     * 把设置快照写进数据库副本里的 `_backup_settings` 表。
     *
     * 为什么不用另一个文件：整库备份在 WebDAV、本地 SAF 导出、回滚副本里
     * 都是一份 `.db`，多一个 sidecar 会让上传、列表、删除、恢复全都要跟着改。
     * 塞进副本的一张表，文件格式不变；旧版 App 打开时也只是一张它不认识、
     * 也不会去动的表，Room 的 schema 校验只看自己注册的实体。
     *
     * 写不进去就当没有：设置丢了大不了重设，不能因此让整次备份失败。
     */
    private suspend fun withSettingsSnapshot(dbBytes: ByteArray): ByteArray {
        val json = runCatching { settingsSnapshot() }.getOrNull() ?: return dbBytes
        val tmp = File(context.cacheDir, "backup-with-settings.db")
        return try {
            tmp.writeBytes(dbBytes)
            SQLiteDatabase.openDatabase(
                tmp.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE,
            ).use { db ->
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS _backup_settings " +
                        "(exported_at INTEGER NOT NULL, payload TEXT NOT NULL)"
                )
                db.execSQL("DELETE FROM _backup_settings")
                db.execSQL(
                    "INSERT INTO _backup_settings (exported_at, payload) VALUES (?, ?)",
                    arrayOf<Any>(System.currentTimeMillis(), json),
                )
                // 原库是 WAL 模式的话，刚插入的这行还躺在 -wal 里；
                // 只读主文件会把它漏掉。切回 DELETE 会把 WAL 并回主文件。
                db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
            }
            tmp.readBytes()
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            dbBytes
        } finally {
            // 主文件之外还可能有临时 WAL / SHM，一并清掉
            listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
                runCatching { File(tmp.path + suffix).takeIf { it.exists() }?.delete() }
            }
        }
    }

    /** 从备份文件里读设置快照；旧备份没有这张表，返回 null */
    private fun settingsSnapshotOf(dbBytes: ByteArray): String? {
        val probe = File(context.cacheDir, "restore-settings-probe.db")
        return try {
            // 先清掉可能残留的 -wal/-shm：拿旧 WAL 去配新主文件会读出一团乱数据
            listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
                runCatching { File(probe.path + suffix).takeIf { it.exists() }?.delete() }
            }
            probe.writeBytes(dbBytes)
            SQLiteDatabase.openDatabase(
                probe.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
            ).use { db ->
                db.rawQuery("SELECT payload FROM _backup_settings LIMIT 1", null).use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }
        } catch (t: Throwable) {
            null
        } finally {
            listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
                runCatching { File(probe.path + suffix).takeIf { it.exists() }?.delete() }
            }
        }
    }

    /** 删除远端备份 */
    suspend fun deleteRemote(client: RemoteStore, fileName: String) = withContext(Dispatchers.IO) {
        val result = client.delete("${directoryOf(fileName)}/$fileName")
        // 先刷新列表，再把失败提示盖回去：refreshRemoteBackups 会重写 message，
        // 顺序反了的话「删除失败」一刷就没了
        refreshRemoteBackups(client)
        result.exceptionOrNull()?.let { e ->
            // 原来这里把 delete 的 Result 直接丢了：删不掉时列表里那份文件还在，
            // 界面却一句话都不说，看着就是「点了没反应」
            _state.update {
                it.copy(message = "删除失败：${e.message ?: "未知错误"}", isError = true)
            }
        }
    }

    /** 外部设置错误信息（如未配置） */
    fun setError(message: String) {
        _state.value = _state.value.copy(message = message, isError = true)
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null, isError = false)
    }

    /** 删除主库旁边的 -wal / -shm / -journal：留着会让新库读到旧的未提交帧 */
    private fun deleteSidecars() {
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            File(dbFile.parentFile, "${AppDatabase.NAME}$suffix")
                .let { if (it.exists()) it.delete() }
        }
    }

    /**
     * 取一份能自包含还原的数据库快照。
     *
     * 首选 `VACUUM INTO`：它在事务内把当前库写成一个新文件，天然一致。
     * 之前是「checkpoint 完再 readBytes()」——checkpoint 返回 busy=0 只能证明
     * **那一刻**写回了，紧接着读文件的几百毫秒里 Room 完全可能开始新事务、
     * 触发下一次 checkpoint，拷到的就是半新半旧的库。
     *
     * 老系统不支持 VACUUM INTO 时退回原来的 checkpoint + 整文件读取。
     */
    private fun checkpointAndReadDb(): ByteArray {
        val db = dbProvider()
        val snapshotFile = File(context.cacheDir, "backup-snapshot.db")
        val viaVacuum = runCatching {
            if (snapshotFile.exists() && !snapshotFile.delete()) {
                throw IOException("旧的快照文件删不掉")
            }
            db.openHelper.writableDatabase.execSQL(
                "VACUUM INTO '${snapshotFile.absolutePath.replace("'", "''")}'"
            )
            if (!snapshotFile.exists() || snapshotFile.length() <= 0L) {
                throw IOException("快照文件为空")
            }
            snapshotFile.readBytes()
        }.getOrNull()
        runCatching { snapshotFile.delete() }
        if (viaVacuum != null && looksLikeSqlite(viaVacuum)) return viaVacuum

        val helper = db.openHelper
        // Room 2.7+: openHelper.writableDatabase
        val sqlite = helper.writableDatabase
        // 返回值第一列是 busy 标记：非 0 说明有一页没写回主库，
        // 此时只拷 .db 会漏掉最近的数据（备份"成功"但内容是旧的），必须报错重试
        var busy = -1
        sqlite.query("PRAGMA wal_checkpoint(FULL_TRUNCATE)").use { cursor ->
            if (cursor.moveToFirst()) busy = cursor.getInt(0)
        }
        if (busy != 0) {
            throw IOException("数据库正忙，最近的数据还没写回备份文件，请稍后重试")
        }
        val bytes = dbFile.readBytes()
        if (bytes.isEmpty()) throw IOException("数据库文件为空，已取消备份")
        return bytes
    }

    /**
     * 清理旧备份。
     *
     * 规则（既能留很久，列表又不会长成一坨）：
     * 1. 刚上传的这份无条件保留，任何情况下都不能被清掉；
     * 2. 今天的备份全部保留——一天练两次、手动补备份几次都能回退；
     * 3. 更早的按天去重，每天只留最晚的那一份；
     * 4. 超过 [KEEP_DAYS] 天的删掉；
     * 5. 时间解析不出来的（不是本 App 传的）不猜，原样留着。
     *
     * 单份删除失败不影响本次备份结果，只附一句提示。
     */
    private suspend fun pruneOldBackups(client: RemoteStore, keepName: String): String? {
        val list = client.listBackupFiles(RemoteStore.BACKUP_DIRECTORY).getOrElse {
            return "旧备份未清理（${it.message ?: "获取列表失败"}），不影响本次备份"
        }
        // 清理基准必须用真实时钟：文件名里的时间戳是 realNow 写的，
        // 用可拨动的业务时间做「今天/90 天前」，拨钟之后两边对不上，
        // 会把还在保留期内的备份整批删掉
        val todayStart = startOfDay(Clock.realNow())
        val cutoff = daysBefore(todayStart, KEEP_DAYS)
        val keep = linkedSetOf(keepName)
        val keptDays = mutableSetOf<Long>()

        // 从新到旧扫，先遇到的就是这一天最晚的那份。
        // 时间戳只解析一次：effectiveTimestamp 要跑正则 + SimpleDateFormat，
        // 原来在循环里算一遍、下面 filter 里又算一遍，列表长了纯属白烧 CPU
        val undated = mutableListOf<String>()
        for (file in list.sortedWith(TIME_DESC)) {
            val ts = BackupFileMeta.effectiveTimestamp(file)
            if (ts == null) {
                undated += file.name
                continue
            }
            val day = startOfDay(ts)
            when {
                day >= todayStart -> keep += file.name
                day < cutoff -> Unit
                keptDays.add(day) -> keep += file.name
            }
        }
        keep += undated

        val stale = list.filter { it.name !in keep }
        if (stale.isEmpty()) return null
        var failed = 0
        stale.forEach { old ->
            // 按文件自己的目录删：旧目录里的备份不在 FGYM/ 下
            val dir = old.directory.takeIf { it.isNotBlank() } ?: RemoteStore.BACKUP_DIRECTORY
            client.delete("$dir/${old.name}")
                .onFailure { failed++ }
        }
        return when {
            failed == 0 -> "已清理 ${stale.size} 份旧备份（每天保留最后一份）"
            failed == stale.size -> "旧备份没删掉（不影响本次备份）"
            else -> "有 $failed 份旧备份没删掉（不影响本次备份）"
        }
    }

    /** 当天 0 点 */
    private fun startOfDay(ts: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ts
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** 按日历往前推 n 天（避开毫秒相加在夏令时上差一小时） */
    private fun daysBefore(ts: Long, days: Int): Long = Calendar.getInstance().apply {
        timeInMillis = ts
        add(Calendar.DAY_OF_YEAR, -days)
    }.timeInMillis

    /** 按备份时间倒序（最新的在前）；时间解析不出来的排最后 */
    private fun sortByTimeDesc(list: List<RemoteBackupFile>): List<RemoteBackupFile> =
        list.sortedWith(TIME_DESC)

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.CHINA, "%.1f MB", bytes / 1024.0 / 1024)
    }

    /** 是不是一个真正的 SQLite 数据库文件（头部魔数 + 至少一页） */
    private fun looksLikeSqlite(bytes: ByteArray): Boolean {
        if (bytes.size < 1024) return false
        if (bytes.size < SQLITE_MAGIC.size) return false
        return SQLITE_MAGIC.indices.all { bytes[it] == SQLITE_MAGIC[it] }
    }

    /**
     * 读备份文件里记录的 schema 版本。
     *
     * SQLite 头部偏移 60..63 是 `user_version`（4 字节大端），Room 就用它存版本号，
     * 所以不用打开数据库就能判断这份备份是哪个版本写出来的。
     */
    private fun schemaVersionOf(bytes: ByteArray): Int {
        if (bytes.size < 64) return -1
        return ((bytes[60].toInt() and 0xFF) shl 24) or
            ((bytes[61].toInt() and 0xFF) shl 16) or
            ((bytes[62].toInt() and 0xFF) shl 8) or
            (bytes[63].toInt() and 0xFF)
    }

    /** 当前 App 实际使用的 schema 版本；读不到返回 -1（此时不做版本校验） */
    private fun currentSchemaVersion(): Int =
        runCatching { dbProvider().openHelper.readableDatabase.version }.getOrDefault(-1)

    /**
     * 数一下备份文件里有多少条训练记录。
     * 打不开 / 表不存在都返回 -1（无法判断），此时不拿它做拦截。
     */
    private fun countSessions(bytes: ByteArray): Int {
        val probe = File(context.cacheDir, "restore-probe.db")
        // 探针库只读打开：读一次就扔，别给它留下 -wal/-journal
        listOf("", "-wal", "-shm", "-journal").forEach {
            runCatching { File(probe.path + it).delete() }
        }
        return runCatching {
            probe.writeBytes(bytes)
            SQLiteDatabase.openDatabase(
                probe.path,
                null,
                SQLiteDatabase.OPEN_READONLY,
            ).use { db ->
                db.rawQuery("SELECT COUNT(*) FROM sessions", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getInt(0) else -1
                }
            }
        }.getOrDefault(-1).also {
            listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
                runCatching { File(probe.path + suffix).delete() }
            }
        }
    }

    private fun backupFileName(schemaVersion: Int): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        // 加毫秒：同一秒内点两次「立即备份」（或自动备份撞上手动备份）时，
        // 文件名相同会被 PUT 静默覆盖，用户以为存了两份其实只有一份
        val millis = String.format(Locale.US, "%03d", System.currentTimeMillis() % 1000)
        val suffix = if (schemaVersion > 0) "-v$schemaVersion" else ""
        return "${WebDavClient.BACKUP_PREFIX}$stamp-$millis$suffix.db"
    }

    companion object {
        /**
         * 按天保留的天数：每天留最后一份，最多回看这么久。
         * 单份约 1–2 MB，90 天也就一两百 MB。
         */
        const val KEEP_DAYS = 90

        /** SQLite 文件头：`SQLite format 3\0` */
        private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        /**
         * 按备份时间倒序（最新的在前）。
         * 解析不出时间的用 Long.MIN_VALUE 兜底，倒序时自然沉到最后。
         */
        private val TIME_DESC: Comparator<RemoteBackupFile> =
            compareByDescending<RemoteBackupFile> {
                BackupFileMeta.effectiveTimestamp(it) ?: Long.MIN_VALUE
            }.thenByDescending { it.name }
    }
}
