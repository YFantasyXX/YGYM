package com.fgym.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 杠铃片计算结果。
 *
 * [perSide] 是**每边**要挂的片，降序排列。
 * [actualKg] 是实际能凑出来的总重量，和目标的差由 [shortKg] 表示（负数表示凑不够）。
 */
data class PlateSolution(
    val perSide: List<Float>,
    val actualKg: Float,
    val shortKg: Float,
)

/**
 * 杠铃片反推。
 *
 * 贪心从大到小填：对标准配片（25/20/15/10/5/2.5/1.25，每档都是 1.25 的整数倍）
 * 贪心是最优解，不需要背包 DP。用户的配片若不是 1.25 的倍数，
 * 结果可能不是最优，但至少是「能凑出来的最接近值」。
 */
object PlateMath {

    /**
     * 常见配片，**只是给开关列出来的候选**，不是「必有」。
     *
     * 用户点灭哪一档就等于「这家店没有这档片」，不写进 `plates` 配置里。
     * 之所以要一份候选：光看用户存的那几个数，一次点灭 25 之后就再也点不回来
     * （列表里已经没有它了），必须有个固定的全集兜底。
     */
    val DEFAULT_PLATES = listOf(25f, 20f, 15f, 10f, 5f, 2.5f, 1.25f)

    /** 最小的合理杠铃片（kg）。比它还小的配置一律当输入错误丢掉 */
    private const val MIN_PLATE_KG = 0.25f

    /** 单侧同档最多挂几片：物理上 20 片 25 kg 已经是 500 kg/侧，够用了 */
    private const val MAX_PLATES_PER_SIDE = 20

    /** 解析「25,20,15」这类配置，去重降序 */
    fun parsePlates(csv: String): List<Float> = csv.split(',', '，', ' ')
        .mapNotNull { it.trim().toFloatOrNull() }
        // 下限不能省：0.001 这种值会命中下面 solve 的 while，一路减到 3 万片；
        // 比 float 精度还小的值（1e-9）减完 rest 不变，直接死循环在主线程上
        .filter { it >= MIN_PLATE_KG && it <= 100f }
        .distinct()
        .sortedDescending()

    fun solve(targetKg: Float, barKg: Float, plates: List<Float>): PlateSolution {
        val perSideTarget = (targetKg - barKg) / 2f
        if (perSideTarget <= 0.01f) {
            return PlateSolution(emptyList(), barKg, targetKg - barKg)
        }
        val picked = mutableListOf<Float>()
        var rest = perSideTarget
        plates.sortedDescending().forEach { plate ->
            // 用 while 是允许同一档挂多片（现实里你有多对 25）
            // 但要有上限：真挂 20 片 25 kg 已经是 500 kg/侧，再循环就没有意义了
            var count = 0
            while (rest + 1e-4f >= plate && count < MAX_PLATES_PER_SIDE) {
                picked += plate
                rest -= plate
                count++
            }
        }
        val actual = barKg + picked.sum() * 2f
        return PlateSolution(
            perSide = picked,
            actualKg = actual,
            shortKg = targetKg - actual,
        )
    }

    /** 「25×2 + 10×1」这种汇总，展示比一串数字清楚 */
    fun summarize(plates: List<Float>): String = plates.groupingBy { it }.eachCount()
        .entries
        .sortedByDescending { it.key }
        .joinToString(" + ") { (plate, count) ->
            if (count > 1) "${trim(plate)}×$count" else trim(plate)
        }

    fun trim(v: Float): String =
        if (v == v.toInt().toFloat()) v.toInt().toString()
        else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
}

/**
 * 杠铃片计算器。
 *
 * 放在动作菜单里而不是全局入口：这样初始重量就是当前动作的重量，
 * 站在杠铃前不用再输一遍数字。
 */
@Composable
fun PlateCalculatorDialog(
    initialWeightKg: Float,
    barWeightKg: Float,
    platesCsv: String,
    onDismiss: () -> Unit,
    onSaveSettings: (Float, String) -> Unit,
) {
    var weight by remember { mutableStateOf(if (initialWeightKg > 0f) initialWeightKg else 60f) }
    var bar by remember { mutableStateOf(barWeightKg) }
    var platesText by remember { mutableStateOf(platesCsv) }
    var editingSettings by remember { mutableStateOf(false) }

    val plates = remember(platesText) { PlateMath.parsePlates(platesText) }
    val solution = remember(weight, bar, plates) { PlateMath.solve(weight, bar, plates) }
    // 开关列出「常见 + 自己配过」的并集：只列已配的那几个，点灭 25 之后就再也点不回来
    val chips = remember(plates) {
        (PlateMath.DEFAULT_PLATES + plates).distinct().sortedDescending()
    }

    // 点灭开关也算「改过设置」：关掉弹窗时要落盘，否则下次进来又全亮回去，
    // 站在杠铃前还得再点一遍
    val initialPlates = remember(platesCsv) { PlateMath.parsePlates(platesCsv) }
    val closeAndSave = {
        if (bar != barWeightKg || plates != initialPlates) {
            onSaveSettings(
                bar,
                plates.sortedDescending().joinToString(",") { PlateMath.trim(it) },
            )
        }
        onDismiss()
    }

    AppDialog(title = "杠铃片计算器", onDismissRequest = closeAndSave) {
        Column(modifier = Modifier.fillMaxWidth()) {
            NumberStepper(
                value = weight,
                onValueChange = { weight = it },
                step = 2.5f,
                unit = " kg",
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "杆重 ${PlateMath.trim(bar)} kg · 每边需 ${PlateMath.trim((weight - bar) / 2f)} kg",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )

            // 直接点灭「这家店没有的片」，算出来的每边挂法就跟着变。
            // 比让人去设置里改一串逗号数字直观得多——站在杠铃前只想知道「挂什么」。
            Spacer(Modifier.height(14.dp))
            Text(
                text = "这家的片（点亮=有，点灭=没有）",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(8.dp))
            // 换行排布，不做横向滚动：滚动条藏在弹窗里，一看不出有几档、二容易漏点最右边那档。
            // 7 档片在常规宽度下正好折成两行。
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                chips.forEach { plate ->
                    val available = plates.any { kotlin.math.abs(it - plate) < 0.001f }
                    PlateToggle(
                        label = PlateMath.trim(plate),
                        on = available,
                        onToggle = {
                            val next = if (available) {
                                plates.filter { kotlin.math.abs(it - plate) >= 0.001f }
                            } else {
                                plates + plate
                            }
                            // 写回 CSV：开关和设置里的文本框共用同一份数据，
                            // 两边各存一份必然对不上
                            platesText = next.sortedDescending()
                                .joinToString(",") { PlateMath.trim(it) }
                        },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (weight <= bar + 0.01f) {
                Text(
                    text = "比空杆还轻，只挂杆 ${PlateMath.trim(bar)} kg",
                    style = MiuixTheme.textStyles.paragraph,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else {
                Text("每边挂", style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Spacer(Modifier.height(6.dp))
                if (solution.perSide.isEmpty()) {
                    Text(
                        text = "空杆（现有的片凑不出这个重量）",
                        style = MiuixTheme.textStyles.paragraph,
                        color = MiuixTheme.colorScheme.error,
                    )
                } else {
                    // 片多的时候（比如 25×2 + 10 + 5 + 2.5 + 1.25）一行放不下，同样换行
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        solution.perSide.groupingBy { it }.eachCount()
                            .entries.sortedByDescending { it.key }
                            .forEach { (plate, count) ->
                                PlateChip(plate = PlateMath.trim(plate), count = count)
                            }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (kotlin.math.abs(solution.shortKg) < 0.01f) {
                        "实际 ${PlateMath.trim(solution.actualKg)} kg，正好"
                    } else {
                        "实际 ${PlateMath.trim(solution.actualKg)} kg，" +
                            "差 ${PlateMath.trim(solution.shortKg)} kg"
                    },
                    style = MiuixTheme.textStyles.paragraph,
                    color = if (kotlin.math.abs(solution.shortKg) < 0.01f) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
            }

            Spacer(Modifier.height(14.dp))
            ActionText(
                text = if (editingSettings) "收起设置" else "杆重与配片设置",
                onClick = { editingSettings = !editingSettings },
            )
            if (editingSettings) {
                Spacer(Modifier.height(6.dp))
                Text("杠铃杆重量", style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                NumberStepper(
                    value = bar,
                    onValueChange = { bar = it },
                    step = 2.5f,
                    unit = " kg",
                )
                Spacer(Modifier.height(8.dp))
                TextField(
                    value = platesText,
                    onValueChange = { platesText = it },
                    label = "每侧可用的片（逗号分隔）",
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                ActionText(text = "保存设置", onClick = {
                    onSaveSettings(bar, platesText)
                    editingSettings = false
                })
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                ActionText(text = "关闭", onClick = closeAndSave)
            }
        }
    }
}

/** 一片（或一档）杠铃片的小方块 */
@Composable
private fun PlateChip(plate: String, count: Int) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Small))
            .background(com.fgym.ui.theme.LocalAccents.current.actionFill)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = plate,
            fontSize = 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            color = com.fgym.ui.theme.LocalAccents.current.onActionFill,
        )
        if (count > 1) {
            Spacer(Modifier.width(2.dp))
            Text(
                text = "×$count",
                fontSize = 12.sp,
                color = com.fgym.ui.theme.LocalAccents.current.onActionFill,
            )
        }
    }
}

/**
 * 一档片的开关：亮 = 有，灭 = 这家店没有。
 *
 * 点灭之后那一档就从配片表里消失，试算结果立刻变成「用剩下的片能凑到多少」。
 * 关掉自带 indication：MIUIX 主题下那股涟漪是覆盖整个小方块的长方形，
 * 和胶囊形的片块对不上（底栏踩过同一个坑）。
 */
@Composable
private fun PlateToggle(label: String, on: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(com.fgym.ui.theme.Radius.Small)
    val bg = if (on) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    }
    Text(
        text = label,
        fontSize = 14.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        color = if (on) {
            com.fgym.ui.theme.LocalAccents.current.onActionFill
        } else {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        },
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(
                width = 1.dp,
                color = if (on) {
                    androidx.compose.ui.graphics.Color.Transparent
                } else {
                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                },
                shape = shape,
            )
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = onToggle,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
