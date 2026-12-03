package com.fgym.ui.body

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fgym.data.db.BodyMetric
import com.fgym.ui.LocalBottomBarSpace
import com.fgym.ui.components.ActionText
import com.fgym.ui.components.AppDialog
import com.fgym.ui.components.Card
import com.fgym.ui.components.EmptyState
import com.fgym.ui.components.GlassButton
import com.fgym.ui.components.NumberStepper
import com.fgym.ui.components.SectionHeader
import com.fgym.ui.components.WeightLineChart
import com.fgym.ui.rememberAppContainer
import com.fgym.util.formatWeight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Scale

/** 身体数据独立页：体重、体脂、备注与趋势。 */
@Composable
fun BodyMetricsScreen(onBack: () -> Unit) {
    val container = rememberAppContainer()
    val vm: BodyMetricsViewModel = viewModel(factory = BodyMetricsViewModel.factory(container))
    val state by vm.uiState.collectAsStateWithLifecycle()
    var editor by remember { mutableStateOf<BodyMetric?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<BodyMetric?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "身体数据",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        editor = null
                        editorOpen = true
                    }) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "记录身体数据",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                bottom = com.fgym.ui.components.BottomOverlayInset + LocalBottomBarSpace.current
            ),
        ) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "最新体重",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            val latest = state.latest
                            Text(
                                text = latest?.let {
                                    formatWeight(displayWeight(it.weightKg, state.unitLabel))
                                } ?: "—",
                                fontSize = 36.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                text = state.unitLabel,
                                style = MiuixTheme.textStyles.paragraph,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(bottom = 5.dp),
                            )
                            Spacer(Modifier.weight(1f))
                            state.latest?.bodyFatPercent?.let { fat ->
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "体脂 ${formatWeight(fat)}%",
                                        style = MiuixTheme.textStyles.main,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    state.bodyFatDelta?.let { delta ->
                                        Text(
                                            text = signText(delta) + " 百分点",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                            }
                        }
                        state.latest?.note?.takeIf { it.isNotBlank() }?.let { note ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = note,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        state.weightDelta?.let { delta ->
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "较上次 ${signText(delta)} ${state.unitLabel}",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        GlassButton(
                            // 这里必须开新记录，不能拿 latest 当编辑目标：
                            // 最近一条可能是上周的，点「记录今天」却改了旧日期会很误导。
                            // 要补改历史，点下面列表里的那一条。
                            onClick = {
                                editor = null
                                editorOpen = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (state.latest == null) "记录第一条" else "记录今天",
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                    }
                }
            }

            item { SectionHeader("体重趋势 (${state.unitLabel})") }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (state.trend.isEmpty()) {
                            EmptyState(text = "还没有身体数据")
                        } else {
                            WeightLineChart(data = state.trend)
                        }
                    }
                }
            }

            item { SectionHeader("历史记录") }
            if (state.metrics.isEmpty()) {
                item { EmptyState(text = "点右上角 + 记录体重与体脂") }
            } else {
                items(state.metrics, key = { "body_${it.id}" }) { metric ->
                    Card(
                        modifier = Modifier
                            // 删除一条体重记录时，下面的行平滑上移而不是瞬跳
                            .animateItem()
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 3.dp),
                        onClick = {
                            editor = metric
                            editorOpen = true
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MiuixTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Scale,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 12.dp)
                            ) {
                                Text(
                                    text = formatWeight(displayWeight(metric.weightKg, state.unitLabel)) +
                                        " ${state.unitLabel}",
                                    style = MiuixTheme.textStyles.main,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = buildString {
                                        append(dateLabel(metric.date))
                                        metric.bodyFatPercent?.let {
                                            append(" · 体脂 ").append(formatWeight(it)).append("%")
                                        }
                                        if (metric.note.isNotBlank()) {
                                            append(" · ").append(metric.note)
                                        }
                                    },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            IconButton(onClick = { pendingDelete = metric }) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "删除",
                                    tint = MiuixTheme.colorScheme.error.copy(alpha = 0.8f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (editorOpen) {
        BodyMetricEditor(
            metric = editor,
            unitLabel = state.unitLabel,
            fallbackWeightKg = state.latest?.weightKg,
            onDismiss = { editorOpen = false },
            onSaved = {
                editorOpen = false
                toast = "已保存"
            },
            onError = { msg -> toast = "保存失败：${msg ?: "未知错误"}" },
        )
    }

    pendingDelete?.let { metric ->
        AppDialog(
            title = "删除这条身体数据？",
            summary = "${dateLabel(metric.date)} · " +
                "${formatWeight(displayWeight(metric.weightKg, state.unitLabel))} ${state.unitLabel}",
            onDismissRequest = { pendingDelete = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "取消", onClick = { pendingDelete = null })
                Spacer(Modifier.size(12.dp))
                GlassButton(onClick = {
                    vm.delete(metric)
                    pendingDelete = null
                    toast = "已删除"
                }) {
                    Text("删除", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }

    toast?.let { message ->
        AppDialog(
            title = null,
            summary = message,
            onDismissRequest = { toast = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "好", onClick = { toast = null })
            }
        }
    }
}

@Composable
private fun BodyMetricEditor(
    metric: BodyMetric?,
    unitLabel: String,
    fallbackWeightKg: Float?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onError: (String?) -> Unit,
) {
    val initialWeight = metric?.let { displayWeight(it.weightKg, unitLabel) }
        ?: fallbackWeightKg?.let { displayWeight(it, unitLabel) }
        ?: 60f
    var weight by remember(metric?.id, unitLabel) { mutableStateOf(initialWeight) }
    var bodyFat by remember(metric?.id) {
        mutableStateOf(metric?.bodyFatPercent?.let { formatWeight(it) } ?: "")
    }
    var note by remember(metric?.id) { mutableStateOf(metric?.note.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    val vm = viewModel<BodyMetricsViewModel>(
        factory = BodyMetricsViewModel.factory(rememberAppContainer())
    )

    AppDialog(
        title = if (metric == null) "记录身体数据" else "编辑身体数据",
        summary = if (metric == null) {
            "同一天只保留一条；单位 ${unitLabel}。"
        } else {
            dateLabel(metric.date) + " · 单位 ${unitLabel}"
        },
        onDismissRequest = { if (!saving) onDismiss() },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            NumberStepper(
                value = weight,
                onValueChange = { weight = it },
                step = 0.5f,
                unit = " $unitLabel",
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = bodyFat,
                onValueChange = { v ->
                    if (v.isEmpty() || v.matches(Regex("^\\d{0,2}(\\.\\d?)?$"))) bodyFat = v
                },
                label = "体脂率 %（可不填）",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = note,
                onValueChange = { if (it.length <= 120) note = it },
                label = "备注（可不填）",
                singleLine = false,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(
                    text = "取消",
                    onClick = { if (!saving) onDismiss() },
                )
                Spacer(Modifier.size(12.dp))
                GlassButton(onClick = {
                    if (saving || weight <= 0f) return@GlassButton
                    val fatText = bodyFat.trim()
                    val fat = if (fatText.isEmpty()) {
                        null
                    } else {
                        fatText.toFloatOrNull()?.takeIf { it in 0f..70f }
                    }
                    if (fatText.isNotEmpty() && fat == null) {
                        onError("体脂率请填 0–70 之间的数字")
                        return@GlassButton
                    }
                    saving = true
                    vm.save(
                        date = metric?.date ?: todayStart(),
                        weightKg = toStoredKg(weight, unitLabel),
                        bodyFat = fat,
                        note = note,
                        onResult = { ok, message ->
                            saving = false
                            if (ok) onSaved() else onError(message)
                        },
                    )
                }) {
                    Text(if (saving) "保存中…" else "保存", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}


private fun signText(v: Float): String {
    val abs = kotlin.math.abs(v)
    val body = formatWeight(abs)
    return when {
        v > 0.01f -> "+$body"
        v < -0.01f -> "-$body"
        else -> "0"
    }
}

private fun dateLabel(ts: Long): String =
    SimpleDateFormat("M月d日", Locale.CHINA).format(Date(ts))
