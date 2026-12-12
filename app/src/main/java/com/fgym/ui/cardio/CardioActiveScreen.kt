package com.fgym.ui.cardio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fgym.data.CardioControl
import com.fgym.data.CardioControls
import com.fgym.data.CardioType
import com.fgym.ui.components.ActionText
import com.fgym.ui.components.AppDialog
import com.fgym.ui.components.NumberStepper
import com.fgym.ui.components.cardInsetColor
import com.fgym.ui.rememberAppContainer
import com.fgym.ui.theme.Motion
import com.fgym.util.CardioClock
import com.fgym.util.Clock
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import com.fgym.ui.components.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.fgym.ui.components.GlassButton

/**
 * 计时页。
 *
 * 秒表不靠「每秒 +1」累加，而是每次都用 `现在 - 开始时刻 - 暂停累计` 现算：
 * 计时器在后台被降频、甚至进程被杀重进，数字都是对的。
 *
 * 直接按返回不会中断计时 —— 状态在 [CardioClock] 里，列表页会显示「进行中」。
 * 想丢弃这一段，走「完成」弹窗里的「放弃这次」。
 */
@Composable
fun CardioActiveScreen(
    initialType: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val container = rememberAppContainer()
    val vm: CardioViewModel = viewModel(factory = CardioViewModel.factory(container))
    val context = LocalContext.current

    var active by remember { mutableStateOf(CardioClock.read(context)) }
    // 器械参数跟着秒表一起落盘：切后台、锁屏再回来，坡度和速度都还在
    var settings by remember { mutableStateOf("") }
    var showTypePicker by remember { mutableStateOf(false) }
    var showFinish by remember { mutableStateOf(false) }
    // 打开「完成」弹窗时是否正在计时：填距离、写备注的这几十秒不该算进训练时长。
    // 关掉弹窗（继续练）时按这个标志恢复。
    var resumeAfterFinish by remember { mutableStateOf(false) }
    // 写库失败的提示。之前失败是完全静默的：弹窗关了、秒表停着，
    // 用户以为已保存，实际什么都没写进去。
    var saveError by remember { mutableStateOf<String?>(null) }

    // 首次进入：没有进行中的就按传入的类型开一段，并铺上该类型的默认参数
    LaunchedEffect(Unit) {
        if (CardioClock.read(context) == null) {
            val startType = CardioType.from(initialType ?: CardioType.RUN.key)
            val defaults = CardioControls.defaults(startType)
            CardioClock.start(
                context,
                startType.key,
                settings = CardioControls.encode(defaults),
            )
            // t=0 记一个初始点，曲线才有起点（否则只画出调整后的几段）
            CardioClock.appendCurvePoint(context, 0L, defaults, CardioControls.encode(defaults))
        }
        active = CardioClock.read(context)
        // 老版本开始的一段没有 settings：展示时用默认值，但不在这里回写。
        // 用户一次都没动过的话，这条记录就该是空的。
        settings = active?.settings.orEmpty()
    }

    // 500ms 一次就够秒表显示到秒（原来的 250ms 是每帧重组两次，纯浪费）。
    // 关键是套 repeatOnLifecycle：App 退到后台时整条循环挂起，不再 2~4Hz 空转；
    // 回到前台的第一帧立刻写一次 now，时间不会落后。
    var now by remember { mutableStateOf(Clock.realNow()) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(
            androidx.lifecycle.Lifecycle.State.STARTED
        ) {
            while (isActive) {
                now = Clock.realNow()
                delay(500)
            }
        }
    }

    val current = active
    val type = CardioType.from(current?.type)
    val elapsedMs = current?.elapsedMs(now) ?: 0L
    val running = current?.running ?: true

    // 改一个参数就把整份 JSON 重写回去：参数最多两项，没必要做增量合并。
    fun updateControl(control: CardioControl, value: Float) {
        val next = CardioControls.decode(settings)
            .ifEmpty { CardioControls.defaults(type) }
            .toMutableMap()
        next[control.key] = value.coerceIn(control.min, control.max)
        val json = CardioControls.encode(next)
        // 记下这次调整发生的时刻与当时的全部参数，保存后能画成随时间曲线
        CardioClock.appendCurvePoint(context, elapsedMs, next, json)
        settings = json
        active = CardioClock.read(context)
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = type.label,
                subtitle = if (running) "正在计时" else "已暂停",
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
                    ActionText(text = "换类型", onClick = { showTypePicker = true })
                    Spacer(Modifier.width(8.dp))
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 上下各留一份弹性空间，让秒表落在视觉中心偏上，
            // 而不是挤在顶部、下面空掉半屏
            Spacer(Modifier.weight(0.6f))

            // 秒表本体
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = formatClock(elapsedMs),
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Light,
                        // 暂停时压暗：不用文字提示也能一眼看出表停了
                        color = if (running) {
                            MiuixTheme.colorScheme.onSurface
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = current?.let {
                            "${formatCardioDay(it.startedAt)} ${formatCardioTime(it.startedAt)} 开始"
                        } ?: "准备开始",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    GlassButton(
                        onClick = {
                            if (running) {
                                CardioClock.pause(context)
                            } else {
                                CardioClock.resume(context)
                            }
                            active = CardioClock.read(context)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        // 暂停/继续原来是图标和文字同时瞬切。做成缩放淡入淡出：
                        // 进场略带回弹（snappy），退场用加速曲线干脆走掉，
                        // 两者叠加时不会短暂出现「两个图标都在」的重影。
                        AnimatedContent(
                            targetState = running,
                            transitionSpec = {
                                (
                                    fadeIn(Motion.standard(Motion.DURATION_FAST)) +
                                        scaleIn(
                                            initialScale = 0.8f,
                                            animationSpec = Motion.snappy(),
                                        )
                                ) togetherWith (
                                    fadeOut(Motion.accelerate(Motion.DURATION_INSTANT)) +
                                        scaleOut(Motion.standard(Motion.DURATION_FAST))
                                )
                            },
                            label = "cardioPlayPause",
                        ) { isRunning ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isRunning) {
                                        Icons.Filled.Pause
                                    } else {
                                        Icons.Filled.PlayArrow
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (isRunning) "  暂停" else "  继续",
                                    style = MiuixTheme.textStyles.button,
                                )
                            }
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    GlassButton(
                        onClick = {
                            // 先暂停再开弹窗：弹窗里显示多少，保存的就是多少。
                            // 否则用户在弹窗里填 30 秒距离，这 30 秒会一起算进时长——
                            // 他以为练了 12:34，存进去的却是 13:04。
                            resumeAfterFinish = CardioClock.read(context)?.running == true
                            if (resumeAfterFinish) CardioClock.pause(context)
                            active = CardioClock.read(context)
                            showFinish = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("完成", style = MiuixTheme.textStyles.button)
                    }
                }
            }

            // 器械参数：跑步机是坡度 + 速度，骑行是阻力 + 速度，其余一项。
            // 没有参数的类型不画这张卡（保持原来的留白节奏）
            if (type.controls.isNotEmpty()) {
                val values = CardioControls.decode(settings)
                    .ifEmpty { CardioControls.defaults(type) }
                Spacer(Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "器械参数",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        type.controls.forEach { control ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = control.label,
                                    style = MiuixTheme.textStyles.paragraph,
                                    modifier = Modifier.weight(1f),
                                )
                                NumberStepper(
                                    value = values[control.key] ?: control.initial,
                                    onValueChange = { updateControl(control, it) },
                                    step = control.step,
                                    unit = control.unit,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Control))
                    .background(cardInsetColor(0.05f))
                    .padding(12.dp),
            ) {
                Text(
                    text = "可以直接返回：切到后台、锁屏、甚至关掉 App 都会继续计时，" +
                        "回来时数字按真实流逝的时间算。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            Spacer(Modifier.weight(1f))
        }
    }

    if (showTypePicker) {
        AppDialog(
            title = "换一个类型",
            summary = "已经计的时间不会重置",
            onDismissRequest = { showTypePicker = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                CardioType.entries.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        row.forEach { item ->
                            TypeChip(
                                text = item.label,
                                selected = item == type,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    // 换类型后旧参数（坡度/阻力）没有意义，
                                    // 整份换成新类型的默认值，免得列表里显示出错误的组合
                                    val nextSettings = CardioControls.encode(
                                        CardioControls.defaults(item)
                                    )
                                    CardioClock.setType(context, item.key)
                                    CardioClock.setSettings(context, nextSettings)
                                    settings = nextSettings
                                    active = CardioClock.read(context)
                                    showTypePicker = false
                                },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    if (showFinish && current != null) {
        FinishDialog(
            type = type,
            elapsedMs = elapsedMs,
            onDismiss = {
                // 「继续练」：把刚才为了填表而按下的暂停恢复回去
                if (resumeAfterFinish) CardioClock.resume(context)
                resumeAfterFinish = false
                active = CardioClock.read(context)
                showFinish = false
            },
            onDiscard = {
                // 放弃要二次确认：这是唯一会丢数据的出口
                showFinish = false
                resumeAfterFinish = false
                CardioClock.clear(context)
                active = null
                onSaved()
            },
            onSave = { distanceKm, note ->
                showFinish = false
                // 这里先不清 resumeAfterFinish：保存失败时还得靠它把秒表恢复回来。
                // 用一个局部量带进回调，避免闭包读到后来被改掉的值。
                val shouldResume = resumeAfterFinish
                vm.save(
                    type = type,
                    startedAt = current.startedAt,
                    durationMs = elapsedMs,
                    distanceKm = distanceKm,
                    note = note,
                    manual = false,
                    // 没动过参数时 settings 可能是空串，保存后列表也不显示摘要
                    settings = settings,
                    curve = current.curve,
                    onDone = {
                        // 保存成功才清状态
                        resumeAfterFinish = false
                        CardioClock.clear(context)
                        onSaved()
                    },
                    // 失败：恢复计时（刚才为了填表按了暂停），并告诉用户没存上。
                    // 早先失败是完全静默的——弹窗关了、秒表停着，用户以为存上了。
                    onError = { message ->
                        if (shouldResume) CardioClock.resume(context)
                        resumeAfterFinish = false
                        active = CardioClock.read(context)
                        saveError = message
                    },
                )
            },
        )
    }

    // 写库失败提示：不留这条，用户会以为已经存上了
    saveError?.let { message ->
        AppDialog(
            title = "没保存成功",
            summary = message,
            onDismissRequest = { saveError = null },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "好", onClick = { saveError = null })
            }
        }
    }
}

@Composable
private fun FinishDialog(
    type: CardioType,
    elapsedMs: Long,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
    onSave: (Float, String) -> Unit,
) {
    var distanceKm by remember { mutableStateOf(0f) }
    var note by remember { mutableStateOf("") }
    var confirmDiscard by remember { mutableStateOf(false) }

    AppDialog(
        title = "完成这次${type.label}",
        summary = "时长 ${formatClock(elapsedMs)} · 距离可以现在填，也可以留空",
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "距离",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(6.dp))
            NumberStepper(
                value = distanceKm,
                onValueChange = {
                    distanceKm = (Math.round(it * 10f) / 10f).coerceIn(0f, 999f)
                },
                step = 0.5f,
                unit = " km",
            )

            Spacer(Modifier.height(12.dp))
            TextField(
                value = note,
                onValueChange = { if (it.length <= 60) note = it },
                label = "备注（可选）",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )

            Spacer(Modifier.height(18.dp))
            if (confirmDiscard) {
                Text(
                    text = "这次不计入记录，确认丢弃？",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    GlassButton(onClick = { confirmDiscard = false }) {
                        Text("再想想", style = MiuixTheme.textStyles.button)
                    }
                    Spacer(Modifier.width(12.dp))
                    GlassButton(onClick = onDiscard) {
                        Text("丢弃", style = MiuixTheme.textStyles.button)
                    }
                }
            } else {
                // 「放弃这次」单独一行靠左：它和两个主按钮挤在一行时，
                // 窄屏 / 大字体下最后那个「保存」会被压成竖排的两行字
                // （截图里就是这样，还被面板右缘裁掉一半）。
                ActionText(text = "放弃这次", onClick = { confirmDiscard = true })
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("继续练", style = MiuixTheme.textStyles.button)
                    }
                    GlassButton(
                        onClick = { onSave(distanceKm, note) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("保存", style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }
}
