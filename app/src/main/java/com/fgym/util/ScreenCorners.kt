package com.fgym.util

import android.content.Context
import android.view.RoundedCorner
import android.view.WindowManager

/**
 * 读设备屏幕的物理圆角半径。
 *
 * 卡片圆角想「跟随屏幕」，就得知道屏幕自己的圆角是多少——这个值随机型差异很大
 * （直角屏 0、常见曲面屏 36~56dp、部分新机 60dp 以上），写死一个数字在别人的
 * 手机上必然不协调。
 *
 * 取的是当前窗口 metrics 里的圆角（[WindowManager.getCurrentWindowMetrics]），
 * 也就是这台设备实际的物理圆角，而不是某个厂商常量。
 * 读不到（模拟器、直角屏、部分定制 ROM）时返回 0，由调用方退回兜底值。
 */
object ScreenCorners {

    /** 屏幕左上 / 右上圆角半径（px）。读不到返回 0。 */
    fun radiusPx(context: Context): Int = runCatching {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val insets = wm.currentWindowMetrics.windowInsets
        // 左上优先，个别机型只上报一侧
        (insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
            ?: insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT))
            ?.radius ?: 0
    }.getOrDefault(0)

    /** 屏幕圆角换算成 dp；读不到返回 0f。 */
    fun radiusDp(context: Context): Float {
        val px = radiusPx(context)
        if (px <= 0) return 0f
        val density = context.resources.displayMetrics.density
        if (density <= 0f) return 0f
        return px / density
    }
}
