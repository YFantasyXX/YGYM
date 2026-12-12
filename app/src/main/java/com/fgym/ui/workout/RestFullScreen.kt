package com.fgym.ui.workout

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fgym.ui.theme.Radius
import com.fgym.ui.theme.Spacing
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全屏休息的宿主：自己订阅休息状态。
 *
 * **不要在调用方读 `restTimer.value`**：那既不会随状态刷新，也会把整页
 * 拉进每秒重组。只有这个浮层需要每秒更新。
 */
@Composable
fun RestFullScreenHost(
    vm: WorkoutViewModel,
    onDismiss: () -> Unit,
    onAdjust: (RestTimerState) -> Unit,
) {
    val state by vm.restTimer.collectAsStateWithLifecycle()
    // 休息结束（自然到点或被跳过）就收起，别让全屏停在 0:00
    androidx.compose.runtime.LaunchedEffect(state.running) {
        if (!state.running) onDismiss()
    }
    RestFullScreenDialog(
        state = state,
        onAdjust = { onAdjust(state) },
        onExtend = { vm.extendRestTimer(30) },
        onSkip = {
            vm.skipRestTimer()
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/**
 * 全屏休息倒计时。
 *
 * 训练时手机常常放在几米外的架子上，正常大小的休息条看不清。
 * 这里只放大数字和操作，不引入图表：全屏的价值是「一眼读到还剩几秒」。
 *
 * 用 Dialog 而不是导航到新页面：休息状态属于训练页，跳页会把返回栈搞乱，
 * 而且用户很可能在这一分钟里想顺手翻一下刚才的组。
 */
@Composable
fun RestFullScreenDialog(
    state: RestTimerState,
    onAdjust: () -> Unit,
    onExtend: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                // 点空白处收起；下面的按钮各自消费自己的点击
                .clickable(onClick = onDismiss),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "休息中",
                    style = MiuixTheme.textStyles.subtitle,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = formatRestClock(state.remainingSeconds),
                    fontSize = 88.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                if (!state.label.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.label,
                        style = MiuixTheme.textStyles.paragraph,
                        color = MiuixTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(Modifier.height(28.dp))
                // 进度条：整数秒一格格跳会显得卡，这里只做 1s 线性补间
                val fraction = if (state.totalSeconds > 0) {
                    (state.remainingSeconds.toFloat() / state.totalSeconds).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val animated by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = fraction,
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 1000,
                        easing = androidx.compose.animation.core.LinearEasing,
                    ),
                    label = "fullRestProgress",
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animated)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(com.fgym.ui.theme.LocalAccents.current.actionFill),
                    )
                }

                Spacer(Modifier.height(36.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RestAction("+30 秒", primary = false, onClick = onExtend)
                    RestAction("调整", primary = false, onClick = onAdjust)
                    RestAction("跳过休息", primary = true, onClick = onSkip)
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "点空白处收起",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun RestAction(label: String, primary: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Control)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (primary) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceContainerHigh
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.button,
            color = if (primary) com.fgym.ui.theme.LocalAccents.current.onActionFill
            else MiuixTheme.colorScheme.onSurface,
        )
    }
}
