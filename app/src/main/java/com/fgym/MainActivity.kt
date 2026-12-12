package com.fgym

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.fgym.data.prefs.AppSettings
import com.fgym.ui.FGymApp
import com.fgym.ui.theme.FGymTheme
import com.fgym.util.SafeModeGuard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // 拒绝也不影响训练记录，只是看不到通知栏倒计时
        }

    /** 点击震动开关（由设置驱动，触摸回调里高频读取，用 @Volatile 缓存） */
    @Volatile
    private var tapHapticsEnabled = true

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 手势导航条默认会在透明导航栏后面垫一层「对比度保护」的实色，
        // 深色页面底部就会看到一条和内容不一样的边。
        // 主题里 navigationBarColor 已经是透明，这里再把系统强制对比关掉，
        // 手势条才能真正压在内容上，而不是压在一块单独的背景条上。
        window.isNavigationBarContrastEnforced = false
        // 有些 ROM 还会在手势条上方画一条 1px 的分隔线，一并去掉
        window.navigationBarDividerColor = android.graphics.Color.TRANSPARENT
        // Android 15 起 targetSdk 35+ 已强制 edge-to-edge；这里显式打开，
        // 让 Android 12–14 也把内容铺到手势条下面，而不是留一条系统栏底色。
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)

        // 安全模式：整个 Compose 树都不装配，直接跳到纯 View 的诊断界面。
        // 必须在 setContent 之前 return —— 一旦装了 Compose，就又会走到
        // 那条可能崩掉的渲染路径上，安全模式就失去意义了。
        if (SafeModeGuard.isActive(this)) {
            startActivity(Intent(this, SafeModeActivity::class.java))
            finish()
            return
        }

        requestHighestRefreshRate()
        requestNotificationPermissionIfNeeded()

        val app = application as FGymApplication

        // 「这次启动算成功」的判定：活过 4 秒才算数。
        //
        // 不能用 onResume 当成功：渲染层崩溃发生在首帧提交之后的 RenderThread 上，
        // 那时主线程早就跑完 onResume 了，标记会误判成健康，安全模式永远触发不了。
        //
        // 也不能用 lifecycleScope：它在 onDestroy 时取消，用户 4 秒内按返回退出
        // 就没机会标记健康，多次快速开关会被误判成崩溃循环。用进程级作用域，
        // 只要进程活着就标记；进程真死了协程不会跑，pending 自然保留。
        app.appScope.launch {
            delay(SafeModeGuard.HEALTHY_AFTER_MS)
            SafeModeGuard.markHealthy(applicationContext)
        }

        // 触摸分发路径上每次点击都要读这个值，只关心一个布尔量。
        // 不 distinct 的话，设置里任何一次写入（备份时间、组间休息秒数…）
        // 都会重新跑一遍 collect，白白唤醒主线程。
        lifecycleScope.launch {
            app.container.settingsRepository.settings
                .map { it.tapHaptics }
                .distinctUntilChanged()
                .collect { tapHapticsEnabled = it }
        }

        // 主题同理：只订阅 themeMode + 主题色，换成对时才重组主题树，
        // 改别的设置（比如刚备份完写回 lastBackupTime）不牵动根组合
        val themeFlow = app.container.settingsRepository.settings
            .map { it.themeMode to it.uiPalette }
            .distinctUntilChanged()

        setContent {
            val theme by themeFlow.collectAsStateWithLifecycle(
                initialValue = AppSettings().themeMode to AppSettings().uiPalette,
            )
            FGymTheme(themeMode = theme.first, palette = theme.second) {
                FGymApp()
            }
        }
    }

    /**
     * 全局点击触觉反馈：在事件分发阶段识别「轻点」（位移小、时间短），
     * 这样按钮、卡片、列表项等所有可点区域都有震动，滑动/长按不触发。
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (tapHapticsEnabled) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    downTime = SystemClock.uptimeMillis()
                }

                MotionEvent.ACTION_UP -> {
                    val moved = abs(ev.rawX - downX) > 24f || abs(ev.rawY - downY) > 24f
                    val elapsed = SystemClock.uptimeMillis() - downTime
                    if (!moved && elapsed < 400) {
                        runCatching {
                            window.decorView.performHapticFeedback(
                                HapticFeedbackConstants.VIRTUAL_KEY
                            )
                        }
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /**
     * 请求使用屏幕支持的最高刷新率。
     * 不请求的话系统通常只分配 60Hz / 120Hz，即使屏幕是 144Hz 或 185Hz。
     * 注意：厂商 ROM 可能仍把超高刷限制在游戏或白名单场景。
     */
    private fun requestHighestRefreshRate() {
        runCatching {
            val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return
            val modes = currentDisplay.supportedModes
            val maxMode = modes.maxByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = maxMode.modeId
                preferredRefreshRate = maxMode.refreshRate
            }
        }
    }

    /** 通知栏倒计时需要通知权限（Android 13+） */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
