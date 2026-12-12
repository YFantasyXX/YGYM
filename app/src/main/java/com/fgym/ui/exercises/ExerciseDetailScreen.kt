package com.fgym.ui.exercises

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fgym.ui.components.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.fgym.data.db.Exercise
import com.fgym.data.db.SetLog
import com.fgym.ui.components.InfoRow
import com.fgym.ui.components.SectionHeader
import com.fgym.ui.rememberAppContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import com.fgym.ui.components.RestSecondsPickerDialog
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import com.fgym.ui.components.AppDialog
import androidx.compose.foundation.layout.width
import com.fgym.ui.components.ActionText
import androidx.compose.foundation.layout.imePadding
import kotlin.math.roundToInt
import com.fgym.ui.components.FilterChip
import com.fgym.ui.components.GlassButton

@Composable
fun ExerciseDetailScreen(exerciseId: Long, onBack: () -> Unit) {
    val container = rememberAppContainer()
    val vm: ExercisesViewModel = viewModel(factory = ExercisesViewModel.factory(container))
    var exercise by remember { mutableStateOf<Exercise?>(null) }
    var lastSets by remember { mutableStateOf<List<SetLog>>(emptyList()) }
    var bestSet by remember { mutableStateOf<SetLog?>(null) }
    var e1rmPoints by remember {
        mutableStateOf<List<com.fgym.data.db.E1rmPoint>>(emptyList())
    }
    // 换算曲线的由来：群体均值还是个人校准，两种算出来的数不一样
    var curveHint by remember { mutableStateOf<com.fgym.data.CurveHint?>(null) }
    var showRestPicker by remember { mutableStateOf(false) }
    var showWarmupRestPicker by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf("") }
    var editCategory by remember { mutableStateOf("") }
    var editEquipment by remember { mutableStateOf("") }
    val editMuscles = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    LaunchedEffect(exerciseId) {
        exercise = vm.getExercise(exerciseId)
        lastSets = vm.getLastPerformance(exerciseId)
        bestSet = vm.getBestSet(exerciseId)
        e1rmPoints = vm.getE1rmHistory(exerciseId)
        curveHint = vm.getCurveHint(exerciseId)
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = exercise?.name ?: "动作详情",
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
                    if (exercise?.isCustom == true) {
                        IconButton(onClick = {
                            val ex = exercise ?: return@IconButton
                            editName = ex.name
                            editCategory = ex.category
                            editEquipment = ex.equipment
                            // 已有的主副肌群都回填进来：否则每编辑一次就把多选的
                            // 次要肌群抹掉，重量改一个数字也会丢数据
                            editMuscles.clear()
                            if (ex.primaryMuscle.isNotBlank()) editMuscles.add(ex.primaryMuscle)
                            ex.secondaryMuscles.split(',', '，')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() && it !in editMuscles }
                                .forEach { editMuscles.add(it) }
                            showEdit = true
                        }) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "编辑",
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { showDelete = true }) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "删除",
                                tint = MiuixTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        exercise?.let { ex ->
            LazyColumn(
                modifier = Modifier.padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = com.fgym.ui.components.BottomOverlayInset),
            ) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            InfoRow("分类", ex.category)
                            InfoRow("器械", ex.equipment)
                            InfoRow("主要部位", ex.primaryMuscle.ifEmpty { "--" })
                            // 次要肌群只在内置动作或自定义多选时才有，空着不占一行
                            ex.secondaryMuscles.split(',', '，')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .takeIf { it.isNotEmpty() }
                                ?.let { InfoRow("协同肌群", it.joinToString("、")) }
                            InfoRow("来源", if (ex.isCustom) "自定义" else "内置")
                            bestSet?.let { best ->
                                InfoRow(
                                    "最佳记录",
                                    if (best.weightKg > 0f) {
                                        "${best.weightKg.toInt()} kg × ${best.reps}"
                                    } else {
                                        "${best.reps} 次（自重）"
                                    }
                                )
                                // 最佳记录按估算 1RM 挑，这里把估出来的值一并显示，
                                // 否则「95 kg × 8 为什么比 100 kg × 1 更好」看不出来
                                com.fgym.data.OneRepMax
                                    .estimate(
                                        weightKg = best.weightKg,
                                        reps = best.reps,
                                        // curveHint 还没加载完时先按群体表，
                                        // 否则第一帧会少这一行
                                        curve = curveHint?.curve
                                            ?: com.fgym.data.LiftPattern
                                                .fromValue(ex.pattern),
                                    )
                                    ?.let { InfoRow("估算 1RM", "${it.toInt()} kg") }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showRestPicker = true }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "默认休息时长",
                                    style = MiuixTheme.textStyles.paragraph,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = ex.restSeconds?.let { "$it 秒" } ?: "跟随全局",
                                        style = MiuixTheme.textStyles.paragraph,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            // 热身组单独一条：和正式组共用一个数字，等于逼用户二选一
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showWarmupRestPicker = true }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "热身组休息",
                                    style = MiuixTheme.textStyles.paragraph,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = ex.warmupRestSeconds?.let { "$it 秒" } ?: "跟随全局",
                                        style = MiuixTheme.textStyles.paragraph,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (ex.note.isNotEmpty()) InfoRow("备注", ex.note)
                        }
                    }
                }
                // ---- 估算 1RM 趋势 ----
                // 这是所有训练智能的地基：只有一条能看出「有没有进步」的曲线，
                // 才知道该不该加重、该不该换计划。
                item { SectionHeader("估算 1RM 趋势") }
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            if (e1rmPoints.size < 2) {
                                Text(
                                    text = "记录两次以上训练后显示趋势",
                                    style = MiuixTheme.textStyles.paragraph,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            } else {
                                val best = e1rmPoints.maxOf { it.e1rm }
                                val latest = e1rmPoints.last()
                                val first = e1rmPoints.first()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${latest.e1rm.toInt()} kg",
                                            style = MiuixTheme.textStyles.title3,
                                            color = MiuixTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = "最近一次 · 最佳组 " +
                                                "${latest.weightKg.toInt()} × ${latest.reps}",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        // 涨跌用中文习惯：涨红跌绿
                                        val delta = latest.e1rm - first.e1rm
                                        Text(
                                            text = (if (delta >= 0) "+" else "") +
                                                "${delta.toInt()} kg",
                                            style = MiuixTheme.textStyles.subtitle,
                                            color = if (delta >= 0) {
                                                com.fgym.ui.theme.LocalAccents.current.rise
                                            } else {
                                                com.fgym.ui.theme.LocalAccents.current.fall
                                            },
                                        )
                                        Text(
                                            text = "较首次 · 峰值 ${best.toInt()}",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                com.fgym.ui.components.WeightLineChart(
                                    data = e1rmPoints.map {
                                        java.text.SimpleDateFormat("M/d", Locale.CHINA)
                                            .format(Date(it.startTime)) to it.e1rm
                                    },
                                )
                            }
                            // 换算依据要说出来：同一组重量按不同动作的曲线能差出十几个百分点，
                            // 不写清楚，用户会以为换了个动作曲线就乱跳。
                            // 校准生效后数字会再变一次，所以这里连对比一起给。
                            Spacer(Modifier.height(12.dp))
                            CurveExplain(
                                hint = curveHint,
                                fallbackPattern = com.fgym.data.LiftPattern
                                    .fromValue(ex.pattern),
                            )
                        }
                    }
                }

                item { SectionHeader("最近表现") }
                if (lastSets.isEmpty()) {
                    item {
                        Text(
                            text = "还没有这个动作的训练记录",
                            style = MiuixTheme.textStyles.paragraph,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(
                                horizontal = com.fgym.ui.theme.Spacing.Gutter,
                                vertical = com.fgym.ui.theme.Spacing.L,
                            ),
                        )
                    }
                } else {
                    item {
                        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                lastSets.forEachIndexed { index, set ->
                                    if (index > 0) Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "第 ${set.setNumber} 组",
                                            style = MiuixTheme.textStyles.paragraph,
                                        )
                                        Text(
                                            text = "${set.weightKg.toInt()} kg × ${set.reps} 次",
                                            style = MiuixTheme.textStyles.paragraph,
                                            color = MiuixTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "记录于 " + SimpleDateFormat(
                                        "MM月dd日 HH:mm",
                                        Locale.CHINA
                                    ).format(Date(lastSets.first().loggedAt)),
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

    if (showEdit) {
        exercise?.let { ex ->
            AppDialog(
                title = "编辑动作",
                onDismissRequest = { showEdit = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                ) {
                    top.yukonga.miuix.kmp.basic.TextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = "动作名称",
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    // 分类和肌群都改成从固定清单里选：这两项是统计分组的主键，
                    // 手输「胸肌」或「胸大肌肉」会造出一个只有自己的分类，
                    // 在筛选条和负荷图上各占一行
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(com.fgym.data.db.ExerciseCategory.all) { item ->
                            FilterChip(
                                label = item,
                                selected = editCategory == item,
                                onClick = {
                                    editCategory = item
                                    // 换分类时清掉不属于新分类的肌群
                                    val allowed = com.fgym.data.db.ExerciseCategory
                                        .muscleGroups[item].orEmpty()
                                    editMuscles.removeAll { it !in allowed }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    top.yukonga.miuix.kmp.basic.TextField(
                        value = editEquipment,
                        onValueChange = { editEquipment = it },
                        label = "器械（如 杠铃 / 哑铃）",
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    top.yukonga.miuix.kmp.basic.Text(
                        text = "主要肌群（可多选，先勾的算主）",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                label = "不指定",
                                selected = editMuscles.isEmpty(),
                                onClick = { editMuscles.clear() },
                            )
                        }
                        items(
                            com.fgym.data.db.ExerciseCategory.muscleGroups[editCategory]
                                .orEmpty()
                        ) { item ->
                            FilterChip(
                                label = item,
                                selected = item in editMuscles,
                                onClick = {
                                    if (item in editMuscles) editMuscles.remove(item)
                                    else editMuscles.add(item)
                                },
                            )
                        }
                    }
                    if (editMuscles.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        top.yukonga.miuix.kmp.basic.Text(
                            text = "已选：" + editMuscles.mapIndexed { index, muscle ->
                                if (index == 0) "$muscle（主）" else muscle
                            }.joinToString("、"),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionText(text = "取消", onClick = { showEdit = false })
                        Spacer(Modifier.width(8.dp))
                        GlassButton(
                            onClick = {
                                val updated = ex.copy(
                                    name = editName.trim(),
                                    category = editCategory.ifBlank { ex.category },
                                    equipment = editEquipment.ifBlank { ex.equipment },
                                    primaryMuscle = editMuscles.firstOrNull().orEmpty(),
                                    secondaryMuscles = editMuscles.drop(1).joinToString(","),
                                )
                                vm.updateExercise(updated)
                                exercise = updated
                                showEdit = false
                            },
                            enabled = editName.isNotBlank(),
                        ) {
                            Text("保存", style = MiuixTheme.textStyles.button)
                        }
                    }
                }
            }
        }
    }

    if (showRestPicker) {
        exercise?.let { ex ->
            RestSecondsPickerDialog(
                initialSeconds = ex.restSeconds ?: 90,
                showSaveAsDefault = false,
                onDismiss = { showRestPicker = false },
                onConfirm = { seconds, _ ->
                    val updated = ex.copy(restSeconds = seconds)
                    vm.updateExercise(updated)
                    exercise = updated
                    showRestPicker = false
                },
                onClear = if (ex.restSeconds != null) {
                    {
                        val updated = ex.copy(restSeconds = null)
                        vm.updateExercise(updated)
                        exercise = updated
                    }
                } else {
                    null
                },
            )
        }
    }

    if (showWarmupRestPicker) {
        exercise?.let { ex ->
            // 初值用动作自己的热身休息；没设过就按全局默认 60 秒起步，
            // 「恢复跟随全局」走 onClear
            RestSecondsPickerDialog(
                initialSeconds = ex.warmupRestSeconds ?: 60,
                showSaveAsDefault = false,
                onDismiss = { showWarmupRestPicker = false },
                onConfirm = { seconds, _ ->
                    val updated = ex.copy(warmupRestSeconds = seconds)
                    vm.updateExercise(updated)
                    exercise = updated
                    showWarmupRestPicker = false
                },
                onClear = if (ex.warmupRestSeconds != null) {
                    {
                        val updated = ex.copy(warmupRestSeconds = null)
                        vm.updateExercise(updated)
                        exercise = updated
                    }
                } else {
                    null
                },
            )
        }
    }

    // 删除是「从动作库移除」，不是「删掉练过的记录」：
    // 练过的动作会被归档，历史里的每一组都还在
    if (showDelete) {
        AppDialog(
            title = "删除「${exercise?.name ?: "这个动作"}」？",
            summary = "动作会从动作库移除。已经练过的记录不会被删——那部分会原样保留在历史里。",
            onDismissRequest = { showDelete = false },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "取消", onClick = { showDelete = false })
                Spacer(Modifier.width(12.dp))
                ActionText(
                    text = "删除",
                    onClick = {
                        showDelete = false
                        vm.deleteExercise(exerciseId) { onBack() }
                    },
                )
            }
        }
    }
}

/**
 * 「这串数字按什么曲线算的」。
 *
 * 只写一句「个人校准 3 个动作」看不出影响，所以直接列几个次数档上
 * 「群体表」和「你的曲线」各占多少 1RM。这层关系是反直觉的：
 * γ > 1 时同一次数占的比例更小，于是同一组重量估出的 1RM 反而更高——
 * 不画出来，用户只会看到 PR 莫名其妙变大。
 */
@Composable
private fun CurveExplain(
    hint: com.fgym.data.CurveHint?,
    fallbackPattern: com.fgym.data.LiftPattern,
) {
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val pattern = hint?.pattern ?: fallbackPattern
    val fallback = if (pattern == com.fgym.data.LiftPattern.UNKNOWN) {
        "通用公式（七公式融合）"
    } else {
        "${pattern.label} rep-max 曲线"
    }
    Text(
        text = "换算依据：" + (hint?.text ?: fallback),
        style = MiuixTheme.textStyles.footnote1,
        color = muted,
    )

    val calibration = hint?.calibration
    if (calibration == null) {
        // 没数据时说清「样本不够」的条件，否则看着像功能没生效。
        // hint 为 null 只是还没查完，此时不提示，否则首帧会闪过一句误导的话
        if (hint != null && pattern != com.fgym.data.LiftPattern.UNKNOWN) {
            Text(
                text = "继续记录：这个动作练出两个相差 3 次以上的次数档后，" +
                    "会自动换成按你的历史校准的曲线",
                style = MiuixTheme.textStyles.footnote1,
                color = muted,
            )
        }
        return
    }

    val steeper = calibration.gamma >= 1f
    Spacer(Modifier.height(8.dp))
    Text(
        text = "你的曲线比群体均值掉得" + (if (steeper) "快" else "慢") +
            "，同一组重量会估出更" + (if (steeper) "高" else "低") + "的 1RM",
        style = MiuixTheme.textStyles.footnote1,
        color = muted,
    )
    Spacer(Modifier.height(6.dp))
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "次数",
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote1,
            color = muted,
        )
        Text(
            text = "群体",
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote1,
            color = muted,
        )
        Text(
            text = "你的",
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.footnote1,
            color = muted,
        )
    }
    // 3 / 5 / 8 / 12 覆盖低中高三个区间，也正好是一般人组间安排会碰到的档
    listOf(3, 5, 8, 12).forEach { reps ->
        val base = pattern.fractionAt(reps) ?: return@forEach
        val mine = calibration.fractionAt(reps) ?: return@forEach
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$reps 次",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.paragraph,
            )
            Text(
                text = "${(base * 100).roundToInt()}%",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.paragraph,
                color = muted,
            )
            Text(
                text = "${(mine * 100).roundToInt()}%",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.paragraph,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        text = "百分比 = 做这么多次时能举起的重量占 1RM 的比例",
        style = MiuixTheme.textStyles.footnote1,
        color = muted,
    )
}
