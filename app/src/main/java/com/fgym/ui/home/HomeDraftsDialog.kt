package com.fgym.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fgym.data.db.DraftSummary
import com.fgym.ui.components.ActionText
import com.fgym.ui.components.AppDialog
import com.fgym.ui.components.SectionHeader
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 未完成训练列表。
 *
 * 一个草稿 = 打开过训练页但还没点「完成训练」的那一场。以前只能有一个，
 * 开第二场会把第一场静默收尾；现在最多留 5 个，用户自己决定接着练哪个。
 *
 * 每个操作都给明确的后果：
 * - 继续：进入训练页接着练（不会改这场真实的开始时间）
 * - 结束：把打勾的组存成一次训练，历史里能看到
 * - 删除：整场丢掉（没打勾的组本来也不算成绩）
 */
@Composable
fun HomeDraftsDialog(
    drafts: List<DraftSummary>,
    onContinue: (Long) -> Unit,
    onFinish: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    // 删除要二次确认：草稿里可能有真打勾的组
    var pendingDelete by remember { mutableStateOf<DraftSummary?>(null) }

    AppDialog(
        title = pendingDelete?.let { "删除「${it.name}」？" } ?: "未完成训练",
        summary = pendingDelete?.let {
            "这场里已经打勾 ${it.completedSets} 组。删除后这些组不会进历史；" +
                "如果想留下它们，返回去点「结束」。"
        } ?: "最多保留 5 个。练到一半先去忙别的，回来还能接着练。",
        onDismissRequest = onDismiss,
        fullWidth = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            val target = pendingDelete
            if (target != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActionText(text = "取消", onClick = { pendingDelete = null })
                    Spacer(Modifier.weight(1f))
                    ActionText(
                        text = "确认删除",
                        onClick = {
                            pendingDelete = null
                            onDelete(target.id)
                        },
                        color = MiuixTheme.colorScheme.error,
                    )
                }
                return@Column
            }

            if (drafts.isEmpty()) {
                Text(
                    text = "没有未完成的训练。",
                    style = MiuixTheme.textStyles.paragraph,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                return@Column
            }

            drafts.forEachIndexed { index, draft ->
                if (index > 0) {
                    Spacer(Modifier.height(8.dp))
                    SectionHeader("")
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = draft.name,
                        style = MiuixTheme.textStyles.main,
                    )
                    Text(
                        text = buildString {
                            append(formatDraftTime(draft.startTime))
                            if (draft.completedSets > 0) {
                                append(" · 已打勾 ${draft.completedSets} 组")
                            } else {
                                append(" · 还没开始")
                            }
                            if (draft.exerciseCount > 0) {
                                append(" · ${draft.exerciseCount} 个动作")
                            }
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ActionText(text = "继续", onClick = { onContinue(draft.id) })
                        ActionText(text = "结束", onClick = { onFinish(draft.id) })
                        Spacer(Modifier.weight(1f))
                        ActionText(
                            text = "删除",
                            onClick = { pendingDelete = draft },
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

private fun formatDraftTime(millis: Long): String {
    val pattern = if (isToday(millis)) "今天 HH:mm" else "M月d日 HH:mm"
    return SimpleDateFormat(pattern, Locale.CHINA).format(Date(millis))
}

private fun isToday(millis: Long): Boolean {
    val now = java.util.Calendar.getInstance()
    val then = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    return now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
        now.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
}
