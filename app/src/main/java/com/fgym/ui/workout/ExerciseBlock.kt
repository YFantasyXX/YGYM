package com.fgym.ui.workout

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fgym.data.Progression
import com.fgym.data.ProgressionMode
import com.fgym.data.RepRange
import com.fgym.data.db.SessionExerciseWithSets
import com.fgym.data.db.SetLog
import com.fgym.ui.components.pressScale
import com.fgym.ui.components.ActionText
import com.fgym.ui.components.AppDialog
import com.fgym.ui.components.NumberStepper
import com.fgym.ui.theme.Motion
import com.fgym.ui.theme.Radius
import kotlin.math.roundToInt
import com.fgym.ui.components.Card
import com.fgym.util.formatWeight
import com.fgym.util.formatOneDecimal
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 训练页的单个动作卡片：标题行（完成数 / 收纳 / 移除）+ 组列表。
 * 收纳后只留标题行，方便在一屏里拖动排序。
 */
@Composable
internal fun ExerciseBlock(
    item: SessionExerciseWithSets,
    lastSets: List<SetLog>,
    unitLabel: String,
    /** 最近一次体重：自重动作的容量按它折算，null = 还没记过 */
    bodyweightKg: Float? = null,
    collapsed: Boolean = false,
    onToggleCollapse: () -> Unit = {},
    /** 超级组编号，非空时在标题行显示标记 */
    supersetGroup: Int? = null,
    /** 最后一个动作没有「下一个」，不能组超级组 */
    canSupersetWithNext: Boolean = true,
    modifier: Modifier = Modifier,
    /**
     * 标题行左侧的把手（拖动排序）。
     *
     * 它是**零宽**放置的：画进卡片左边的留白里，不占布局宽度。
     * 以前把手是卡片外面的一列 40dp，卡片被整体挤到右边 ——
     * 左边 44dp、右边 4dp，整屏卡片看着就是斜的（vc184 修）。
     */
    headerLeading: @Composable (() -> Unit)? = null,
    onUpdateSet: (SetLog, Float, Int) -> Unit,
    onUpdateRpe: (SetLog, Float?) -> Unit,
    onToggleSet: (SetLog) -> Unit,
    onAddSet: () -> Unit,
    onRemoveExercise: () -> Unit,
    onDeleteSet: (SetLog) -> Unit,
    onTogglePr: (SetLog) -> Unit,
    onCopyPreviousSet: () -> Unit = {},
    /** 打开这个动作的历史记录（训练中参考重量次数） */
    onOpenHistory: () -> Unit = {},
    onReplaceExercise: () -> Unit = {},
    onToggleSuperset: () -> Unit = {},
    onOpenPlateCalculator: () -> Unit = {},
    /** 模板里的进阶策略；关闭时不显示建议 */
    progressionMode: ProgressionMode = ProgressionMode.OFF,
    onApplyProgression: (Float, Int) -> Unit = { _, _ -> },
    /** 主组 id → 递减段（没有段的组查不到，按空处理） */
    segments: Map<Long, List<com.fgym.data.db.SetSegment>> = emptyMap(),
    onAddSegment: (SetLog) -> Unit = {},
    onUpdateSegment: (com.fgym.data.db.SetSegment, Float, Int) -> Unit = { _, _, _ -> },
    onDeleteSegment: (com.fgym.data.db.SetSegment) -> Unit = {},
    onToggleWarmup: (SetLog) -> Unit = {},
) {
    val completed = item.sets.count { it.completed }
    // 自重动作的重量栏是「额外负重」：0 就是纯徒手，显示成「自重×10」而不是「0×10」
    val isBodyweight = com.fgym.data.Load.isBodyweight(item.exercise.equipment)
    val lastSummary = if (lastSets.isNotEmpty()) {
        "上次 " + lastSets.take(3).joinToString(" / ") { s ->
            if (isBodyweight) {
                if (s.weightKg > 0f) "+${formatWeight(s.weightKg)}×${s.reps}" else "自重×${s.reps}"
            } else {
                "${s.weightKg.toInt()}×${s.reps}"
            }
        }
    } else ""
    // 动作级操作收进一个菜单：标题行原来挤了收纳 + 删除两个按钮，
    // 再加替换/超级组就放不下了，而且删除放这么显眼也容易误触。
    var showMenu by remember { mutableStateOf(false) }

    // 进阶建议：纯计算，输入是上次训练的工作组 + 目标区间 + 策略。
    // 规则在 Progression 里，这里只负责展示与「应用」。
    val range = remember(item.sessionExercise) {
        item.sessionExercise.let { s ->
            s.plannedRepsMin?.let { min -> s.plannedRepsMax?.let { max -> RepRange(min, max) } }
        } ?: RepRange.parseOrDefault(item.sessionExercise.plannedReps)
    }
    val suggestion = remember(lastSets, progressionMode, range, item.sets) {
        Progression.suggest(
            mode = progressionMode,
            lastWeight = item.sets.firstOrNull()?.weightKg ?: 0f,
            range = range,
            lastSets = lastSets,
            category = item.exercise.category,
            equipment = item.exercise.equipment,
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            // 和其他页面的卡片用同一条留白：以前这里写 4dp，卡片几乎贴着屏幕边。
            // 垂直 8dp = Spacing.ItemGap，卡片之间有了描边之后 6dp 会显得黏在一起
            .padding(horizontal = com.fgym.ui.theme.Spacing.Gutter, vertical = 8.dp),
    ) {
        // 内缩必须等于「卡片圆角 - 内层圆角」（28 - 12 = 16），否则同心规则破了，
        // 卡片四角会看着不均匀
        Column(modifier = Modifier.padding(com.fgym.ui.theme.Spacing.CardPadding)) {
            // ---- 动作标题行 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (headerLeading != null) {
                            // 零宽：画在卡片左侧留白里，标题和下面的列仍然左对齐
                            Box(
                                modifier = Modifier.layout { measurable, constraints ->
                                    val p = measurable.measure(constraints)
                                    layout(0, p.height) { p.place(-24.dp.roundToPx(), 0) }
                                },
                            ) { headerLeading() }
                        }
                        Text(
                            text = item.exercise.name,
                            fontSize = 17.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (supersetGroup != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "超级组",
                                fontSize = 10.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = com.fgym.ui.theme.LocalAccents.current.onActionFill,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(com.fgym.ui.theme.LocalAccents.current.actionFill)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        // 整张卡片都是热身组时才在标题上标一下；
                        // 只热身了一两组的话，标识留在各自的行上就够了
                        if (item.sets.isNotEmpty() && item.sets.all { it.isWarmup }) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "热身",
                                fontSize = 10.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = com.fgym.ui.theme.LocalAccents.current.onWarmup,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(com.fgym.ui.theme.LocalAccents.current.warmup)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    // 副标题后面挂一个「历史」小标签：训练中想知道上次练了多少，
                    // 不用退出去翻历史页。收起状态下不显示，保持一行的高度。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (collapsed) {
                                "${item.sets.size} 组 · 已完成 $completed 组"
                            } else buildString {
                                append(item.exercise.category)
                                if (item.exercise.equipment.isNotEmpty()) {
                                    append(" · ")
                                    append(item.exercise.equipment)
                                }
                                // 模板设定的目标次数，如「目标 8-12」
                                val planned = item.sessionExercise.plannedReps
                                if (!planned.isNullOrBlank()) {
                                    append(" · 目标 ")
                                    append(planned)
                                }
                                if (lastSummary.isNotEmpty()) {
                                    append(" · ")
                                    append(lastSummary)
                                } else {
                                    append(" · 首次训练")
                                }
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!collapsed) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "历史",
                                fontSize = 11.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(MiuixTheme.colorScheme.primaryContainer)
                                    // 按下时轻微缩小：这是训练中最高频的可点区域，
                                    // 没有反馈的话每次都要低头确认有没有点到
                                    .pressScale(pressedScale = 0.9f)
                                    .clickable(onClick = onOpenHistory)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                val allDone = item.sets.isNotEmpty() && completed == item.sets.size
                // 组行本身的底色已经在 180ms 里过渡，这颗胶囊如果还是瞬切，
                // 会出现「行在慢慢变蓝、胶囊啪一下变蓝」的错位
                val countPillColor by androidx.compose.animation.animateColorAsState(
                    targetValue = if (allDone) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        // 和卡片同色的话这颗胶囊是隐形的（以前就是这样）
                        MiuixTheme.colorScheme.surfaceContainerHigh
                    },
                    animationSpec = com.fgym.ui.theme.Motion.color(),
                    label = "exerciseCountPill",
                )
                val countPillText by androidx.compose.animation.animateColorAsState(
                    targetValue = if (allDone) {
                        com.fgym.ui.theme.LocalAccents.current.onActionFill
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    animationSpec = com.fgym.ui.theme.Motion.color(),
                    label = "exerciseCountText",
                )
                Text(
                    text = "$completed/${item.sets.size}",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = countPillText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(countPillColor)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(6.dp))
                // 收纳/展开组数
                // 箭头原来在 ExpandMore/ExpandLess 两个图标间瞬切，折叠一整块
                // 组行时视觉上就是「啪」一下。改成同一个箭头旋转 180°，
                // 用 snappy 弹簧：收尾有一点点软，但不会晃。
                val arrowRotation by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (collapsed) 0f else 180f,
                    animationSpec = com.fgym.ui.theme.Motion.snappy(),
                    label = "collapseArrow",
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        // 按下时轻微缩小：折叠按钮很小，只靠水波纹几乎察觉不到
                        .pressScale(pressedScale = 0.85f)
                        .clickable(onClick = onToggleCollapse),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = if (collapsed) "展开组数" else "收纳组数",
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = arrowRotation },
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        .clickable { showMenu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "更多操作",
                        modifier = Modifier.size(16.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (collapsed) return@Column

            // ---- 进阶建议 ----
            // 放在标题下面而不是弹窗：训练时要的是「一眼看到该上多少」，
            // 点一下就能把建议填进所有未完成的组。
            if (suggestion != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                        .background(MiuixTheme.colorScheme.primaryContainer)
                        .clickable {
                            onApplyProgression(suggestion.weightKg, suggestion.reps)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append("进阶 ")
                                // 自重动作显示「自重 × n」，加了负重才显示 +X kg
                                if (isBodyweight) {
                                    if (suggestion.weightKg > 0f) {
                                        append("+").append(formatWeight(suggestion.weightKg)).append(" kg")
                                    } else {
                                        append("自重")
                                    }
                                } else {
                                    append(formatWeight(suggestion.weightKg)).append(" kg")
                                }
                                append(" × ")
                                append(suggestion.reps)
                                if (suggestion.addedWeight) append("  ↑")
                            },
                            fontSize = 13.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                        Text(
                            text = suggestion.reason,
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "应用",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            top.yukonga.miuix.kmp.basic.HorizontalDivider(
                color = MiuixTheme.colorScheme.dividerLine,
            )
            Spacer(Modifier.height(4.dp))
            // 表头（与下方组行的布局对齐）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "组",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(46.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    // 自重动作填的是额外负重，标签要说清楚，否则会被当成总重量
                    text = if (isBodyweight) "负重($unitLabel)" else "重量($unitLabel)",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "次数",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(44.dp))
            }
            // 自重动作的容量靠体重折算，没记过体重时容量会是 0：
            // 不说清楚的话，用户只会看到"练了但容量不动"。
            // 延迟 1.5 秒再显示：体重是异步读出来的，首帧还是 null，
            // 立刻显示会在每次进训练页闪一下
            var showBodyweightHint by remember { mutableStateOf(false) }
            LaunchedEffect(isBodyweight, bodyweightKg) {
                showBodyweightHint = false
                if (isBodyweight && bodyweightKg == null) {
                    kotlinx.coroutines.delay(1500)
                    showBodyweightHint = true
                }
            }
            if (showBodyweightHint) {
                Text(
                    text = "自重的容量按体重折算，先去首页记一次体重",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            item.sets.sortedBy { it.setNumber }.forEach { set ->
                val drops = segments[set.id].orEmpty().sortedBy { it.seq }
                SetRow(
                    set = set,
                    segmentCount = drops.size,
                    onUpdateSet = onUpdateSet,
                    onUpdateRpe = onUpdateRpe,
                    onToggleSet = onToggleSet,
                    onDeleteSet = onDeleteSet,
                    onTogglePr = onTogglePr,
                    onToggleWarmup = onToggleWarmup,
                    onAddSegment = { onAddSegment(set) },
                )
                // 递减段紧贴主行下面：矮一档、缩进、没有勾选框，
                // 视觉上就是「这一组里的第二、第三段」，而不是新的一组
                drops.forEach { segment ->
                    DropSetRow(
                        setNumber = set.setNumber,
                        segment = segment,
                        onUpdate = onUpdateSegment,
                        onDelete = onDeleteSegment,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionText(text = "+ 添加一组", onClick = onAddSet)
                Spacer(Modifier.width(4.dp))
                // 复制上一组：最省手指的一个操作。
                // 同重量做组时，重量本来就已经填好了，真正要改的是次数。
                ActionText(text = "复制上一组", onClick = onCopyPreviousSet)
            }
        }
    }

    if (showMenu) {
        AppDialog(
            title = item.exercise.name,
            onDismissRequest = { showMenu = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                MenuItem("替换动作", "换成同类动作，已完成的组保留") {
                    showMenu = false
                    onReplaceExercise()
                }
                MenuItem("杠铃片计算器", "按当前重量反推每边挂什么片") {
                    showMenu = false
                    onOpenPlateCalculator()
                }
                if (supersetGroup != null) {
                    MenuItem("退出超级组", "恢复成单独做完再休息") {
                        showMenu = false
                        onToggleSuperset()
                    }
                } else if (canSupersetWithNext) {
                    MenuItem("和下一个组成超级组", "两个动作交替做，组末才休息") {
                        showMenu = false
                        onToggleSuperset()
                    }
                }
                MenuItem(
                    text = "移除动作",
                    hint = "本次训练的组记录会一起删除",
                    danger = true,
                ) {
                    showMenu = false
                    onRemoveExercise()
                }
            }
        }
    }
}

/** 动作菜单里的一行 */
@Composable
private fun MenuItem(
    text: String,
    hint: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    // 玻璃面板上没有卡片边缘可以「抓」，按下如果只靠水波纹，整行看不出被按到。
    // 缩一下 + 圆角底色：和 OptionPickerDialog 里的选项行是同一套反馈。
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlight by animateColorAsState(
        targetValue = if (pressed) {
            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        } else {
            Color.Transparent
        },
        animationSpec = com.fgym.ui.theme.Motion.color(com.fgym.ui.theme.Motion.DURATION_INSTANT),
        label = "menuItemHighlight",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(pressedScale = 0.985f)
            .clip(RoundedCornerShape(Radius.Control))
            .background(highlight)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.main,
            color = if (danger) {
                MiuixTheme.colorScheme.error
            } else {
                MiuixTheme.colorScheme.onSurface
            },
        )
        Text(
            text = hint,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 重量显示：整数不带小数点 */



@Composable
private fun SetRow(
    set: SetLog,
    /** 已经有几段递减：>0 时在组号旁点一个小标记，滑开按钮也会变 */
    segmentCount: Int = 0,
    onUpdateSet: (SetLog, Float, Int) -> Unit,
    onUpdateRpe: (SetLog, Float?) -> Unit,
    onToggleSet: (SetLog) -> Unit,
    onDeleteSet: (SetLog) -> Unit,
    onTogglePr: (SetLog) -> Unit,
    onToggleWarmup: (SetLog) -> Unit = {},
    onAddSegment: () -> Unit = {},
) {
    var weight by remember(set.id) { mutableStateOf(set.weightKg) }
    var reps by remember(set.id) { mutableStateOf(set.reps) }
    var showRpeDialog by remember(set.id) { mutableStateOf(false) }
    LaunchedEffect(weight, reps) {
        if (weight != set.weightKg || reps != set.reps) {
            onUpdateSet(set, weight, reps)
        }
    }
    // 反向同步：程序也可能改这一组（复制上一组 / 应用进阶建议）。
    // 判据是「本地值等于上次看到的库值」——说明本地没有还没写回去的改动，
    // 这时候库值变了就是程序改的，可以安全覆盖；
    // 否则会出现在输入过程中被写库回包打回原值的问题。
    var lastDbWeight by remember(set.id) { mutableStateOf(set.weightKg) }
    var lastDbReps by remember(set.id) { mutableStateOf(set.reps) }
    LaunchedEffect(set.weightKg) {
        if (set.weightKg != lastDbWeight) {
            if (weight == lastDbWeight) weight = set.weightKg
            lastDbWeight = set.weightKg
        }
    }
    LaunchedEffect(set.reps) {
        if (set.reps != lastDbReps) {
            if (reps == lastDbReps) reps = set.reps
            lastDbReps = set.reps
        }
    }

    val completed = set.completed
    val accents = com.fgym.ui.theme.LocalAccents.current
    val prGold = accents.pr
    // 热身组用青色单独标出来：它不计容量、不进 PR 榜，
    // 如果和普通组长得一样，事后翻记录会以为那几组没算进统计是出了 bug。
    // 不能用 PR 的金色，否则两种特殊组在列表里长得一模一样。
    val warmupTint = accents.warmup
    // 底色**必须不透明**：这一行底下压着左滑露出的四个按钮，
    // 用 .copy(alpha = 0.13f) 直接铺色的话按钮会从行里透出来
    // （两端各露出一道蓝 / 青 / 金 / 红边，看着像行变透明了）。
    // 现在改成「调过的容器色」而不是把强调色 lerp 进卡片色——
    // 金兑白偏米、青兑白偏灰，混出来的底色发脏，而且深浅主题还得各调一次比例。
    val rowBase = MiuixTheme.colorScheme.surfaceContainer
    val background by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            set.isPr -> accents.prContainer
            set.isWarmup -> accents.warmupContainer
            completed -> MiuixTheme.colorScheme.primaryContainer
            else -> rowBase
        },
        animationSpec = com.fgym.ui.theme.Motion.color(),
        label = "setRowBackground",
    )
    val badgeColor by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            set.isPr -> prGold
            set.isWarmup -> warmupTint
            completed -> MiuixTheme.colorScheme.primary
            else -> MiuixTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = com.fgym.ui.theme.Motion.color(),
        label = "setBadge",
    )

    // 左滑露出「递减 / 热身 / PR / 删除」
    val density = LocalDensity.current
    // 44 + 50(RPE) + 50(热身) + 50(PR) + 46(删除) + 4*4 间距 + 6 右边距 = 266
    val maxSwipe = with(density) { 270.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    // 按组 id 记忆：LazyColumn 复用行槽位时，上一行没走完的回弹位移会带到下一行，
    // 表现是删掉一组之后，新顶上来的那组莫名其妙歪着
    var rawOffset by remember(set.id) { mutableStateOf(0f) }
    // 记录这次拖动开始时的位置：展开/收起用不同阈值。
    // 两者共用「滑过全宽的 1/3」时，展开状态（已滑出 270dp）要往回滑
    // 整整 180dp 才够得着阈值——手指得横穿半个屏幕，用户描述成「右滑很难」。
    var dragStartOffset by remember(set.id) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val animatedOffset by androidx.compose.animation.core.animateFloatAsState(
        targetValue = rawOffset,
        // 用滑开专用的 250ms，不是通用的换色 210ms：这段走 270dp，
        // 太短会像「啪」地弹开，看不清露出来的是哪几个按钮
        animationSpec = androidx.compose.animation.core.tween(com.fgym.ui.theme.Motion.DURATION_SWIPE),
        label = "setSwipeOffset",
    )

    // 底层按钮只在「整行已经滑到位、动画停稳」之后才可点。
    // 以前只要滑过 1/3，按钮露出一角就已经接得住点击：手指还在
    // 往回滑、抬手那一刻正好压在「删除/PR」上，就会莫名其妙删组。
    // 在 lambda 里读 State，不订阅组合，动画期间不会每帧重组。
    fun actionsReady(): Boolean =
        rawOffset <= -maxSwipe * 0.92f &&
            kotlin.math.abs(animatedOffset - rawOffset) <= 2f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            // 手势挂在整个组行上，而不是只挂在上层内容 Row 上。
            //
            // 之前挂在内容 Row：它滑开后向左移了 270dp，宽度还是 fillMaxWidth，
            // 于是只有卡片左边剩下的一小条能接住右滑手势；露出来的
            // 「递减/RPE/热身/PR/删除」那一排按钮区完全没有手势处理。
            // 用户想收回就得去够最左边，偏偏那里紧挨着「+」按钮，一滑就误触。
            //
            // 挂到外层 Box 后，整张卡片任意位置都能左右滑。
            // 底层按钮和上层步进器的 clickable 在 touchSlop 之内不消费事件，
            // 所以点按钮照常生效；手一旦滑出去才由这里接管。
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragStartOffset = rawOffset },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val next = rawOffset + dragAmount
                        val old = rawOffset
                        rawOffset = next.coerceIn(-maxSwipe, 0f)
                        // 刚滑过展开阈值时给一次轻震
                        if (old > -maxSwipe / 3f && rawOffset <= -maxSwipe / 3f) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragEnd = {
                        // 展开用「滑过 1/3」判定（避免误开），收起只要往回滑
                        // 56dp 就够——这是用户真正觉得「难」的地方：
                        // 之前共用阈值，展开后要滑 180dp 才能收回。
                        val startedExpanded = dragStartOffset < -maxSwipe / 3f
                        val collapseDistance = with(density) { 56.dp.toPx() }
                        rawOffset = if (startedExpanded) {
                            if (rawOffset >= dragStartOffset + collapseDistance) 0f else -maxSwipe
                        } else {
                            if (rawOffset < -maxSwipe / 3f) -maxSwipe else 0f
                        }
                    },
                    onDragCancel = { rawOffset = dragStartOffset },
                )
            }
            // 只裁形状不画底色：滑开后露出的那块要跟卡片同色，
            // 铺一层 surface 会在深色主题下露出一条比卡片更黑的底。
            // 圆角必须和组行底色用同一个值（Radius.Control）：两处不一致时，
            // 滑开过程中能看见上下两条边错开半个像素的「台阶」
            .clip(RoundedCornerShape(Radius.Control)),
    ) {
        // 底层：递减 + PR + 删除（被上层组行完全遮住，滑开才露出）
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 递减：在最左边，因为它是这一排里最常用的一个（降重量续做几乎每次都点），
            // 滑开幅度最小的时候先露出来的就是它
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                    .background(com.fgym.ui.theme.LocalAccents.current.actionFill)
                    .clickable {
                        if (!actionsReady()) return@clickable
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        rawOffset = 0f
                        onAddSegment()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    // 已经有一段了就写「再递减」：再点是继续往下加第三段
                    text = if (segmentCount > 0) "再减" else "递减",
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = com.fgym.ui.theme.LocalAccents.current.onActionFill,
                )
            }
            // RPE 放在滑层里而不是塞进组行：这一行已经被两个步进器占满，
            // 再加一个常驻控件会把「＋」挤到圆角外。滑开才出现也不影响训练节奏，
            // 想记录的人滑一次，不记录的人完全看不到。
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                    .background(MiuixTheme.colorScheme.surfaceContainerHighest)
                    .clickable {
                        if (!actionsReady()) return@clickable
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        rawOffset = 0f
                        showRpeDialog = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = set.rpe?.let { "RPE ${formatOneDecimal(it)}" } ?: "RPE",
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            // 热身：一组是不是热身，只有在练的时候才说得准（今天状态好，
            // 第一组只是试手；明天同样重量就是正式组），所以判断权放在组上，
            // 而不是像以前那样在模板里整行标成「热身动作」——那样同一个动作
            // 会占两行，还得分别设组数重量。
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                    .background(warmupTint)
                    .clickable {
                        if (!actionsReady()) return@clickable
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        rawOffset = 0f
                        onToggleWarmup(set)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (set.isWarmup) "取消热身" else "热身",
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = accents.onWarmup,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                    .background(prGold)
                    .clickable {
                        if (!actionsReady()) return@clickable
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        rawOffset = 0f
                        onTogglePr(set)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (set.isPr) "取消PR" else "PR",
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = accents.onPr,
                )
            }
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                    .background(MiuixTheme.colorScheme.error)
                    .clickable {
                        if (!actionsReady()) return@clickable
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        rawOffset = 0f
                        onDeleteSet(set)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "删除",
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onError,
                )
            }
        }

        // 上层：组行内容
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                // 组行圆角 = 12：卡片 28 - 卡片内缩 16 = 12，严格同心。
                // 以前这里是 16，比「同心值」大 4dp，行的四个角会微微顶出卡片弧线
                .clip(RoundedCornerShape(Radius.Control))
                .background(background)
                // 水平拖动仍由外层 Box 接管。这里只多管一件事：
                // 展开状态下点上层内容，只收起，不改数值也不穿透到下层按钮。
                // 在 Initial pass 吃掉事件，子控件的 clickable（Main pass）就收不到；
                // 外层 Box 在父节点 Initial pass 已经先看到同一事件，右滑收回不受影响。
                .pointerInput(set.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (rawOffset <= -maxSwipe / 3f) {
                            var released = false
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial)
                                    .changes.firstOrNull { it.id == down.id } ?: break
                                change.consume()
                                if (!change.pressed) {
                                    released = true
                                    break
                                }
                            }
                            if (released) rawOffset = 0f
                        }
                    }
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 组号 + 这一组做了多久。
            //
            // 用时叠在组号下面，而不是在右边单开一列：这一行里两个数字步进器
            // 各要 124dp（30 圆钮 + 58 数字 + 30 圆钮），再插一列 38dp 实测会把
            // 两个「＋」各挤掉近 20dp（被行的圆角裁掉）。
            // 竖着叠只多占 20dp 宽，行高仍由步进器决定，完成后也不会跳高度。
            Column(
                modifier = Modifier.width(46.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(badgeColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = set.setNumber.toString(),
                        fontSize = 11.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = when {
                            set.isPr -> accents.onPr
                            set.isWarmup -> accents.onWarmup
                            completed -> com.fgym.ui.theme.LocalAccents.current.onActionFill
                            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    )
                    // 记过 RPE 的组右上角点一个小点：不占额外宽度，
                    // 但翻记录时能一眼看出「这组有强度标记」。具体数值在滑层和历史页里看。
                    if (set.rpe != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(com.fgym.ui.theme.LocalAccents.current.actionFill)
                        )
                    }
                }
                // 「这一组做了多久」= 打勾时刻 − 上一次休息结束（见 SetClock）。
                // 没做的组、以及 v15 之前的老记录没有这个值，只留一个空行 ——
                // 不能整块不渲染，否则打勾那一刻组号会往上跳半个字高。
                // 热身组这一行改写「热身」：46dp 宽度只够放一处信息，
                // 而热身组的时长本来也没什么参考价值。
                Text(
                    text = if (set.isWarmup) {
                        "热身"
                    } else {
                        com.fgym.ui.components.formatSetDuration(set.durationMs).ifEmpty { " " }
                    },
                    fontSize = 10.sp,
                    fontWeight = if (set.isWarmup) {
                        androidx.compose.ui.text.font.FontWeight.SemiBold
                    } else {
                        androidx.compose.ui.text.font.FontWeight.Medium
                    },
                    color = if (set.isWarmup) {
                        warmupTint
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(6.dp))
            NumberStepper(
                value = weight,
                onValueChange = { weight = it },
                step = 2.5f,
                // 长按数字开刻度盘：0~250kg 摊在一圈上，每格 2.5
                dialMax = 250f,
                // 按组身份隔离输入态：勾选、增删组会让行槽位重排，
                // 不隔离的话「正在编辑」会跟着格子跑到别的组上
                rememberKey = set.id,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            NumberStepper(
                value = reps.toFloat(),
                onValueChange = { reps = it.toInt() },
                step = 1f,
                rememberKey = set.id,
                modifier = Modifier.weight(1f),
            )
            Checkbox(
                state = if (completed) {
                    androidx.compose.ui.state.ToggleableState.On
                } else {
                    androidx.compose.ui.state.ToggleableState.Off
                },
                onClick = { onToggleSet(set) },
            )
        }
    }

    if (showRpeDialog) {
        AppDialog(
            title = "第 ${set.setNumber} 组 RPE",
            summary = "主观用力程度：10 = 极限，8 = 还能再做 2 次左右。可不填。",
            onDismissRequest = { showRpeDialog = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val currentRpe = set.rpe
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // 6.0 ~ 10.0，0.5 一档；RPE 低于 6 对力量训练没有区分度，
                    // 列出来只会让弹窗变长
                    (12..20).map { it / 2f }.forEach { value ->
                        val selected = currentRpe != null &&
                            kotlin.math.abs(currentRpe - value) < 0.001f
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(38.dp)
                                .clip(RoundedCornerShape(Radius.Control))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.surfaceContainerHigh
                                )
                                .clickable {
                                    onUpdateRpe(set, value)
                                    showRpeDialog = false
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = formatOneDecimal(value),
                                fontSize = 13.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = if (selected) {
                                    com.fgym.ui.theme.LocalAccents.current.onActionFill
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (set.rpe != null) {
                        ActionText(
                            text = "清除",
                            onClick = {
                                onUpdateRpe(set, null)
                                showRpeDialog = false
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    ActionText(text = "取消", onClick = { showRpeDialog = false })
                }
            }
        }
    }
}

/**
 * 递减段：主组下面「降重量接着做」的那一段，比正常组矮一档。
 *
 * 没有勾选框 —— 完成状态挂在上面那个主组上，勾主组 = 整组（含所有段）做完，
 * 组数也只算一组。左滑露出删除，和主行同一套手势；删掉一段后面的段号会自动补上。
 */
@Composable
private fun DropSetRow(
    setNumber: Int,
    segment: com.fgym.data.db.SetSegment,
    onUpdate: (com.fgym.data.db.SetSegment, Float, Int) -> Unit,
    onDelete: (com.fgym.data.db.SetSegment) -> Unit,
) {
    var weight by remember(segment.id) { mutableStateOf(segment.weightKg) }
    var reps by remember(segment.id) { mutableStateOf(segment.reps) }
    LaunchedEffect(weight, reps) {
        if (weight != segment.weightKg || reps != segment.reps) onUpdate(segment, weight, reps)
    }
    // 反向同步：库里的值被程序改了（比如以后做「整组一起改重量」）时要跟得上，
    // 但本地有没写回去的改动时不能覆盖 —— 和 SetRow 同一套判据
    var lastDbWeight by remember(segment.id) { mutableStateOf(segment.weightKg) }
    var lastDbReps by remember(segment.id) { mutableStateOf(segment.reps) }
    LaunchedEffect(segment.weightKg) {
        if (segment.weightKg != lastDbWeight) {
            if (weight == lastDbWeight) weight = segment.weightKg
            lastDbWeight = segment.weightKg
        }
    }
    LaunchedEffect(segment.reps) {
        if (segment.reps != lastDbReps) {
            if (reps == lastDbReps) reps = segment.reps
            lastDbReps = segment.reps
        }
    }

    val density = LocalDensity.current
    // 只需露出一个「删除」，滑一点点就够
    val maxSwipe = with(density) { 56.dp.toPx() }
    var rawOffset by remember(segment.id) { mutableStateOf(0f) }
    val animatedOffset by androidx.compose.animation.core.animateFloatAsState(
        targetValue = rawOffset,
        animationSpec = androidx.compose.animation.core.tween(com.fgym.ui.theme.Motion.DURATION_COLOR),
        label = "dropSwipe",
    )
    // 和主组行同一条规则：动画没停稳之前，露出来的「删除」不接点击。
    fun actionsReady(): Boolean =
        rawOffset <= -maxSwipe * 0.92f &&
            kotlin.math.abs(animatedOffset - rawOffset) <= 2f
    val haptics = LocalHapticFeedback.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 缩进 + 上下留白只有主行的一半：一眼看出它挂在上面那一组，
            // 而不是又开了一组
            .padding(start = 12.dp)
            .padding(vertical = 1.dp)
            // 同上：不铺底色，滑开后直接露卡片本体。
            // 圆角比主组行小一号（10 < 12）：它又往里缩了 12dp、层级更低，
            // 用同样的圆角会显得和主行「平起平坐」
            .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Small)),
    ) {
        // 底层：删除
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .width(48.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Small))
                .background(MiuixTheme.colorScheme.error)
                .clickable {
                    if (!actionsReady()) return@clickable
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    rawOffset = 0f
                    onDelete(segment)
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "删除",
                fontSize = 11.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onError,
            )
        }

        // 上层：小一号的组行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Small))
                // 必须不透明：半透明会把底下的红色「删除」透出来，
                // 看起来像按钮漏了一角在行尾
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .pointerInput(segment.id) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            rawOffset = (rawOffset + dragAmount).coerceIn(-maxSwipe, 0f)
                        },
                        onDragEnd = {
                            rawOffset = if (rawOffset < -maxSwipe / 3f) -maxSwipe else 0f
                        },
                        onDragCancel = { rawOffset = 0f },
                    )
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 和主行同样的列宽：46dp 标号列 + 6 间隔 + 两个 1f + 26 勾选框位，
            // 少留一格的话两个数字会跟上面那一行错开
            Row(
                modifier = Modifier.width(46.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 一小截竖线：把「这一行挂在上面那一组」画出来
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(15.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.45f)),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "$setNumber${segment.label}",
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(6.dp))
            NumberStepper(
                value = weight,
                onValueChange = { weight = it },
                step = 2.5f,
                dialMax = 250f,
                rememberKey = segment.id,
                compact = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            NumberStepper(
                value = reps.toFloat(),
                onValueChange = { reps = it.toInt() },
                step = 1f,
                rememberKey = segment.id,
                compact = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(26.dp))
        }
    }
}
