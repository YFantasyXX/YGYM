package com.fgym.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fgym.data.WorkoutRepository
import com.fgym.ui.rememberAppContainer
import com.fgym.ui.theme.LocalCardRadius
import com.fgym.ui.theme.Motion
import com.fgym.ui.theme.Radius
import com.fgym.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 删除撤销中心。
 *
 * 删除是**立刻物理生效**的，这里只是把「怎么放回去」的闭包留在内存里几秒。
 * 不做软删除表：误删窗口只有几秒，而软删除的行会一直躺在库里，
 * 统计、导出、备份都得额外过滤，漏一处就是口径错。
 *
 * 放在 App 根层是因为删整场训练后会立刻返回上一页——提示条得跟着用户走，
 * 不能跟着那个已经被销毁的页面一起消失。
 */
object UndoCenter {

    class Pending(
        val token: Long,
        val message: String,
        val undo: suspend (WorkoutRepository) -> Unit,
    )

    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    fun offer(message: String, undo: suspend (WorkoutRepository) -> Unit) {
        _pending.value = Pending(System.nanoTime(), message, undo)
    }

    fun clear(token: Long) {
        if (_pending.value?.token == token) _pending.value = null
    }
}

/** 撤销条在屏幕上停留多久；够看清一句话并点到「撤销」，又不至于挡住操作 */
private const val UNDO_WINDOW_MS = 6000L

/**
 * 休息倒计时条当前占用的底部空间（离屏底距离 + 卡片高 + 间隙）。
 *
 * 撤销条和休息条是两个独立的浮层：前者在根层（跨页面），后者在训练页内部。
 * 它们都贴在屏幕底部，如果不共享这一个数，删组时休息还在跑，
 * 两条就会叠在一起 / 上下错位——用户看到的就是「撤销和倒计时没对齐」。
 * 由 RestBarHost 写入，UndoBarHost 读取并把自己顶到它上方。
 */
object BottomOverlays {
    private val _restBarSpace = MutableStateFlow(0.dp)
    val restBarSpace: StateFlow<Dp> = _restBarSpace.asStateFlow()

    fun setRestBarSpace(space: Dp) {
        if (_restBarSpace.value != space) _restBarSpace.value = space
    }

    /**
     * 休息条把**实测高度**报上来（含卡片外层上下留白）。
     *
     * 以前这里靠一个手算常量 88dp，但卡片内容一改（字号、内边距、加一行字）
     * 常量就和实际脱节，撤销条会悬在半空或者压住卡片。实测之后自动跟随，
     * 不用再猜。
     */
    fun reportRestBarHeight(height: Dp) {
        if (height <= 0.dp) return
        setRestBarSpace(height + RestBarGap)
    }
}

/** 撤销条和休息条之间留的视觉间隙 */
val RestBarGap = 8.dp

/**
 * 兜底占位：休息条还没完成第一次测量时（首帧）用它。
 * 实测值一到就会被覆盖，所以这个数只要「大致合理」即可，不需要精确。
 * ≈ 卡片 48dp + 外层上下留白 16dp + 间隙 8dp
 */
val REST_BAR_SPACE = 72.dp

/**
 * 全局统一的「离屏幕底距离」——给手势横条留位。
 *
 * 所有页面的 contentPadding、所有贴底浮层（撤销条 / 休息条 / 底栏）都用它。
 * 以前各页散落 24dp 和 16dp 两种写法，导致不同页面底部留白不齐、
 * 浮层叠上去时对不上。改这一处即可全局生效。
 */
val BottomOverlayInset = 24.dp

/**
 * 根层的撤销条。
 *
 * 位置在底栏上方：底栏高 64 + 手势条留白，再抬 12dp。
 * 不走玻璃，纯实色卡片——它出现时用户正在看「刚才删了什么」，
 * 背景虚化反而会让文字读起来更费劲。
 */
@Composable
fun UndoBarHost(modifier: Modifier = Modifier, baseBottom: Dp = BottomOverlayInset) {
    val pending by UndoCenter.pending.collectAsStateWithLifecycle()
    // 休息条正在跑时，把自己顶到它上方；两个浮层共用同一条底边和水平边距
    val restSpace by BottomOverlays.restBarSpace.collectAsStateWithLifecycle()
    val container = rememberAppContainer()
    val scope = rememberCoroutineScope()
    // 退场动画期间 pending 已经是 null，内容还得留着，否则会先变空白再滑走
    var lastMessage by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(pending?.token) {
        val current = pending ?: return@LaunchedEffect
        lastMessage = current.message
        delay(UNDO_WINDOW_MS)
        UndoCenter.clear(current.token)
    }

    // 休息条出现/消失时，撤销条要平滑地让位或落回，不能瞬移。
    // 位置变化按规范用弹簧（Motion.smooth），不是 tween。
    val animatedRest by androidx.compose.animation.core.animateDpAsState(
        targetValue = restSpace,
        animationSpec = Motion.smooth(),
        label = "undoBottomInset",
    )

    AnimatedVisibility(
        visible = pending != null,
        enter = fadeIn(Motion.standard(Motion.DURATION_FAST)) +
            slideInVertically(Motion.emphasized()) { it / 2 },
        exit = fadeOut(Motion.accelerate(Motion.DURATION_FAST)) +
            slideOutVertically(Motion.standard(Motion.DURATION_FAST)) { it / 2 },
        // 和休息条共用一条底边：有休息条时把自己顶上去。
        // padding 直接挂在 AnimatedVisibility 上，和调用处传来的 align+widthIn
        // 合成同一个 modifier —— 这正是原来的用法，不会改变 Row 撑满宽度的测量
        modifier = modifier.padding(bottom = baseBottom + animatedRest),
    ) {
        val shape = RoundedCornerShape(LocalCardRadius.current - Radius.Control / 2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.Gutter)
                .clip(shape)
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f), shape)
                .heightIn(min = 56.dp)
                .padding(start = Spacing.L, end = Spacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = lastMessage,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(Spacing.S))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Radius.Small))
                    .clickable(enabled = !busy) {
                        val action = pending ?: return@clickable
                        busy = true
                        scope.launch {
                            runCatching { action.undo(container.workoutRepository) }
                            UndoCenter.clear(action.token)
                            busy = false
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "撤销",
                    style = MiuixTheme.textStyles.button,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }
    }
}
