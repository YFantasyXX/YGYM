package com.fgym.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.fgym.ui.components.VolumeBarChart
import com.fgym.ui.components.WeightLineChart
import com.fgym.ui.components.formatVolume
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
fun StatsScreen() {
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
            // 图表区间
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(4, 8, 12, 26).forEach { weeks ->
                        RangeChip(
                            label = "$weeks 周",
                            selected = state.weeks == weeks,
                            onClick = { vm.setWeeks(weeks) },
                        )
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

            // 周训练量
            item {
                SectionHeader("近 ${state.weeks} 周训练容量 (kg)")
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (state.weekVolumes.all { it.second == 0f }) {
                            EmptyState(text = "还没有足够的训练数据")
                        } else {
                            VolumeBarChart(data = state.weekVolumes)
                        }
                    }
                }
            }

            // 部位分布
            item {
                SectionHeader("近 30 天部位分布")
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (state.categoryVolumes.isEmpty()) {
                            EmptyState(text = "暂无数据")
                        } else {
                            val max = state.categoryVolumes.maxOf { it.volume }
                            state.categoryVolumes.forEachIndexed { index, cv ->
                                if (index > 0) Spacer(Modifier.height(2.dp))
                                DistributionRow(
                                    label = cv.category,
                                    valueText = "${formatVolume(cv.volume)} kg",
                                    ratio = if (max > 0) cv.volume / max else 0f,
                                    color = categoryColor(index),
                                )
                            }
                        }
                    }
                }
            }

            // 肌群热力图 + 疲劳度
            item {
                SectionHeader("近 7 天肌群负荷")
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (state.muscleLoads.isEmpty()) {
                            EmptyState(text = "暂无数据")
                        } else {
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

            // 1RM 换算曲线：PR 的数字跟着它变，得让用户看见现在用的是哪条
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

            // 体重趋势
            item {
                SectionHeader("体重趋势 (kg)")
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        WeightLineChart(data = state.weightTrend)
                    }
                }
            }

            // PR
            item { SectionHeader("个人纪录 PR") }
            if (state.personalRecords.isEmpty()) {
                item { EmptyState(text = "完成训练后会自动生成 PR") }
            } else {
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
                                Text(
                                    text = "容量 ${formatVolume(pr.bestVolume)} kg",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
            intensity,
        )
    }
    // 文字颜色按底色亮度选，而不是按一个写死的 intensity 阈值：
    // 深色主题下 onSurface 本身是白的，阈值判断会让「浅蓝底 + 白字」这种组合冒出来。
    val onBackground = if (background.luminance() > 0.5f) {
        MiuixTheme.colorScheme.onSurface
    } else {
        Color.White
    }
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
@Composable
private fun categoryColor(index: Int): Color {
    val palette = com.fgym.ui.theme.LocalAccents.current.chart
    return palette[index % palette.size]
}

/**
 * 区间药丸。
 *
 * 自绘而不是用玻璃按钮：这里四个并排、尺寸很小，玻璃的折射与高光在
 * 20dp 高的块上会糊成一片，反而看不清选中态。实色 + 主色块最直接。
 */
@Composable
private fun RangeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(
        com.fgym.ui.theme.Radius.Small
    )
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceContainerHigh
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = if (selected) MiuixTheme.colorScheme.onPrimary
            else MiuixTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 一期 vs 上一期。
 *
 * 容量涨了用主色标 +，跌了用灰色 —— 不用红色：
 * 减载周容量本来就会掉，标红会让人以为做错了什么。
 */
@Composable
private fun PeriodCompareRow(    label: String,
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
                text = "${current.sessions} 次 · ${formatVolume(current.volume)} kg",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
            Text(
                text = "$previousLabel ${previous.sessions} 次 · ${formatVolume(previous.volume)} kg",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            val diff = current.volume - previous.volume
            Text(
                text = when {
                    current.sessions == 0 && previous.sessions == 0 -> "—"
                    diff >= 0f -> "+${formatVolume(diff)} kg"
                    else -> "-${formatVolume(-diff)} kg"
                },
                style = MiuixTheme.textStyles.footnote1,
                color = if (diff > 0f) MiuixTheme.colorScheme.primary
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
            .background(MiuixTheme.colorScheme.primaryContainer)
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
    val diff = current.volume - previous.volume
    val stats = listOf(
        com.fgym.util.ShareCard.StatItem("训练", "${current.sessions} 次"),
        com.fgym.util.ShareCard.StatItem("容量", "${formatVolume(current.volume)} kg"),
        com.fgym.util.ShareCard.StatItem(previousLabel, "${previous.sessions} 次"),
        com.fgym.util.ShareCard.StatItem(
            "容量变化",
            if (diff >= 0f) "+${formatVolume(diff)} kg" else "-${formatVolume(-diff)} kg",
        ),
    )
    val highlights = buildList {
        if (current.sessions > 0) {
            add("平均每次 ${formatVolume(current.volume / current.sessions)} kg")
        }
        if (previous.sessions > 0 && diff != 0f) {
            add("较$previousLabel ${if (diff > 0) "多" else "少"} ${formatVolume(kotlin.math.abs(diff))} kg")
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
