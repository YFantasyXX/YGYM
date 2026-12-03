package com.fgym.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.fgym.data.prefs.ThemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/* ────────────────────────────── 基础色板 ──────────────────────────────
 *
 * 上一版直接用 Miuix 的默认配色，问题不在单个颜色，而在**没有层次**：
 *
 * - 页面、卡片、凹槽、控件四层全是同一个灰（surfaceContainer），
 *   卡片边界靠 `onSurface.copy(alpha)` 一层层叠出来，越叠越糊；
 * - primary #3482FF 饱和度太高，既当按钮底色又当正文小字，
 *   白底上对比度只有 3.6:1，看久了发飘；
 * - 状态色（完成 / PR / 热身）是把高饱和色 `lerp` 进卡片色，
 *   混出来的是一层脏底色，不是设计过的容器色。
 *
 * 现在把「层级」和「语义」分开：
 * - 层级：surface（页面）< surfaceContainer（卡片）< surfaceContainerHigh（凹槽/控件）
 *         < surfaceContainerHighest（按下/选中底）
 * - 语义：AccentColors 里每个角色都是一对「容器色 + 前景色」，
 *   容器色是调过的浅底，前景色保证在容器上能读。
 */

/** 品牌蓝：比原来的 #3482FF 深一档，白底小字对比度 3.6:1 → 4.7:1 */
val BrandBlue = Color(0xFF2F6FE0)

/**
 * 语义强调色。
 *
 * 每个角色都是「前景 + 容器」成对出现，页面里不要再拿强调色 `lerp` 进卡片色：
 * 混色得到的是脏底（金兑白偏米、青兑白偏灰），设计过的容器色才有「这是一类状态」的辨识度。
 */
@Immutable
data class AccentColors(
    val isDark: Boolean,
    /** PR（个人纪录） */
    val pr: Color,
    val onPr: Color,
    val prContainer: Color,
    /** 热身组 */
    val warmup: Color,
    val onWarmup: Color,
    val warmupContainer: Color,
    /** 正向变化（中文语境：涨为红） */
    val rise: Color,
    /** 负向变化（跌为绿） */
    val fall: Color,
    /** 危险 / 删除 */
    val danger: Color,
    val onDanger: Color,
    val dangerContainer: Color,
    /** 分类图表用的一组同明度、同饱和的色相 */
    val chart: List<Color>,
)

private val LightAccents = AccentColors(
    isDark = false,
    pr = Color(0xFFA85F00),
    onPr = Color.White,
    prContainer = Color(0xFFFFF3DE),
    warmup = Color(0xFF0B7285),
    onWarmup = Color.White,
    warmupContainer = Color(0xFFE3F4F7),
    rise = Color(0xFFC62F22),
    fall = Color(0xFF1B8A45),
    danger = Color(0xFFC62828),
    onDanger = Color.White,
    dangerContainer = Color(0xFFFDECEA),
    chart = listOf(
        Color(0xFF2F6FE0),
        Color(0xFF0B7285),
        Color(0xFF1B8A45),
        Color(0xFFC98A00),
        Color(0xFF6E56CF),
        Color(0xFFB5508C),
        Color(0xFF7A8494),
    ),
)

private val DarkAccents = AccentColors(
    isDark = true,
    pr = Color(0xFFFFC46B),
    onPr = Color(0xFF2A1D00),
    prContainer = Color(0xFF33280F),
    warmup = Color(0xFF5FD3E3),
    onWarmup = Color(0xFF00272E),
    warmupContainer = Color(0xFF0E2F35),
    rise = Color(0xFFFF8A80),
    fall = Color(0xFF5FD08A),
    danger = Color(0xFFFF7A6E),
    onDanger = Color(0xFF330B08),
    dangerContainer = Color(0xFF3A1512),
    chart = listOf(
        Color(0xFF6AA2FF),
        Color(0xFF4FC3D4),
        Color(0xFF57C98A),
        Color(0xFFE0A94A),
        Color(0xFF9C8AF0),
        Color(0xFFE08CB8),
        Color(0xFF8C95A6),
    ),
)

val LocalAccents = staticCompositionLocalOf { LightAccents }

/**
 * 卡片圆角：跟随本机屏幕物理圆角算出，由 [FGymTheme] 提供。
 *
 * 单独放一个 CompositionLocal 而不是让各处自己读 Context：屏幕圆角要跨进程查
 * WindowManager，属于「一次算、全局复用」的值；而且 Bubble 里（预览、测试）
 * 拿不到 Activity 时能直接落到 [Radius.Card] 兜底。
 */
val LocalCardRadius = staticCompositionLocalOf { Radius.Card }

/** 语义强调色：`val accents = LocalAccents.current` */
@Composable
fun accents(): AccentColors = LocalAccents.current

/* ────────────────────────────── 明暗主题 ────────────────────────────── */

private fun cleanLightColors() = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryVariant = BrandBlue,
    onPrimaryVariant = Color(0xFFA9C6FF),
    // 完成态的组底色。Miuix 默认这里是 #5D9BFF（比 primary 还亮），
    // 一整列打满勾的组会变成一根荧光棒；改成浅蓝洗色，勾选徽标仍是实心蓝。
    primaryContainer = Color(0xFFE8F0FF),
    onPrimaryContainer = Color(0xFF163C7A),
    disabledPrimary = Color(0xFFC3D6F5),
    disabledOnPrimary = Color(0xFFF2F7FF),
    disabledPrimaryButton = Color(0xFFC3D6F5),
    disabledOnPrimaryButton = Color.White,
    disabledPrimarySlider = Color(0xFFB9CFF0),
    error = Color(0xFFD93A2B),
    onError = Color.White,
    errorContainer = Color(0xFFFDECEA),
    onErrorContainer = Color(0xFF4A1008),
    secondary = Color(0xFFEDEFF3),
    onSecondary = Color(0xFF2A2F36),
    secondaryVariant = Color(0xFFF2F4F8),
    onSecondaryVariant = Color(0xFF4A5260),
    disabledSecondary = Color(0xFFF3F5F8),
    disabledOnSecondary = Color(0xFFB4BAC4),
    disabledSecondaryVariant = Color(0xFFF6F7FA),
    disabledOnSecondaryVariant = Color(0xFFC2C7D0),
    secondaryContainer = Color(0xFFF1F3F7),
    onSecondaryContainer = Color(0xFF6A7280),
    secondaryContainerVariant = Color(0xFFF6F7FA),
    onSecondaryContainerVariant = Color(0xFF8C93A0),
    tertiaryContainer = Color(0xFFE8F0FF),
    onTertiaryContainer = BrandBlue,
    tertiaryContainerVariant = Color(0xFFF0F5FF),
    // 页面比卡片深一档，卡片才是「浮起来」的那一层
    background = Color(0xFFF2F4F7),
    onBackground = Color(0xFF14171C),
    onBackgroundVariant = Color(0xFF6A7280),
    surface = Color(0xFFF4F6F9),
    onSurface = Color(0xFF14171C),
    surfaceVariant = Color(0xFFF2F4F7),
    onSurfaceSecondary = Color(0xFF3C424C),
    // 次级文字不用半透明黑：叠在浅蓝/米色容器上会偏色，直接给一个中性灰
    onSurfaceVariantSummary = Color(0xFF6A7280),
    onSurfaceVariantActions = BrandBlue,
    disabledOnSurface = Color(0xFFB4BAC4),
    surfaceContainer = Color(0xFFFFFFFF),
    onSurfaceContainer = Color(0xFF14171C),
    onSurfaceContainerVariant = Color(0xFF6A7280),
    surfaceContainerHigh = Color(0xFFF1F3F7),
    onSurfaceContainerHigh = Color(0xFF3C424C),
    surfaceContainerHighest = Color(0xFFE7EAF0),
    onSurfaceContainerHighest = Color(0xFF14171C),
    outline = Color(0xFFD6DBE4),
    dividerLine = Color(0xFFE9ECF1),
    sliderKeyPoint = Color(0x4DA3B3CD),
    sliderKeyPointForeground = Color(0xFF6EB5FF),
    sliderBackground = Color(0x0F000000),
)

private fun cleanDarkColors() = darkColorScheme(
    primary = Color(0xFF3B82F6),
    onPrimary = Color.White,
    primaryVariant = Color(0xFF2F6FDB),
    onPrimaryVariant = Color(0xFFA8C8FF),
    primaryContainer = Color(0xFF16253D),
    onPrimaryContainer = Color(0xFFD6E4FF),
    disabledPrimary = Color(0xFF253E64),
    disabledOnPrimary = Color(0xFF677993),
    disabledPrimaryButton = Color(0xFF253E64),
    disabledOnPrimaryButton = Color(0xFF677893),
    disabledPrimarySlider = Color(0xFF44587C),
    error = Color(0xFFFF7A6E),
    onError = Color(0xFF330B08),
    errorContainer = Color(0xFF3A1512),
    onErrorContainer = Color(0xFFFFD9D4),
    secondary = Color(0xFF23272E),
    onSecondary = Color(0xFFC9CFD8),
    secondaryVariant = Color(0xFF262B33),
    onSecondaryVariant = Color(0xFFB6BDC8),
    disabledSecondary = Color(0xFF24282E),
    disabledOnSecondary = Color(0xFF6B7280),
    disabledSecondaryVariant = Color(0xFF262B31),
    disabledOnSecondaryVariant = Color(0xFF7C838F),
    secondaryContainer = Color(0xFF23272E),
    onSecondaryContainer = Color(0xFF98A1AE),
    secondaryContainerVariant = Color(0xFF2A2F37),
    onSecondaryContainerVariant = Color(0xFF98A1AE),
    tertiaryContainer = Color(0xFF1B2A44),
    onTertiaryContainer = Color(0xFF8FBAFF),
    tertiaryContainerVariant = Color(0xFF20262F),
    background = Color(0xFF101216),
    onBackground = Color(0xFFE9ECF1),
    onBackgroundVariant = Color(0xFF98A1AE),
    surface = Color(0xFF121418),
    onSurface = Color(0xFFE9ECF1),
    surfaceVariant = Color(0xFF16191E),
    onSurfaceSecondary = Color(0xFFC3C9D3),
    onSurfaceVariantSummary = Color(0xFF98A1AE),
    onSurfaceVariantActions = Color(0xFF7FB0FF),
    disabledOnSurface = Color(0xFF6B7280),
    surfaceContainer = Color(0xFF191C21),
    onSurfaceContainer = Color(0xFFE9ECF1),
    onSurfaceContainerVariant = Color(0xFF98A1AE),
    surfaceContainerHigh = Color(0xFF23272E),
    onSurfaceContainerHigh = Color(0xFFC3C9D3),
    surfaceContainerHighest = Color(0xFF2D323A),
    onSurfaceContainerHighest = Color(0xFFE9ECF1),
    outline = Color(0xFF343A44),
    dividerLine = Color(0xFF272C34),
    sliderKeyPoint = Color(0x4D7A8AA6),
    sliderKeyPointForeground = Color(0xFF5DAAFF),
    sliderBackground = Color(0x26FFFFFF),
)

@Composable
fun FGymTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) cleanDarkColors() else cleanLightColors()
    val accentColors = if (dark) DarkAccents else LightAccents

    val view = LocalView.current
    val context = LocalContext.current
    if (!view.isInEditMode) {
        SideEffect {
            (context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }

    // 屏幕物理圆角只查一次：它不会随主题切换变化，只随「换到另一块屏」变化（会重建 Activity）
    val cardRadius = androidx.compose.runtime.remember(context) {
        cardRadiusFor(com.fgym.util.ScreenCorners.radiusDp(context))
    }

    CompositionLocalProvider(
        LocalAccents provides accentColors,
        LocalCardRadius provides cardRadius,
    ) {
        MiuixTheme(colors = colors, content = content)
    }
}
