package com.fgym.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fgym.data.db.ExerciseCategory
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 新建自定义动作对话框：分类单选、肌群多选，只需输入名称。
 * 动作库、模板编辑、训练页、历史详情共用。
 *
 * 肌群必须多选：卧推既练胸也带三头，单选只能二选一，剩下的那块肌肉
 * 在负荷图上永远是空的。第一个勾的算主动作肌群（权重 1），其余写进
 * `secondaryMuscles`（权重 0.5），和内置动作同一套口径。
 */
@Composable
fun AddExerciseDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, category: String, equipment: String, primary: String, secondary: List<String>) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ExerciseCategory.all.first()) }
    var equipment by remember { mutableStateOf("") }
    // 用 list 而不是 set：勾选顺序有意义，第一个就是主发力
    val muscles = remember { mutableStateListOf<String>() }

    // 换分类时清掉不属于新分类的肌群：否则会留下「分类=腿、肌群=胸大肌」这种
    // 自相矛盾的记录，统计时哪边都算不对
    LaunchedEffect(category) {
        val allowed = ExerciseCategory.muscleGroups[category].orEmpty()
        muscles.removeAll { it !in allowed }
    }

    AppDialog(
        title = "新建自定义动作",
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = "动作名称",
                singleLine = true,
            )

            Spacer(Modifier.height(10.dp))
            Text(
                text = "分类",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ExerciseCategory.all) { item ->
                    FilterChip(
                        label = item,
                        selected = category == item,
                        onClick = { category = item },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            TextField(
                value = equipment,
                onValueChange = { equipment = it },
                label = "器械（自己填，如：杠铃 / 哑铃 / 龙门架）",
                singleLine = true,
            )

            Spacer(Modifier.height(16.dp))
            // 主要肌群从标准清单里多选。
            // 以前是自由输入框，用户填「胸」而库里是「胸大肌」，
            // 负荷图就会多出一个只有自己的格子，同一块肌肉被劈成两半
            val muscleOptions = ExerciseCategory.muscleGroups[category].orEmpty()
            Text(
                text = "主要肌群（可多选，先勾的算主）",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        label = "不指定",
                        selected = muscles.isEmpty(),
                        onClick = { muscles.clear() },
                    )
                }
                items(muscleOptions) { item ->
                    FilterChip(
                        label = item,
                        selected = item in muscles,
                        onClick = {
                            // 再点一次取消：多选之后没有「唯一选中」这回事，
                            // 只让「点别的替换掉」会让人以为选不了第二个
                            if (item in muscles) muscles.remove(item) else muscles.add(item)
                        },
                    )
                }
            }
            // 多选最容易糊的是「哪个算主」。这行把结果直接读出来，
            // 不用回看胶囊的勾选顺序
            if (muscles.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "已选：" + muscles.mapIndexed { index, muscle ->
                        if (index == 0) "$muscle（主）" else muscle
                    }.joinToString("、"),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.primary,
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "取消", onClick = onDismiss)
                Spacer(Modifier.height(0.dp))
                ActionText(
                    text = "添加",
                    onClick = {
                        onConfirm(
                            name.trim(),
                            category,
                            equipment.trim().ifBlank { "其他" },
                            muscles.firstOrNull().orEmpty(),
                            muscles.drop(1),
                        )
                    },
                    enabled = name.isNotBlank(),
                )
            }
        }
    }
}
