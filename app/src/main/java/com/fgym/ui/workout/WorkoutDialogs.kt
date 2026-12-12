package com.fgym.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fgym.ui.components.ActionText
import com.fgym.ui.components.AppDialog
import com.fgym.ui.components.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.fgym.ui.components.GlassButton

/** 训练页的几个对话框与时间格式化 */
@Composable
internal fun FinishDialog(
    defaultName: String,
    /**
     * 最后一组打勾的时刻；0 表示还没有任何一组完成。
     *
     * 结束时间按这一刻记（见 `WorkoutRepository.finishSession`），
     * 所以练完隔了很久才点「完成」时要把这件事说出来，否则用户会以为
     * 历史里少记了一截时长。
     */
    lastCompletedSetAt: Long,
    /** 本场成绩单；一组都没完成时为空，弹窗就不显示成绩区 */
    summary: WorkoutSummary,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    // 用 rememberSaveable：旋转 / 进程回收后训练名和备注不会丢。
    // 默认名是异步读出来的，所以先留空，等它到了再填——不能直接 remember { defaultName }，
    // 否则弹窗早于默认名加载完成时组合，就会永远停在空名字上
    var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var note by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(defaultName) {
        if (name.isBlank()) name = defaultName
    }
    AppDialog(
        title = "完成训练",
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 成绩单放最上面：填名字之前先看一眼今天练成什么样。
            // 这是「练完」唯一的即时反馈，之前只有两个空输入框
            if (!summary.isEmpty) {
                // 一行读完：组数和时长是同一件事的两面，拆成两段再对齐反而像两句话
                Text(
                    text = "${summary.workingSets} 组 · ${formatClock(summary.durationMs)}",
                    style = MiuixTheme.textStyles.title2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                val warmups = summary.totalSets - summary.workingSets
                if (warmups > 0 || summary.prCount > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            if (warmups > 0) append("含热身 $warmups 组")
                            if (warmups > 0 && summary.prCount > 0) append(" · ")
                            if (summary.prCount > 0) append("破 PR ${summary.prCount} 项")
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        // 破 PR 才用琥珀色：完成前唯一值得强调的一件事
                        color = if (summary.prCount > 0) {
                            com.fgym.ui.theme.LocalAccents.current.pr
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
            top.yukonga.miuix.kmp.basic.TextField(
                value = name,
                onValueChange = { name = it },
                label = "训练名称（可选）",
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            top.yukonga.miuix.kmp.basic.TextField(
                value = note,
                onValueChange = { note = it },
                label = "备注（可选）",
            )
            Spacer(Modifier.height(16.dp))
            // 最后一组做完已经超过一分钟：说明用户是隔了一会儿才点完成的，
            // 先把「结束时间记在哪一刻」讲清楚，免得以为时长记少了
            if (lastCompletedSetAt > 0L &&
                System.currentTimeMillis() - lastCompletedSetAt > 60_000L
            ) {
                Text(
                    text = "结束时间按最后一组完成时记 · " +
                        java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA)
                            .format(java.util.Date(lastCompletedSetAt)),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "取消", onClick = onDismiss)
                Spacer(Modifier.width(12.dp))
                GlassButton(onClick = { onConfirm(name, note) }) {
                    Text("完成", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** 动作选择对话框（搜索 + 分类） */
@Composable
internal fun ExercisePickerDialog(
    container: com.fgym.AppContainer,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
    onRequestCreate: () -> Unit,
) {
    var keyword by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    val exercises = remember(keyword, category) {
        container.workoutRepository.observeExercises(keyword, category)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    AppDialog(
        title = "选择动作",
        fullWidth = true,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            top.yukonga.miuix.kmp.basic.TextField(
                value = keyword,
                onValueChange = { keyword = it },
                label = "搜索动作",
                singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(
                    text = "+ 新建自定义动作",
                    onClick = onRequestCreate,
                )
            }
            Spacer(Modifier.height(2.dp))
            LazyColumn(modifier = Modifier.height(320.dp)) {
                items(exercises.value, key = { "pick_${it.id}" }) { exercise ->
                    Card(
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        onClick = { onPick(exercise.id) },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(exercise.name, style = MiuixTheme.textStyles.main)
                                Text(
                                    "${exercise.category} · ${exercise.equipment}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 毫秒 → 「38 分钟」/「1 小时 12 分」。
 *
 * 训练时长不需要秒：完成弹窗上写 38:14 反而要多读一位。
 * 不足一分钟按 1 分钟算，避免「练了两组」显示成 0 分钟。
 */
internal fun formatClock(ms: Long): String {
    if (ms <= 0L) return "0 分钟"
    val minutes = (ms / 60_000L).toInt().coerceAtLeast(1)
    return if (minutes >= 60) "${minutes / 60} 小时 ${minutes % 60} 分" else "$minutes 分钟"
}

internal fun formatDuration(seconds: Int): String {    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) {
        "%d:%02d:%02d".format(h, m, s)
    } else {
        "%02d:%02d".format(m, s)
    }
}
