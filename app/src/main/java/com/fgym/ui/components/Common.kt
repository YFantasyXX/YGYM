package com.fgym.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Dp
import com.fgym.ui.theme.LocalCardRadius
import com.fgym.ui.theme.Motion
import com.fgym.ui.theme.Radius
import com.fgym.ui.theme.Spacing
import top.yukonga.miuix.kmp.basic.Surface
import java.util.Locale

/**
 * 卡片内部的「凹槽」底色：输入框、迷你胶囊、进度条轨道。
 *
 * 不能直接用 surfaceContainer —— Card 本身就是 surfaceContainer，画上去等于没画
 * （模板编辑里「休息」「设为热身」曾经看起来像两段普通文字）；也不能用 surface，
 * 那是页面色，深色下比卡片还黑，会像挖了个洞。用 onSurface 的极低透明度叠一层，
 * 深浅两套主题下都能稳定看出边界，且不需要再记一套色值。
 */
@Composable
fun cardInsetColor(alpha: Float = 0.07f): Color =
    MiuixTheme.colorScheme.onSurface.copy(alpha = alpha)

/** 页面分组标题 */
@Composable
fun SectionHeader(    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 左边距必须是 16（= Spacing.Gutter），和卡片对齐。
            // 原来这里写 20，分组标题比下面的卡片多缩进 4dp，两行文字左边缘
            // 差一点点，看起来就像没对齐——这种「差 4dp」比差 20dp 更刺眼。
            .padding(horizontal = Spacing.Gutter, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            // 分区标题原来和正文小字同一个灰，扫视时抓不住分界。
            // 用次一级正文色 + 半粗：层级清楚，又不至于比卡片里的标题更抢眼
            style = MiuixTheme.textStyles.subtitle,
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            fontWeight = FontWeight.Medium,
        )
        trailing?.invoke()
    }
}

/** 空状态 */
@Composable
fun EmptyState(
    text: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = Icons.Outlined.Inbox,
    action: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 原来上下各 32dp + 46dp 图标 + 12dp 间距 ≈ 150dp，
            // 统计页两张空卡片叠起来就是一屏的空白，页面看起来像没做完。
            // 收到 18dp / 36dp：还是能看出「这里暂时没内容」，但不占版面。
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    // 和卡片同色的话这圈等于没画，图标像浮在空气里
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "",
                    modifier = Modifier.size(18.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(
            text = text,
            style = MiuixTheme.textStyles.paragraph,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            action()
        }
    }
}

/**
 * 数字步进器：胶囊形外壳 + 圆形加减按钮，中间数字可直接点击输入。
 *
 * 传了 [dialMax] 的（重量）还可以**长按**数字，弹出一个圆形刻度盘：
 * 绕圈拖动，一圈就是整个量程，每格 [step]。± 一次 2.5kg 的活
 * 交给它一次到位（70 → 100 不用点 12 下）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NumberStepper(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 2.5f,
    unit: String = "",
    allowNegative: Boolean = false,
    /**
     * 长按刻度盘的量程上限。为空 = 不启用（次数这类没有「绕一圈」的概念）。
     */
    dialMax: Float? = null,
    /**
     * 行身份。列表回收行槽位时（组数增减、动作卡换序），
     * 输入态必须跟着「哪一组」走，而不是跟着屏幕上的格子走。
     *
     * 不给的话 remember 不按任何东西重置：被复用到的那一行会直接
     * 以编辑态出现、带着上一行的数字，挂载后还会抢焦点把键盘弹起来
     * —— 表现就是「勾完一组，页面自己滚到别处」。
     */
    rememberKey: Any? = null,
    /**
     * 小一号。递减段那种从属行用：24dp 圆钮 + 更窄的数字位 + 12.5sp。
     * 主行的加减号维持 30dp —— 训练时按得最多，缩小了不好按。
     */
    compact: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val bringIntoView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var editing by remember(rememberKey) { mutableStateOf(false) }
    var dialOpen by remember(rememberKey) { mutableStateOf(false) }
    var text by remember(rememberKey) { mutableStateOf("") }
    // 记录是否真正获得过焦点：刚显示时 onFocusChanged 会先报一次 false
    var hasFocused by remember(rememberKey) { mutableStateOf(false) }

    val displayText = if (value == value.toInt().toFloat()) {
        value.toInt().toString() + unit
    } else {
        // 固定 Locale.US：这里的文本会反过来被 toFloatOrNull() 解析。
        // 走默认 Locale 的话，德语/法语环境会格式化成 "12,5"，
        // 点进输入态时预填的就是逗号，再提交时解析失败 → 改动静默丢失。
        String.format(java.util.Locale.US, "%.1f%s", value, unit)
    }

    fun exitEditing() {
        editing = false
        hasFocused = false
        text = ""
        focusManager.clearFocus()
    }

    /** 提交输入，返回可继续加减的基准值 */
    fun commit(): Float {
        val parsed = text.toFloatOrNull()
        val valid = parsed != null && (allowNegative || parsed >= 0f)
        val result = parsed ?: value
        if (valid) onValueChange(result)
        exitEditing()
        return result
    }

    // 键盘弹出后把输入框滚进可视区。
    //
    // key 只用 editing，绝对不能带上 ime.bottom：键盘动画期间 insets
    // 每一帧都在变，写进 key 等于每帧重启协程 —— 每次重启都会重新发起
    // bringIntoView，列表被一路往上拽，用户看到的就是「页面位置移位」。
    // 现在只在「刚进入输入态」时等键盘动画走完滚一次，之后不再动。
    LaunchedEffect(editing) {
        if (!editing) return@LaunchedEffect
        kotlinx.coroutines.delay(260)
        runCatching { bringIntoView.bringIntoView() }
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.Control))
            // 凹槽层：卡片是 surfaceContainer，步进器要再深一档才看得出「这是一个控件」。
            // 原来和卡片同色，两个圆形加减号看起来是直接贴在卡片上的。
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = if (compact) 2.dp else 3.dp, vertical = if (compact) 2.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        StepButton(
            icon = Icons.Filled.Remove,
            description = "减少",
            buttonSize = if (compact) 24.dp else 30.dp,
            iconSize = if (compact) 12.dp else 15.dp,
            onClick = {
                val base = if (editing) commit() else value
                val next = base - step
                onValueChange(if (next < 0f && !allowNegative) 0f else next)
            },
        )

        // 数字区：点击进入输入态
        Box(
            modifier = Modifier
                .width(if (compact) 46.dp else 58.dp)
                .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Small))
                .then(
                    if (!editing) {
                        // 长按开刻度盘、单击进输入态。
                        // 不能用「clickable + 另挂一个长按检测」：clickable 没有长按超时，
                        // 长按松手会被它当成一次点击，刻度盘刚开就进入编辑态。
                        // combinedClickable 自带「长按后不再触发点击」的互斥。
                        Modifier.combinedClickable(
                            onClick = {
                                text = if (value == value.toInt().toFloat()) {
                                    value.toInt().toString()
                                } else {
                                    String.format(java.util.Locale.US, "%.1f", value)
                                }
                                hasFocused = false
                                editing = true
                            },
                            onLongClick = if (dialMax != null) ({ dialOpen = true }) else null,
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (editing) {
                BasicTextField(
                    value = text,
                    onValueChange = { input ->
                        if (input.length <= 6 && input.all { it.isDigit() || it == '.' }) {
                            text = input
                            // 边输边交。用户多半不会去点键盘上的「完成」，也不会先点到别处
                            // 让输入框失焦，而是输完就直接去点「复制上一组」「添加一组」
                            // 或者打勾——这些动作都是读库的，值留在文本框里就等于没填。
                            // 「明明填了 50，复制上一组出来是 43」就是这条路径：
                            // 库里还是上一轮的 43，复制拿到的是它。
                            // 解析不出来（空串、只输了个小数点）时不动，退出编辑仍走 commit()。
                            val parsed = input.toFloatOrNull()
                            if (parsed != null && (allowNegative || parsed >= 0f) && parsed != value) {
                                onValueChange(parsed)
                            }
                        }
                    },
                    textStyle = TextStyle(
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = if (compact) 12.5.sp else 15.sp,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium,
                    ),
                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { commit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 24.dp)
                        .bringIntoViewRequester(bringIntoView)
                        .focusRequester(focusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                hasFocused = true
                            } else if (hasFocused) {
                                // 真正的失焦（点到别处）才提交
                                commit()
                            }
                        },
                )
                LaunchedEffect(Unit) {
                    // 输入框挂载后请求焦点
                    kotlinx.coroutines.delay(60)
                    runCatching { focusRequester.requestFocus() }
                }
            } else {
                Text(
                    text = displayText,
                    style = MiuixTheme.textStyles.main,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = if (compact) 12.5.sp else 15.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(vertical = if (compact) 3.dp else 5.dp),
                )
            }
        }

        StepButton(
            icon = Icons.Filled.Add,
            description = "增加",
            buttonSize = if (compact) 24.dp else 30.dp,
            iconSize = if (compact) 12.dp else 15.dp,
            onClick = {
                val base = if (editing) commit() else value
                onValueChange(base + step)
            },
        )
    }

    // 长按唤起的刻度盘。Dialog 是独立窗口，挂在哪一层都不影响布局。
    if (dialOpen && dialMax != null) {
        WeightDialDialog(
            initialValue = value,
            step = step,
            max = dialMax,
            onCommit = onValueChange,
            onDismiss = { dialOpen = false },
        )
    }
}

@Composable
private fun StepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    buttonSize: androidx.compose.ui.unit.Dp = 30.dp,
    iconSize: androidx.compose.ui.unit.Dp = 15.dp,
    onClick: () -> Unit,
) {
    // 主题色必须在组合期读出来：MiuixTheme.colorScheme 是 @Composable getter，
    // 在 drawBehind 的绘制 lambda 里取不到。
    // 圆钮要比凹槽浅一档才有「凸起」感：浅色主题用卡片白，深色主题的卡片色比凹槽还深，
    // 得往上借 highest（#2D323A）才不是一颗陷进去的圆。
    val fill = if (com.fgym.ui.theme.LocalAccents.current.isDark) {
        MiuixTheme.colorScheme.surfaceContainerHighest
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val rim = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)

    Box(
        modifier = Modifier
            .size(buttonSize)
            // pressScale 必须在 clip/drawBehind 之前：缩放层要包住整个圆，
            // 原来放在 background 之后，按下去只有图标在缩，圆圈纹丝不动
            .pressScale(pressedScale = 0.82f)
            .clip(CircleShape)
            // 玻璃面：底色 + 顶部受光 + 1dp 边缘亮线。
            // 原来只有一层纯 surface，在 cardInset 底上是一个「挖出来的洞」，
            // 和旁边的玻璃按钮不是一个材质。纯 Canvas 三个圆，没有着色器。
            .drawBehind {
                drawCircle(color = fill)
                drawCircle(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.10f),
                        0.62f to Color.Transparent,
                    )
                )
                drawCircle(
                    color = rim,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            // 30dp 的圆上水波纹几乎看不清，得靠尺寸变化
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(iconSize),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 胶囊选择标签
 */
@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    // 选中/取消原来是瞬间换色，一排标签连着点几个就像在闪。
    // 底色与文字各走一段过渡；按下再缩到 0.96 弹回，给一个「确实按到了」
    // 的实感——胶囊很小，只靠颜色变化反馈不够。
    // 选中态从「实心主色块」改成「主色淡底 + 主色字」。
    // 动作库顶部有两排筛选（分类 / 器械），两行各有一个实心蓝药丸并排，
    // 整页最重的两个色块全压在标题下面，真正的列表反而退到后面去了。
    // 淡底一样能标出选中，但不会和内容抢眼睛。
    val dark = com.fgym.ui.theme.LocalAccents.current.isDark
    val background by animateColorAsState(
        targetValue = if (selected) {
            MiuixTheme.colorScheme.primary.copy(alpha = if (dark) 0.22f else 0.12f)
        } else {
            // 未选中用凹槽色：原来用 surfaceContainer，放在卡片里等于没有底色，
            // 一排标签只剩文字在飘
            MiuixTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = Motion.color(),
        label = "chipBackground",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            if (dark) MiuixTheme.colorScheme.onSurfaceVariantActions
            else MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        },
        animationSpec = Motion.color(),
        label = "chipContent",
    )

    // 用 Box 显式裁剪成胶囊，避免依赖组件默认 shape
    Box(
        modifier = Modifier
            .pressScale(pressedScale = 0.94f)
            .clip(RoundedCornerShape(percent = Radius.Pill))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) {
                androidx.compose.ui.text.font.FontWeight.SemiBold
            } else {
                androidx.compose.ui.text.font.FontWeight.Normal
            },
            color = contentColor,
            maxLines = 1,
        )
    }
}

/* ───────────────────────── 设置页通用组件 ───────────────────────── */


/**
 * 统一圆角 + 统一描边的卡片。
 *
 * 圆角取 [LocalCardRadius]（跟随本机屏幕物理圆角算出），不再写死数字：
 * 大圆角机型上卡片更圆、小圆角机型上更方，和屏幕比例是协调的。
 *
 * **同心规则**：卡片圆角 = 卡片内缩（[Spacing.CardPadding]，16）+ 内层控件圆角
 * （[Radius.Control]，12）。三者必须一起改，否则内层弧线会顶出外弧，
 * 角上那道缝宽窄不均，肉眼就是「歪的」——vc184 的 22dp 就踩了这个坑。
 *
 * 另外加了一条 1dp 的极淡描边（onSurface 6%）。纯色块配大圆角会显得「软塌」，
 * 有这条边形状才立得住；深浅色都由 onSurface 派生，不用各写一套。
 *
 * 各页面统一 import 这一个 `Card`，而不是 60 多处各写一遍 `cornerRadius`——
 * 散着写迟早改不齐（这个项目的圆角以前就吃过一次「各处 12/14/16 混用」的亏）。
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val radius = LocalCardRadius.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(radius)
    // 浅色主题下卡片是纯白、页面是浅灰：只靠 1dp 描边分层，
    // 在白光/低亮度屏上那圈边基本看不见，整页像一张纸。
    // 补一层很淡的投影（不是 Material 那种大阴影），卡片边缘才立起来。
    // 深色主题不加投影：黑底上的阴影等于没有，反而让圆角发脏。
    val dark = com.fgym.ui.theme.LocalAccents.current.isDark
    // 描边画在调用方给的 padding 之后，所以贴的是卡片真实边缘
    val rim = if (dark) {
        Color.White.copy(alpha = 0.06f)
    } else {
        Color.Black.copy(alpha = 0.045f)
    }
    val elevation = if (dark) {
        modifier
    } else {
        modifier.shadow(
            elevation = 6.dp,
            shape = shape,
            clip = false,
            ambientColor = Color(0x140E1728),
            spotColor = Color(0x140E1728),
        )
    }
    // 可点击的卡片补一层按压反馈：MIUIX 自带的 indication 在这类大圆角卡片上
    // 几乎看不见（水波纹被圆角裁掉大半），点下去像没反应。
    // pressScale 放在描边之前，缩放才能包住整张卡（含那 1dp 边）；
    // 它内部在手指移动超过 touchSlop 后会自动取消按压，所以不影响拖动排序。
    val framed = if (onClick != null) {
        elevation.pressScale(pressedScale = 0.985f).border(1.dp, rim, shape)
    } else {
        elevation.border(1.dp, rim, shape)
    }

    if (onClick != null) {
        MiuixCard(
            modifier = framed,
            cornerRadius = radius,
            onClick = onClick,
            content = content,
        )
    } else {
        MiuixCard(
            modifier = framed,
            cornerRadius = radius,
            content = content,
        )
    }
}

/** 设置分组卡片：卡片本身不带内边距，由行自己控制，行与行之间用 [SettingsDivider] 隔开 */
@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.Gutter),
    ) {
        Column(modifier = Modifier.padding(vertical = 2.dp), content = content)
    }
}

/** 行内分隔线，默认从图标右侧开始，视觉上像一条被截断的细线 */
@Composable
fun SettingsDivider(startIndent: Dp = 58.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startIndent)
            .height(0.5.dp)
            .background(MiuixTheme.colorScheme.dividerLine)
    )
}

/** 设置行左侧的圆角图标徽章 */
@Composable
fun SettingsIconBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color = MiuixTheme.colorScheme.primary,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(Radius.Badge))
            .background(tint.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "",
            modifier = Modifier.size(17.dp),
            tint = tint,
        )
    }
}

/**
 * 设置行。
 *
 * 左侧图标 + 标题（可带副标题），右侧依次是当前值、自定义尾部（开关/步进器）、箭头。
 * 传入 [onClick] 时整行可点，用于打开选择面板或跳转。
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconTint: androidx.compose.ui.graphics.Color = MiuixTheme.colorScheme.primary,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 按下时整行轻微缩小。设置页是全应用点击最频繁的地方，
            // 原来只有水波纹，行高又大（水波纹几乎看不见），反馈非常弱。
            .then(
                if (onClick != null) {
                    Modifier
                        .pressScale(pressedScale = 0.985f)
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .heightIn(min = 52.dp)
            .padding(horizontal = Spacing.Gutter, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            SettingsIconBadge(icon = icon, tint = iconTint)
            Spacer(Modifier.width(Spacing.IconGap))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MiuixTheme.textStyles.main)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MiuixTheme.textStyles.paragraph,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
        if (showChevron) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = "",
                modifier = Modifier.size(18.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f),
            )
        }
    }
}

/** 卡片内的说明文字 */
@Composable
fun SettingsHint(
    text: String,
    modifier: Modifier = Modifier,
    top: Dp = 0.dp,
    bottom: Dp = 12.dp,
    startIndent: Dp = Spacing.Gutter,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = modifier.padding(start = startIndent, end = 16.dp, top = top, bottom = bottom),
    )
}

/** 键值信息行 */
@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.paragraph,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        // 值靠右对齐，长文本（如链接）换行后仍贴右边
        Text(
            text = value,
            style = MiuixTheme.textStyles.paragraph,
            color = MiuixTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.4f),
        )
    }
}

/** 统计小卡片 */
@Composable
fun StatCard(
    title: String,
    value: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            // 窄屏（320dp）或大字体下不换行、不溢出：四张卡按权重平分宽度，
            // 文字超出就省略，整行高度不会跳
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            // 等宽数字（tnum）：不然 9→10 这种位数变化会让整张卡重新排版，
            // 一行四张卡时其余三张跟着左右挪，数字跳一下很显眼
            style = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
            // 数值用正文墨色，不再用主色：首页三张卡、设置页概览、有氧卡
            // 原来三种写法（蓝 / 黑 / 黑），同一屏里数字颜色不一样最像"没调过"。
            // 主色只留给可点的东西（链接、选中态、按钮）。
            color = MiuixTheme.colorScheme.onSurfaceContainer,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 格式化容量显示，如 12.5k */
fun formatVolume(kg: Float): String = when {
    kg >= 100000 -> String.format(Locale.CHINA, "%.1fw", kg / 10000)
    // 一万到十万也是「万」，除的必须是 10000：以前这里写的 1000，
    // 50000 kg 会显示成 50.0w（等于说成 50 万），跨过 10 万又突然变小
    kg >= 10000 -> String.format(Locale.CHINA, "%.1fw", kg / 10000)
    kg >= 1000 -> String.format(Locale.CHINA, "%.1fk", kg / 1000)
    else -> kg.toInt().toString()
}

/**
 * 训练时长。
 *
 * 超过一小时写成「1 小时 12 分」而不是「72 分钟」——后者在列表里读起来
 * 还要自己换算一次。不足一分钟单独给一句话，避免出现「0 分钟」这种像没练过的结果。
 */
fun formatSessionDuration(millis: Long): String {
    val minutes = (millis / 60_000L).coerceAtLeast(0L)
    if (minutes < 1L) return "不到 1 分钟"
    val hours = minutes / 60L
    val rest = minutes % 60L
    return when {
        hours == 0L -> "$rest 分钟"
        rest == 0L -> "$hours 小时"
        else -> "$hours 小时 $rest 分"
    }
}

/**
 * 组内用时：两次休息之间的间隔（见 util/SetClock）。
 *
 * 不过 1 分钟直接给秒 —— 「45s」比「0 分钟」有意义；超过 1 小时退成 h:mm。
 * 0 表示没记录（还没做的组、v15 及更早的老记录），返回空串，
 * 由调用方决定是留白还是整格不画：不能显示成「0s」。
 */
fun formatSetDuration(millis: Long): String {
    if (millis <= 0L) return ""
    val s = (millis / 1000L).coerceAtLeast(1L)
    return when {
        s < 60L -> "${s}s"
        s < 3600L -> "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
        else -> "${s / 3600}h${((s % 3600) / 60).toString().padStart(2, '0')}"
    }
}

/**
 * 文字按钮（MIUIX 的 TextButton 只接受 text 参数，这里提供带点击态的通用版本）
 */
@Composable
fun ActionText(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: androidx.compose.ui.graphics.Color = MiuixTheme.colorScheme.primary,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.button,
        color = if (enabled) color else MiuixTheme.colorScheme.disabledOnSurface,
        modifier = modifier
            // 文字按钮没有底色，水波纹落在透明区域上几乎看不见；
            // 缩一下才有「按到了」的实感（训练页「+ 添加一组」「复制上一组」用得最多）
            .pressScale(pressedScale = 0.94f, enabled = enabled)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}
