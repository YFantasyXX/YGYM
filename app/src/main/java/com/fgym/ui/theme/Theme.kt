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
import com.fgym.data.prefs.UiPalette
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/* ────────────────────────────── 基础色板 ──────────────────────────────
 *
 * 这一版把「冷灰 + 深钴蓝」做彻底，不再在默认配色上打补丁。
 *
 * 三条规则：
 *
 * 1. **中性色不带蓝味**。以前页面 #F2F4F7、灰字 #6A7280 都掺了一点蓝，
 *    和主色叠在一起整屏发青，像没调过色的后台。现在页面走中性冷灰，
 *    文字走纯中性，蓝只出现在「可点的东西」上。
 * 2. **主色压深，暗色提亮**。浅色主题钴蓝 #1E48A6（白字对比 9:1），
 *    深色主题 #7EA6FA（近黑底上够跳，配深色前景）。同一个蓝，两种明度，
 *    不是一个值同时当填充和文字。
 * 3. **层级用亮度和留白，不用主色**。页面 < 卡片 < 凹槽 < 按下，
 *    相邻两层各差 6-10 级亮度；数字、标题一律墨色，主色只留给
 *    按钮、链接、选中态。
 */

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
    /**
     * 实心按钮的填充与前景。
     *
     * 深色主题里强调色要亮（当文字、图标、链接），但同一个亮色填大按钮会发灰；
     * 所以填充单独一档：更深、更饱和，配纯白字。浅色主题两者基本同色。
     */
    val actionFill: Color,
    val onActionFill: Color,
)

private val LightAccents = AccentColors(
    isDark = false,
    // 语义色同样降饱和：PR 不刺眼的琥珀、热身是不发光的灰青。
    // 红绿仍按中国市场习惯（涨红跌绿），只是从纯色改成带灰的暗红 / 暗绿，
    // 和整套低饱和底色放在一起不再像警告灯
    pr = Color(0xFF8C6220),
    onPr = Color.White,
    prContainer = Color(0xFFF6EDDD),
    warmup = Color(0xFF2F6470),
    onWarmup = Color.White,
    warmupContainer = Color(0xFFE4EEF0),
    rise = Color(0xFFB04A3E),
    fall = Color(0xFF3D7355),
    danger = Color(0xFFB4433A),
    onDanger = Color.White,
    dangerContainer = Color(0xFFFCE9E7),
    // 分类色：统一压到「低饱和 + 同明度」。
    // 原来是蓝 / 青 / 亮绿 / 琥珀 这种满饱和色，几条并排像霓虹灯条，
    // 和低饱和底色不在一个体系里；全部加灰，靠色相区分而不是靠亮度抢眼
    chart = listOf(
        Color(0xFF4A5F86),
        Color(0xFF37697A),
        Color(0xFF3D7355),
        Color(0xFF8A6A32),
        Color(0xFF5F5480),
        Color(0xFF855A6C),
        Color(0xFF5D6675),
    ),
    actionFill = Color(0xFF1E48A6),
    onActionFill = Color.White,
)

private val DarkAccents = AccentColors(
    isDark = true,
    pr = Color(0xFFD9AE72),
    onPr = Color(0xFF2A1D00),
    prContainer = Color(0xFF302819),
    warmup = Color(0xFF8FB8BE),
    onWarmup = Color(0xFF0B2226),
    warmupContainer = Color(0xFF1B2C30),
    rise = Color(0xFFD08A80),
    fall = Color(0xFF7FAE90),
    danger = Color(0xFFC97C72),
    onDanger = Color(0xFF2A1210),
    dangerContainer = Color(0xFF33201C),
    // 深色版同理：只提明度、不提饱和，避免在近黑底上炸成荧光
    chart = listOf(
        Color(0xFF7E93B5),
        Color(0xFF6E9AA4),
        Color(0xFF779E8A),
        Color(0xFFB39670),
        Color(0xFF9289AE),
        Color(0xFFAE8A9A),
        Color(0xFF8A919C),
    ),
    // 深色底上是近黑，填充色不能跟浅色一样压深，否则按钮整块糊进背景。
    // 同一色相提一档明度：#1E48A6 → #2A55C4
    actionFill = Color(0xFF2A55C4),
    onActionFill = Color.White,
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

private fun cleanLightColors(p: UiPalette) = lightColorScheme(
    primary = Color(p.accentLight),
    onPrimary = Color(p.onAccentLight),
    primaryVariant = Color(p.accentLight),
    onPrimaryVariant = Color(p.containerLight),
    // 完成态的组底色。Miuix 默认这里是 #5D9BFF（比 primary 还亮），
    // 一整列打满勾的组会变成一根荧光棒；改成浅钴蓝洗色，勾选徽标仍是实心蓝。
    primaryContainer = Color(p.containerLight),
    onPrimaryContainer = Color(p.onContainerLight),
    disabledPrimary = Color(0xFFC2D0F4),
    disabledOnPrimary = Color(0xFFF3F7FF),
    disabledPrimaryButton = Color(0xFFC2D0F4),
    disabledOnPrimaryButton = Color.White,
    disabledPrimarySlider = Color(0xFFB9C8EE),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFCE9E7),
    onErrorContainer = Color(0xFF4A0F0B),
    secondary = Color(0xFFEEF1F5),
    onSecondary = Color(0xFF2B313A),
    secondaryVariant = Color(0xFFF3F5F8),
    onSecondaryVariant = Color(0xFF4A5260),
    disabledSecondary = Color(0xFFF4F6F9),
    disabledOnSecondary = Color(0xFFB3BAC4),
    disabledSecondaryVariant = Color(0xFFF7F8FA),
    disabledOnSecondaryVariant = Color(0xFFC1C6CF),
    secondaryContainer = Color(0xFFF2F4F8),
    onSecondaryContainer = Color(0xFF5F6877),
    secondaryContainerVariant = Color(0xFFF7F8FB),
    onSecondaryContainerVariant = Color(0xFF828A98),
    tertiaryContainer = Color(p.containerLight),
    onTertiaryContainer = Color(p.accentLight),
    tertiaryContainerVariant = Color(0xFFEDF2FF),
    // 页面是中性冷灰，卡片纯白：两者差 12 级亮度，卡片边缘才立得住
    background = Color(0xFFEFF1F4),
    onBackground = Color(0xFF0F1217),
    onBackgroundVariant = Color(0xFF5A6472),
    surface = Color(0xFFF2F4F7),
    onSurface = Color(0xFF0F1217),
    surfaceVariant = Color(0xFFEDF0F4),
    onSurfaceSecondary = Color(0xFF333A45),
    // 次级文字不用半透明黑：叠在浅蓝/米色容器上会偏色，直接给一个中性灰
    onSurfaceVariantSummary = Color(0xFF5A6472),
    onSurfaceVariantActions = Color(p.accentLight),
    disabledOnSurface = Color(0xFFAFB6C1),
    surfaceContainer = Color(0xFFFFFFFF),
    onSurfaceContainer = Color(0xFF0F1217),
    onSurfaceContainerVariant = Color(0xFF5A6472),
    surfaceContainerHigh = Color(0xFFF3F5F8),
    onSurfaceContainerHigh = Color(0xFF333A45),
    surfaceContainerHighest = Color(0xFFE9ECF1),
    onSurfaceContainerHighest = Color(0xFF0F1217),
    outline = Color(0xFFD5DAE2),
    dividerLine = Color(0xFFE8EBF0),
    sliderKeyPoint = Color(0x4DA0B0C8),
    sliderKeyPointForeground = Color(p.accentLight),
    sliderBackground = Color(0x0F000000),
)

private fun cleanDarkColors(p: UiPalette) = darkColorScheme(
    // 深色主题的主色更亮：它同时是按钮底色和数据字色，
    // 近黑底上要够跳，按钮里的前景则压深，保证读得清
    primary = Color(p.accentDark),
    onPrimary = Color(p.onAccentDark),
    primaryVariant = Color(p.accentDark),
    onPrimaryVariant = Color(p.containerDark),
    primaryContainer = Color(p.containerDark),
    onPrimaryContainer = Color(p.onContainerDark),
    disabledPrimary = Color(0xFF24344F),
    disabledOnPrimary = Color(0xFF66788F),
    disabledPrimaryButton = Color(0xFF24344F),
    disabledOnPrimaryButton = Color(0xFF66788F),
    disabledPrimarySlider = Color(0xFF3C4F6E),
    error = Color(0xFFFF7A6E),
    onError = Color(0xFF330B08),
    errorContainer = Color(0xFF3A1512),
    onErrorContainer = Color(0xFFFFD9D4),
    secondary = Color(0xFF212730),
    onSecondary = Color(0xFFCBD2DC),
    secondaryVariant = Color(0xFF242B35),
    onSecondaryVariant = Color(0xFFB7BFCB),
    disabledSecondary = Color(0xFF222831),
    disabledOnSecondary = Color(0xFF6A7380),
    disabledSecondaryVariant = Color(0xFF242A32),
    disabledOnSecondaryVariant = Color(0xFF7A828F),
    secondaryContainer = Color(0xFF212730),
    onSecondaryContainer = Color(0xFF9AA4B2),
    secondaryContainerVariant = Color(0xFF282F39),
    onSecondaryContainerVariant = Color(0xFF9AA4B2),
    tertiaryContainer = Color(p.containerDark),
    onTertiaryContainer = Color(p.accentDark),
    tertiaryContainerVariant = Color(0xFF1E252F),
    // 页面压到近黑（不带蓝），卡片 #171B22：OLED 上圆角和间距都能读出来
    background = Color(0xFF090B0F),
    onBackground = Color(0xFFE9EDF3),
    onBackgroundVariant = Color(0xFF98A2B0),
    surface = Color(0xFF0B0E13),
    onSurface = Color(0xFFE9EDF3),
    surfaceVariant = Color(0xFF131720),
    onSurfaceSecondary = Color(0xFFC4CBD6),
    onSurfaceVariantSummary = Color(0xFF98A2B0),
    onSurfaceVariantActions = Color(p.accentDark),
    disabledOnSurface = Color(0xFF6B7480),
    surfaceContainer = Color(0xFF1A1F27),
    onSurfaceContainer = Color(0xFFE9EDF3),
    onSurfaceContainerVariant = Color(0xFF98A2B0),
    surfaceContainerHigh = Color(0xFF252B35),
    onSurfaceContainerHigh = Color(0xFFC4CBD6),
    surfaceContainerHighest = Color(0xFF2B313B),
    onSurfaceContainerHighest = Color(0xFFE9EDF3),
    outline = Color(0xFF333A45),
    dividerLine = Color(0xFF222831),
    sliderKeyPoint = Color(0x4D7A8AA6),
    sliderKeyPointForeground = Color(p.accentDark),
    sliderBackground = Color(0x26FFFFFF),
)

@Composable
fun FGymTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    palette: UiPalette = UiPalette.COBALT,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) cleanDarkColors(palette) else cleanLightColors(palette)
    // 图表第一条线跟着主题色走，其余语义色保持不变：
    // 换主题只会让「主数据」换色，热身/PR/涨跌仍然一眼能分出含义
    val baseAccents = if (dark) DarkAccents else LightAccents
    val accentColors = baseAccents.copy(
        chart = listOf(Color(if (dark) palette.accentDark else palette.accentLight)) +
            baseAccents.chart.drop(1),
        actionFill = Color(if (dark) palette.fillDark else palette.fillLight),
        onActionFill = Color(if (dark) palette.onFillDark else palette.onFillLight),
    )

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
