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
import com.fgym.util.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class StatsUiState(
    val categoryVolumes: List<CategoryVolume> = emptyList(),
    val personalRecords: List<ExercisePr> = emptyList(),
    val weightTrend: List<Pair<String, Float>> = emptyList(),
    val muscleLoads: List<com.fgym.data.db.MuscleLoad> = emptyList(),
    /** key = LiftPattern.value；只包含真的攒出样本的档 */
    val curves: Map<Int, com.fgym.data.PatternCalibration> = emptyMap(),
    /** 本周 / 上周、本月 / 上月的训练次数、天数、时长 */
    val compare: PeriodCompare = PeriodCompare(),
    /** 本周各分类的正式组数，按组数从多到少 */
    val weekSets: List<com.fgym.data.db.CategorySetRow> = emptyList(),
    /** 生涯累计，复盘卡底部那一行 */
    val lifetime: com.fgym.data.db.LifetimeTotals? = null,
)

/**
 * 一个自然周/月里的训练量。
 *
 * 只保留复盘卡真的会显示的三项：次数、练过的天数、净时长。
 * 容量字段（volume）早就从界面和分享卡里撤掉了，留着它就得为了一串
 * 没人看的数字去跑「三表 join + 每行体重回落子查询」的聚合。
 */
data class PeriodStat(
    val sessions: Int = 0,
    /** 这段区间里有几天练过；同一天练两次只算一天 */
    val days: Int = 0,
    /** 每场训练净计时之和（不含休息时挂着的空转） */
    val durationMs: Long = 0L,
) {
    val isEmpty: Boolean get() = sessions == 0
}

/**
 * 周/月复盘。
 *
 * 只看「这周练了几次」太空，补上「练了几天」和「练了多久」：
 * 一天两练和一练两天的次数一样，含义完全不同；时长则能看出这周是不是
 * 每场都草草收场。涨跌仍然走次数，一眼可比。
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
     * 数据版本（任何影响统计的写入 +1）和体重记录一起驱动重算。
     *
     * 原来 PR 是 `observePersonalRecords()` 这个 Room Flow：
     * 训练中每改一次重量都会重跑整个历史的三表 join + GROUP BY，
     * 而且这个 Flow 还兼作「周容量 / 分类容量」的重算信号，一次写入触发四次查询。
     * 现在 PR 走仓库缓存（只在勾选完成 / 删除 / 结束训练时失效），
     * 部位分布按版本号重算。
     */
    val uiState: StateFlow<StatsUiState> = combine(
        repo.observeDataVersion(),
        repo.observeBodyMetrics(),
    ) { version, weights -> version to weights }
        // 任何一次查询抛异常（库正在恢复、磁盘满）都会把整条流取消掉，
        // 统计页从此永远空白、也不会自己恢复。这里只兜住这一次，
        // 下一次数据变化仍会重新算。
        .map { (version, weights) ->
            runCatching { build(weights, version) }.getOrElse { StatsUiState() }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsUiState())

    private suspend fun build(weights: List<BodyMetric>, version: Int): StatsUiState = coroutineScope {
        val refresh = version != computedVersion
        val now = Clock.now()
        // 这几条查询互不依赖，必须并发。
        // 串行时页面首帧要等「PR 全表聚合」跑完才显示别的卡，而 PR 是最慢的一条；
        // 并发后首帧只等最慢的那一条，而不是所有条之和。
        val volumes = async { repo.volumeByCategory(now - 30 * dayMs) }
        val prs = async { repo.personalRecords(refresh = refresh) }
        // 热力图看 7 天：一个肌群一周练 10-20 组是常见区间，
        // 只看 3 天会看不出「这周还没练过」的空白
        val loads = async { repo.muscleLoads(now - 7 * dayMs) }
        // 校准结果也要能看见：PR 数字随曲线变，用户得知道现在用的是哪条
        val curves = async { repo.calibration() }
        // 本周训练量按自然周（周一起）数正式组，和复盘卡同一个界
        val weekSets = async { repo.categorySetsSince(mondayOf(0)) }
        val lifetime = async { repo.lifetimeTotals() }
        val compare = async { buildPeriodCompare() }

        val state = StatsUiState(
            categoryVolumes = volumes.await(),
            personalRecords = prs.await(),
            weightTrend = weights.sortedBy { it.date }.takeLast(30).map {
                formatDay(it.date) to it.weightKg
            },
            muscleLoads = loads.await(),
            curves = curves.await(),
            weekSets = weekSets.await(),
            lifetime = lifetime.await(),
            compare = compare.await(),
        )
        // 算完才记版本：中途抛异常时不能标成「已算过」，
        // 否则下一次同版本的数据变化会误判成可以复用缓存
        computedVersion = version
        state
    }

    /** 本周一（本地时区）0 点；[offsetWeeks] 为往前推的周数 */
    private fun mondayOf(offsetWeeks: Int): Long = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (offsetWeeks != 0) add(Calendar.DAY_OF_YEAR, -7 * offsetWeeks)
    }.timeInMillis

    /**
     * 本周 / 上周、本月 / 上月的次数、天数与时长。
     *
     * 只查 sessions 一张表取「开始时刻 + 净时长」，再在内存里按本地日历分桶：
     * 以前这里走的是容量查询（三表 join，每行两次子查询），算出来的容量
     * 一个像素都不显示。区间最多几十行，内存分桶足够。
     * SQL 里按毫秒切月会在时区/夏令时上出错，所以分桶一律留在 Kotlin。
     */
    private suspend fun buildPeriodCompare(): PeriodCompare {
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
        // 上月 1 日通常比上周一更早，两个都要覆盖到
        val rows = repo.sessionSpansSince(minOf(lastMonday, lastMonth))

        val zone = ZoneId.systemDefault()
        fun stat(from: Long, to: Long): PeriodStat {
            val slice = rows.filter { it.startTime >= from && it.startTime < to }
            return PeriodStat(
                sessions = slice.size,
                days = slice.map { Instant.ofEpochMilli(it.startTime).atZone(zone).toLocalDate() }
                    .distinct().size,
                durationMs = slice.sumOf { it.durationMs },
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
                StatsViewModel(container.workoutRepository)
            }
        }
    }
}
