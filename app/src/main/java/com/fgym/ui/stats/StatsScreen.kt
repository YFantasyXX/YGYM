package com.fgym.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fgym.data.db.CategoryVolume
import com.fgym.ui.components.DistributionRow
import com.fgym.ui.components.EmptyState
import com.fgym.ui.components.SectionHeader
import com.fgym.ui.components.WeightLineChart
import com.fgym.ui.rememberAppContainer
import com.fgym.util.Clock
import com.fgym.ui.components.Card
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable

@Composable
fun StatsScreen(onStartWorkout: () -> Unit = {}) {
    val container = rememberAppContainer()
    val vm: StatsViewModel = viewModel(factory = StatsViewModel.factory(container))
    val state by vm.uiState.collectAsStateWithLifecycle()
    // 分享卡片是普通 Bitmap 绘制 + 写文件，不需要走 Compose 截图
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // 生成后先预览，点「分享」才调起系统面板
    var previewFile by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<java.io.File?>(null)
    }

    Scaffold(
        topBar = { SmallTopAppBar(title = "训练统计") },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                bottom = com.fgym.ui.components.BottomOverlayInset + com.fgym.ui.LocalBottomBarSpace.current
            ),
        ) {
            // 一项数据都没有时，不要把「暂无数据」的空卡片一张张堆满屏幕：
            // 那看起来像没做完的页面。只留一条说明，等练完第一场再展开完整结构。
            val hasData = state.categoryVolumes.isNotEmpty() ||
                state.muscleLoads.isNotEmpty() ||
                state.personalRecords.isNotEmpty() ||
                state.weightTrend.isNotEmpty()
            if (!hasData) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("还没有训练数据", style = MiuixTheme.textStyles.main)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "练完第一场，这里会出现部位分布、肌群负荷、PR 和体重趋势。",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(12.dp))
                            // 空页面给一个出口：看完「还没有数据」就只能自己找回去练，
                            // 现在点一下就进训练页
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(percent = com.fgym.ui.theme.Radius.Pill))
                                    .background(com.fgym.ui.theme.LocalAccents.current.actionFill)
                                    .clickable(onClick = onStartWorkout)
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "开始第一次训练",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = com.fgym.ui.theme.LocalAccents.current.onActionFill,
                                )
                            }
                        }
                    }
                }
            }

            // 周 / 月复盘
            if (state.compare.hasAny) {
                item {
                    SectionHeader("复盘")
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            PeriodCompareRow(
                                label = "本周",
                                current = state.compare.week,
                                previous = state.compare.lastWeek,
                                previousLabel = "上周",
                            )
                            Spacer(Modifier.height(12.dp))
                            PeriodCompareRow(
                                label = "本月",
                                current = state.compare.month,
                                previous = state.compare.lastMonth,
                                previousLabel = "上月",
                            )
                            // 累计：周/月只能说明最近，长期坚持的份量要靠这一行。
                            // 放在分享按钮上面，读完这两个数字再决定要不要分享
                            state.lifetime?.let { life ->
                                if (life.sessions > 0) {
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = "累计 ${life.sessions} 场 · ${formatLifetime(life.durationMs)}",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ShareChip("分享周报") {
                                    sharePeriod(
                                        context = context,
                                        scope = scope,
                                        kind = com.fgym.util.ShareCard.Kind.WEEKLY,
                                        title = "本周训练",
                                        current = state.compare.week,
                                        previous = state.compare.lastWeek,
                                        previousLabel = "上周",
                                        onReady = { previewFile = it },
                                    )
                                }
                                ShareChip("分享月报") {
                                    sharePeriod(
                                        context = context,
                                        scope = scope,
                                        kind = com.fgym.util.ShareCard.Kind.MONTHLY,
                                        title = "本月训练",
                                        current = state.compare.month,
                                        previous = state.compare.lastMonth,
                                        previousLabel = "上月",
                                        onReady = { previewFile = it },
                                    )
                                }
                                if (state.personalRecords.isNotEmpty()) {
                                    ShareChip("分享 PR 榜") {
                                        shareRecords(context, scope, state.personalRecords) {
                                            previewFile = it
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 部位分布
            if (state.categoryVolumes.isNotEmpty()) {
                item {
                    SectionHeader("近 30 天部位分布")
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val max = state.categoryVolumes.maxOf { it.volume }
                            state.categoryVolumes.forEachIndexed { index, cv ->
                                if (index > 0) Spacer(Modifier.height(2.dp))
                                DistributionRow(
                                    label = cv.category,
                                    valueText = "${(cv.volume / max * 100).toInt()}%",
                                    ratio = if (max > 0) cv.volume / max else 0f,
                                    color = categoryColor(index),
                                )
                            }
                        }
                    }
                }
            }

            // 本周部位组数
            if (state.weekSets.isNotEmpty()) {
                item {
                    SectionHeader("本周部位组数")
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val total = state.weekSets.sumOf { it.sets }
                            Text(
                                text = "本周共 $total 个正式组",
                                style = MiuixTheme.textStyles.main,
                            )
                            Spacer(Modifier.height(10.dp))
                            state.weekSets.forEachIndexed { index, row ->
                                if (index > 0) Spacer(Modifier.height(9.dp))
                                WeeklySetRow(category = row.category, sets = row.sets)
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "只数正式组，不含热身；每部位每周 10–20 组为宜，超 25 组算过量",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            // 肌群热力图 + 疲劳度
            if (state.muscleLoads.isNotEmpty()) {
                item {
                    SectionHeader("近 7 天肌群负荷")
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            MuscleHeatmap(loads = state.muscleLoads)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "主肌群记 1 组、次要肌群记 0.5 组；" +
                                    "48 小时内练过的部位标为恢复中",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            // 1RM 换算曲线：PR 的数字跟着它变，得让用户看见现在用的是哪条。
            // 一次都没练过时这张卡只是七行 ×1.00 + 两段说明，纯粹占版面，先不出现
            if (state.curves.isNotEmpty()) {
            item {
                SectionHeader("1RM 换算曲线")
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        com.fgym.data.LiftPattern.entries
                            .filter { it != com.fgym.data.LiftPattern.UNKNOWN }
                            .forEachIndexed { index, pattern ->
                                if (index > 0) Spacer(Modifier.height(10.dp))
                                CurveRow(
                                    pattern = pattern,
                                    calibration = state.curves[pattern.value],
                                )
                            }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "同一组重量换条曲线能差十几个百分点：" +
                                "100 kg × 10 按硬拉类算 175 kg，按孤立类算 143 kg。" +
                                "×1.00 就是群体均值，大于 1 表示次数一多掉得更快。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            // 这句是为了让「我还是一条群体曲线」看起来不像功能坏了
                            text = "用上你自己的数据需要：同一动作练出两个相差 3 次以上的" +
                                "次数档，同档攒够 3 个动作。之前都向群体均值收缩。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            }

            // 体重趋势
            if (state.weightTrend.isNotEmpty()) {
                item {
                    SectionHeader("体重趋势 (kg)")
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            WeightLineChart(data = state.weightTrend)
                        }
                    }
                }
            }

            // PR
            if (state.personalRecords.isNotEmpty()) {
                item { SectionHeader("个人纪录 PR") }
                items(state.personalRecords.take(20), key = { "pr_${it.exerciseId}" }) { pr ->
                    Card(
                        modifier = Modifier
                            // PR 被新成绩顶掉时，列表平滑重排
                            .animateItem()
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 3.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pr.exerciseName, style = MiuixTheme.textStyles.main)
                                Text(
                                    // 这组是真实发生过的，不是「最大重量」和「最大次数」拼出来的
                                    text = if (pr.bestWeightKg > 0f) {
                                        "最佳组 ${pr.bestWeightKg.toInt()} kg × ${pr.bestReps}"
                                    } else {
                                        "最佳组 ${pr.bestReps} 次（自重）"
                                    },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                                Text(
                                    // 力量指标看估算 1RM：100 kg × 10 强于 110 kg × 3
                                    text = pr.estOneRm?.let { "e1RM ${it.toInt()} kg" }
                                        ?: "e1RM —",
                                    style = MiuixTheme.textStyles.subtitle,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 卡片生成后先在这里预览，点「分享」才调起系统面板
    previewFile?.let { file ->
        com.fgym.ui.components.SharePreviewDialog(
            file = file,
            title = "分享卡片",
            onShare = {
                runCatching { com.fgym.util.ShareCard.share(context, file) }
                previewFile = null
            },
            onDismiss = { previewFile = null },
        )
    }
}

/**
 * 肌群热力图。
 *
 * 两列小格子，颜色深浅 = 近 7 天有效组数，副标题 = 恢复状态。
 * 不用真的画人体：肌群是一组离散的名字，用格子比拼一张图更好读，
 * 而且不用维护身体轮廓的坐标。两列而不是三列，是为了让「胸大肌」「三角肌前束」
 * 这类四五个字的名字不会被截断。
 */
@Composable
private fun MuscleHeatmap(loads: List<com.fgym.data.db.MuscleLoad>) {
    val maxSets = (loads.maxOfOrNull { it.sets } ?: 1f).coerceAtLeast(1f)
    // 测试工具拨钟后要立刻按新时间重算「几小时前练的」，所以订阅 Clock 的版本号
    val clockRev by Clock.revision.collectAsStateWithLifecycle()
    val now = remember(clockRev) { Clock.now() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        loads.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                pair.forEach { load ->
                    MuscleCell(
                        load = load,
                        maxSets = maxSets,
                        now = now,
                        modifier = Modifier.weight(1f),
                    )
                }
                // 单数个时补一个空位，避免最后一个格子被拉成整行宽
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MuscleCell(
    load: com.fgym.data.db.MuscleLoad,
    maxSets: Float,
    now: Long,
    modifier: Modifier = Modifier,
) {
    val intensity = (load.sets / maxSets).coerceIn(0f, 1f)
    val base = MiuixTheme.colorScheme.surfaceContainer
    val accent = MiuixTheme.colorScheme.primary
    // 浅端先垫一层 primaryContainer，再往实色 primary 走：
    // 原来是从卡片白直接 lerp 到 primary，中间那几档是「发灰的淡蓝」，
    // 深浅主题下都像蒙了一层脏东西。
    val background = if (intensity <= 0.01f) {
        base
    } else {
        androidx.compose.ui.graphics.lerp(
            MiuixTheme.colorScheme.primaryContainer,
            accent,
            // 最高强度只走到 0.8：走满时整格是淡蓝，面积一大就像贴了一张浅色贴纸，
            // 留一点底色的沉，格子和卡片才是同一个体系
            intensity * 0.8f,
        )
    }
    // 文字颜色按底色亮度选「更干净的近黑 / 近白」，不能用 onSurface：
    // 深色主题的 onSurface 本身是白的，高强度格（淡蓝底）就变成白字压浅蓝，
    // 对比度掉到 2:1 以下，格子里那行「12 组·恢复中」整片发虚 —— 截图里最脏的就是这块
    val ink = Color(0xFF12161C)
    val paper = Color(0xFFF2F5F9)
    // 直接比对比度，而不是拍一个亮度阈值：中间那几档（深浅主题都有）
    // 用阈值判断总会有一侧掉到 3:1 以下，格子里的小字就发虚
    fun contrast(a: Color, b: Color): Float {
        val l1 = a.luminance(); val l2 = b.luminance()
        return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
    }
    val onBackground = if (contrast(ink, background) >= contrast(paper, background)) ink else paper
    val hours = if (load.lastTrainedAt > 0L) {
        (now - load.lastTrainedAt) / 3_600_000f
    } else {
        null
    }
    val status = when {
        hours == null -> "本周未练"
        hours < 24f -> "恢复中"
        hours < 48f -> "恢复期"
        else -> "可练"
    }
    Column(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = load.muscle,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = onBackground,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Text(
            text = "${load.sets.toInt()} 组 · $status",
            fontSize = 11.sp,
            color = onBackground.copy(alpha = 0.75f),
            maxLines = 1,
        )
    }
}

/**
 * 一档曲线的一行状态。
 *
 * 右侧的 ×γ 是幂变换的指数，不是「掉速百分比」——它直接乘在群体表上，
 * 所以能验算：把某次数在群体表里的占比取 γ 次方，就是这个次数的新占比。
 * 写成 ×1.12 而不是 +12%，是为了不和「e1RM 相差 12%」混淆。
 */
@Composable
private fun CurveRow(
    pattern: com.fgym.data.LiftPattern,
    calibration: com.fgym.data.PatternCalibration?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = pattern.label, style = MiuixTheme.textStyles.paragraph)
            Text(
                text = calibration?.let {
                    "个人校准 · ${it.actionCount} 个动作 / ${it.setCount} 组"
                } ?: "群体均值 · 样本不够",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Text(
            text = "×" + "%.2f".format(java.util.Locale.CHINA, calibration?.gamma ?: 1f),
            style = MiuixTheme.textStyles.main,
            color = if (calibration != null) {
                MiuixTheme.colorScheme.primary
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
        )
    }
}

/**
 * 分类色：来自 [com.fgym.ui.theme.AccentColors.chart]，深浅主题各一套。
 *
 * 原来这里直接写死 iOS 的 7 个系统色（#FF9500 / #AF52DE / #00C7BE …），
 * 七个色相的明度和饱和度都不齐，排在一个列表里像七家不同的 App。
 * 现在这组是同明度、同饱和的，任意相邻两色都不会互相打架。
 */
/**
 * 累计时长。
 *
 * 不到一小时按分钟；超过就只说小时——「137 小时」比「137 小时 24 分」更像一句
 * 能记住的话，而这个数字的作用就是让人记住自己已经练了多久。
 */
private fun formatLifetime(ms: Long): String {
    val minutes = ms / 60_000L
    return if (minutes < 60) "$minutes 分钟" else "${minutes / 60} 小时"
}

/**
 * 本周某部位做了多少个正式组。
 *
 * 条子满格 = 25 组（硬上限），所以「条子快到顶」本身就等于「到量了」，
 * 不用再读一遍数字。15-20 组走主色（正常区间），20 以上才转琥珀、过 25 转红：
 * 颜色只标异常，不标「今天练得好」——天天标红的人早就不看颜色了。
 */
@Composable
private fun WeeklySetRow(category: String, sets: Int) {
    val accents = com.fgym.ui.theme.LocalAccents.current
    // 阈值按「每部位每周」而不是「每场」：一场 18 组、一周三次推日就是 54 组，
    // 早过量了。每周 10-20 组是力量训练里通行的有效区间
    val barColor = when {
        sets > 25 -> accents.danger
        sets > 20 -> accents.pr
        sets >= 10 -> MiuixTheme.colorScheme.primary
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val hint = when {
        sets > 25 -> "过量"
        sets > 20 -> "偏多"
        sets >= 10 -> "达标"
        else -> "不足"
    }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(
            text = category,
            modifier = Modifier.width(40.dp),
            maxLines = 1,
            style = MiuixTheme.textStyles.main,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MiuixTheme.colorScheme.surfaceContainerHigh),
        ) {
            Box(
                modifier = Modifier
                    // 固定按 25 组算比例：跟着本周最大值缩放的话，
                    // 只练了 6 组的人看到条子 100% 满，反而以为够了
                    .fillMaxWidth((sets / 25f).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(percent = 50))
                    .background(barColor),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "$sets 组",
            modifier = Modifier.width(44.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = hint,
            modifier = Modifier.width(30.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            style = MiuixTheme.textStyles.footnote1,
            color = barColor,
        )
    }
}

@Composable
private fun categoryColor(index: Int): Color {
    val palette = com.fgym.ui.theme.LocalAccents.current.chart
    return palette[index % palette.size]
}

/**
 * 一期 vs 上一期。
 *
 * 主指标是次数，后面跟天数与时长：一天两练会把次数撑高，天数能把它拉回真实频率；
 * 涨跌只标主色、不标红 —— 减载周本来就会掉量，标红会让人以为做错了什么。
 */
@Composable
private fun PeriodCompareRow(
    label: String,
    current: PeriodStat,
    previous: PeriodStat,
    previousLabel: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MiuixTheme.textStyles.main)
            Text(
                // 次数一样的两周含义可能完全不同：一天两练、和一周只练两天。
                // 天数与时长跟在次数后面，一次训练的量级和被拆成几段都能看出来。
                text = if (current.sessions == 0) {
                    "还没练"
                } else {
                    "${current.sessions} 次 · ${current.days} 天 · " +
                        com.fgym.ui.cardio.formatDurationCn(current.durationMs)
                },
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
            Text(
                text = "$previousLabel ${previous.sessions} 次",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            val diff = current.sessions - previous.sessions
            Text(
                text = when {
                    current.sessions == 0 && previous.sessions == 0 -> "—"
                    diff > 0 -> "+${diff} 次"
                    diff < 0 -> "${diff} 次"
                    else -> "持平"
                },
                style = MiuixTheme.textStyles.footnote1,
                color = if (diff > 0) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/** 复盘卡里的小按钮：实色底 + 主色字，比玻璃按钮更适合四个字宽的窄条 */
@Composable
private fun ShareChip(label: String, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(
        com.fgym.ui.theme.Radius.Small
    )
    Box(
        modifier = Modifier
            .clip(shape)
            // 淡底 + 一圈同色描边：只给 primaryContainer 时，深色主题下它和卡片几乎同色，
            // 三个分享按钮读起来像禁用状态
            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
            .border(
                1.dp,
                MiuixTheme.colorScheme.primary.copy(alpha = 0.35f),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.primary,
        )
    }
}

/** 周报 / 月报卡片 */
private fun sharePeriod(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    kind: com.fgym.util.ShareCard.Kind,
    title: String,
    current: PeriodStat,
    previous: PeriodStat,
    previousLabel: String,
    onReady: (java.io.File) -> Unit,
) {
    val stats = listOf(
        com.fgym.util.ShareCard.StatItem("训练", "${current.sessions} 次"),
        com.fgym.util.ShareCard.StatItem("练了", "${current.days} 天"),
        // 时长最能说明「这周是不是每场都草草收场」，比次数更诚实
        com.fgym.util.ShareCard.StatItem(
            "时长",
            com.fgym.ui.cardio.formatDurationCn(current.durationMs),
        ),
        com.fgym.util.ShareCard.StatItem(previousLabel, "${previous.sessions} 次"),
    )
    val highlights = buildList {
        val diff = current.sessions - previous.sessions
        if (previous.sessions > 0 && diff != 0) {
            add("较$previousLabel ${if (diff > 0) "多" else "少"} ${kotlin.math.abs(diff)} 次")
        }
        // 一天两练会把「次数」撑得好看，天数能把它拉回真实频率
        val prevDays = previous.days
        if (prevDays > 0 && current.days != prevDays) {
            add("练了 ${current.days} 天，$previousLabel ${prevDays} 天")
        }
    }
    shareCard(
        context,
        scope,
        com.fgym.util.ShareCard.CardContent(
            kind = kind,
            title = title,
            subtitle = todayLabel(),
            stats = stats,
            highlights = highlights,
        ),
        onReady = onReady,
    )
}

/** PR 榜卡片：前四条真实做出来的最佳组 */
private fun shareRecords(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    records: List<com.fgym.data.db.ExercisePr>,
    onReady: (java.io.File) -> Unit,
) {
    val bestOneRm = records.mapNotNull { it.estOneRm }.maxOrNull()
    val stats = listOf(
        com.fgym.util.ShareCard.StatItem("PR 动作", "${records.size} 个"),
        com.fgym.util.ShareCard.StatItem(
            "最佳 e1RM",
            bestOneRm?.let { "${it.toInt()} kg" } ?: "—",
        ),
    )
    val highlights = records.take(4).map { pr ->
        if (pr.bestWeightKg > 0f) {
            "${pr.exerciseName}  ${pr.bestWeightKg.toInt()} kg × ${pr.bestReps}"
        } else {
            "${pr.exerciseName}  ${pr.bestReps} 次（自重）"
        }
    }
    shareCard(
        context,
        scope,
        com.fgym.util.ShareCard.CardContent(
            kind = com.fgym.util.ShareCard.Kind.RECORD,
            title = "个人纪录",
            subtitle = todayLabel(),
            stats = stats,
            highlights = highlights,
        ),
        onReady = onReady,
    )
}

private fun shareCard(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    content: com.fgym.util.ShareCard.CardContent,
    onReady: (java.io.File) -> Unit,
) {
    scope.launch {
        // 画图和写文件都在 IO；生成成功后交给调用方展示预览
        val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.fgym.util.ShareCard.write(context, content) }.getOrNull()
        } ?: return@launch
        onReady(file)
    }
}

private fun todayLabel(): String =
    java.text.SimpleDateFormat("yyyy年M月d日", java.util.Locale.CHINA)
        .format(java.util.Date())
