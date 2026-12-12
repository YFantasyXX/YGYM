package com.fgym.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 模板里「一组一组设置」的预设：数组下标即组号（下标 0 = 第 1 组）。
 *
 * 空列表 = 收起状态，所有组沿用模板的统一重量 / 目标次数。
 * 非空数组 = 展开状态，训练时按下标逐组覆盖；组数比预设多时，多出来的组沿用最后一组。
 *
 * 存储格式（放在 template_exercises.setPresets）：
 * ```
 * [{"w":20,"r":15},{"w":40,"r":12}]
 * ```
 * 用短键名是为了少占空间；解析时对坏数据一律宽容退回空列表，绝不让一条坏记录
 * 把整个模板编辑页打不开。
 */
data class SetPreset(
    val weightKg: Float,
    val reps: Int,
)

object SetPresets {

    /** 从数据库字符串解析；任何异常都当作「没设逐组」 */
    fun decode(json: String?): List<SetPreset> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val w = obj.optDouble("w", Double.NaN).toFloat()
                val r = obj.optInt("r", 0)
                if (w.isNaN() || w < 0f || r <= 0) null else SetPreset(w, r)
            }
        }.getOrDefault(emptyList())
    }

    /** 编码成可存库的字符串；空列表写空串 */
    fun encode(presets: List<SetPreset>): String {
        if (presets.isEmpty()) return ""
        val arr = JSONArray()
        presets.forEach { p ->
            arr.put(
                JSONObject()
                    .put("w", p.weightKg.toDouble())
                    .put("r", p.reps)
            )
        }
        return arr.toString()
    }

    /**
     * 展开时把统一值铺成 [count] 组。
     *
     * 已有预设时保留用户填过的组（只补差额 / 删多余的），这样改组数不会把
     * 前面几组已经一个个调好的重量次数冲掉。
     */
    fun expand(
        current: List<SetPreset>,
        count: Int,
        defaultWeight: Float,
        defaultReps: Int,
    ): List<SetPreset> {
        if (count <= 0) return emptyList()
        return (0 until count).map { i ->
            current.getOrNull(i) ?: SetPreset(defaultWeight, defaultReps)
        }
    }

    /** 某一组在第 [index] 组应该用的预设；超出时沿用最后一组 */
    fun forSet(presets: List<SetPreset>, index: Int): SetPreset? =
        presets.getOrNull(index) ?: presets.lastOrNull()
}
