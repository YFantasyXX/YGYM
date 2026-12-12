package com.fgym.ui.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fgym.data.prefs.AlertSound
import com.fgym.data.prefs.HomeModule
import com.fgym.data.prefs.ManualPrefill
import com.fgym.data.prefs.QuickAction
import com.fgym.data.prefs.SetDurationCap
import com.fgym.data.prefs.TemplateStartMode
import com.fgym.data.prefs.ThemeMode
import com.fgym.data.prefs.WeightUnit
import com.fgym.ui.LocalBottomBarSpace
import com.fgym.ui.components.ActionText
import com.fgym.ui.components.AppDialog
import com.fgym.ui.components.InfoRow
import com.fgym.ui.components.NumberStepper
import com.fgym.ui.components.OptionPickerDialog
import com.fgym.ui.components.PickerOption
import com.fgym.ui.components.SectionHeader
import com.fgym.ui.components.SettingsCard
import com.fgym.ui.components.SettingsDivider
import com.fgym.ui.components.SettingsHint
import com.fgym.ui.components.SettingsRow
import com.fgym.ui.dev.DevTools
import com.fgym.service.RestOverlayController
import com.fgym.ui.plans.TrainingPlanDialog
import com.fgym.ui.rememberAppContainer
import com.fgym.ui.theme.Motion
import com.fgym.update.InstallResult
import com.fgym.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.fgym.ui.components.GlassButton
import com.fgym.ui.components.GlassSwitch

/** 设置页里可以展开二级菜单的行 */
private enum class SettingPicker { THEME, UNIT, ALERT_SOUND, TEMPLATE_START, PREFILL, DURATION_CAP }

/**
 * 设置页的二级菜单。
 *
 * 原来十几个分区平铺在一页，找一项要一路滑到底；按使用频率和使用场景
 * 收进五个二级页。枚举只管标题和归属，具体设置项仍留在原来的行代码里，
 * 由下面的 `if (page == ...)` 决定哪一页组合它们。
 */
private enum class SettingsPage(val title: String) {
    APPEARANCE("外观与操作"),
    TRAINING("训练与休息"),
    STORAGE("数据与备份"),
    TOOLS("实用工具"),
    CUSTOMIZE("页面与模块"),
    SYSTEM("权限与关于"),
}

/**
 * 把这一行的窗口坐标记进 [rects]，供 [OptionPickerDialog] 贴着它弹出；
 * 顺手记下手指落点 [touches]，菜单要从点的那个位置张开。
 *
 * 记的是 `boundsInRoot()`：菜单由 App 层的 [com.fgym.ui.glass.GlassMenuHost] 渲染，
 * 跟触发行同在一个 ComposeView 里，root 坐标拿来就能直接用，不用换算窗口偏移。
 */
private fun Modifier.pickerAnchor(
    rects: MutableMap<SettingPicker, Rect>,
    touches: MutableMap<SettingPicker, Offset>,
    key: SettingPicker,
): Modifier = this
    .onGloballyPositioned { rects[key] = it.boundsInRoot() }
    // 只读不消费：clickable 的按下/点击照常走，这里只是旁听一个坐标
    .pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            rects[key]?.let { touches[key] = it.topLeft + down.position }
        }
    }

/**
 * 悬浮窗权限状态。
 *
 * 去系统设置授权再返回时，`ON_RESUME` 会重新读一次——
 * 不然关掉设置页回来，行上还写着「未授权」。
 */
@Composable
private fun rememberOverlayPermission(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(RestOverlayController.canShow(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = RestOverlayController.canShow(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return granted
}

/**
 * 权限与后台的集中检查。
 *
 * 这几项被拒之后，App 不会崩溃，只是「休息提醒不响了」「到点没通知」，
 * 用户很难把症状和某个开关联系起来。集中列出来，缺哪一项就点哪一项去开。
 *
 * 状态在 ON_RESUME 时重读：从系统设置授权完回来，行上不能还写着「未开启」。
 */
@Composable
private fun PermissionSection(
    overlayGranted: Boolean,
    requestOverlay: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current

    fun notificationOn() = runCatching {
        androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    }.getOrDefault(false)

    fun exactAlarmOn() = runCatching {
        context.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
    }.getOrDefault(false)

    fun batteryUnrestricted() = runCatching {
        context.getSystemService(android.os.PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    var notification by remember { mutableStateOf(notificationOn()) }
    var exactAlarm by remember { mutableStateOf(exactAlarmOn()) }
    var battery by remember { mutableStateOf(batteryUnrestricted()) }

    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notification = notificationOn()
                exactAlarm = exactAlarmOn()
                battery = batteryUnrestricted()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    fun openSystem(intent: android.content.Intent) {
        runCatching { context.startActivity(intent) }
    }

    Column {
        SectionHeader("权限与后台")
        SettingsCard {
            SettingsRow(
                title = "通知",
                subtitle = if (notification) {
                    "休息倒计时与结束提醒走通知栏"
                } else {
                    "被关掉了：休息结束不会有通知，只剩震动和悬浮窗"
                },
                icon = Icons.Filled.NotificationsActive,
                trailing = { PermissionState(on = notification) },
                onClick = {
                    openSystem(
                        android.content.Intent(
                            android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                        ).putExtra(
                            android.provider.Settings.EXTRA_APP_PACKAGE,
                            context.packageName,
                        )
                    )
                },
            )
            SettingsDivider()
            SettingsRow(
                title = "精确闹钟",
                subtitle = if (exactAlarm) {
                    "休息计时能准点响"
                } else {
                    "未授权：系统可能把休息结束的时间往后推几分钟"
                },
                icon = Icons.Filled.Alarm,
                trailing = { PermissionState(on = exactAlarm) },
                onClick = {
                    openSystem(
                        android.content.Intent(
                            android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:${context.packageName}"),
                        )
                    )
                },
            )
            SettingsDivider()
            SettingsRow(
                title = "后台省电",
                subtitle = if (battery) {
                    "已允许后台运行，切出去也不会被系统掐掉"
                } else {
                    "可能被系统限制：训练中途切出去，倒计时可能停"
                },
                icon = Icons.Filled.Autorenew,
                trailing = { PermissionState(on = battery, onText = "无限制") },
                onClick = {
                    openSystem(
                        android.content.Intent(
                            android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
                        )
                    )
                },
            )
            SettingsDivider()
            SettingsRow(
                title = "悬浮窗",
                subtitle = if (overlayGranted) {
                    "可以在其他应用上方显示休息倒计时"
                } else {
                    "未授权：切到桌面后看不到倒计时气泡"
                },
                icon = Icons.Filled.PictureInPictureAlt,
                trailing = { PermissionState(on = overlayGranted) },
                onClick = requestOverlay,
            )
        }
    }
}

private data class ModuleOption(
    val key: String,
    val label: String,
    val hint: String,
)

@Composable
private fun ReorderButton(
    up: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (up) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = if (up) "上移" else "下移",
            modifier = Modifier.size(18.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(
                alpha = if (enabled) 0.9f else 0.25f,
            ),
        )
    }
}

/**
 * 模块显隐对话框。
 *
 * 只改「显示 / 不显示」，不动顺序，也不删数据；
 * 勾选后点保存一次性写回，避免每拨一下开关就写一次 DataStore。
 */
@Composable
private fun ModuleToggleDialog(
    title: String,
    options: List<ModuleOption>,
    hidden: Set<String>,
    order: List<String>,
    minVisible: Int = 0,
    onConfirm: (Set<String>, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var hiddenKeys by remember(hidden) { mutableStateOf(hidden) }
    // 只保留当前版本实际存在的项：release 版没有「测试工具」，
    // 如果顺序里还带着它，上下移动时下标会错一位。
    var orderKeys by remember(order) {
        mutableStateOf(order.filter { key -> options.any { it.key == key } })
    }
    val visibleCount = options.count { it.key !in hiddenKeys }
    val ordered = orderKeys.mapNotNull { key -> options.firstOrNull { it.key == key } }

    AppDialog(
        title = title,
        summary = "关掉只是不显示，数据不会删除，随时可以再打开。",
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                ordered.forEachIndexed { index, option ->
                    if (index > 0) SettingsDivider(startIndent = 0.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MiuixTheme.textStyles.main,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = option.hint,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        // 上下移动：只在当前顺序里交换相邻项，和显隐互不影响
                        ReorderButton(
                            up = true,
                            enabled = index > 0,
                            onClick = {
                                orderKeys = orderKeys.toMutableList().also {
                                    it[index] = it[index - 1]
                                    it[index - 1] = option.key
                                }
                            },
                        )
                        ReorderButton(
                            up = false,
                            enabled = index < ordered.lastIndex,
                            onClick = {
                                orderKeys = orderKeys.toMutableList().also {
                                    it[index] = it[index + 1]
                                    it[index + 1] = option.key
                                }
                            },
                        )
                        Spacer(Modifier.width(4.dp))
                        GlassSwitch(
                            checked = option.key !in hiddenKeys,
                            onCheckedChange = { on ->
                                hiddenKeys = if (on) {
                                    hiddenKeys - option.key
                                } else {
                                    hiddenKeys + option.key
                                }
                            },
                        )
                    }
                }
            }

            if (visibleCount < minVisible) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "至少保留一个模块",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(text = "取消", onClick = onDismiss)
                Spacer(Modifier.width(12.dp))
                GlassButton(onClick = {
                    if (visibleCount >= minVisible) {
                        onConfirm(hiddenKeys, orderKeys)
                        onDismiss()
                    }
                }) {
                    Text("保存", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun OverviewMetric(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MiuixTheme.textStyles.title4,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(2.dp))
            Text(
                text = unit,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun OverviewMetricDivider() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .height(28.dp)
            .background(MiuixTheme.colorScheme.dividerLine),
    )
}

/** 数据库文件大小；0 表示还没量到，不显示成 0 B */
private fun formatFileSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
private fun PermissionState(on: Boolean, onText: String = "已开启") {
    Text(
        text = if (on) onText else "未开启",
        style = MiuixTheme.textStyles.footnote1,
        color = if (on) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
    )
}

@Composable
fun SettingsScreen(
    onOpenTemplates: () -> Unit,
    onOpenDevTools: () -> Unit = {},
    onOpenBodyMetrics: () -> Unit = {},
) {
    val container = rememberAppContainer()
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))
    val settings by vm.settings.collectAsStateWithLifecycle()
    val refreshRate = rememberDisplayRefreshRate()
    val refreshRateLabel = if (refreshRate > 0f) "${refreshRate.toInt()} Hz" else "读取中…"
    val backupState by vm.backupState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var url by remember(settings.webdavUrl) { mutableStateOf(settings.webdavUrl) }
    var user by remember(settings.webdavUsername) { mutableStateOf(settings.webdavUsername) }
    var pass by remember(settings.webdavPassword) { mutableStateOf(settings.webdavPassword) }
    var platesInput by remember(settings.plates) { mutableStateOf(settings.plates) }
    var showBackups by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var showPalette by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<SettingPicker?>(null) }
    // 每个可展开的行记住自己的窗口坐标：面板要贴着那一行弹出来，而不是屏幕正中。
    // 用普通 HashMap 不用 mutableStateMap —— 这个值只在点击时和展开时读一次，
    // 放进快照里会让列表每滚一帧都触发重组
    val pickerRects = remember { HashMap<SettingPicker, Rect>() }
    // 手指落在行里的哪一点（已经换算成窗口坐标）。菜单以它为中心展开，
    // 点行尾的箭头就从行尾冒出来，而不是从整行左边缘跳出来
    val pickerTouches = remember { HashMap<SettingPicker, Offset>() }
    var showPlans by remember { mutableStateOf(false) }
    var showHomeModules by remember { mutableStateOf(false) }
    var showQuickActions by remember { mutableStateOf(false) }
    var resetModulesConfirm by remember { mutableStateOf(false) }
    // null = 分类主页；非 null = 对应的二级菜单
    var page by remember { mutableStateOf<SettingsPage?>(null) }
    val overview by vm.overview.collectAsStateWithLifecycle()
    // 数据库大小只在回到主页时量一次，不在组合里反复 stat 文件
    val dbSizeBytes = remember(page) {
        runCatching {
            context.getDatabasePath(com.fgym.data.db.AppDatabase.NAME).length()
        }.getOrDefault(0L)
    }
    val lastBackupAt = backupState.lastBackupTime ?: settings.lastBackupTime
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var pendingLocalRestore by remember { mutableStateOf<Uri?>(null) }
    var rollbackConfirm by remember { mutableStateOf(false) }
    // 建库失败时自动留存的旧库副本；点「找回」时把选中的那份带进确认框
    val unopenableCopies = remember { vm.unopenableCopies() }
    var unopenableTarget by remember { mutableStateOf<java.io.File?>(null) }
    val overlayGranted = rememberOverlayPermission()
    val requestOverlay = {
        runCatching { context.startActivity(RestOverlayController.permissionIntent(context)) }
        Unit
    }

    // CSV 导出（系统文件选择器）
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let {
            scope.launch {
                val csv = vm.buildCsv()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(it)?.use { os ->
                        os.write(csv.toByteArray(Charsets.UTF_8))
                    }
                }
                toastMessage = "已导出 CSV"
            }
        }
    }

    // CSV 导入：只挑一个文件读文本，解析在 VM/仓库里做
    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            if (text == null) {
                toastMessage = "读不到这个文件"
                return@launch
            }
            vm.importCsv(text).fold(
                onSuccess = { toastMessage = it.summary },
                onFailure = { toastMessage = "导入失败：${it.message ?: "文件格式不对"}" },
            )
        }
    }

    // 本地整库备份：和 CSV 一样走 SAF，不依赖 WebDAV。
    val localBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let {
            vm.exportLocalBackup(it) { _, message -> toastMessage = message }
        }
    }
    val localRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingLocalRestore = uri
    }

    LaunchedEffect(Unit) { vm.refreshLocalRollback() }

    // 系统返回键先退回分类主页，不要一下子退出设置页
    BackHandler(enabled = page != null) { page = null }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = page?.title ?: "我的",
                navigationIcon = {
                    if (page != null) {
                        IconButton(onClick = { page = null }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回设置分类",
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
                actions = {
                    // 刷新只属于 WebDAV 备份列表，二级页里不占用标题栏
                    if (page == null && backupState.remoteBackups.isNotEmpty()) {
                        IconButton(onClick = { vm.refreshBackups(url, user, pass) }) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "刷新备份列表",
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        // 分类主页和二级页用全局页面转场令牌：进入从右侧滑入，返回反向退出。
        // 里面仍是 LazyColumn，屏幕外的行不组合、不绘制。
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState != null
                val enter = slideInHorizontally(
                    animationSpec = Motion.emphasized(),
                    initialOffsetX = { width -> if (forward) width else -width / 4 },
                ) + fadeIn(tween(Motion.DURATION_FAST))
                val exit = slideOutHorizontally(
                    animationSpec = Motion.emphasized(),
                    targetOffsetX = { width -> if (forward) -width / 4 else width },
                ) + fadeOut(Motion.fadeOutSlower())
                enter togetherWith exit
            },
            label = "settingsPage",
        ) { targetPage ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            // 底部给底栏留位。原来是 Column 的 padding，换成 LazyColumn 必须走
            // contentPadding，否则最后一张卡片会被底栏压住、滚到底也看不全
            contentPadding = PaddingValues(bottom = com.fgym.ui.components.BottomOverlayInset + LocalBottomBarSpace.current),
        ) {
            // 主页只留五个分类入口；具体设置项由下面的 targetPage 条件决定。
            if (targetPage == null) {
                item(key = "settings_menu") {
                    Column {
                        // 概览：三个数字都来自仓库现成的 COUNT Flow，不读历史明细
                        SectionHeader("训练概览")
                        SettingsCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OverviewMetric(
                                    label = "本周训练",
                                    value = "${overview.weekSessions}",
                                    unit = "场",
                                    modifier = Modifier.weight(1f),
                                )
                                OverviewMetricDivider()
                                OverviewMetric(
                                    label = "累计训练",
                                    value = "${overview.totalSessions}",
                                    unit = "场",
                                    modifier = Modifier.weight(1f),
                                )
                                OverviewMetricDivider()
                                OverviewMetric(
                                    label = "动作库",
                                    value = "${overview.exerciseCount}",
                                    unit = "个",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            SettingsDivider(startIndent = 16.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "数据 " + formatFileSize(dbSizeBytes),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = lastBackupAt?.let {
                                        "上次备份 " + SimpleDateFormat(
                                            "MM-dd HH:mm",
                                            Locale.CHINA,
                                        ).format(Date(it))
                                    } ?: "还没有备份",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }

                        SectionHeader("设置分类")
                        SettingsCard {
                            SettingsRow(
                                title = "外观与操作",
                                subtitle = "主题 · 单位 · 玻璃 · 震动",
                                icon = Icons.Filled.DarkMode,
                                showChevron = true,
                                onClick = { page = SettingsPage.APPEARANCE },
                            )
                            SettingsDivider()
                            SettingsRow(
                                title = "训练与休息",
                                subtitle = "计划 · 模板 · 计时 · 提醒",
                                icon = Icons.Filled.FitnessCenter,
                                showChevron = true,
                                onClick = { page = SettingsPage.TRAINING },
                            )
                            SettingsDivider()
                            SettingsRow(
                                title = "数据与备份",
                                subtitle = "WebDAV · 本地备份 · CSV",
                                icon = Icons.Filled.Save,
                                showChevron = true,
                                onClick = { page = SettingsPage.STORAGE },
                            )
                            SettingsDivider()
                            SettingsRow(
                                title = "实用工具",
                                subtitle = "杠铃片计算",
                                icon = Icons.Filled.AllInclusive,
                                showChevron = true,
                                onClick = { page = SettingsPage.TOOLS },
                            )
                            SettingsDivider()
                            SettingsRow(
                                title = "页面与模块",
                                subtitle = "首页模块 · 快捷操作 · 可调顺序",
                                icon = Icons.Filled.Tune,
                                showChevron = true,
                                onClick = { page = SettingsPage.CUSTOMIZE },
                            )
                            SettingsDivider()
                            SettingsRow(
                                title = "权限与关于",
                                subtitle = "权限 · 应用更新 · 关于",
                                icon = Icons.Filled.Info,
                                showChevron = true,
                                onClick = { page = SettingsPage.SYSTEM },
                            )
                        }

                        // 常用动作不必再进二级页翻
                        SectionHeader("快捷操作")
                        SettingsCard {
                            val actions = settings.quickActionOrder
                                .mapNotNull(QuickAction::from)
                                .filter {
                                    it.key !in settings.hiddenQuickActions &&
                                        (it != QuickAction.DEVTOOLS || DevTools.enabled)
                                }
                            if (actions.isEmpty()) {
                                SettingsRow(
                                    title = "还没有快捷操作",
                                    subtitle = "去「页面与模块」里挑几个常用的",
                                    icon = Icons.Filled.Tune,
                                    showChevron = true,
                                    onClick = { page = SettingsPage.CUSTOMIZE },
                                )
                            } else {
                                actions.forEachIndexed { index, action ->
                                    if (index > 0) SettingsDivider()
                                    when (action) {
                                        QuickAction.BODY -> SettingsRow(
                                            title = action.label,
                                            subtitle = action.hint,
                                            icon = Icons.Filled.Scale,
                                            showChevron = true,
                                            onClick = onOpenBodyMetrics,
                                        )
                                        QuickAction.TEMPLATES -> SettingsRow(
                                            title = action.label,
                                            subtitle = action.hint,
                                            icon = Icons.Filled.FitnessCenter,
                                            showChevron = true,
                                            onClick = onOpenTemplates,
                                        )
                                        QuickAction.PLANS -> SettingsRow(
                                            title = action.label,
                                            subtitle = action.hint,
                                            icon = Icons.Filled.Autorenew,
                                            showChevron = true,
                                            onClick = { showPlans = true },
                                        )
                                        QuickAction.EXPORT -> SettingsRow(
                                            title = action.label,
                                            subtitle = action.hint,
                                            icon = Icons.Filled.Save,
                                            showChevron = true,
                                            onClick = {
                                                val name = "fgym-local-" + SimpleDateFormat(
                                                    "yyyyMMdd-HHmmss",
                                                    Locale.US,
                                                ).format(Date()) + ".db"
                                                localBackupLauncher.launch(name)
                                            },
                                        )
                                        QuickAction.WEBDAV -> SettingsRow(
                                            title = action.label,
                                            subtitle = if (settings.webdavUrl.isBlank()) {
                                                "还没配置 WebDAV，点这里去填"
                                            } else {
                                                action.hint
                                            },
                                            icon = Icons.Filled.CloudUpload,
                                            showChevron = true,
                                            onClick = {
                                                if (settings.webdavUrl.isBlank() ||
                                                    settings.webdavUsername.isBlank()
                                                ) {
                                                    page = SettingsPage.STORAGE
                                                } else {
                                                    showBackups = true
                                                }
                                            },
                                        )
                                        QuickAction.DEVTOOLS -> SettingsRow(
                                            title = action.label,
                                            subtitle = action.hint,
                                            icon = Icons.Filled.BugReport,
                                            showChevron = true,
                                            onClick = onOpenDevTools,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (targetPage == SettingsPage.APPEARANCE) {
            item(key = "section_appearance") {
            Column {
            /* ───────── 外观 ───────── */
            SectionHeader("外观")
            SettingsCard {
                SettingsRow(
                    title = "深色模式",
                    value = when (settings.themeMode) {
                        ThemeMode.SYSTEM -> "跟随系统"
                        ThemeMode.LIGHT -> "浅色"
                        ThemeMode.DARK -> "深色"
                    },
                    icon = Icons.Filled.DarkMode,
                    showChevron = true,
                    modifier = Modifier.pickerAnchor(pickerRects, pickerTouches, SettingPicker.THEME),
                    onClick = { picker = SettingPicker.THEME },
                )
                SettingsDivider()
                SettingsRow(
                    title = "主题色",
                    value = settings.uiPalette.label,
                    icon = Icons.Filled.Palette,
                    showChevron = true,
                    onClick = { showPalette = true },
                )
                SettingsDivider()
                SettingsRow(
                    title = "重量单位",
                    value = when (settings.weightUnit) {
                        WeightUnit.KG -> "千克 (kg)"
                        WeightUnit.LB -> "磅 (lb)"
                    },
                    icon = Icons.Filled.Scale,
                    showChevron = true,
                    modifier = Modifier.pickerAnchor(pickerRects, pickerTouches, SettingPicker.UNIT),
                    onClick = { picker = SettingPicker.UNIT },
                )
                SettingsDivider()
                SettingsRow(
                    title = "底栏毛玻璃",
                    subtitle = "模糊下方内容，会增加 GPU 开销",
                    icon = Icons.Filled.Opacity,
                    trailing = {
                        GlassSwitch(
                            checked = settings.blurBottomBar,
                            onCheckedChange = { vm.setBlurBottomBar(it) },
                        )
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = "点击震动",
                    subtitle = "按钮、卡片点击时的触觉反馈",
                    icon = Icons.Filled.Vibration,
                    trailing = {
                        GlassSwitch(
                            checked = settings.tapHaptics,
                            onCheckedChange = { vm.setTapHaptics(it) },
                        )
                    },
                )
            }
            }
            }
            }

            /* ───────── 训练 ───────── */
            if (targetPage == SettingsPage.TRAINING) {
            item(key = "section_training") {
            Column {
            SectionHeader("训练")
            SettingsCard {
                SettingsRow(
                    title = "训练计划",
                    subtitle = "几天一轮的循环，可以排休息日；同时只开一个",
                    icon = Icons.Filled.Autorenew,
                    showChevron = true,
                    onClick = { showPlans = true },
                )
                SettingsDivider()
                SettingsRow(
                    title = "训练模板",
                    subtitle = "动作模板、循环计划与休息天数",
                    icon = Icons.Filled.FitnessCenter,
                    showChevron = true,
                    onClick = onOpenTemplates,
                )
                SettingsDivider()
                SettingsRow(
                    title = "从模板开始",
                    subtitle = when (settings.templateStartMode) {
                        TemplateStartMode.LAST -> "组数、重量、次数都照上次"
                        TemplateStartMode.TEMPLATE -> "严格按模板的目标组数与次数"
                    },
                    value = settings.templateStartMode.label,
                    icon = Icons.Filled.Sync,
                    showChevron = true,
                    modifier = Modifier.pickerAnchor(pickerRects, pickerTouches, SettingPicker.TEMPLATE_START),
                    onClick = { picker = SettingPicker.TEMPLATE_START },
                )
                SettingsDivider()
                SettingsRow(
                    title = "加动作时预填",
                    subtitle = when (settings.manualPrefill) {
                        ManualPrefill.LAST -> "照上次练的组数、重量、次数"
                        ManualPrefill.BEST -> "照练得最好的那次填"
                        ManualPrefill.EMPTY -> "不预填，从零填"
                    },
                    value = settings.manualPrefill.label,
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    showChevron = true,
                    modifier = Modifier.pickerAnchor(pickerRects, pickerTouches, SettingPicker.PREFILL),
                    onClick = { picker = SettingPicker.PREFILL },
                )
                SettingsDivider()
                SettingsRow(
                    title = "默认休息时长",
                    icon = Icons.Filled.Timer,
                    trailing = {
                        NumberStepper(
                            value = settings.restSeconds.toFloat(),
                            onValueChange = { vm.setRestSeconds(it.toInt()) },
                            step = 15f,
                            unit = "s",
                        )
                    },
                )
                SettingsDivider()
                // 热身组单独一条：热身只歇一半甚至更短，跟正式组共用一个数字
                // 就只能二选一，要么热身歇太久、要么正式组不够
                SettingsRow(
                    title = "热身组休息",
                    subtitle = "标了「热身」的组打勾后按这个时长倒计时",
                    icon = Icons.Filled.Whatshot,
                    trailing = {
                        NumberStepper(
                            value = settings.warmupRestSeconds.toFloat(),
                            onValueChange = { vm.setWarmupRestSeconds(it.toInt()) },
                            step = 15f,
                            unit = "s",
                        )
                    },
                )
                SettingsDivider()
                // 组内用时上限：练完一组去吃饭、接电话，两小时后回来打勾，
                // 原始差值会把这一组记成两小时，把整场平均组时长带偏
                SettingsRow(
                    title = "组内用时上限",
                    subtitle = "超过这个时长的部分不计入这一组，避免放置太久把平均时长带偏",
                    value = settings.setDurationCap.label,
                    icon = Icons.Filled.HourglassBottom,
                    showChevron = true,
                    modifier = Modifier.pickerAnchor(
                        pickerRects,
                        pickerTouches,
                        SettingPicker.DURATION_CAP,
                    ),
                    onClick = { picker = SettingPicker.DURATION_CAP },
                )
            }

            }
            }
            }

            /* ───────── 休息提醒 ───────── */
            if (targetPage == SettingsPage.TRAINING) {
            item(key = "section_rest") {
            Column {
            SectionHeader("休息提醒")
            SettingsCard {
                SettingsRow(
                    title = "悬浮窗倒计时",
                    subtitle = if (!overlayGranted) {
                        "未授予「显示在其他应用上层」权限 · 点这里去开启"
                    } else if (settings.restOverlay) {
                        "切到桌面或其他应用时，右上角显示剩余时间；结束时弹出大卡片"
                    } else {
                        "已关闭，只在通知栏提醒"
                    },
                    icon = Icons.Filled.PictureInPictureAlt,
                    trailing = {
                        GlassSwitch(
                            checked = settings.restOverlay,
                            onCheckedChange = { on ->
                                vm.setRestOverlay(on)
                                // 开开关时顺手把权限要了，省得用户自己去系统设置翻
                                if (on && !overlayGranted) requestOverlay()
                            },
                        )
                    },
                    onClick = {
                        if (!overlayGranted) {
                            requestOverlay()
                        } else {
                            vm.setRestOverlay(!settings.restOverlay)
                        }
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = "悬浮窗常驻",
                    subtitle = when {
                        !settings.restOverlay ->
                            "需要先打开上面的「悬浮窗倒计时」"
                        !settings.restOverlayPersistent ->
                            "开着后：App 在前台也显示气泡；结束卡片停 12 秒后收成小球一直挂着"
                        else ->
                            "结束卡片停 12 秒后收成小圆球常驻屏幕；小球不能关，只能关掉这个开关"
                    },
                    icon = Icons.Filled.PushPin,
                    trailing = {
                        GlassSwitch(
                            checked = settings.restOverlayPersistent,
                            onCheckedChange = { on ->
                                if (!on) {
                                    vm.setRestOverlayPersistent(false)
                                } else {
                                    // 常驻也依赖悬浮窗权限，顺手要一下
                                    if (!overlayGranted) requestOverlay()
                                    vm.setRestOverlayPersistent(true)
                                }
                            },
                        )
                    },
                    onClick = {
                        if (!settings.restOverlay) {
                            // 上面那个开关都没开，先把它打开
                            vm.setRestOverlay(true)
                            if (!overlayGranted) requestOverlay()
                            vm.setRestOverlayPersistent(true)
                        } else {
                            vm.setRestOverlayPersistent(!settings.restOverlayPersistent)
                        }
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = "结束提示音",
                    value = settings.restAlertSound.label,
                    subtitle = settings.restAlertSound.hint,
                    icon = Icons.Filled.NotificationsActive,
                    showChevron = true,
                    modifier = Modifier.pickerAnchor(pickerRects, pickerTouches, SettingPicker.ALERT_SOUND),
                    onClick = { picker = SettingPicker.ALERT_SOUND },
                )
                SettingsDivider()
                SettingsRow(
                    title = "语音播报",
                    subtitle = "最后 10 秒逐秒念出来，不用盯着屏幕；用系统语音引擎",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    trailing = {
                        GlassSwitch(
                            checked = settings.restVoice,
                            onCheckedChange = { on ->
                                vm.setRestVoice(on)
                                if (on) com.fgym.util.RestVoice.ensure(context)
                            },
                        )
                    },
                    onClick = {
                        val next = !settings.restVoice
                        vm.setRestVoice(next)
                        if (next) com.fgym.util.RestVoice.ensure(context)
                    },
                )
            }
            if (settings.restOverlay && !overlayGranted) {
                SettingsHint(
                    text = "悬浮窗需要系统权限。荣耀/小米等机型如果重启后失效，" +
                        "去「设置 → 应用 → 特殊权限 → 显示在其他应用上层」重新打开即可。",
                    startIndent = 20.dp,
                    top = 8.dp,
                    bottom = 6.dp,
                )
            }
            if (settings.restOverlay && settings.restOverlayPersistent) {
                SettingsHint(
                    text = "常驻小圆球没有关闭按钮，点它只会回到 App；" +
                        "想收掉就把上面的「悬浮窗常驻」关掉。",
                    startIndent = 20.dp,
                    top = 8.dp,
                    bottom = 6.dp,
                )
            }

            }
            }
            }

            /* ───────── 杠铃片 ───────── */
            if (targetPage == SettingsPage.TOOLS) {
            item(key = "section_plates") {
            Column {
            SectionHeader("杠铃片")
            SettingsCard {
                SettingsHint(
                    text = "训练页动作菜单里的「杠铃片计算器」会用这里的杆重和配片，反推每边挂什么。",
                    top = 12.dp,
                )
                SettingsRow(
                    title = "杠铃杆重量",
                    icon = Icons.Filled.Scale,
                    trailing = {
                        NumberStepper(
                            value = settings.barWeightKg,
                            onValueChange = { vm.setBarWeight(it) },
                            step = 2.5f,
                            unit = " kg",
                        )
                    },
                )
                SettingsDivider(startIndent = 16.dp)
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    TextField(
                        value = platesInput,
                        onValueChange = { platesInput = it },
                        label = "每侧可用的片（逗号分隔）",
                        singleLine = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassButton(
                            onClick = {
                                vm.setPlates(platesInput)
                                toastMessage = "配片已保存"
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("保存配片", style = MiuixTheme.textStyles.button)
                        }
                        ActionText(
                            text = "恢复默认",
                            onClick = {
                                platesInput = "25,20,15,10,5,2.5,1.25"
                                vm.setPlates(platesInput)
                                toastMessage = "已恢复默认配片"
                            },
                        )
                    }
                }
            }

            }
            }
            }

            /* ───────── WebDAV ───────── */
            if (targetPage == SettingsPage.STORAGE) {
            item(key = "section_webdav") {
            Column {
            SectionHeader("WebDAV 同步")
            SettingsCard {
                SettingsHint(
                    text = "把数据库和设置备份到你的 WebDAV 网盘（坚果云 / Nextcloud / InfiniCLOUD 等）。" +
                        "设置里只跳过 WebDAV 口令，恢复后需要重新输入。" +
                        "\n\n和系统云备份的分工：系统云备份只在换机/重装时跟着账号走，" +
                        "只包含数据库本体、不含这里的地址与口令；WebDAV 是你主动控制的多份历史备份。" +
                        "两边都可能把库覆盖，恢复前都会先留一份「恢复前副本」，出错可在本地备份里回滚。",
                    top = 12.dp,
                )
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TextField(
                        value = url,
                        onValueChange = { url = it },
                        label = "服务器地址",
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        value = user,
                        onValueChange = { user = it },
                        label = "用户名",
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = "密码 / 应用专用密码",
                        singleLine = true,
                        visualTransformation = if (showPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Password
                        ),
                        trailingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { showPassword = !showPassword },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (showPassword) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Filled.Visibility
                                    },
                                    contentDescription = if (showPassword) "隐藏密码" else "显示密码",
                                    modifier = Modifier.size(18.dp),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    // 两条都是用户实际会踩到的坑：
                    // 1) 填 http:// 会被系统明文策略拦掉，报错完全看不懂；
                    // 2) 口令用本机 Keystore 加密，密钥不可导出，换机后解不开，
                    //    系统云备份又只带数据库 → 新机上必须重填一次
                    SettingsHint(
                        text = "地址要以 https:// 开头。口令用本机密钥加密，换机后不会跟系统备份一起恢复，" +
                            "需要重新填写一次。",
                        top = 0.dp,
                        bottom = 10.dp,
                        startIndent = 0.dp,
                    )
                    GlassButton(
                        onClick = {
                            vm.saveWebdav(url, user, pass)
                            toastMessage = "配置已保存"
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("保存配置", style = MiuixTheme.textStyles.button)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionText(
                            text = "测试连接",
                            onClick = {
                                vm.saveWebdav(url, user, pass)
                                // 直接用输入框里的值测，别等 DataStore 写完
                                vm.testWebdav(url, user, pass) { _, msg -> toastMessage = msg }
                            },
                        )
                        ActionText(
                            text = "立即备份",
                            onClick = { vm.backupNow(url, user, pass) },
                        )
                        ActionText(
                            text = "管理备份",
                            onClick = { showBackups = true },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                SettingsDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "训练完成后自动备份",
                    subtitle = "每次结束训练自动上传一份",
                    icon = Icons.Filled.CloudUpload,
                    trailing = {
                        GlassSwitch(
                            checked = settings.autoBackup,
                            onCheckedChange = { vm.setAutoBackup(it) },
                        )
                    },
                )
                val lastBackup = backupState.lastBackupTime ?: settings.lastBackupTime
                if (lastBackup != null) {
                    SettingsHint(
                        text = "上次备份：" + SimpleDateFormat(
                            "yyyy-MM-dd HH:mm",
                            Locale.CHINA
                        ).format(Date(lastBackup)),
                        startIndent = 58.dp,
                        bottom = 12.dp,
                    )
                }
            }

            }
            }
            }

            /* ───────── 本地备份 ───────── */
            if (targetPage == SettingsPage.STORAGE) {
            item(key = "section_local_backup") {
            Column {
            SectionHeader("本地备份与回滚")
            SettingsCard {
                SettingsHint(
                    text = "导出整库到文件管理器；训练数据和设置一起打包，只跳过 WebDAV 口令。" +
                        "从本地恢复前会自动保留当前库，恢复错了可以回滚。",
                    top = 12.dp,
                )
                SettingsRow(
                    title = "导出整库备份",
                    subtitle = "保存到文件管理器，换机/离线也能用",
                    icon = Icons.Filled.Save,
                    trailing = {
                        GlassButton(onClick = {
                            val name = "fgym-local-" + SimpleDateFormat(
                                "yyyyMMdd-HHmmss",
                                Locale.US
                            ).format(Date()) + ".db"
                            localBackupLauncher.launch(name)
                        }) {
                            Text("导出", style = MiuixTheme.textStyles.button)
                        }
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = "从本地备份恢复",
                    subtitle = "选择 .db 文件，恢复后自动重启",
                    icon = Icons.Filled.Restore,
                    trailing = {
                        GlassButton(onClick = {
                            localRestoreLauncher.launch(
                                arrayOf("application/octet-stream", "application/x-sqlite3", "*/*")
                            )
                        }) {
                            Text("选择", style = MiuixTheme.textStyles.button)
                        }
                    },
                )
                backupState.localRollbackTime?.let { time ->
                    SettingsDivider()
                    SettingsRow(
                        title = "回滚到上次恢复前",
                        subtitle = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                            .format(Date(time)) + " 的整库副本",
                        icon = Icons.Filled.Restore,
                        showChevron = true,
                        onClick = { rollbackConfirm = true },
                    )
                }
                // 只在真的存在这种副本时才显示：平时不占地方，也不吓人。
                // 这副本是「库打不开」时自动留的，通常只有升级/降级出问题才会出现。
                if (unopenableCopies.isNotEmpty()) {
                    SettingsDivider()
                    SettingsRow(
                        title = "找回无法打开的旧数据",
                        subtitle = "检测到 ${unopenableCopies.size} 份自动留存的旧库副本，" +
                            "最近一份是 " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                            .format(Date(unopenableCopies.first().lastModified())) + "，点此尝试恢复",
                        icon = Icons.Filled.Restore,
                        showChevron = true,
                        onClick = { unopenableTarget = unopenableCopies.first() },
                    )
                }
            }
            }
            }
            }

            /* ───────── 页面与模块 ───────── */
            if (targetPage == SettingsPage.CUSTOMIZE) {
            item(key = "section_customize") {
                Column {
                    SectionHeader("页面与模块")
                    SettingsCard {
                        SettingsRow(
                            title = "首页模块",
                            subtitle = "选择首页显示哪些卡片；关掉不会删数据",
                            value = "${HomeModule.entries.count {
                                it.key !in settings.hiddenHomeModules
                            }} / ${HomeModule.entries.size}",
                            icon = Icons.Filled.Home,
                            showChevron = true,
                            onClick = { showHomeModules = true },
                        )
                        SettingsDivider()
                        SettingsRow(
                            title = "快捷操作",
                            subtitle = "「我的」主页底部的常用入口",
                            value = "${QuickAction.entries.count {
                                it.key !in settings.hiddenQuickActions &&
                                    (it != QuickAction.DEVTOOLS || DevTools.enabled)
                            }}",
                            icon = Icons.Filled.Tune,
                            showChevron = true,
                            onClick = { showQuickActions = true },
                        )
                        SettingsDivider()
                        SettingsRow(
                            title = "恢复默认显示",
                            subtitle = "把首页模块和快捷操作恢复成默认显示与顺序",
                            icon = Icons.Filled.Refresh,
                            showChevron = true,
                            onClick = { resetModulesConfirm = true },
                        )
                    }
                }
            }
            }

            /* ───────── 权限与后台 ───────── */
            if (targetPage == SettingsPage.SYSTEM) {
            item(key = "section_permissions") {
                PermissionSection(overlayGranted = overlayGranted, requestOverlay = requestOverlay)
            }
            }

            /* ───────── 数据 ───────── */
            if (targetPage == SettingsPage.STORAGE) {
            item(key = "section_data") {
            Column {
            SectionHeader("数据")
            SettingsCard {
                SettingsRow(
                    title = "身体数据",
                    subtitle = "体重、体脂、备注与历史趋势",
                    icon = Icons.Filled.Scale,
                    showChevron = true,
                    onClick = onOpenBodyMetrics,
                )
                SettingsDivider()
                SettingsRow(
                    title = "导出训练记录",
                    subtitle = "CSV：训练组 + 体重 + 有氧，带 RPE / 热身标记",
                    icon = Icons.Filled.FileDownload,
                    trailing = {
                        GlassButton(onClick = {
                            val name = "fgym-" + SimpleDateFormat(
                                "yyyyMMdd",
                                Locale.US
                            ).format(Date()) + ".csv"
                            exportLauncher.launch(name)
                        }) {
                            Text("导出", style = MiuixTheme.textStyles.button)
                        }
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = "导入 CSV",
                    subtitle = "把体重与有氧记录从表格导回来；训练组请用整库恢复",
                    icon = Icons.Filled.FileUpload,
                    trailing = {
                        GlassButton(onClick = {
                            // text/* 同时匹配 .csv 与一些文件管理器给的 text/plain
                            importCsvLauncher.launch(arrayOf("text/*", "application/csv"))
                        }) {
                            Text("导入", style = MiuixTheme.textStyles.button)
                        }
                    },
                )
            }

            }
            }
            }

            /* ───────── 开发者（只在 lite 版出现） ───────── */
            if (DevTools.enabled && (targetPage == SettingsPage.SYSTEM)) {
            item(key = "section_dev") {
            Column {
                SectionHeader("开发者")
                SettingsCard {
                    SettingsRow(
                        title = "测试工具",
                        subtitle = "倒计时、造数据、计划时间旅行、崩溃日志",
                        icon = Icons.Filled.BugReport,
                        showChevron = true,
                        onClick = onOpenDevTools,
                    )
                }
            }
            }
            }

            /* ───────── 应用更新 ───────── */
            if (targetPage == SettingsPage.SYSTEM) {
            item(key = "section_update") {
            UpdateSection(
                autoCheck = settings.autoCheckUpdate,
                onAutoCheckChange = vm::setAutoCheckUpdate,
                vm = vm,
                onToast = { toastMessage = it },
                onRequestBackup = {
                    val name = "fgym-before-update-" + SimpleDateFormat(
                        "yyyyMMdd-HHmmss",
                        Locale.US
                    ).format(Date()) + ".db"
                    localBackupLauncher.launch(name)
                },
            )

            }
            }

            /* ───────── 关于 ───────── */
            if (targetPage == SettingsPage.SYSTEM) {
            item(key = "section_about") {
            Column {
            SectionHeader("关于")
            SettingsCard {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    InfoRow("应用", "FGYM")
                    InfoRow(
                        "版本",
                        "${com.fgym.BuildConfig.VERSION_NAME} " +
                            "(${com.fgym.BuildConfig.VERSION_CODE}) · " +
                            com.fgym.BuildConfig.BUILD_TYPE
                    )
                    InfoRow("机型", "${Build.BRAND} ${Build.MODEL}")
                    InfoRow("屏幕刷新率", refreshRateLabel)
                    InfoRow("数据存储", "本地 Room + 本地整库备份 + WebDAV")
                    // 用到的开源库归属写在 README「致谢」和 LICENSE 里，这里是给用户看的
                    // 信息，堆库名只会把版本号、机型这些有用的挤下去
                    InfoRow("开源地址", "github.com/YFantasyXX/YGYM")
                }
            }
            }
            }
            }
        }
        }
    }

    // ---- 主题色 ----
    if (showPalette) {
        PaletteDialog(
            current = settings.uiPalette,
            onSelect = {
                vm.setUiPalette(it)
                showPalette = false
            },
            onDismiss = { showPalette = false },
        )
    }

    // ---- 选择面板 ----
    when (picker) {
        SettingPicker.THEME -> OptionPickerDialog(
            title = "深色模式",
            options = listOf(
                // 三个选项以前共用一个「月亮」图标，选哪一项都得靠文字认。
                // 改成亮度自动 / 太阳 / 月亮，一眼能对上是哪一档
                PickerOption(ThemeMode.SYSTEM, "跟随系统", "跟随手机的深色模式设置", Icons.Filled.BrightnessAuto),
                PickerOption(ThemeMode.LIGHT, "浅色", "始终使用浅色外观", Icons.Filled.LightMode),
                PickerOption(ThemeMode.DARK, "深色", "始终使用深色外观", Icons.Filled.DarkMode),
            ),
            selected = settings.themeMode,
            onSelect = vm::setThemeMode,
            onDismiss = { picker = null },
            anchor = pickerRects[picker],
            touch = pickerTouches[picker] ?: Offset.Unspecified,
        )

        SettingPicker.UNIT -> OptionPickerDialog(
            title = "重量单位",
            options = listOf(
                PickerOption(WeightUnit.KG, "千克 (kg)", "配片按 25/20/15 这类公斤片计算", Icons.Filled.Scale),
                PickerOption(WeightUnit.LB, "磅 (lb)", "显示时换算成磅，底层仍按公斤存储", Icons.Filled.Scale),
            ),
            selected = settings.weightUnit,
            onSelect = vm::setWeightUnit,
            onDismiss = { picker = null },
            anchor = pickerRects[picker],
            touch = pickerTouches[picker] ?: Offset.Unspecified,
        )

        SettingPicker.ALERT_SOUND -> OptionPickerDialog(
            title = "结束提示音",
            options = listOf(
                PickerOption(
                    AlertSound.ALARM,
                    "闹钟音量",
                    "走闹钟音量，手机静音也能听见（推荐）",
                    Icons.Filled.Alarm,
                ),
                PickerOption(
                    AlertSound.NOTIFICATION,
                    "通知音量",
                    "跟普通通知一样，安静环境够用",
                    Icons.Filled.Notifications,
                ),
                PickerOption(
                    AlertSound.SILENT,
                    "仅震动",
                    "不发声，只震动 + 悬浮窗",
                    Icons.Filled.Vibration,
                ),
            ),
            selected = settings.restAlertSound,
            onSelect = vm::setRestAlertSound,
            onDismiss = { picker = null },
            anchor = pickerRects[picker],
            touch = pickerTouches[picker] ?: Offset.Unspecified,
        )

        SettingPicker.TEMPLATE_START -> OptionPickerDialog(
            title = "从模板开始",
            options = listOf(
                PickerOption(
                    TemplateStartMode.LAST,
                    "同步上次训练",
                    "组数、每组重量与次数都照这个模板上次实际练的填",
                    Icons.Filled.Refresh,
                ),
                PickerOption(
                    TemplateStartMode.TEMPLATE,
                    "按模板设置",
                    "按模板的目标组数与目标次数填，不受上次临时调整影响",
                    Icons.AutoMirrored.Filled.Rule,
                ),
            ),
            selected = settings.templateStartMode,
            onSelect = vm::setTemplateStartMode,
            onDismiss = { picker = null },
            anchor = pickerRects[picker],
            touch = pickerTouches[picker] ?: Offset.Unspecified,
        )

        SettingPicker.PREFILL -> OptionPickerDialog(
            title = "加动作时预填",
            options = listOf(
                PickerOption(
                    ManualPrefill.LAST,
                    "上一次",
                    "照这个动作上次练的组数、重量、次数填",
                    Icons.Filled.History,
                ),
                PickerOption(
                    ManualPrefill.BEST,
                    "历史最好",
                    "照练得最好的那次填（按单组重量×次数挑）",
                    Icons.Filled.Star,
                ),
                PickerOption(
                    ManualPrefill.EMPTY,
                    "留空",
                    "不预填，自己从零填",
                    Icons.Filled.Remove,
                ),
            ),
            selected = settings.manualPrefill,
            onSelect = vm::setManualPrefill,
            onDismiss = { picker = null },
            anchor = pickerRects[picker],
            touch = pickerTouches[picker] ?: Offset.Unspecified,
        )

        SettingPicker.DURATION_CAP -> OptionPickerDialog(
            title = "组内用时上限",
            options = listOf(
                PickerOption(
                    SetDurationCap.M10,
                    "10 分钟",
                    "正常一组不会超过它；放置更久的只按 10 分钟记（推荐）",
                    Icons.Filled.HourglassBottom,
                ),
                PickerOption(
                    SetDurationCap.M20,
                    "20 分钟",
                    "超级组、长组比较多时用",
                    Icons.Filled.HourglassBottom,
                ),
                PickerOption(
                    SetDurationCap.M30,
                    "30 分钟",
                    "组间做其他事、组内间隔较长时用",
                    Icons.Filled.HourglassBottom,
                ),
                PickerOption(
                    SetDurationCap.OFF,
                    "不限制",
                    "照实际间隔记录，放置几小时会直接写进时长",
                    Icons.Filled.AllInclusive,
                ),
            ),
            selected = settings.setDurationCap,
            onSelect = vm::setDurationCap,
            onDismiss = { picker = null },
            anchor = pickerRects[picker],
            touch = pickerTouches[picker] ?: Offset.Unspecified,
        )

        null -> Unit
    }

    if (showBackups) {
        // 打开时拉一次列表。原来是在组合期直接调 refreshBackups()，
        // 每次重组都会再发一次 PROPFIND，白白打服务器。
        // 统一用输入框里的配置：列表、备份、恢复、删除必须看的是同一个服务器。
        LaunchedEffect(Unit) { vm.refreshBackups(url, user, pass) }
        BackupListDialog(
            state = backupState,
            onRefresh = { vm.refreshBackups(url, user, pass) },
            onBackupNow = { vm.backupNow(url, user, pass) },
            onRestore = { name ->
                // 失败时不要关弹窗，否则错误信息一闪而过看不到
                vm.restoreBackup(name, url, user, pass) {
                    toastMessage = "恢复成功，正在重启应用"
                    showBackups = false
                }
            },
            onDelete = { name -> vm.deleteBackup(name, url, user, pass) },
            onDismiss = { showBackups = false },
        )
    }

    pendingLocalRestore?.let { uri ->
        AppDialog(
            title = "从本地备份恢复？",
            summary = "会用这份文件覆盖当前数据库。恢复前会自动保留当前库，事后可以回滚；" +
                "恢复成功后应用会重启。",
            onDismissRequest = { pendingLocalRestore = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(text = "取消", onClick = { pendingLocalRestore = null })
                Spacer(Modifier.size(12.dp))
                GlassButton(onClick = {
                    pendingLocalRestore = null
                    vm.restoreLocalBackup(
                        uri = uri,
                        onRestored = { toastMessage = "恢复成功，正在重启应用" },
                        onResult = { _, message -> toastMessage = message },
                    )
                }) {
                    Text("恢复", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }

    if (rollbackConfirm) {
        AppDialog(
            title = "回滚到恢复前？",
            summary = "会用恢复前保留的整库副本覆盖当前数据，应用随后重启。当前数据也会留成新的回滚副本。",
            onDismissRequest = { rollbackConfirm = false },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(text = "取消", onClick = { rollbackConfirm = false })
                Spacer(Modifier.size(12.dp))
                GlassButton(onClick = {
                    rollbackConfirm = false
                    vm.restoreLocalRollback(
                        onRestored = { toastMessage = "已回滚，正在重启应用" },
                        onResult = { _, message -> toastMessage = message },
                    )
                }) {
                    Text("回滚", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }

    unopenableTarget?.let { target ->
        AppDialog(
            title = "找回这份旧数据？",
            summary = "会用这份「无法打开的旧库」副本覆盖当前数据，应用随后重启。" +
                "恢复前会先给当前数据留一份回滚副本，效果不理想可以再回滚。",
            onDismissRequest = { unopenableTarget = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(text = "取消", onClick = { unopenableTarget = null })
                Spacer(Modifier.size(12.dp))
                GlassButton(onClick = {
                    unopenableTarget = null
                    vm.restoreUnopenable(
                        target,
                        onRestored = { toastMessage = "已找回，正在重启应用" },
                        onResult = { _, message -> toastMessage = message },
                    )
                }) {
                    Text("找回", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }

    if (showPlans) {
        TrainingPlanDialog(onDismiss = { showPlans = false })
    }

    if (resetModulesConfirm) {
        AppDialog(
            title = "恢复默认显示？",
            summary = "首页模块和快捷操作都会恢复成默认的显示与顺序；" +
                "只是显示设置，不会动训练数据。",
            onDismissRequest = { resetModulesConfirm = false },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(text = "取消", onClick = { resetModulesConfirm = false })
                Spacer(Modifier.size(12.dp))
                GlassButton(onClick = {
                    resetModulesConfirm = false
                    vm.setHiddenHomeModules(emptySet())
                    vm.setHiddenQuickActions(
                        QuickAction.entries
                            .filterNot { it in QuickAction.defaults }
                            .map { it.key }
                            .toSet()
                    )
                    vm.setHomeModuleOrder(HomeModule.entries.map { it.key })
                    vm.setQuickActionOrder(QuickAction.entries.map { it.key })
                    toastMessage = "已恢复默认显示"
                }) {
                    Text("恢复", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }

    if (showHomeModules) {
        ModuleToggleDialog(
            title = "首页模块",
            options = HomeModule.entries.map {
                ModuleOption(it.key, it.label, it.hint)
            },
            hidden = settings.hiddenHomeModules,
            order = settings.homeModuleOrder,
            // 首页至少要留一个模块，否则只剩进行中的训练和崩溃提示
            minVisible = 1,
            onConfirm = { hidden, order ->
                vm.setHiddenHomeModules(hidden)
                vm.setHomeModuleOrder(order)
                toastMessage = "首页模块已更新"
            },
            onDismiss = { showHomeModules = false },
        )
    }

    if (showQuickActions) {
        ModuleToggleDialog(
            title = "快捷操作",
            options = QuickAction.entries
                .filter { it != QuickAction.DEVTOOLS || DevTools.enabled }
                .map { ModuleOption(it.key, it.label, it.hint) },
            hidden = settings.hiddenQuickActions,
            order = settings.quickActionOrder,
            onConfirm = { hidden, order ->
                vm.setHiddenQuickActions(hidden)
                vm.setQuickActionOrder(order)
                toastMessage = "快捷操作已更新"
            },
            onDismiss = { showQuickActions = false },
        )
    }

    toastMessage?.let { msg ->
        AppDialog(
            title = null,
            summary = msg,
            onDismissRequest = { toastMessage = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "好", onClick = { toastMessage = null })
            }
        }
    }
}

/**
 * 「应用更新」分区。
 *
 * 单独抽一个 Composable 是为了重组边界：下载进度每 150ms 变一次，
 * 若在 [SettingsScreen] 顶层收集，外观/训练/WebDAV/关于整页都会跟着重组。
 */
@Composable
private fun UpdateSection(
    autoCheck: Boolean,
    onAutoCheckChange: (Boolean) -> Unit,
    vm: SettingsViewModel,
    onToast: (String) -> Unit,
    onRequestBackup: () -> Unit,
) {
    val state by vm.updateState.collectAsStateWithLifecycle()
    var showDialog by remember { mutableStateOf(false) }
    var showBackupPrompt by remember { mutableStateOf(false) }

    fun installNow() {
        when (val result = vm.installUpdate()) {
            InstallResult.Started -> showDialog = false
            InstallResult.NeedPermission -> onToast(
                "已打开「安装未知应用」设置，允许后回来再点一次「立即安装」"
            )
            is InstallResult.Failed -> onToast(result.message)
        }
    }

    SectionHeader("应用更新")
    SettingsCard {
        SettingsRow(
            title = "检查更新",
            subtitle = updateSubtitle(state, autoCheck),
            value = updateValue(state),
            icon = Icons.Filled.SystemUpdate,
            showChevron = true,
            onClick = {
                showDialog = true
                // 看过详情就把底栏红点收掉，避免「点进来红点还挂着」
                vm.markUpdateSeen()
                // 已经有结果（待下载 / 可安装 / 下载中）就直接展示，
                // 别每次点都白打一次 GitHub 接口——它每小时只给 60 次
                // 已经有结果（待下载 / 可安装 / 下载中）就直接展示，
                // 别每次点都白打一次 GitHub 接口——它每小时只给 60 次。
                // 限流冷却期间同理，仓库那边会直接挡掉，按了只会以为在检查。
                val cooling = (state as? UpdateState.Failed)
                    ?.retryAfterAt?.let { it > System.currentTimeMillis() } == true
                when (state) {
                    is UpdateState.Available,
                    is UpdateState.Ready,
                    is UpdateState.Downloading,
                    -> Unit
                    else -> if (!cooling) vm.checkUpdate()
                }
            },
        )
        SettingsDivider()
        SettingsRow(
            title = "自动检查",
            subtitle = "启动时静默查一次 GitHub 上的最新 Release，6 小时内不重复",
            icon = Icons.Filled.CloudDownload,
            trailing = {
                GlassSwitch(checked = autoCheck, onCheckedChange = onAutoCheckChange)
            },
        )
    }

    if (showDialog) {
        UpdateDialog(
            state = state,
            currentLabel = "${com.fgym.BuildConfig.VERSION_NAME} " +
                "(${com.fgym.BuildConfig.VERSION_CODE})",
            onDownload = { vm.downloadUpdate() },
            onCancelDownload = { vm.cancelDownload() },
            onInstall = { showBackupPrompt = true },
            onRetry = { vm.checkUpdate() },
            onDismiss = { showDialog = false },
        )
    }

    if (showBackupPrompt) {
        AppDialog(
            title = "更新前先备份？",
            summary = "覆盖安装通常会保留数据，但数据库升级、异常中断仍有风险。" +
                "建议先导出一份本地整库备份，再继续安装。",
            onDismissRequest = { showBackupPrompt = false },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(text = "取消", onClick = { showBackupPrompt = false })
                Spacer(Modifier.size(10.dp))
                ActionText(
                    text = "仍然安装",
                    onClick = {
                        showBackupPrompt = false
                        installNow()
                    },
                )
                Spacer(Modifier.size(10.dp))
                GlassButton(onClick = {
                    showBackupPrompt = false
                    onRequestBackup()
                }) {
                    Text("先备份", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

private fun updateSubtitle(state: UpdateState, autoCheck: Boolean): String = when (state) {
    is UpdateState.Available ->
        if (state.fromCache) "有新版本（${agoLabel(state.checkedAt)}的检查结果）"
        else "GitHub 上有新版本，点这里查看"
    is UpdateState.Downloading -> {
        val percent = if (state.total > 0L) state.bytes * 100 / state.total else 0L
        "正在下载 v${state.info.versionName} · $percent%"
    }
    is UpdateState.Ready -> if (state.installable) "安装包已就绪，点这里安装" else "这个包不能直接安装，点这里看原因"
    is UpdateState.UpToDate -> if (state.fromCache) {
        "已是最新 · 缓存于 " + SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(state.checkedAt))
    } else {
        "已是最新 · 上次检查 " + SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(state.checkedAt))
    }
    is UpdateState.Failed -> {
        val left = state.retryAfterAt - System.currentTimeMillis()
        when {
            left > 0 -> "接口限流中 · 约 ${(left / 60_000L).coerceAtLeast(1L)} 分钟后可再查"
            // 下载失败会带上 checkedAt，检查失败不会，用这个区分两句文案
            state.checkedAt > 0L -> "下载没成功，点这里重试"
            else -> "上次检查没成功，点这里重试"
        }
    }
    UpdateState.Checking -> "正在检查…"
    UpdateState.Idle ->
        if (autoCheck) "启动时自动检查一次，也可以手动点" else "自动检查已关闭，可手动检查"
}

/** 设置项上的相对时间，别写出「2026-11-05 15:46」这种把一行撑爆的格式 */
private fun agoLabel(at: Long): String {
    val diff = System.currentTimeMillis() - at
    return when {
        diff < 60_000L -> "刚刚"
        diff < 3_600_000L -> "${diff / 60_000L} 分钟前"
        diff < 24 * 3_600_000L -> "${diff / 3_600_000L} 小时前"
        else -> SimpleDateFormat("M月d日", Locale.CHINA).format(Date(at))
    }
}

private fun updateValue(state: UpdateState): String? = when (state) {
    is UpdateState.Available -> "v${state.info.versionName}"
    is UpdateState.Ready -> "可安装"
    is UpdateState.UpToDate -> "已最新"
    is UpdateState.Downloading -> "下载中"
    else -> null
}

/**
 * 屏幕当前刷新率。
 *
 * 以前是 `while(true) { … delay(800) }` 轮询：只要页面还在组合，就永远每 800ms
 * 读一次 display 并写一次状态，白白产生重组；改成读一次 + 监听显示变化。
 */
@Composable
private fun rememberDisplayRefreshRate(): Float {
    val context = LocalContext.current
    var rate by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.compose.runtime.DisposableEffect(context) {
        fun read() {
            runCatching {
                val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    context.display
                } else {
                    @Suppress("DEPRECATION")
                    (context.getSystemService(android.content.Context.WINDOW_SERVICE)
                        as android.view.WindowManager).defaultDisplay
                }
                rate = display?.refreshRate ?: 0f
            }
        }
        read()
        val dm = context.getSystemService(android.hardware.display.DisplayManager::class.java)
        val listener = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) = read()
        }
        dm?.registerDisplayListener(listener, null)
        onDispose { dm?.unregisterDisplayListener(listener) }
    }
    return rate
}


/**
 * 主题色选择。
 *
 * 一排色点 + 名字，比下拉菜单更直观：颜色这种东西必须先看见再选。
 * 浅色主题预览用深一档的强调色，深色主题用亮一档，和实际应用后的观感一致。
 */
@Composable
private fun PaletteDialog(
    current: com.fgym.data.prefs.UiPalette,
    onSelect: (com.fgym.data.prefs.UiPalette) -> Unit,
    onDismiss: () -> Unit,
) {
    val dark = com.fgym.ui.theme.LocalAccents.current.isDark
    AppDialog(
        title = "主题色",
        summary = "只换强调色，页面层级和排版保持不变",
        onDismissRequest = onDismiss,
    ) {
        com.fgym.data.prefs.UiPalette.entries.forEach { palette ->
            val selected = palette == current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Small))
                    .clickable { onSelect(palette) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Color(
                                if (dark) palette.accentDark else palette.accentLight
                            )
                        ),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = palette.label,
                    style = MiuixTheme.textStyles.main,
                    modifier = Modifier.weight(1f),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "已选择",
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
