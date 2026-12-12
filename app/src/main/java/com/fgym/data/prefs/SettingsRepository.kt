package com.fgym.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * 动作库排序。
 *
 * 库里有七百多条动作，按分类排是稳定的，但「上周练过那个叫什么来着」
 * 要一路滑过去找。常练 / 最近两种排法都来自真实训练数据，
 * 只按用户的选择生效，默认仍是分类顺序——那是唯一不依赖历史、永远可预期的排法。
 */
enum class ThemeMode(val value: Int) {
    SYSTEM(0), LIGHT(1), DARK(2);

    companion object {
        fun from(v: Int) = entries.firstOrNull { it.value == v } ?: SYSTEM
    }
}

/**
 * 底栏样式。
 *
 * - [FLOATING]：HyperOS 风格的实心悬浮胶囊，选中项用主色块标记
 * - [LIQUID_GLASS]：仿 iOS 的液态玻璃，背景实时模糊 + 边缘高光 + 滑动玻璃药丸
 */
enum class BottomBarStyle(val value: String, val label: String) {
    FLOATING("floating", "悬浮胶囊"),
    LIQUID_GLASS("liquid", "液态玻璃");

    companion object {
        // 旧的 liquid 值也归到 FLOATING：液态玻璃已移除，不该再被读到 UI 里
        fun from(v: String?) = if (v == "liquid") FLOATING else entries.firstOrNull { it.value == v } ?: FLOATING
    }
}

/**
 * 休息结束的提示音。
 *
 * 健身房场景里手机经常是静音/震动，走通知音量基本听不见，
 * 所以默认用闹钟音量（系统闹钟流不受静音影响，只有勿扰能压住）。
 */
enum class AlertSound(val value: String, val label: String, val hint: String) {
    ALARM("alarm", "闹钟音量", "最响，手机静音也能听见"),
    NOTIFICATION("notification", "通知音量", "跟普通通知一样，安静环境够用"),
    SILENT("silent", "仅震动", "不发声，只震动 + 悬浮窗");

    companion object {
        fun from(v: String?) = entries.firstOrNull { it.value == v } ?: ALARM
    }
}

/**
 * 从模板开始训练时，组内容从哪来。
 *
 * - [LAST]：同步这个模板上次实际练的样子（组数、每组重量次数都照上次）。
 *   临时加练了一组、把重量调低过，下次回来还是那个样子，接着练最省事。
 * - [TEMPLATE]：严格按模板里写的目标组数 / 目标次数 / 目标重量。
 *   适合「模板就是计划本身」，不希望上次的临时调整污染下次。
 */
enum class TemplateStartMode(val value: String, val label: String, val hint: String) {
    LAST("last", "同步上次训练", "组数和每组的重量次数都照上次练的填，接着上次继续"),
    TEMPLATE("template", "按模板设置", "严格用模板里的目标组数和目标次数，重量取模板目标重量"),
    ;

    companion object {
        fun from(v: String?) = entries.firstOrNull { it.value == v } ?: LAST
    }
}

enum class ExerciseSort(val value: String, val label: String) {
    DEFAULT("default", "分类"),
    RECENT("recent", "最近"),
    FREQUENT("frequent", "常练");

    companion object {
        fun from(v: String?) = entries.firstOrNull { it.value == v } ?: DEFAULT
    }
}

/**
 * 界面主题色。
 *
 * 一套界面只换「强调色」：按钮、选中态、链接、图表第一条线。
 * 页面/卡片的中性灰阶、字号、间距都不动 —— 换色不会把已经调好的层级推翻，
 * 用户也不会因为换了个颜色就找不到东西。
 *
 * 每个色板存明暗两种：浅色主题用深一档（白字对比够），
 * 深色主题用亮一档（近黑底上跳得出来，按钮里配深色字）。
 */
enum class UiPalette(
    val value: String,
    val label: String,
    /** 浅色主题：强调色 / 强调色上的文字 / 淡容器 / 容器上的文字 */
    val accentLight: Int,
    val onAccentLight: Int,
    val containerLight: Int,
    val onContainerLight: Int,
    /** 深色主题同上 */
    val accentDark: Int,
    val onAccentDark: Int,
    val containerDark: Int,
    val onContainerDark: Int,
    /**
     * 「实心按钮」的填充色与前景色。
     *
     * 和强调色分开：深色主题里强调色要够亮（当小字、图标、链接用），
     * 但拿同一个亮蓝去填大按钮会变成一块发灰的荧光板，配深色字尤其显脏。
     * 填充单独压深一档、配纯白字；强调色继续负责文字与图标。
     */
    val fillLight: Int,
    val onFillLight: Int,
    val fillDark: Int,
    val onFillDark: Int,
) {
    COBALT(
        "cobalt", "钴蓝",
        // 强调色和按钮填充统一到 #1E48A6：白字对比 9:1，
        // 饱和度 58%，是「压得住」而不是「荧光」的蓝
        0xFF1E48A6.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2E9FC.toInt(), 0xFF14307E.toInt(),
        0xFF7EA6FA.toInt(), 0xFF0A1533.toInt(), 0xFF16203C.toInt(), 0xFFCCDCFD.toInt(),
        0xFF1E48A6.toInt(), 0xFFFFFFFF.toInt(), 0xFF2A55C4.toInt(), 0xFFFFFFFF.toInt(),
    ),
    VERMILION(
        "vermilion", "朱红",
        0xFFAE4A33.toInt(), 0xFFFFFFFF.toInt(), 0xFFF6E6E1.toInt(), 0xFF5C2015.toInt(),
        0xFFD98876.toInt(), 0xFF1F0D08.toInt(), 0xFF32201B.toInt(), 0xFFF1D5CD.toInt(),
        0xFFAE4A33.toInt(), 0xFFFFFFFF.toInt(), 0xFF8C3F2C.toInt(), 0xFFFFFFFF.toInt(),
    ),
    OLIVE(
        "olive", "橄榄",
        0xFF5A7222.toInt(), 0xFFFFFFFF.toInt(), 0xFFEDF2DF.toInt(), 0xFF2D3A0E.toInt(),
        0xFFADC46F.toInt(), 0xFF11170A.toInt(), 0xFF242C17.toInt(), 0xFFDEE9C2.toInt(),
        0xFF5A7222.toInt(), 0xFFFFFFFF.toInt(), 0xFF556B1F.toInt(), 0xFFFFFFFF.toInt(),
    ),
    PINE(
        "pine", "松青",
        0xFF27697A.toInt(), 0xFFFFFFFF.toInt(), 0xFFDFEBEE.toInt(), 0xFF12313A.toInt(),
        0xFF7FB8C6.toInt(), 0xFF07171C.toInt(), 0xFF17282E.toInt(), 0xFFC6E2E9.toInt(),
        0xFF27697A.toInt(), 0xFFFFFFFF.toInt(), 0xFF2C7080.toInt(), 0xFFFFFFFF.toInt(),
    ),
    GRAPHITE(
        "graphite", "石墨",
        0xFF343A46.toInt(), 0xFFFFFFFF.toInt(), 0xFFE7E9EE.toInt(), 0xFF1A1E26.toInt(),
        0xFFC6CCD8.toInt(), 0xFF11141A.toInt(), 0xFF292E37.toInt(), 0xFFE4E8EF.toInt(),
        0xFF343A48.toInt(), 0xFFFFFFFF.toInt(), 0xFF454C5A.toInt(), 0xFFFFFFFF.toInt(),
    ),
    ;

    companion object {
        fun from(v: String?) = entries.firstOrNull { it.value == v } ?: COBALT
    }
}

/**
 * 训练中手动加动作（含首页空训练）时，初始组数与重量次数从哪来。
 *
 * [BEST] 取的是「单组容量最大」的那次训练，不是单看重量：
 * 10kg×20 和 20kg×10 容量一样，但前者更可能是高次数耐力组，
 * 用容量排序能挑出真正练得最狠的那一次。
 */
enum class ManualPrefill(val value: String, val label: String, val hint: String) {
    LAST("last", "上一次", "照这个动作上次练的组数、重量、次数填"),
    BEST("best", "历史最好", "照这个动作练得最好的那次填（按单组容量挑）"),
    EMPTY("empty", "留空", "不预填，自己从零填"),
    ;

    companion object {
        fun from(v: String?) = entries.firstOrNull { it.value == v } ?: LAST
    }
}

/**
 * 单组用时上限。
 *
 * 组内用时 = 这一组打勾时刻 − 上一次休息结束。练完一组去吃个饭、接个电话，
 * 两小时后再回来打勾，这个差值就变成了「这一组做了两小时」，把整场训练的
 * 平均组时长、节奏统计全带偏。
 *
 * 所以超过上限的部分直接截掉，并把截断事件写进 `logs/set-timing.log`，
 * 需要追查时能看到原始值。默认 10 分钟：正常一组（含超级组）不会超过它。
 */
enum class SetDurationCap(val seconds: Int, val label: String) {
    M10(600, "10 分钟"),
    M20(1200, "20 分钟"),
    M30(1800, "30 分钟"),
    OFF(0, "不限制");

    companion object {
        fun fromSeconds(v: Long?): SetDurationCap =
            entries.firstOrNull { it.seconds.toLong() == v } ?: M10
    }
}

/**
 * 首页可以显示/隐藏的模块。
 *
 * 只控制显示，不控制顺序；关掉不会删任何数据。
 * [key] 写进 DataStore，改枚举名不影响已保存的配置。
 */
enum class HomeModule(val key: String, val label: String, val hint: String) {
    WEEK_OVERVIEW("week", "本周概览", "训练次数、连续周数与当前体重"),
    PLAN("plan", "训练计划", "今天练哪天，可跳过或延长休息"),
    QUICK_START("quick_start", "空训练", "从零开始，随时添加动作"),
    TEMPLATES("templates", "从模板开始", "最近使用的模板快捷入口"),
    CARDIO("cardio", "有氧运动", "本周有氧次数与时长"),
    WEIGHT("weight", "记录今日体重", "体重、体脂、备注与趋势"),
    RECENT("recent", "最近训练", "最近完成的训练记录"),
    ;

    companion object {
        fun from(key: String?): HomeModule? = entries.firstOrNull { it.key == key }
    }
}

/** 「我的」主页底部的快捷操作；同样只控制显示 */
enum class QuickAction(val key: String, val label: String, val hint: String) {
    BODY("body", "身体数据", "体重、体脂与历史趋势"),
    TEMPLATES("templates", "训练模板", "管理动作模板与循环计划"),
    PLANS("plans", "训练计划", "切换当前循环、安排休息日"),
    EXPORT("export", "导出整库备份", "保存到文件管理器，换机 / 离线也能用"),
    WEBDAV("webdav", "WebDAV 备份", "立即上传或管理云端备份"),
    DEVTOOLS("devtools", "测试工具", "仅 lite 版显示"),
    ;

    companion object {
        fun from(key: String?): QuickAction? = entries.firstOrNull { it.key == key }
        val defaults = listOf(BODY, TEMPLATES, PLANS, EXPORT)
    }
}

enum class WeightUnit(val label: String, val factor: Float) {
    KG("kg", 1f),
    LB("lb", 2.20462f);

    fun fromKg(kg: Float): Float = kg * factor
    fun toKg(value: Float): Float = value / factor

    companion object {
        fun from(s: String?) = entries.firstOrNull { it.label == s } ?: KG
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val restSeconds: Int = 90,
    /** 热身组的默认休息秒数；与 [restSeconds] 分开，热身本来就不该歇那么久 */
    val warmupRestSeconds: Int = 60,
    val webdavUrl: String = "",
    val webdavUsername: String = "",
    val webdavPassword: String = "",
    val autoBackup: Boolean = false,
    val lastBackupTime: Long? = null,
    /**
     * 底栏样式（历史字段）：液态玻璃已移除，UI 固定走悬浮胶囊。
     * 保留字段是为了不破坏旧备份的反序列化；[from] 读到旧 liquid 值时归到 FLOATING。
     */
    val bottomBarStyle: BottomBarStyle = BottomBarStyle.FLOATING,
    /** 悬浮胶囊底栏的毛玻璃效果 */
    val blurBottomBar: Boolean = false,
    /** 点击时的触觉反馈 */
    val tapHaptics: Boolean = true,
    /** 杠铃杆重量（kg），杠铃片计算器的基准 */
    val barWeightKg: Float = 20f,
    /** 手上有哪些片，逗号分隔（每侧每档的数量视为不限） */
    val plates: String = "25,20,15,10,5,2.5,1.25",
    /** 休息期间在桌面/其他应用上方显示悬浮窗（需要悬浮窗权限） */
    val restOverlay: Boolean = true,
    /**
     * 悬浮窗常驻。
     *
     * 关着的时候（默认）：只在 App 不在前台时显示气泡，休息结束的卡片 12 秒后自动消失。
     * 开着的时候：App 在前台也显示气泡；休息结束的卡片一直挂在屏幕上，直到手动关闭。
     */
    val restOverlayPersistent: Boolean = false,
    /** 休息结束时的提示音来源 */
    val restAlertSound: AlertSound = AlertSound.ALARM,
    /**
     * 启动时自动去 GitHub 查一次新版本。
     *
     * 只检查、不下载：几 MB 的包在移动网络下静默拉走不合适，
     * 查到之后在「我的 → 应用更新」里提示，用户点了才下。
     */
    val autoCheckUpdate: Boolean = true,
    /** 从模板开始训练时，预填「上次练的」还是「模板设定的」 */
    val templateStartMode: TemplateStartMode = TemplateStartMode.LAST,
    /** 手动加动作时的预填来源 */
    val manualPrefill: ManualPrefill = ManualPrefill.LAST,
    /** 单组用时上限；超出部分截断，见 [SetDurationCap] */
    val setDurationCap: SetDurationCap = SetDurationCap.M10,
    /**
     * 有一次训练完成后的自动备份还没成功。
     *
     * 训练完成那次备份跑在独立协程里，进程被杀就断了。留这个标记，
     * 下次冷启动补传一次，不至于「练了三场，云端只有第一场」。
     */
    val pendingAutoBackup: Boolean = false,
    /**
     * 休息倒计时语音播报。
     *
     * 默认关：健身房里手机突然说话很尴尬，得用户自己开。
     */
    val restVoice: Boolean = false,
    /** 动作库排序；只用来看，不影响任何训练数据 */
    val exerciseSort: ExerciseSort = ExerciseSort.DEFAULT,
    /** 界面主题色；只影响强调色，不改变中性灰阶与排版 */
    val uiPalette: UiPalette = UiPalette.COBALT,
    /** 首页被关掉的模块 key；空集合表示全部显示 */
    val hiddenHomeModules: Set<String> = emptySet(),
    /** 「我的」快捷操作里被关掉的 key；默认藏掉 WebDAV 与测试工具 */
    val hiddenQuickActions: Set<String> = QuickAction.entries
        .filterNot { it in QuickAction.defaults }
        .map { it.key }
        .toSet(),
    /** 首页模块顺序；缺省按枚举顺序 */
    val homeModuleOrder: List<String> = HomeModule.entries.map { it.key },
    /** 快捷操作顺序；缺省按枚举顺序 */
    val quickActionOrder: List<String> = QuickAction.entries.map { it.key },
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * DataStore 的 key 表。
 *
 * 放在文件级而不是类内部，是因为 [applySafeModeDefaults] 也要用它——
 * 安全模式必须在「主界面起不来」的情况下改设置，不能用 [SettingsRepository]
 * 那条路（它会起 StateFlow、跑解密），但 key 名必须和这里保持一致，
 * 否则改了设置界面的 key、安全模式这边就悄悄失效了。
 */
private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val WEIGHT_UNIT = stringPreferencesKey("weight_unit")
    val REST_SECONDS = longPreferencesKey("rest_seconds")
    val WARMUP_REST_SECONDS = longPreferencesKey("warmup_rest_seconds")
    val WEBDAV_URL = stringPreferencesKey("webdav_url")
    val WEBDAV_USER = stringPreferencesKey("webdav_user")
    val WEBDAV_PASS_ENC = stringPreferencesKey("webdav_pass_enc")
    val AUTO_BACKUP = booleanPreferencesKey("auto_backup")
    val BOTTOM_BAR_STYLE = stringPreferencesKey("bottom_bar_style")
    val BLUR_BOTTOM_BAR = booleanPreferencesKey("blur_bottom_bar")
    val TAP_HAPTICS = booleanPreferencesKey("tap_haptics")
    val LAST_BACKUP = longPreferencesKey("last_backup")
    val BAR_WEIGHT = floatPreferencesKey("bar_weight")
    val PLATES = stringPreferencesKey("plates")
    val REST_OVERLAY = booleanPreferencesKey("rest_overlay")
    val REST_OVERLAY_PERSISTENT = booleanPreferencesKey("rest_overlay_persistent")
    val REST_ALERT_SOUND = stringPreferencesKey("rest_alert_sound")
    val AUTO_CHECK_UPDATE = booleanPreferencesKey("auto_check_update")
    val TEMPLATE_START_MODE = stringPreferencesKey("template_start_mode")
    val MANUAL_PREFILL = stringPreferencesKey("manual_prefill")
    val SET_DURATION_CAP = longPreferencesKey("set_duration_cap")
    val PENDING_AUTO_BACKUP = booleanPreferencesKey("pending_auto_backup")
    val REST_VOICE = booleanPreferencesKey("rest_voice")
    val HIDDEN_HOME_MODULES = stringPreferencesKey("hidden_home_modules")
    val HIDDEN_QUICK_ACTIONS = stringPreferencesKey("hidden_quick_actions")
    val HOME_MODULE_ORDER = stringPreferencesKey("home_module_order")
    val QUICK_ACTION_ORDER = stringPreferencesKey("quick_action_order")
    val EXERCISE_SORT = stringPreferencesKey("exercise_sort")
    val UI_PALETTE = stringPreferencesKey("ui_palette")
}

/**
 * 安全模式专用的降级写入。
 *
 * 只做一件事：把最可能引起渲染崩溃的三项关掉——液态玻璃、毛玻璃、启动查更新。
 * 不碰数据、不碰训练记录、不碰账号口令。
 *
 * 直接在 DataStore 上改，不经过 [SettingsRepository]：那边构造时要
 * `stateIn(Eagerly)` 起一条常驻的流，安全模式只想写三个布尔量，没必要
 * 把整套设置管线拉起来。
 */
suspend fun Context.applySafeModeDefaults() {
    dataStore.edit { prefs ->
        prefs[Keys.BOTTOM_BAR_STYLE] = BottomBarStyle.FLOATING.value
        prefs[Keys.BLUR_BOTTOM_BAR] = false
        prefs[Keys.AUTO_CHECK_UPDATE] = false
    }
}

class SettingsRepository(
    private val context: Context,
    /**
     * 跑共享流的作用域，必须是应用级的。
     *
     * 用 viewModelScope 的话，页面一销毁整条流就停，下一个页面进来又要
     * 重新读 DataStore + 解密一遍，等于没做成共享。
     */
    scope: CoroutineScope,
) {

    /**
     * 是否已经读到 DataStore 的第一份真实设置。
     *
     * `settings` 是 StateFlow，在读到磁盘之前它的值是 [AppSettings] 的默认构造。
     * 进程被闹钟从冷启动拉起时（RestAlarmReceiver → 前台服务），DataStore 还没读完，
     * 这时 `settings.first()` 会**立刻**返回默认值：休息 90 秒、悬浮窗开着、
     * 提示音是闹钟——全都不是用户设置的那份。所以需要「确定值」的地方要走
     * [awaitSettings]。
     */
    private val settled = MutableStateFlow(false)

    /**
     * 设置流，进程内只有一份。
     *
     * 原来这里是冷 Flow：MainActivity（两处）、SettingsViewModel、
     * WorkoutViewModel、HomeViewModel、RestTimerService 各收一份，
     * 任意一个设置变化，每个收集者都要完整跑一遍 map —— 而 map 里要
     * 解密 WebDAV 口令（跨进程 Keystore 调用）。改成 `stateIn(Eagerly)` 后
     * 只跑一遍，收集者共享同一个最新值。
     *
     * Eagerly 而不是 WhileSubscribed：进程启动就开始读，第一个订阅者
     * 拿到的是已就绪的值，不会先闪一下默认主题再跳成用户主题。
     */
    val settings: StateFlow<AppSettings> = context.dataStore.data
        // 配置文件损坏 / 磁盘满时 DataStore 会抛 IOException，
        // 不接住就会一路传到 stateIn 的协程 → 每次启动都崩，用户连设置页都进不去
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            AppSettings(
                themeMode = ThemeMode.from(prefs[Keys.THEME_MODE]?.toIntOrNull() ?: 0),
                weightUnit = WeightUnit.from(prefs[Keys.WEIGHT_UNIT]),
                // 先按 Long 夹住再转 Int：直接 toInt() 遇到超大值会截断成负数，
                // 负数会让倒计时立刻结束，还会把通知的 setProgress 打成非法区间
                restSeconds = (prefs[Keys.REST_SECONDS] ?: 90L).coerceIn(1L, 3600L).toInt(),
                warmupRestSeconds = (prefs[Keys.WARMUP_REST_SECONDS] ?: 60L)
                    .coerceIn(1L, 3600L).toInt(),
                webdavUrl = prefs[Keys.WEBDAV_URL] ?: "",
                webdavUsername = prefs[Keys.WEBDAV_USER] ?: "",
                webdavPassword = SecureStore.decrypt(prefs[Keys.WEBDAV_PASS_ENC]),
                autoBackup = prefs[Keys.AUTO_BACKUP] ?: false,
                lastBackupTime = prefs[Keys.LAST_BACKUP],
                bottomBarStyle = BottomBarStyle.from(prefs[Keys.BOTTOM_BAR_STYLE]),
                blurBottomBar = prefs[Keys.BLUR_BOTTOM_BAR] ?: false,
                tapHaptics = prefs[Keys.TAP_HAPTICS] ?: true,
                barWeightKg = prefs[Keys.BAR_WEIGHT] ?: 20f,
                plates = prefs[Keys.PLATES] ?: "25,20,15,10,5,2.5,1.25",
                restOverlay = prefs[Keys.REST_OVERLAY] ?: true,
                restOverlayPersistent = prefs[Keys.REST_OVERLAY_PERSISTENT] ?: false,
                restAlertSound = AlertSound.from(prefs[Keys.REST_ALERT_SOUND]),
                autoCheckUpdate = prefs[Keys.AUTO_CHECK_UPDATE] ?: true,
                templateStartMode = TemplateStartMode.from(prefs[Keys.TEMPLATE_START_MODE]),
                manualPrefill = ManualPrefill.from(prefs[Keys.MANUAL_PREFILL]),
                setDurationCap = SetDurationCap.fromSeconds(prefs[Keys.SET_DURATION_CAP]),
                pendingAutoBackup = prefs[Keys.PENDING_AUTO_BACKUP] ?: false,
                restVoice = prefs[Keys.REST_VOICE] ?: false,
                exerciseSort = ExerciseSort.from(prefs[Keys.EXERCISE_SORT]),
                uiPalette = UiPalette.from(prefs[Keys.UI_PALETTE]),
                // 配置损坏 / 旧版本写坏时，不要把首页全藏空：
                // 全被隐藏就退回“全部显示”，至少让用户还能进设置改回来
                hiddenHomeModules = parseKeys(prefs[Keys.HIDDEN_HOME_MODULES]).let { hidden ->
                    if (HomeModule.entries.all { it.key in hidden }) emptySet() else hidden
                },
                // 快捷操作默认只露最常用的四个；WebDAV / 测试工具要在
                // 「页面与模块」里手动打开，避免首次进来就堆一长列
                hiddenQuickActions = prefs[Keys.HIDDEN_QUICK_ACTIONS]
                    ?.let { parseKeys(it) }
                    ?: QuickAction.entries
                        .filterNot { it in QuickAction.defaults }
                        .map { it.key }
                        .toSet(),
                homeModuleOrder = normalizeOrder(
                    prefs[Keys.HOME_MODULE_ORDER],
                    HomeModule.entries.map { it.key },
                ),
                quickActionOrder = normalizeOrder(
                    prefs[Keys.QUICK_ACTION_ORDER],
                    QuickAction.entries.map { it.key },
                ),
            )
        }
        // 解密 WebDAV 密码要走 Keystore（跨进程），不能在主线程做
        .flowOn(Dispatchers.IO)
        .onEach { settled.value = true }
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    /**
     * 等到真实设置到位再返回。
     *
     * `settings.first()` 在 StateFlow 上会立刻返回初始占位值，冷启动时读到的
     * 是默认设置。需要「用户真正设置的那份」时必须用这个。
     */
    suspend fun awaitSettings(): AppSettings {
        // 兜底 3 秒：DataStore 读不出来（配置损坏、磁盘异常、作用域被取消）时，
        // 这里会永久挂起——闹钟拉起的服务起不来、训练完成后不备份、
        // 页面一直转圈，而且没有任何报错。超时后退回当前值（可能是默认值），
        // 至少让流程能继续往下走。
        withTimeoutOrNull(3_000L) { settled.first { it } }
        return settings.value
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.value.toString() }
    }

    suspend fun setWeightUnit(unit: WeightUnit) {
        context.dataStore.edit { it[Keys.WEIGHT_UNIT] = unit.label }
    }

    suspend fun setRestSeconds(seconds: Int) {
        // 写入侧同样夹住：UI 之外（导入、测试工具）也可能调进来
        context.dataStore.edit { it[Keys.REST_SECONDS] = seconds.coerceIn(1, 3600).toLong() }
    }

    suspend fun setWarmupRestSeconds(seconds: Int) {
        context.dataStore.edit {
            it[Keys.WARMUP_REST_SECONDS] = seconds.coerceIn(1, 3600).toLong()
        }
    }

    suspend fun setWebdavConfig(url: String, username: String, password: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WEBDAV_URL] = url.trim()
            prefs[Keys.WEBDAV_USER] = username.trim()
            prefs[Keys.WEBDAV_PASS_ENC] = SecureStore.encrypt(password)
        }
    }

    suspend fun setAutoBackup(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BACKUP] = enabled }
    }

    suspend fun setTapHaptics(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TAP_HAPTICS] = enabled }
    }

    suspend fun setBlurBottomBar(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BLUR_BOTTOM_BAR] = enabled }
    }

    suspend fun setBottomBarStyle(style: BottomBarStyle) {
        context.dataStore.edit { it[Keys.BOTTOM_BAR_STYLE] = style.value }
    }

    suspend fun setLastBackupTime(time: Long) {
        context.dataStore.edit { it[Keys.LAST_BACKUP] = time }
    }

    suspend fun setBarWeight(kg: Float) {
        context.dataStore.edit { it[Keys.BAR_WEIGHT] = kg }
    }

    suspend fun setPlates(csv: String) {
        context.dataStore.edit { it[Keys.PLATES] = csv }
    }

    suspend fun setRestOverlay(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REST_OVERLAY] = enabled }
    }

    suspend fun setRestOverlayPersistent(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REST_OVERLAY_PERSISTENT] = enabled }
    }

    suspend fun setRestAlertSound(sound: AlertSound) {
        context.dataStore.edit { it[Keys.REST_ALERT_SOUND] = sound.value }
    }

    suspend fun setAutoCheckUpdate(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CHECK_UPDATE] = enabled }
    }

    suspend fun setTemplateStartMode(mode: TemplateStartMode) {
        context.dataStore.edit { it[Keys.TEMPLATE_START_MODE] = mode.value }
    }

    suspend fun setManualPrefill(prefill: ManualPrefill) {
        context.dataStore.edit { it[Keys.MANUAL_PREFILL] = prefill.value }
    }

    suspend fun setDurationCap(cap: SetDurationCap) {
        context.dataStore.edit { it[Keys.SET_DURATION_CAP] = cap.seconds.toLong() }
    }

    suspend fun setPendingAutoBackup(pending: Boolean) {
        context.dataStore.edit { it[Keys.PENDING_AUTO_BACKUP] = pending }
    }

    suspend fun setRestVoice(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REST_VOICE] = enabled }
    }

    suspend fun setExerciseSort(sort: ExerciseSort) {
        context.dataStore.edit { it[Keys.EXERCISE_SORT] = sort.value }
    }

    suspend fun setUiPalette(palette: UiPalette) {
        context.dataStore.edit { it[Keys.UI_PALETTE] = palette.value }
    }

    suspend fun setHiddenHomeModules(keys: Set<String>) {
        context.dataStore.edit { it[Keys.HIDDEN_HOME_MODULES] = keys.joinToString(",") }
    }

    suspend fun setHiddenQuickActions(keys: Set<String>) {
        context.dataStore.edit { it[Keys.HIDDEN_QUICK_ACTIONS] = keys.joinToString(",") }
    }

    suspend fun setHomeModuleOrder(keys: List<String>) {
        context.dataStore.edit { it[Keys.HOME_MODULE_ORDER] = keys.joinToString(",") }
    }

    suspend fun setQuickActionOrder(keys: List<String>) {
        context.dataStore.edit { it[Keys.QUICK_ACTION_ORDER] = keys.joinToString(",") }
    }

    // ---------- 整库备份里的设置快照 ----------

    /**
     * 把设置导出成 JSON，随整库备份一起带走。
     *
     * 直接按 DataStore 的原始键值导出，不做字段映射：以后新增设置项不用改这里。
     *
     * **不导出 WebDAV 口令**。它是用本机 Keystore 里的密钥加密的，
     * 换设备或换包名后密钥不同，密文带过去也解不开，恢复出来只会是一串乱码。
     */
    suspend fun exportSnapshot(): String {
        val prefs = context.dataStore.data.first()
        val json = JSONObject()
        prefs.asMap().forEach { (key, value) ->
            if (key.name == Keys.WEBDAV_PASS_ENC.name) return@forEach
            when (value) {
                is Set<*> -> json.put(key.name, JSONArray(value.toList()))
                else -> json.put(key.name, value)
            }
        }
        return json.toString()
    }

    /**
     * 把备份里的设置写回来。
     *
     * 只认当前版本已知的键：备份可能来自更新的版本，里面会有本版读不懂的项。
     * 口令列一律不碰——恢复训练数据不该顺手改掉用户的网盘密码。
     *
     * @return 解析失败时返回 false（备份里没有设置快照时调用方不会走到这里）
     */
    suspend fun applySnapshot(raw: String): Boolean {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        context.dataStore.edit { prefs ->
            prefs.restoreString(json, Keys.THEME_MODE)
            prefs.restoreString(json, Keys.WEIGHT_UNIT)
            prefs.restoreLong(json, Keys.REST_SECONDS)
            prefs.restoreLong(json, Keys.WARMUP_REST_SECONDS)
            prefs.restoreString(json, Keys.WEBDAV_URL)
            prefs.restoreString(json, Keys.WEBDAV_USER)
            prefs.restoreBool(json, Keys.AUTO_BACKUP)
            prefs.restoreString(json, Keys.BOTTOM_BAR_STYLE)
            prefs.restoreBool(json, Keys.BLUR_BOTTOM_BAR)
            prefs.restoreBool(json, Keys.TAP_HAPTICS)
            prefs.restoreFloat(json, Keys.BAR_WEIGHT)
            prefs.restoreString(json, Keys.PLATES)
            prefs.restoreBool(json, Keys.REST_OVERLAY)
            prefs.restoreBool(json, Keys.REST_OVERLAY_PERSISTENT)
            prefs.restoreString(json, Keys.REST_ALERT_SOUND)
            prefs.restoreBool(json, Keys.AUTO_CHECK_UPDATE)
            prefs.restoreString(json, Keys.TEMPLATE_START_MODE)
            prefs.restoreString(json, Keys.MANUAL_PREFILL)
            prefs.restoreLong(json, Keys.SET_DURATION_CAP)
            prefs.restoreBool(json, Keys.REST_VOICE)
            prefs.restoreString(json, Keys.HIDDEN_HOME_MODULES)
            prefs.restoreString(json, Keys.HIDDEN_QUICK_ACTIONS)
            prefs.restoreString(json, Keys.HOME_MODULE_ORDER)
            prefs.restoreString(json, Keys.QUICK_ACTION_ORDER)
            // LAST_BACKUP / PENDING_AUTO_BACKUP 是运行状态，不跟着备份走：
            // 恢复一份三个月前的备份，不该让 App 以为「上次备份是三个月前」，
            // 更不该把待补传标记也一起搬过来
        }
        return true
    }
}

private fun MutablePreferences.restoreString(o: JSONObject, key: Preferences.Key<String>) {
    if (o.has(key.name)) this[key] = o.optString(key.name)
}

private fun MutablePreferences.restoreBool(o: JSONObject, key: Preferences.Key<Boolean>) {
    if (o.has(key.name)) this[key] = o.optBoolean(key.name)
}

private fun MutablePreferences.restoreLong(o: JSONObject, key: Preferences.Key<Long>) {
    if (o.has(key.name)) this[key] = o.optLong(key.name)
}

private fun MutablePreferences.restoreFloat(o: JSONObject, key: Preferences.Key<Float>) {
    if (o.has(key.name)) this[key] = o.optDouble(key.name).toFloat()
}

/** 逗号分隔的 key 列表；空串 / 脏值直接忽略，不让坏配置把模块全藏掉 */
private fun parseKeys(raw: String?): Set<String> =
    raw.orEmpty()
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()

/**
 * 有序 key 列表：去重、丢掉不认识的 key，再把新增模块补在末尾。
 * 这样以后加新模块，老用户不会因为配置里没有它而永远看不到。
 */
private fun normalizeOrder(raw: String?, defaults: List<String>): List<String> {
    val saved = raw.orEmpty()
        .split(',')
        .map { it.trim() }
        .filter { it in defaults }
        .distinct()
    return saved + defaults.filterNot { it in saved }
}
