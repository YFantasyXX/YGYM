package com.fgym.util

import java.util.Locale

/**
 * 数值格式化。
 *
 * `fmtWeight` 原来在体重页、首页、训练页各抄了一份（只有 Locale 不同，
 * 而 US/CHINA 的小数点都是 `.`，输出等价）。合并到这里，
 * 以后改显示规则只改一处，不会出现「首页 70.5、训练页 70.50」这种不一致。
 */

/** 重量：整数就不带小数点（70 而不是 70.0），有小数留一位 */
fun formatWeight(v: Float): String =
    if (v == v.toInt().toFloat()) v.toInt().toString()
    // 固定 Locale.US：默认 Locale 是德语/法语时小数点会变成逗号，
    // 读数、CSV 都会跟着错位
    else String.format(Locale.US, "%.1f", v)

/** RPE 等一位小数读数，规则同 [formatWeight] */
fun formatOneDecimal(v: Float): String = formatWeight(v)
