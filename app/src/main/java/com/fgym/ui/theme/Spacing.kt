package com.fgym.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 间距与圆角标尺。
 *
 * 原来的数值是散在各处的字面量：页面左右留白有 16 和 20 两种（分组标题用 20、
 * 卡片用 16，两者左边缘差 4dp，一眼能看出没对齐），列表项之间 4/8/12 混着来。
 * 这里定一条 4dp 的基准栅格，所有间距取它的整数倍，新写的界面直接引这里。
 */
object Spacing {
    /** 页面左右留白，也是所有卡片的水平外边距 */
    val Gutter = 16.dp

    /** 卡片内边距 */
    val CardPadding = 16.dp

    /** 分组标题到上一组内容之间 */
    val SectionGap = 12.dp

    /** 同一组内相邻卡片之间 */
    val ItemGap = 8.dp

    /** 图标与紧随其后的文字之间 */
    val IconGap = 12.dp

    val XS = 2.dp
    val S = 4.dp
    val M = 8.dp
    val L = 12.dp
    val XL = 16.dp
    val XXL = 24.dp
}

/**
 * 圆角标尺：同一种「东西」只允许用一种圆角。
 *
 * ## 同心规则（这是让界面「协调」的机制，不是审美偏好）
 *
 * 一个圆角容器里再放圆角容器，两个圆角必须满足：
 *
 * ```
 * 外层圆角 = 内缩距离 + 内层圆角
 * ```
 *
 * 满足时两条弧线同心，衬出来的缝宽度处处相等；不满足时内弧会「顶」向外弧，
 * 角上那道缝变窄、边上变宽——肉眼读到的就是「歪」「脏」「不圆润」。
 * 这就是 vc184 卡片（22）看着别扭的原因：卡片内缩 16、组行圆角 16，
 * 同心值应该是 32，而卡片只有 22，内弧比外弧「更圆」了 10dp。
 *
 * 现在的取值（卡片 28 / 内缩 16 / 内层 12）是严格同心的 28 = 16 + 12。
 * 改任何一层都要连带改另外两层。
 */
object Radius {

    /**
     * 卡片圆角兜底值（读不到屏幕圆角时用）。
     *
     * 等于 [Spacing.CardPadding] + [Control]，与同心规则自洽。
     */
    val Card = 28.dp

    /** 卡片圆角跟随屏幕圆角时取的比例 */
    const val CARD_SCREEN_RATIO = 0.62f

    /**
     * 卡片圆角的收敛区间。
     *
     * 下限 26 保同心有余量，上限 30 是算出来的：内层圆角固定 12、卡片内缩固定 16，
     * 同心值 28；上限取 30 时误差只有 2dp（内层略「方」一点，肉眼分辨不出），
     * 再往上放到 32 误差就有 4dp，卡片角上会开始「发飘」。
     */
    val CardMin = 26.dp
    val CardMax = 30.dp

    /** 卡片内部的小控件：步进器外壳、输入框、组行底色、可点标签 */
    val Control = 12.dp

    /** 更内层的迷你块：步进器数字框、片块、递减段行（比 Control 再小一号） */
    val Small = 10.dp

    /** 小图标徽章 */
    val Badge = 9.dp

    /** 胶囊（按百分比给，随高度自适应） */
    const val Pill = 50
}

/**
 * 由屏幕物理圆角推卡片圆角。
 *
 * 为什么不是「直接等于屏幕圆角」：屏幕圆角常见 36~56dp，直接套到卡片上，
 * 一屏里每张卡都成胶囊，信息层级反而塌了。取 0.62 倍再加收敛区间，
 * 得到的效果是「大圆角机型上卡片更圆、小圆角机型上更方」——
 * 跟随的是屏幕的**比例感**，而不是它的绝对值。
 *
 * [screenCornerDp] <= 0（读不到）时退回 [Radius.Card]。
 */
fun cardRadiusFor(screenCornerDp: Float): androidx.compose.ui.unit.Dp {
    if (screenCornerDp <= 0f) return Radius.Card
    return (screenCornerDp * Radius.CARD_SCREEN_RATIO)
        .dp
        .coerceIn(Radius.CardMin, Radius.CardMax)
}
