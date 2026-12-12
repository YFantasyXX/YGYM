package com.fgym.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Scale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fgym.ui.components.Card
import top.yukonga.miuix.kmp.basic.Icon
import com.fgym.ui.components.AppDialog
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.fgym.data.db.SessionSummary
import com.fgym.data.prefs.HomeModule
import com.fgym.ui.components.InfoRow
import com.fgym.ui.components.pressScale
import com.fgym.ui.components.NumberStepper
import com.fgym.ui.components.SectionHeader
import com.fgym.ui.components.StatCard
import com.fgym.ui.components.formatSessionDuration
import com.fgym.ui.plans.TrainingPlanDialog
import com.fgym.ui.rememberAppContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.platform.LocalContext
import com.fgym.util.CrashLogger
import com.fgym.ui.components.ActionText
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextOverflow
import com.fgym.data.TrainingPlan
import com.fgym.ui.components.GlassButton
import com.fgym.util.formatWeight

/** 体重输入的显示格式：整数不带小数点，小数保留一位（小数点固定用 `.`，与键盘一致） */

@Composable
fun HomeScreen(
    onStartWorkout: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onStartFromTemplate: () -> Unit,
    onOpenCardio: () -> Unit,
    onOpenBodyMetrics: () -> Unit,
) {
    val container = rememberAppContainer()
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.factory(container))
    val state by vm.uiState.collectAsStateWithLifecycle()
    val latestWeight by vm.latestWeightKg.collectAsStateWithLifecycle()
    var showWeightDialog by remember { mutableStateOf(false) }
    var showDrafts by remember { mutableStateOf(false) }
    var showPlans by remember { mutableStateOf(false) }
    var showSkipConfirm by remember { mutableStateOf(false) }
    var weightInput by remember { mutableStateOf("") }
    val context = LocalContext.current
    // 读崩溃日志要碰磁盘，不能放在组合期（每次首次组合都在主线程读一次文件）
    var crashText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        // 回到首页时顺便刷新「本周」窗口：App 常驻跨周后 since 会停在上一周
        vm.refreshWeekWindow()
        crashText = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            CrashLogger.readLast(context)
        }
    }

    Scaffold(
        // 原来是居中一行 14sp 的「FGYM」，看起来像占位符。
        // 换成左对齐的大标题 + 今天的日期：页面一进来就有「今天」的语境，
        // 也让下面那排卡片有个明确的视觉起点。
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 4.dp),
            ) {
                Text(
                    text = "FGYM",
                    style = MiuixTheme.textStyles.title1,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = rememberTodayLabel(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                // 必须 fillMaxSize：只写 fillMaxWidth 时高度等于内容高度，
                // 键盘 inset 缩不到，而且短列表会被压到底部留白里
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                bottom = com.fgym.ui.components.BottomOverlayInset + com.fgym.ui.LocalBottomBarSpace.current
            ),
        ) {
            // ---- 上次崩溃提示（直接展示，无需点击，避免二次崩溃） ----
            if (crashText != null) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "上次运行出现异常",
                                style = MiuixTheme.textStyles.main,
                                color = MiuixTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "请截图这一段发给开发者",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Text(
                                text = "日志同时保存在 Android/data/${context.packageName}/files/logs/",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = summarizeCrash(crashText.orEmpty()),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                ActionText(text = "复制", onClick = {
                                    // 用系统剪贴板而不是 Compose 的 LocalClipboardManager：
                                    // 后者已废弃，新 API 是挂起式的，为一个按钮不值得引入协程
                                    context.getSystemService(android.content.ClipboardManager::class.java)
                                        ?.setPrimaryClip(
                                            android.content.ClipData.newPlainText(
                                                "崩溃日志",
                                                crashText.orEmpty(),
                                            )
                                        )
                                })
                                Spacer(Modifier.width(8.dp))
                                ActionText(text = "清除", onClick = {
                                    CrashLogger.clear(context)
                                    crashText = null
                                })
                            }
                        }
                    }
                }
            }

            // ---- 进行中的训练 ----
            state.activeSession?.let { active ->
                item {
                    Spacer(Modifier.height(8.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        onClick = onStartWorkout,
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "训练进行中",
                                style = MiuixTheme.textStyles.subtitle,
                                color = MiuixTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "已完成 ${active.completedSetCount}/${active.plannedSetCount} 组 · " +
                                    formatElapsed(active.startTime),
                                style = MiuixTheme.textStyles.paragraph,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(12.dp))
                            GlassButton(onClick = onStartWorkout) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.height(18.dp),
                                )
                                Text("  继续训练", style = MiuixTheme.textStyles.button)
                            }
                        }
                    }
                }
            }

            // ---- 其他未完成训练（多草稿） ----
            if (state.drafts.size > 1) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        onClick = { showDrafts = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "其他未完成训练",
                                    style = MiuixTheme.textStyles.main,
                                )
                                Text(
                                    text = "还有 ${state.drafts.size - 1} 个练到一半的训练，可以切换",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            ActionText(
                                text = "查看",
                                onClick = { showDrafts = true },
                            )
                        }
                    }
                }
            }

            // 按用户在「页面与模块」里保存的顺序逐段渲染。
            // 每个分支仍是原来的 item 代码，只是把外层 if 换成了 when 的分支，
            // 这样排序不需要把整段 UI 拆成新的 composable。
            val visibleHomeModules = state.settings.homeModuleOrder
                .mapNotNull(HomeModule::from)
                .filter { it.key !in state.settings.hiddenHomeModules }
            visibleHomeModules.forEach { module ->
            when (module) {

            // ---- 本周概览 ----
            HomeModule.WEEK_OVERVIEW -> if (HomeModule.WEEK_OVERVIEW.key !in state.settings.hiddenHomeModules) {
            item {
                Spacer(Modifier.height(12.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "本周概览",
                            style = MiuixTheme.textStyles.subtitle,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            // 三张卡按权重平分：窄屏和大字体下靠省略号收掉，
                            // 而不是把最后一个数字挤出卡片外面
                            StatCard(
                                "训练次数", state.weekSessionCount.toString(), "次",
                                modifier = Modifier.weight(1f),
                            )
                            StatCard(
                                "连续周数", state.streakWeeks.toString(), "周",
                                modifier = Modifier.weight(1f),
                            )
                            StatCard(
                                "当前体重",
                                latestWeight?.let {
                                    String.format(
                                        java.util.Locale.US,
                                        "%.1f",
                                        com.fgym.data.prefs.WeightUnit
                                            .from(state.settings.weightUnit.label)
                                            .fromKg(it)
                                    )
                                } ?: "--",
                                state.weightUnitLabel,
                                modifier = Modifier.weight(1f),
                            )
                        }

                    }
                }
            }
            }

            // ---- 训练计划：按计划走，不看星期几 ----
            HomeModule.PLAN -> if (HomeModule.PLAN.key !in state.settings.hiddenHomeModules) {
            state.plan?.let { plan ->
                item {
                    Spacer(Modifier.height(12.dp))
                    PlanCard(
                        plan = plan,
                        onStart = {
                            plan.upNextTemplateId?.let { id ->
                                vm.startWorkout(id) { onStartFromTemplate() }
                            }
                        },
                        onOpenPlan = { showPlans = true },
                        onExtendRest = { vm.extendRestDay(plan.planId) },
                        onSkipDay = { showSkipConfirm = true },
                    )
                }
            }

            // ---- 还没设计划时的入口 ----
            if (state.plan == null) {
                item {
                    Spacer(Modifier.height(12.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        onClick = { showPlans = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Autorenew,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(
                                modifier = Modifier
                                    .padding(start = 12.dp)
                                    .weight(1f),
                            ) {
                                Text("创建训练计划", style = MiuixTheme.textStyles.main)
                                Text(
                                    text = "排成推 / 拉 / 腿循环，每天告诉你练什么",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            }

            // ---- 开始训练 ----
            HomeModule.QUICK_START -> if (HomeModule.QUICK_START.key !in state.settings.hiddenHomeModules) {
            item {
                SectionHeader("开始训练", trailing = {
                    // 用文字按钮而不是实心 Button：分组标题旁边放一个填充主色的
                    // 按钮，会和这一屏真正的主操作（按计划开练）抢注意力
                    ActionText(text = "管理模板", onClick = onOpenTemplates)
                })
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    onClick = {
                        vm.startWorkout(null) { onStartFromTemplate() }
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.padding(start = 12.dp)) {
                            Text("空训练", style = MiuixTheme.textStyles.main)
                            Text(
                                "从零开始，随时添加动作",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
            }

            // ---- 模板快捷开始 ----
            HomeModule.TEMPLATES -> if (state.templates.isNotEmpty()) {
                item { SectionHeader("从模板开始") }
                // key 必须带类型前缀：首页这条 LazyColumn 里同时有模板和训练记录，
                // 两者的 id 各自从 1 开始，直接用 it.id 会在「新建的第一个模板」
                // 遇到「第一条训练记录」时撞成同一个 key（Key "1" already used），
                // 直接把首页重组打崩。
                items(state.templates.take(6), key = { "tpl_${it.id}" }) { tpl ->
                    Card(
                        modifier = Modifier
                            // 新建/删除模板时卡片平滑让位
                            .animateItem()
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        onClick = { vm.startWorkout(tpl.id) { onStartFromTemplate() } },
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DateRange,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                            Text(
                                text = tpl.name,
                                style = MiuixTheme.textStyles.main,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }

            // ---- 有氧：训练计划之外的独立模块 ----
            HomeModule.CARDIO -> if (HomeModule.CARDIO.key !in state.settings.hiddenHomeModules) {
            item {
                Spacer(Modifier.height(12.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    onClick = onOpenCardio,
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(com.fgym.ui.theme.LocalAccents.current.actionFill),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.DirectionsRun,
                                contentDescription = null,
                                tint = com.fgym.ui.theme.LocalAccents.current.onActionFill,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(modifier = Modifier.padding(start = 12.dp)) {
                            Text("有氧运动", style = MiuixTheme.textStyles.main)
                            Text(
                                // 有记录就报本周，没有就说明这里能干什么 ——
                                // 常驻的一行 0 次反而像在催人
                                if (state.weekCardioCount > 0) {
                                    "本周 ${state.weekCardioCount} 次 · " +
                                        com.fgym.ui.cardio.formatDurationCn(state.weekCardioDurationMs)
                                } else {
                                    "跑步、骑行、椭圆机…练完再补一段"
                                },
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
            }

            // ---- 记录体重 ----
            HomeModule.WEIGHT -> if (HomeModule.WEIGHT.key !in state.settings.hiddenHomeModules) {
            item {
                Spacer(Modifier.height(12.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    onClick = {
                        weightInput = latestWeight
                            // 弹窗按「当前单位」显示，而库里存的一律是 kg：
                            // 用 lb 时必须先换算。原来直接把 kg 数值塞进去，
                            // 70kg 会显示成「70 lb」，保存时再除以 2.20462，
                            // 一次「不改直接保存」就把体重改成 31.7kg。
                            ?.let {
                                com.fgym.data.prefs.WeightUnit
                                    .from(state.weightUnitLabel)
                                    .fromKg(it)
                            }
                            ?.let { formatWeight(it) }
                            ?: ""
                        showWeightDialog = true
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Scale,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp)
                        ) {
                            Text("记录今日体重", style = MiuixTheme.textStyles.main)
                            Text(
                                "体重、体脂、备注与趋势",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        // 卡片本身保留「快速记今天」；想看历史/体脂/趋势走这里。
                        // 嵌套的点击区域会先消费事件，不会同时把下面的体重弹窗也打开。
                        ActionText(
                            text = "趋势",
                            onClick = onOpenBodyMetrics,
                        )
                    }
                }
            }
            }

            // ---- 最近训练 ----
            HomeModule.RECENT -> if (HomeModule.RECENT.key !in state.settings.hiddenHomeModules) {
            item { SectionHeader("最近训练") }
            if (state.recentSessions.isEmpty()) {
                item {
                    com.fgym.ui.components.EmptyState(
                        text = "还没有训练记录\n点上方开始第一次训练吧",
                    )
                }
            } else {
                items(state.recentSessions, key = { "session_${it.id}" }) { session ->
                    SessionRow(
                        session = session,
                        modifier = Modifier.animateItem(),
                        onClick = { onOpenSession(session.id) },
                    )
                }
            }
            }
            }
            }
        }
    }

    if (showWeightDialog) {
        // 输入框的 value 必须是「用户敲进去的原文」。
        // 以前是按数字反推显示值，输到 "62." 时 toFloatOrNull() 得到 62.0，
        // 小数点立刻被抹掉，再按 5 就变成 625 —— 一次误输就把当天体重存成 625 kg
        var weightText by remember {
            mutableStateOf(weightInput.toFloatOrNull()?.let { formatWeight(it) } ?: "60")
        }
        val weightValue = weightText.toFloatOrNull()?.takeIf { it > 0f }
        AppDialog(
            title = "记录今日体重",
            onDismissRequest = { showWeightDialog = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "单位：${state.weightUnitLabel}",
                    style = MiuixTheme.textStyles.paragraph,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
                NumberStepper(
                    value = weightValue ?: 0f,
                    onValueChange = { weightText = formatWeight(it) },
                    step = 0.5f,
                    unit = " ${state.weightUnitLabel}",
                )
                Spacer(Modifier.height(8.dp))
                TextField(
                    value = weightText,
                    onValueChange = { v ->
                        // 只收「3 位整数 + 最多 1 位小数」，挡住 62.5.3 这种
                        if (v.isEmpty() || v.matches(Regex("^\\d{0,3}(\\.\\d?)?$"))) {
                            weightText = v
                        }
                    },
                    label = "体重",
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    ),
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    GlassButton(onClick = { showWeightDialog = false }) {
                        Text("取消", style = MiuixTheme.textStyles.button)
                    }
                    Spacer(Modifier.width(12.dp))
                    GlassButton(onClick = {
                        // 空着 / 0 / 非法输入都不写库，避免把当天记录覆盖成 0
                        val entered = weightValue ?: return@GlassButton
                        val kg = com.fgym.data.prefs.WeightUnit
                            .from(state.settings.weightUnit.label)
                            .toKg(entered)
                        vm.recordWeight(kg)
                        showWeightDialog = false
                    }) {
                        Text("保存", style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }

    if (showPlans) {
        TrainingPlanDialog(onDismiss = { showPlans = false })
    }

    if (showDrafts) {
        HomeDraftsDialog(
            drafts = state.drafts,
            onContinue = { id ->
                showDrafts = false
                // 先标记再跳页：训练页按 lastOpenedAt 取草稿
                vm.continueDraft(id) { onStartWorkout() }
            },
            onFinish = { id ->
                showDrafts = false
                vm.finishDraft(id)
            },
            onDelete = { id -> vm.discardDraft(id) },
            onDismiss = { showDrafts = false },
        )
    }

    // 跳过这一天是不可逆的（不进训练记录），所以要确认一次
    if (showSkipConfirm) {
        val plan = state.plan
        AppDialog(
            title = "跳过这一天？",
            summary = plan?.let {
                "会直接进到「${it.slots.getOrNull((it.nextIndex + 1) % it.dayCount)?.name ?: "下一天"}」，" +
                    "这次不算完成训练。\n想改成「今天不练、明天继续」的话，什么都不用点就行——" +
                    "训练日会一直停在这一天等你。"
            },
            onDismissRequest = { showSkipConfirm = false },
        ) {
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                GlassButton(onClick = { showSkipConfirm = false }) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
                Spacer(Modifier.width(12.dp))
                GlassButton(
                    onClick = {
                        showSkipConfirm = false
                        plan?.let { vm.skipPlanDay(it.planId) }
                    },
                ) {
                    Text("跳过", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/**
 * 训练计划卡片。
 *
 * 只回答一个问题：「按计划，今天该练哪天」。计划是一串天（模板或休息），
 * 休息日占满一天自动流过，训练日练完才往后走——所以这里没有任何「今天星期几」的判断。
 *
 * 三个进度操作（都只动游标，不动计划结构，所以怎么点都不会把计划排乱）：
 * - 漏练：什么都不用点，训练日会一直停在这一天等你；
 * - 休息不够：点「再休一天」，想休几天点几次；
 * - 主动不练：点「跳过这天」，直接进下一天（有二次确认）。
 */
@Composable
private fun PlanCard(
    plan: TrainingPlan,
    onStart: () -> Unit,
    onOpenPlan: () -> Unit,
    onExtendRest: () -> Unit,
    onSkipDay: () -> Unit,
) {
    val statusMain = when {
        plan.resting -> "休息日"
        plan.trainedToday -> "今天已经练完"
        else -> "今天：${plan.nextName}"
    }
    val statusSub = when {
        plan.resting && plan.restRemaining <= 1 ->
            "休息一天 · 下次 ${plan.upNextName}"
        plan.resting -> "还剩 ${plan.restRemaining} 天 · 下次 ${plan.upNextName}"
        plan.trainedToday -> "下次：${plan.upNextName}"
        else -> "第 ${plan.nextIndex + 1}/${plan.dayCount} 天"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Autorenew,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = plan.name,
                    style = MiuixTheme.textStyles.subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .weight(1f),
                )
                // 节奏标签兼入口：点它去管理 / 切换计划
                Row(
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                        .clickable(onClick = onOpenPlan)
                        .padding(start = 8.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = plan.rhythmLabel,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "管理训练计划",
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            PlanDayStrip(plan)
            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = statusMain, style = MiuixTheme.textStyles.main)
                    Text(
                        text = statusSub,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                // 休息日不放大按钮：主按钮会和「休息日」打架，
                // 但也不该拦着想练的人，所以留一个次要入口
                if (plan.resting) {
                    ActionText(text = "提前练 ${plan.upNextName}", onClick = onStart)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // 已经练完就别再跳了，跳的是下一天，容易误触
                        if (!plan.trainedToday) {
                            ActionText(text = "跳过这天", onClick = onSkipDay)
                            Spacer(Modifier.width(12.dp))
                        }
                        GlassButton(onClick = onStart) {
                            Text("开始", style = MiuixTheme.textStyles.button)
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            // 只在休息日给出「再休一天」这个入口。
            // 原来非休息日也挂一句「没练就一直停在这一天等你，明天还是它」，
            // 说的其实是废话——页面上的「第 1/4 天」已经写明了，练没练都知道。
            if (plan.resting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionText(text = "再休一天", onClick = onExtendRest)
                    Text(
                        text = "休息到今天过完就自动进下一天",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 计划里的天：一格一天，休息日和训练日一样占位置。
 * 高亮今天这一格；天数多到挤不下时改成横向滚动，别把每个格子压成一条线。
 */
@Composable
private fun PlanDayStrip(plan: TrainingPlan) {
    val scrollable = plan.dayCount > 8
    Row(
        modifier = if (scrollable) {
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxWidth()
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        plan.slots.forEachIndexed { index, slot ->
            DayChip(
                slot = slot,
                isToday = index == plan.nextIndex,
                modifier = if (scrollable) Modifier.width(52.dp) else Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DayChip(
    slot: com.fgym.data.PlanDaySlot,
    isToday: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(com.fgym.ui.theme.Radius.Small))
            .background(
                when {
                    // 今天用容器色而不是半透明主色：半透明叠在卡片上会随底色偏色，
                    // 深浅主题各是一副样子，还得单独记一个 alpha
                    isToday -> MiuixTheme.colorScheme.primaryContainer
                    slot.isRest -> MiuixTheme.colorScheme.surfaceContainerHigh
                    else -> MiuixTheme.colorScheme.surfaceContainer
                }
            )
            .padding(vertical = 8.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (slot.isRest) "休" else slot.name,
            style = MiuixTheme.textStyles.footnote1,
            color = when {
                isToday -> MiuixTheme.colorScheme.primary
                slot.isRest -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f)
                else -> MiuixTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SessionRow(
    session: SessionSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            // 按下时轻微缩小，给一个「确实按到了」的实感
            .pressScale()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA).format(Date(session.startTime)),
                    style = MiuixTheme.textStyles.main,
                )
                Text(
                    text = session.name,
                    style = MiuixTheme.textStyles.paragraph,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${session.exerciseCount} 个动作 · ${session.setCount} 组 · " +
                    "${formatSessionDuration(session.durationMs)}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * 首页副标题的日期。
 *
 * 每次重组都新建 SimpleDateFormat 不值得；日期只在跨零点时才变，
 * 用当天的 0 点当 key 记一份就够了（跨天时 key 变，自动重算）。
 */
@Composable
private fun rememberTodayLabel(): String {
    val now = System.currentTimeMillis()
    val dayKey = now / 86_400_000L
    return androidx.compose.runtime.remember(dayKey) {
        java.text.SimpleDateFormat("M 月 d 日 · EEEE", java.util.Locale.CHINA)
            .format(java.util.Date(now))
    }
}

private fun formatElapsed(startTime: Long): String {
    val minutes = ((System.currentTimeMillis() - startTime) / 60000).toInt()
    return if (minutes >= 60) {
        "${minutes / 60} 小时 ${minutes % 60} 分钟"
    } else {
        "$minutes 分钟"
    }
}

/** 提取崩溃堆栈的关键信息：异常行 + 前几帧本应用调用 */
private fun summarizeCrash(raw: String): String {
    val lines = raw.lines().filter { it.isNotBlank() }
    if (lines.isEmpty()) return raw.take(500)
    // 前 6 行是日志头部（时间/版本/机型/系统/分隔线），保留下来便于定位
    val head = lines.take(6)
    val appFrames = lines.filter { it.trimStart().startsWith("at com.fgym") }.take(6)
    val frames = appFrames.ifEmpty { lines.filter { it.trimStart().startsWith("at ") }.take(6) }
    return (head + frames).joinToString("\n")
}
