package com.fgym.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fgym.AppContainer
import com.fgym.data.WorkoutRepository
import com.fgym.data.db.BodyMetric
import com.fgym.data.db.CategoryVolume
import com.fgym.data.db.ExercisePr
import com.fgym.data.prefs.SettingsRepository
import com.fgym.util.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class StatsUiState(
    val weekVolumes: List<Pair<String, Float>> = emptyList(),
    val categoryVolumes: List<CategoryVolume> = emptyList(),
    val personalRecords: List<ExercisePr> = emptyList(),
    val weightTrend: List<Pair<String, Float>> = emptyList(),
    val muscleLoads: List<com.fgym.data.db.MuscleLoad> = emptyList(),
    /** key = LiftPattern.value；只包含真的攒出样本的档 */
    val curves: Map<Int, com.fgym.data.PatternCalibration> = emptyMap(),
    /** 当前图表区间的周数 */
    val weeks: Int = 8,
    /** 本周 / 上周、本月 / 上月的训练次数与容量 */
    val compare: PeriodCompare = PeriodCompare(),
)

/** 一个自然周/月里的训练量 */
data class PeriodStat(val sessions: Int = 0, val volume: Float = 0f) {
    val isEmpty: Boolean get() = sessions == 0 && volume <= 0f
}

/**
 * 周/月复盘。
 *
 * 只看「近 8 周柱状图」看不出「这周是不是比上周练得少」——柱子的高度差
 * 要眼睛去量。这里直接算出前后两期的次数与容量，涨跌一眼可见。
 */
data class PeriodCompare(
    val week: PeriodStat = PeriodStat(),
    val lastWeek: PeriodStat = PeriodStat(),
    val month: PeriodStat = PeriodStat(),
    val lastMonth: PeriodStat = PeriodStat(),
) {
    /** 有没有任何可比较的数据 */
    val hasAny: Boolean
        get() = !(week.isEmpty && lastWeek.isEmpty && month.isEmpty && lastMonth.isEmpty)
}

class StatsViewModel(
    private val repo: WorkoutRepository,
    settingsRepo: SettingsRepository,
) : ViewModel() {

    private val dayMs = 24L * 3600 * 1000
    /**
     * 日期标签格式化。
     *
     * 不能用共享字段：[uiState] 在 `flowOn(IO)` 里跑，重订阅时可能并发调用，
     * 而 SimpleDateFormat 不是线程安全的（会抛 AIOOBE 或输出乱码日期）。
     */
    private fun formatDay(ts: Long): String =
        SimpleDateFormat("M/d", Locale.CHINA).format(Date(ts))

    /**
     * 已经算过的数据版本，用来判断 PR 是复用缓存还是重算。
     *
     * 读写在 `flowOn(Dispatchers.IO)` 的 map 里，跨线程访问；不加 volatile 时
     * 主线程可能读到旧值，把「需要重算」误判成「可以复用缓存」。
     */
    @Volatile
    private var computedVersion = -1

    /**
     * 柱状图区间（周）。4 / 8 / 12 / 26。
     *
     * 单独一个流而不是塞进 uiState：切区间不需要重算 PR（那是最贵的一段），
     * 只要重新分桶。所以它和版本号一起参与 combine，但 build 里按需跳过缓存重算。
     */
    private val _weeks = MutableStateFlow(8)
    val weeks: StateFlow<Int> = _weeks.asStateFlow()

    fun setWeeks(value: Int) {
        _weeks.value = value.coerceIn(4, 26)
    }

    /**
     * 数据版本（任何影响统计的写入 +1）和体重记录一起驱动重算。
     *
     * 原来 PR 是 `observePersonalRecords()` 这个 Room Flow：
     * 训练中每改一次重量都会重跑整个历史的三表 join + GROUP BY，
     * 而且这个 Flow 还兼作「周容量 / 分类容量」的重算信号，一次写入触发四次查询。
     * 现在 PR 走仓库缓存（只在勾选完成 / 删除 / 结束训练时失效），
     * 周容量与分类容量按版本号重算。
     */
    val uiState: StateFlow<StatsUiState> = combine(
        repo.observeDataVersion(),
        repo.observeBodyMetrics(),
        _weeks,
    ) { version, weights, weeks -> Triple(version, weights, weeks) }
        // 任何一次查询抛异常（库正在恢复、磁盘满）都会把整条流取消掉，
        // 统计页从此永远空白、也不会自己恢复。这里只兜住这一次，
        // 下一次数据变化仍会重新算。
        .map { (version, weights, weeks) ->
            runCatching { build(weights, version, weeks) }.getOrElse { StatsUiState() }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsUiState())

    private suspend fun build(weights: List<BodyMetric>, version: Int, weeks: Int): StatsUiState {
        val refresh = version != computedVersion
        val state = StatsUiState(
            weekVolumes = buildWeekBuckets(weeks),
            categoryVolumes = repo.volumeByCategory(Clock.now() - 30 * dayMs),
            personalRecords = repo.personalRecords(refresh = refresh),
            weightTrend = weights.sortedBy { it.date }.takeLast(30).map {
                formatDay(it.date) to it.weightKg
            },
            // 热力图看 7 天：一个肌群一周练 10-20 组是常见区间，
            // 只看 3 天会看不出「这周还没练过」的空白
            muscleLoads = repo.muscleLoads(Clock.now() - 7 * dayMs),
            // 校准结果也要能看见：PR 数字随曲线变，用户得知道现在用的是哪条
            curves = repo.calibration(),
            weeks = weeks,
            compare = buildPeriodCompare(),
        )
        // 算完才记版本：中途抛异常时不能标成「已算过」，
        // 否则下一次同版本的数据变化会误判成可以复用缓存
        computedVersion = version
        return state
    }

    /**
     * 近 8 周训练容量。
     *
     * SQL 只回「每场训练的开始时间 + 容量」，周归属在这里按**本地日历**算：
     * 以前 SQL 用 `(startTime / weekMs) * weekMs` 分桶，桶边界在 UTC 周四，
     * 与界面用的「本地周一」永远对不上，整张图因此一直是空的。
     */
    private suspend fun buildWeekBuckets(weeks: Int): List<Pair<String, Float>> {
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val thisMonday = cal.timeInMillis
        // 用日历往前推，不用「减 7×24h」：夏令时地区减毫秒会落到周日 23:00，
        // 那一周的柱子又变成 0
        fun mondayBefore(count: Int): Long = Calendar.getInstance().apply {
            timeInMillis = thisMonday
            add(Calendar.DAY_OF_YEAR, -7 * count)
        }.timeInMillis

        // 多取一周，避免最早那一周正好落在边界上被漏掉
        val raw = repo.sessionVolumes(mondayBefore(weeks + 1))
        val byBucket = HashMap<Long, Float>()
        raw.forEach { row ->
            val monday = Calendar.getInstance().apply {
                firstDayOfWeek = Calendar.MONDAY
                timeInMillis = row.startTime
                set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            byBucket[monday] = (byBucket[monday] ?: 0f) + row.volume
        }
        return (0 until weeks).map { i ->
            val ts = mondayBefore(weeks - 1 - i)
            formatDay(ts) to (byBucket[ts] ?: 0f)
        }
    }

    /**
     * 本周 / 上周、本月 / 上月的次数与容量。
     *
     * 一次查询取到「上月 1 日」为止的数据，再在内存里按本地日历分桶：
     * SQL 里按毫秒切月会在时区/夏令时上出错，而且这里一个月最多几十条。
     */
    private suspend fun buildPeriodCompare(): PeriodCompare {
        fun mondayOf(offsetWeeks: Int): Long = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (offsetWeeks != 0) add(Calendar.DAY_OF_YEAR, -7 * offsetWeeks)
        }.timeInMillis

        fun monthStart(offsetMonths: Int): Long = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (offsetMonths != 0) add(Calendar.MONTH, offsetMonths)
        }.timeInMillis

        val thisMonday = mondayOf(0)
        val lastMonday = mondayOf(1)
        val thisMonth = monthStart(0)
        val lastMonth = monthStart(-1)
        val rows = repo.sessionVolumes(minOf(lastMonday, lastMonth))

        fun stat(from: Long, to: Long): PeriodStat {
            val slice = rows.filter { it.startTime >= from && it.startTime < to }
            return PeriodStat(
                sessions = slice.size,
                volume = slice.sumOf { it.volume.toDouble() }.toFloat(),
            )
        }

        val now = Clock.now()
        return PeriodCompare(
            // +1 让「就是这一秒开始」的记录也能落进本期
            week = stat(thisMonday, now + 1),
            lastWeek = stat(lastMonday, thisMonday),
            month = stat(thisMonth, now + 1),
            lastMonth = stat(lastMonth, thisMonth),
        )
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer {
                StatsViewModel(container.workoutRepository, container.settingsRepository)
            }
        }
    }
}
