package com.fgym.ui.history

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fgym.AppContainer
import com.fgym.data.CardioRepository
import com.fgym.data.CardioType
import com.fgym.data.WorkoutRepository
import com.fgym.data.db.CardioSession
import com.fgym.data.db.SessionSummary
import com.fgym.ui.LocalBottomBarSpace
import com.fgym.ui.cardio.CardioEditHost
import com.fgym.ui.cardio.CardioRow
import com.fgym.ui.cardio.formatDurationCn
import com.fgym.ui.components.pressScale
import com.fgym.ui.components.EmptyState
import com.fgym.ui.components.StatCard
import com.fgym.ui.components.formatSessionDuration
import com.fgym.ui.components.formatVolume
import com.fgym.ui.rememberAppContainer
import com.fgym.ui.theme.Motion
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.fgym.ui.components.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Date
import java.util.Locale

class HistoryViewModel(
    private val repo: WorkoutRepository,
    private val cardioRepo: CardioRepository,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** 日历当前翻到的月份。翻月由界面驱动，这里只管查询 */
    private val _month = MutableStateFlow(YearMonth.now())
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    /**
     * 当前月份的完整训练摘要（半开区间 `[当月 1 日 0 点, 下月 1 日 0 点)`）。
     *
     * 日历的日期标记、月度汇总、当天记录列表全部用这一份。
     *
     * 以前它们都建立在「最近 200 条」上：练满 200 场之后往回翻月，
     * 更早月份的训练会凭空消失——同一天的有氧还在，训练却没了。
     * 现在按月查库，翻到哪个月就是哪个月的真实数据。
     *
     * 结果带 [MonthSessions.month] 标签：翻月时 `stateIn` 会先保留上个月的值，
     * 界面据此判断「这份数据是不是我要的那个月」，对不上就当没有，
     * 否则会看到「标题写 9 月、日历标记却是 8 月的」这种错位。
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val monthSessions: StateFlow<MonthSessions?> = _month
        .flatMapLatest { m ->
            repo.observeHistoryInRange(m.firstMillis(), m.nextMillis())
                .map { MonthSessions(m, it) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * 有没有任何已完成训练。
     *
     * 只用来判断首屏的空态。**不能用 [monthSessions] 判断**：当前月没练
     * 不代表历史上没练过，那样会让往回翻月的人以为记录全没了。
     * null = 还没查到（首帧），避免先闪一下「暂无训练记录」再变成日历。
     */
    val hasAnySession: StateFlow<Boolean?> = repo.observeSessionCount(0L)
        .map { it > 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setMonth(value: YearMonth) {
        if (_month.value != value) _month.value = value
    }

    /**
     * 搜索结果。
     *
     * 走关键词 SQL 而不是「拉最近 200 条再内存过滤」：搜索的典型场景就是
     * 找很久以前那次，只搜最近 200 条等于搜不到。匹配范围是训练名、备注、
     * 动作名三处任意命中，全历史。
     *
     * 为什么带 [HistorySearch.keyword]：结果要标出「这份数据对应哪个关键词」。
     * 输入框是即时更新的，查询要等 250ms 防抖 + 一次数据库往返；这期间
     * 界面靠 `keyword != query` 判断「还在搜」，而不是把上一次的结果
     * （甚至是别的关键词的结果）当成这次搜索的答案。
     */
    @OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val search: StateFlow<HistorySearch> = _query
        // 空串（清空搜索）立即生效：不然清空后还要等 250ms 才回到日历
        .debounce { kw -> if (kw.isBlank()) 0L else 250L }
        .distinctUntilChanged()
        .flatMapLatest { kw ->
            if (kw.isBlank()) {
                // 空关键词不查库：搜索列表只在有输入时才渲染
                flowOf(HistorySearch("", emptyList()))
            } else {
                repo.searchHistory(kw).map { HistorySearch(kw, it) }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            HistorySearch("", emptyList()),
        )

    /**
     * 全部有氧，搜索时按类型名和备注过滤。
     *
     * 不带 LIMIT：日历要能往回翻月份，只看最近 200 条会让半年前那些天
     * 凭空变空。有氧一天顶多一两条，全量拉下来也不重。
     */
    val cardio: StateFlow<List<CardioSession>> =
        combine(cardioRepo.observeAll(), _query) { list, keyword -> list to keyword }
            .map { (list, keyword) ->
                if (keyword.isBlank()) {
                    list
                } else {
                    list.filter {
                        CardioType.from(it.type).label.contains(keyword, true) ||
                            it.note.contains(keyword, true)
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<CardioSession>())

    fun setQuery(value: String) {
        _query.value = value
    }

    fun updateCardio(session: CardioSession) {
        viewModelScope.launch { cardioRepo.update(session) }
    }

    fun deleteCardio(id: Long) {
        viewModelScope.launch { cardioRepo.delete(id) }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer { HistoryViewModel(container.workoutRepository, container.cardioRepository) }
        }
    }
}

/**
 * 搜索结果里训练和有氧要排在一条时间线上，所以先统一成一个类型。
 *
 * 不用 `Pair<Long, Any>`：`when` 分支拿不到具体类型，取 id 还得强转。
 */
private sealed interface HistoryEntry {
    val time: Long

    class Workout(val session: SessionSummary) : HistoryEntry {
        override val time: Long get() = session.startTime
    }

    class CardioEntry(val session: CardioSession) : HistoryEntry {
        override val time: Long get() = session.startedAt
    }
}

/**
 * 某个月份的训练摘要，带上它属于哪个月。
 *
 * 为什么不直接返回 `List<SessionSummary>`：翻月时 `stateIn` 会保留上一次的值，
 * 界面拿到「上个月的数据」配上「这个月的标题」就会错位（日历标记、月汇总全错）。
 * 带上月份后，界面能一眼判断这份数据还能不能用。
 */
data class MonthSessions(
    val month: YearMonth,
    val sessions: List<SessionSummary>,
)

/**
 * 关键词搜索的结果，带上它对应的关键词。
 *
 * 和 [MonthSessions] 同一个理由：输入框即时更新、查询有防抖延迟，
 * 界面必须能分辨「这份结果是不是当前这个关键词的」。
 */
data class HistorySearch(
    val keyword: String,
    val sessions: List<SessionSummary>,
)

/**
 * 当月 1 日 0 点的毫秒时间戳。
 *
 * 用本地时区的日历日切月，不用 `month.startOfDay` 那种 UTC 写法：
 * 夏令时/时区偏移下按固定毫秒数切会漂。这里和下月的 [nextMillis] 配对，
 * 构成半开区间 `[firstMillis, nextMillis)`——跨零点结束的那场只会在一边。
 */
private fun YearMonth.firstMillis(): Long =
    atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** 下月 1 日 0 点（半开区间的右端点） */
private fun YearMonth.nextMillis(): Long =
    plusMonths(1).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

@Composable
fun HistoryScreen(onOpenSession: (Long) -> Unit) {
    val container = rememberAppContainer()
    val vm: HistoryViewModel = viewModel(factory = HistoryViewModel.factory(container))
    val search by vm.search.collectAsStateWithLifecycle()
    // 搜索结果只在关键词与当前输入一致时才算数：防抖 + 查库这段窗口里
    // 界面显示「正在搜索」，而不是把上一次的结果当成本次答案
    val sessions = search.sessions
    val cardio by vm.cardio.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val searching = query.isNotBlank() && search.keyword != query
    // 日历/月汇总/当天记录的数据源：按月区间查库，不受「最近 200 条」截断。
    // 翻月那一瞬间拿到的可能还是上个月的结果，月份对不上就当空处理，
    // 宁可让日历空一帧，也不能把上个月的标记画到这个月。
    val monthData by vm.monthSessions.collectAsStateWithLifecycle()
    val hasAnySession by vm.hasAnySession.collectAsStateWithLifecycle()

    val month by vm.month.collectAsStateWithLifecycle()
    val monthSessions = remember(monthData, month) {
        monthData?.takeIf { it.month == month }?.sessions ?: emptyList()
    }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    // 点某条有氧记录时打开编辑表单 —— 历史页里看到写错的记录，
    // 应该能就地改掉，而不是「去有氧页找那条」
    var editingCardio by remember { mutableStateOf<CardioSession?>(null) }

    // 只把当前月的数据按日期分组：日历只画当月那几格，不需要别的月份。
    // 这份数据来自区间查询，所以翻到半年前也有标记。
    val sessionsByDate = remember(monthSessions) {
        monthSessions.groupBy {
            Instant.ofEpochMilli(it.startTime).atZone(ZoneId.systemDefault()).toLocalDate()
        }
    }
    val cardioByDate = remember(cardio) {
        cardio.groupBy {
            Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        }
    }

    // 有氧没有 200 条上限（全量拉下来也不重），月汇总这里仍按月份内存过滤
    val monthCardio = remember(cardio, month) {
        cardio.filter {
            YearMonth.from(
                Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            ) == month
        }
    }

    // 搜索结果：两边都已经被关键词过滤过，这里只按时间倒序合成一条线
    val searchEntries = remember(sessions, cardio) {
        buildList {
            sessions.forEach { add(HistoryEntry.Workout(it)) }
            cardio.forEach { add(HistoryEntry.CardioEntry(it)) }
        }.sortedByDescending { it.time }
    }

    Scaffold(
        topBar = { SmallTopAppBar(title = "训练历史") },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            // 搜索框固定在顶部：翻到哪个月都能直接搜
            top.yukonga.miuix.kmp.basic.TextField(
                value = query,
                onValueChange = vm::setQuery,
                label = "搜索训练、有氧、备注或动作",
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )

            if (query.isNotBlank()) {
                // 搜索结果不受月份限制，是「全历史」的：训练三年下来几百条，
                // 用 Column + verticalScroll + forEach 会把每一张卡一次性全部组合出来，
                // 首页那一帧要排几百个节点。换成 LazyColumn，只组合屏幕内的那几张。
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = com.fgym.ui.components.BottomOverlayInset + LocalBottomBarSpace.current,
                    ),
                ) {
                    item {
                        if (searching) {
                            // 防抖 + 查库这段窗口：明确告诉用户还在搜，
                            // 而不是把上一次的结果（甚至别的关键词的结果）当答案
                            Text(
                                text = "正在搜索…",
                                style = MiuixTheme.textStyles.subtitle,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            val searchDuration =
                                sessions.sumOf { it.durationMs } + cardio.sumOf { it.durationMs }
                            Text(
                                text = buildString {
                                    append("找到 ${sessions.size} 次训练")
                                    if (cardio.isNotEmpty()) {
                                        append(" · ${cardio.size} 次有氧")
                                    }
                                    if (searchDuration > 0L) {
                                        append(" · 共 ")
                                        append(formatSessionDuration(searchDuration))
                                    }
                                },
                                style = MiuixTheme.textStyles.subtitle,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (searching) {
                        // 结果回来前不渲染列表：旧结果配新关键词会误导
                    } else if (searchEntries.isEmpty()) {
                        item {
                            Text(
                                text = "换个关键词试试，可以搜动作名、有氧类型",
                                style = MiuixTheme.textStyles.paragraph,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                    } else {
                        // 训练和有氧按时间交错成一条线，才是「那天发生了什么」
                        // 的真实顺序；分两块堆着看，还得自己在脑子里对齐日期
                        items(
                            items = searchEntries,
                            key = { entry ->
                                when (entry) {
                                    is HistoryEntry.Workout -> "session_${entry.session.id}"
                                    is HistoryEntry.CardioEntry -> "cardio_${entry.session.id}"
                                }
                            },
                        ) { entry ->
                            when (entry) {
                                is HistoryEntry.Workout -> SessionCard(
                                    session = entry.session,
                                    showDate = true,
                                    // 搜索时边打字边过滤：留下来的卡片滑到新位置，
                                    // 被筛掉的淡出，而不是整列「啪」地重排
                                    modifier = Modifier.animateItem(),
                                    onClick = { onOpenSession(entry.session.id) },
                                )

                                is HistoryEntry.CardioEntry -> CardioRow(
                                    session = entry.session,
                                    showDate = true,
                                    // 列表自己已经有 16dp 边距，卡片不再带
                                    horizontalPadding = 0.dp,
                                    modifier = Modifier.animateItem(),
                                    onClick = { editingCardio = entry.session },
                                )
                            }
                        }
                    }
                }
            } else if (hasAnySession == false && cardio.isEmpty()) {
                // 用「历史上有没有任何训练」判断，不是「当前月有没有」：
                // 当前月没练但半年前练过的人，翻月才能看到自己的记录
                EmptyState(text = "暂无训练记录")
            } else if (hasAnySession == null && cardio.isEmpty()) {
                // 首次查询还没回来（通常一帧内）。这里留空，避免先闪一下
                // 「暂无训练记录」再变成日历。有氧要是已经加载出来了就直接进日历。
                Spacer(Modifier.fillMaxWidth())
            } else {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = com.fgym.ui.components.BottomOverlayInset + LocalBottomBarSpace.current),
                ) {
                    MonthCalendar(
                        month = month,
                        sessionsByDate = sessionsByDate,
                        cardioByDate = cardioByDate,
                        selectedDate = selectedDate,
                        onSelectDate = { selectedDate = it },
                        onMonthChange = { next ->
                            // 月份是 ViewModel 的状态：改它就会触发对应区间的查询
                            vm.setMonth(next)
                            // 选中日跟着落到目标月，否则日历翻到 11 月、
                            // 下面还在显示「10月30日」的记录
                            selectedDate = when {
                                YearMonth.from(selectedDate) == next -> selectedDate
                                next == YearMonth.now() -> LocalDate.now()
                                else -> next.atDay(1)
                            }
                        },
                        onToday = {
                            vm.setMonth(YearMonth.now())
                            selectedDate = LocalDate.now()
                        },
                    )

                    Spacer(Modifier.height(12.dp))

                    // 月度汇总：以前翻日历只能看「哪天有训练」，一共练了多少
                    // 得自己数。三个数都是当前查看月份整月的，切换月份跟着变。
                    MonthSummary(
                        count = monthSessions.size,
                        durationMs = monthSessions.sumOf { it.durationMs },
                        volumeKg = monthSessions.sumOf { it.totalVolume.toDouble() }.toFloat(),
                        cardioCount = monthCardio.size,
                        cardioDurationMs = monthCardio.sumOf { it.durationMs },
                    )

                    Spacer(Modifier.height(16.dp))

                    // 换一天（或翻月）时，下面这块是整个换掉的。直接替换会「啪」
                    // 地同时换掉标题和整列卡片，眼睛得重新找位置；这里让新内容
                    // 淡入、从下方推上来自身高度的 1/24，旧内容 150ms 快速淡出，
                    // 明确表示「这块被换了」，而不是让人以为页面整体在跳。
                    AnimatedContent(
                        targetState = selectedDate,
                        transitionSpec = {
                            (
                                fadeIn(Motion.standard(Motion.DURATION_STANDARD)) +
                                    slideInVertically(
                                        animationSpec = Motion.decelerate(Motion.DURATION_STANDARD),
                                    ) { it / 24 }
                                ) togetherWith fadeOut(Motion.accelerate(Motion.DURATION_FAST))
                        },
                        label = "dayDetail",
                    ) { date ->
                        val daySessions = sessionsByDate[date].orEmpty()
                        val dayCardio = cardioByDate[date].orEmpty()
                        // 时长算的是「这天运动了多久」：两块加在一起。
                        // 分类明细在前面那行，这里再拆一遍就太碎了
                        val dayDuration = daySessions.sumOf { it.durationMs } +
                            dayCardio.sumOf { it.durationMs }
                        Column {
                            Text(
                                text = buildString {
                                    append("${date.monthValue}月${date.dayOfMonth}日 · ")
                                    if (daySessions.isNotEmpty()) {
                                        append("${daySessions.size} 次训练")
                                    }
                                    if (daySessions.isNotEmpty() && dayCardio.isNotEmpty()) {
                                        append(" · ")
                                    }
                                    if (dayCardio.isNotEmpty()) {
                                        append("${dayCardio.size} 次有氧")
                                    }
                                    if (daySessions.isEmpty() && dayCardio.isEmpty()) {
                                        append("0 次训练")
                                    }
                                    if (dayDuration > 0L) {
                                        append(" · ")
                                        append(formatSessionDuration(dayDuration))
                                    }
                                },
                                style = MiuixTheme.textStyles.subtitle,
                            )
                            Spacer(Modifier.height(8.dp))

                            if (daySessions.isEmpty() && dayCardio.isEmpty()) {
                                Text(
                                    text = "这天没有记录",
                                    style = MiuixTheme.textStyles.paragraph,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(vertical = 12.dp),
                                )
                            } else {
                                // 训练和有氧按开始时刻倒序混排：分组摆的话，
                                // 「先跑 30 分钟再练」和「练完再跑」在界面上长得
                                // 一模一样，看不出当天真实的顺序
                                buildList {
                                    daySessions.forEach { add(HistoryEntry.Workout(it)) }
                                    dayCardio.forEach { add(HistoryEntry.CardioEntry(it)) }
                                }
                                    .sortedByDescending { it.time }
                                    .forEach { entry ->
                                        when (entry) {
                                            is HistoryEntry.Workout -> SessionCard(
                                                session = entry.session,
                                                onClick = { onOpenSession(entry.session.id) },
                                            )

                                            is HistoryEntry.CardioEntry -> CardioRow(
                                                session = entry.session,
                                                // 日期已经写在上面那行标题里
                                                showDate = false,
                                                // 外层 Column 已经有 16dp，卡片不再带
                                                horizontalPadding = 0.dp,
                                                onClick = { editingCardio = entry.session },
                                            )
                                        }
                                    }
                            }
                        }
                    }
                }
            }
        }
    }

    CardioEditHost(
        session = editingCardio,
        onDismiss = { editingCardio = null },
        onUpdate = { vm.updateCardio(it) },
        onDelete = { vm.deleteCardio(it) },
    )
}

/**
 * 月度汇总：次数 / 总时长 / 总容量，下面一行单列有氧。
 *
 * 时长超过一小时按小时给（4.5 小时），不到一小时按分钟给（45 分钟）——
 * 三种量级放在同一行里，固定单位会有一个数字小得看不出差别。
 *
 * 有氧不进上面那三格：容量、训练次数、连续周数这些指标的口径都是力量训练，
 * 把有氧拌进去会让以前的数字全部变样，也没法再和以前比。
 */
@Composable
private fun MonthSummary(
    count: Int,
    durationMs: Long,
    volumeKg: Float,
    cardioCount: Int,
    cardioDurationMs: Long,
) {
    val hours = durationMs / 3_600_000.0
    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatCard(
                    title = "本月训练",
                    value = count.toString(),
                    subtitle = "次",
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    title = "总时长",
                    value = if (hours >= 1.0) {
                        String.format(Locale.CHINA, "%.1f", hours)
                    } else {
                        (durationMs / 60_000L).toString()
                    },
                    subtitle = if (hours >= 1.0) "小时" else "分钟",
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    title = "总容量",
                    value = formatVolume(volumeKg),
                    subtitle = "kg",
                    modifier = Modifier.weight(1f),
                )
            }
            // 这个月一条有氧都没有时整行不画：常驻一条 0 次有氧只会占位置
            if (cardioCount > 0) {
                top.yukonga.miuix.kmp.basic.HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MiuixTheme.colorScheme.dividerLine,
                )
                Text(
                    text = "本月有氧 $cardioCount 次 · ${formatDurationCn(cardioDurationMs)}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** 月历：有训练的日子高亮，只有有氧的日子淡一点；点击查看当天记录 */
@Composable
private fun MonthCalendar(
    month: YearMonth,
    sessionsByDate: Map<LocalDate, List<SessionSummary>>,
    cardioByDate: Map<LocalDate, List<CardioSession>>,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onMonthChange: (YearMonth) -> Unit,
    onToday: () -> Unit,
) {
    // 翻到几个月前想回来，一个 ‹ › 只能退一个月，往回退十几次实在难受，
    // 所以标题旁给一条「回到今天」的直达路径；已在今天时它不出现，不占位置
    val thisMonth = YearMonth.now()
    val today = LocalDate.now()
    val showToday = month != thisMonth || selectedDate != today
    // 未来月份必然是空的，能翻过去只会多一次回头，所以到本月为止
    val canGoNext = month < thisMonth

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onMonthChange(month.minusMonths(1)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "上个月",
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${month.year}年${month.monthValue}月",
                        style = MiuixTheme.textStyles.subtitle,
                        textAlign = TextAlign.Center,
                    )
                    if (showToday) {
                        Spacer(Modifier.width(8.dp))
                        TodayChip(onClick = onToday)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canGoNext) {
                            onMonthChange(month.plusMonths(1))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "下个月",
                        tint = if (canGoNext) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else {
                            MiuixTheme.colorScheme.disabledOnSurface
                        },
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            val firstDay = month.atDay(1)
            val offset = firstDay.dayOfWeek.value - 1
            val daysInMonth = month.lengthOfMonth()
            val rows = ((offset + daysInMonth) + 6) / 7

            repeat(rows) { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { col ->
                        val cellIndex = row * 7 + col
                        val dayNumber = cellIndex - offset + 1
                        Box(modifier = Modifier.weight(1f)) {
                            if (dayNumber in 1..daysInMonth) {
                                val date = month.atDay(dayNumber)
                                DayCell(
                                    date = date,
                                    hasSession = sessionsByDate[date]?.isNotEmpty() == true,
                                    hasCardio = cardioByDate[date]?.isNotEmpty() == true,
                                    selected = date == selectedDate,
                                    onClick = { onSelectDate(date) },
                                )
                            } else {
                                Spacer(Modifier.aspectRatio(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 日历标题旁的「回到今天」小胶囊。
 *
 * 只做一件事：把查看位置拉回今天。翻到三个月前再想回来，靠 ‹ › 要点三次以上，
 * 这个按钮一次到位；已经在今天时它不出现，不会让人以为是个常驻入口。
 */
@Composable
private fun TodayChip(onClick: () -> Unit) {
    Text(
        text = "回到今天",
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = MiuixTheme.colorScheme.primary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = com.fgym.ui.theme.Radius.Pill))
            .background(MiuixTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun DayCell(
    date: LocalDate,
    hasSession: Boolean,
    hasCardio: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val textColor = when {
        selected -> MiuixTheme.colorScheme.onPrimary
        // 只有有氧的日子也算「这天有内容」，日期不能灰下去
        hasSession || hasCardio -> MiuixTheme.colorScheme.onSurface
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = Modifier
            .padding(2.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .pressScale(pressedScale = 0.85f)
            .clip(CircleShape)
            .background(
                if (selected) MiuixTheme.colorScheme.primary else Color.Transparent
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${date.dayOfMonth}",
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
        )
        // 日期下方一个小圆点：实心 = 有力量训练，半透明 = 只有有氧。
        // 只用「有没有点」区分的话，纯跑步的日子看上去和举铁那天一模一样，
        // 但点进去发现一条训练记录都没有，会以为日历在骗人
        if (hasSession || hasCardio) {
            val dotColor = if (selected) {
                MiuixTheme.colorScheme.onPrimary
            } else {
                MiuixTheme.colorScheme.primary
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(if (hasSession) dotColor else dotColor.copy(alpha = 0.38f)),
            )
        }
    }
}

@Composable
private fun SessionCard(
    session: SessionSummary,
    onClick: () -> Unit,
    showDate: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            // 按下时轻微缩小：卡片有圆角和阴影，水波纹画在上面像贴纸，
            // 尺寸变化才有「按下去」的实体感
            .pressScale()
            .padding(vertical = 4.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = session.name,
                        style = MiuixTheme.textStyles.main,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // fill = false：名字短的时候标记紧跟名字，长的时候
                        // 由名字让位截断，标记不会被挤出屏幕
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (session.prCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        PrBadge(session.prCount)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${session.exerciseCount} 动作 · ${session.setCount} 组 · " +
                        "容量 ${formatVolume(session.totalVolume)} kg",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (session.note.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = session.note,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = SimpleDateFormat(
                        if (showDate) "MM-dd HH:mm" else "HH:mm",
                        Locale.CHINA,
                    ).format(Date(session.startTime)),
                    style = MiuixTheme.textStyles.paragraph,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(2.dp))
                // 时长放在时间下面：以前这一栏只有一个开始时刻，
                // 想知道练了多久得进去看
                Text(
                    text = formatSessionDuration(session.durationMs),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

/** 这次训练出了 PR 的小标记 */
@Composable
private fun PrBadge(count: Int) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(com.fgym.ui.theme.Radius.Badge))
            // PR 统一用金色：训练页的 PR 角标、左滑的 PR 按钮都是这一族，
            // 这里以前是蓝色，同一个含义在三处长得不一样
            .background(com.fgym.ui.theme.LocalAccents.current.prContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = if (count > 1) "PR ×$count" else "PR",
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = com.fgym.ui.theme.LocalAccents.current.pr,
        )
    }
}
