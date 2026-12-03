package com.fgym.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/**
 * 按系统夜间模式切换桌面图标。
 *
 * ## 为什么不能只靠 `mipmap-night-*`
 *
 * 桌面取图标走的是 `ApplicationPackageManager.getDrawable(pkg, resId)`，
 * 它内部有一份**按（包名，资源 id）缓存**的 `Drawable.ConstantState`——
 * 键里没有 uiMode。图标在浅色模式下被读过一次之后，系统切成深色再读，
 * 命中的还是那份浅色 Drawable；只有桌面进程被杀或应用重装才会重新解析。
 * 实际表现就是「系统已经深色了，桌面图标还是红底」。
 *
 * 更隐蔽的是日夜两套 adaptive icon 如果共用同一个前景资源 id，
 * 即使换了 alias，桌面仍可能拿缓存里的日间前景，拼出「黑底 + 红圈」。
 * 所以夜间前景单独用 `ic_launcher_foreground_night`，两个 id 完全不同。
 *
 * ## 所以改成换组件
 *
 * 清单里放两个 `activity-alias`，都指向 `MainActivity`，图标一浅一深。
 * 启一个停一个：组件名变了，桌面没有缓存可命中，必须重读图标。
 *
 * ## 为什么推迟到「退到后台」才换
 *
 * 禁用**当前正在前台的那个 alias** 有可能把界面一起收掉。
 * 所以前台只记一个 `pending`，等 App 退到后台（此时没有前台 Activity）再真正写组件状态。
 * 图标本来就只在桌面上看得见，晚这一步没有感知。
 *
 * 代价：桌面上的图标「身份」是组件，换组件后部分桌面会把它当成新应用
 * （可能回到最后一页、掉出文件夹）。这是系统限制，绕不过去。
 */
object LauncherIconSync {

    private const val DAY_CLASS = "com.fgym.MainActivityDay"
    private const val NIGHT_CLASS = "com.fgym.MainActivityNight"

    /** 前台时只记一笔，等退到后台再切 */
    @Volatile
    private var pending = false

    /** 进程刚起来时先别动组件（这一波启动可能正走在这个 alias 上） */
    fun markPending() {
        pending = true
    }

    /** 系统配置变化时调用 */
    fun requestSync(context: Context, config: Configuration) {
        if (AppVisibility.foreground) {
            pending = true
            return
        }
        apply(context, isNight(config))
    }

    /** App 退到后台时补一次 */
    fun flush(context: Context) {
        if (!pending) return
        pending = false
        apply(context, isNight(context.resources.configuration))
    }

    private fun isNight(config: Configuration): Boolean =
        (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun apply(context: Context, dark: Boolean) {
        val pm = context.packageManager
        val day = ComponentName(context.packageName, DAY_CLASS)
        val night = ComponentName(context.packageName, NIGHT_CLASS)
        // 清单默认启用白天那套（night 是 disabled），所以「夜间组件是否启用」
        // 就能代表当前状态；已经是想要的那套就直接返回，避免反复写
        val nightOn = pm.getComponentEnabledSetting(night) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        if (nightOn == dark) return
        runCatching {
            pm.setComponentEnabledSetting(
                if (dark) night else day,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            pm.setComponentEnabledSetting(
                if (dark) day else night,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
