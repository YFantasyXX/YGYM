package com.fgym.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 全局动效令牌。
 *
 * ## 为什么以弹簧为主
 *
 * 上一版全用 `tween` + cubic-bezier，结果是「刚但硬」：
 *
 * - `CubicBezier(0.05, 0.7, 0.1, 1)`（原 emphasized 曲线）前 5% 的时间就冲掉
 *   70% 的距离，300ms 里实际 60ms 就到位然后干等 240ms —— 观感是「跳切」；
 * - `tween` 不带速度信息。快速连点两次时，第二次会把进度从当前值重新按
 *   曲线走一遍，曲线在中间「拐一下」，看起来像卡了一帧；
 * - `tween` 的时长是死的。同一个动作在 60Hz 和 120Hz 屏上完成时间一样，
 *   但高刷屏的采样间隔更细，反而更容易看到缓动的中段。
 *
 * 弹簧（spring）按「当前速度 + 当前位移」积分，天然满足：
 *
 * - 中途打断不需要重来，速度被继承，观感连续；
 * - 时长由参数自然涌现，不需要手写「这个动作大概要多久」；
 * - 阻尼比决定「有没有回弹」，刚度决定「多快到位」，两件事解耦。
 *
 * 所以这里的分工是：
 *
 * | 动作类型 | 用什么 | 理由 |
 * |---|---|---|
 * | 位置、尺寸、缩放 | 弹簧 | 要能被手指打断、要能续上速度 |
 * | 按下反馈 | 弹簧（快、几乎不回弹） | 必须跟手，延迟超过 100ms 就「不灵敏」 |
 * | 透明度、颜色 | tween | 没有「位置」可积分，且淡入淡出的观感就是线性的好 |
 * | 页面转场 | 弹簧（慢、略带回弹） | 大位移需要一个能带出惯性的收尾 |
 *
 * ## 命名
 *
 * 令牌按**角色**命名而不是按时长命名。角色名逼着你想清楚「这个东西属于
 * 哪一类」，而不是随手抄一个 `tween(220)`。
 */
object Motion {

    /* ───────────────────────── 透明度 / 颜色（用时长） ───────────────────────── */

    /**
     * 淡入淡出：给颜色和透明度用。这两个量没有「速度」可言，线性插值反而最干净。
     *
     * v208 整体上调约 15–20%：之前整套节奏偏快，用户反馈「有一点点快」。
     * 改的是**观感节奏**，不是手感——按下反馈（press）和数字读数（counting）
     * 都刻意保持了原值，前者慢了不跟手，后者慢了读起来拖沓。
     */
    const val DURATION_INSTANT = 120
    /** 拖动抬起这类「跟手感」反馈：比 INSTANT 稍长，松手时看得出收缩过程 */
    const val DURATION_LIFT = 140
    const val DURATION_FAST = 190
    const val DURATION_STANDARD = 280
    const val DURATION_SLOW = 380

    /**
     * 颜色专用时长。
     *
     * 210ms 能看清从白到蓝的完整过程；再短会像「闪一下」，
     * 再长打完勾的组会慢半拍才变色。v208 从 180ms 上调到这里。
     */
    const val DURATION_COLOR = 210

    /**
     * 浮层淡入 / 淡出。
     *
     * 比普通状态切换略长一点：浮层是「从无到有」，太短的淡入还没看清形状
     * 就已经到位了，观感像直接贴上去。淡出反而要快——收起来的东西不该让人等。
     */
    const val DURATION_OVERLAY_IN = 220
    const val DURATION_OVERLAY_OUT = 165

    /**
     * 组行滑开 / 收回专用。
     *
     * 这是一段 270dp 的大位移，用 tween（刻意不回弹，见 SetRow）。
     * 250ms 足够看清「递减/RPE/热身/PR/删除」这一排按钮，又不会觉得拖。
     */
    const val DURATION_SWIPE = 250

    /**
     * 标准曲线（Material 3 standard，0.2 0 0 1）。
     *
     * 起手快、收尾缓。人对运动的感知主要来自减速段，
     * 用这条曲线的东西看起来是有质量的，而不是被线性拖动。
     */
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** 减速曲线：元素**进入**画面时用，一出现就在高速，落地轻 */
    val DecelerateEasing: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)

    /** 加速曲线：元素**离开**画面时用，先缓后快，走得干净不拖尾 */
    val AccelerateEasing: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    /**
     * 页面退场的淡出曲线：前 55% 几乎不掉，最后一段才下去。
     *
     * 页面转场是「位移 + 缩放 + 透明度」叠在一起的，如果透明度按普通的加速曲线
     * 160ms 就掉到 0，位移和缩放在剩下的 200ms 里根本没有观众——看到的是
     * 「旧页面啪地消失，新页面还在滑」。这条曲线把透明度拖到与弹簧收尾同步。
     */
    val FadeOutEasing: Easing = CubicBezierEasing(0.55f, 0f, 1f, 1f)

    /**
     * 强调曲线（Material 3 emphasized 的第一段）。
     *
     * 只用于「淡入淡出叠加在弹簧位移之上」的场景：位移本身已经由弹簧负责，
     * 这里只补一层透明度变化，用强调曲线让画面在到位前就基本清晰。
     */
    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /* ───────────────────────── 弹簧（用于位置 / 尺寸 / 缩放） ───────────────────────── */

    /**
     * 按下反馈。
     *
     * 刚度高（2000）+ 阻尼 0.9：几乎立刻到位、只留一点点回弹。
     * 按下的手感要求是「手指按下去东西就缩了」，所以这里必须比别的动作快。
     * 回弹过大（阻尼 < 0.8）会让人觉得按钮在晃，很廉价。
     */
    fun <T> press(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 0.9f,
            stiffness = Spring.StiffnessHigh,
        )

    /**
     * 松手回弹。
     *
     * 比按下慢、弹性略大：按下是「你按我」，松手是「我弹回去」，
     * 慢一点才看得出弹性。这一档是整个应用里最能体现「活物感」的地方。
     * v208 刚度从 700 降到 560，让回弹多走一小段，不再「弹完就没」。
     */
    fun <T> release(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 0.7f,
            stiffness = 560f,
        )

    /**
     * 通用状态切换：颜色、图标形状、轻微缩放。
     *
     * 阻尼 0.85：几乎不弹，但收尾有一点「软」。刚度 560（v208 从 700 降下来）
     * 到位时间比原来长约两成，收尾不再一闪而过。
     */
    fun <T> snappy(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 0.85f,
            stiffness = 560f,
        )

    /**
     * 位置 / 尺寸变化：底栏胶囊滑动、卡片展开、列表项进出。
     *
     * 刚度 320（v208 从 MediumLow 400 降下来）—— 位置变化需要比状态变化慢一点，
     * 太快的移动会让用户「找不到东西去哪了」。
     * 阻尼 0.8：到位后有一次极轻的过冲，像有惯性。
     */
    fun <T> smooth(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 0.8f,
            stiffness = 320f,
        )

    /**
     * 浮层展开：下拉菜单、弹层卡片、模态面板。
     *
     * 刚度 Medium（700）。这一档不能沿用 [smooth]（400）——小尺寸元素离触发点很近，
     * 用位置那档会「慢慢长出来」，像在等加载；也不能用 [press]（2000），
     * 那会变成「啪」地出现。
     *
     * 阻尼 0.72 留一次 4% 左右的过冲：收尾轻轻弹一下，落定不是硬停。
     */
    fun <T> overlay(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 0.72f,
            stiffness = 560f,
        )

    /**
     * 浮层收起：同刚度，阻尼接近临界（0.9），不再回弹。
     *
     * 正在消失的东西再弹一下会显得犹豫；收起要「干脆但不突兀」，
     * 所以只缩短时长，不改变轨迹的形状。
     */
    fun <T> overlayExit(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 0.9f,
            stiffness = 560f,
        )

    /**
     * 大范围位移：页面转场。
     *
     * 刚度 170（v208 从 Low 200 略降）+ 阻尼 0.85。这一档走完大约 400–450ms，
     * 比普通状态变化慢，因为整屏内容在移动，
     * 太快会晕、慢到 500ms 以上会觉得「卡」——170 停在还跟得上的那一侧。
     */
    fun <T> emphasized(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 0.85f,
            stiffness = 170f,
        )

    /**
     * 数字滚动：重量、次数、时长这类会变值的读数。
     *
     * 刚度偏高（MediumHigh）+ 阻尼 1.0（完全不过冲）：
     * 数字如果弹过头会读错，读数必须「稳稳停住」。
     */
    fun <T> counting(): FiniteAnimationSpec<T> =
        spring(
            dampingRatio = 1f,
            stiffness = Spring.StiffnessMedium,
        )

    /* ───────────────────────── 便捷封装 ───────────────────────── */

    fun <T> standard(durationMillis: Int = DURATION_STANDARD): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = StandardEasing)

    /**
     * 颜色过渡。
     *
     * 不要用 [snappy] 那样的弹簧：颜色在两个色值之间插值时没有「惯性」可言，
     * 弹簧的过冲会在中途多出一帧不受控的中间色（蓝里泛紫），看起来像掉帧。
     * 全局统一成这一档之后，所有「换个底色」的动作节奏一致，不再各行其是。
     */
    fun <T> color(durationMillis: Int = DURATION_COLOR): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = StandardEasing)

    /**
     * 带延迟的颜色过渡：底栏药丸要先滑到选中项脚下，文字才能变白，
     * 否则白字会先落在还没被药丸盖住的浅底上、短暂「消失」。
     * delay 是行为需要，但时长和 easing 仍走统一令牌。
     */
    fun <T> colorDelayed(
        delayMillis: Int,
        durationMillis: Int = DURATION_COLOR,
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = delayMillis,
        easing = StandardEasing,
    )

    fun <T> decelerate(durationMillis: Int = DURATION_STANDARD): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = DecelerateEasing)

    fun <T> accelerate(durationMillis: Int = DURATION_FAST): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = AccelerateEasing)

    /**
     * 页面退场淡出。时长跟弹簧收尾对齐（[DURATION_SLOW]），
     * 让「旧页面缩小让位」这件事能被看见。
     */
    fun <T> fadeOutSlower(durationMillis: Int = DURATION_SLOW): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = FadeOutEasing)

    fun <T> emphasizedFade(durationMillis: Int = DURATION_STANDARD): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = EmphasizedEasing)
}
