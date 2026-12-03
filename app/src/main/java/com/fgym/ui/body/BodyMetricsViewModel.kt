package com.fgym.ui.body

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fgym.AppContainer
import com.fgym.data.WorkoutRepository
import com.fgym.data.db.BodyMetric
import com.fgym.data.prefs.SettingsRepository
import com.fgym.data.prefs.WeightUnit
import com.fgym.util.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class BodyMetricsUiState(
    val metrics: List<BodyMetric> = emptyList(),
    val unitLabel: String = "kg",
    val latest: BodyMetric? = null,
    /** 最近一次相对上一条的体重变化（当前显示单位，正数=涨） */
    val weightDelta: Float? = null,
    /** 最近一次相对上一条的体脂变化（百分点，正数=涨） */
    val bodyFatDelta: Float? = null,
    /** 近 30 条趋势，日期标签适合直接上折线图 */
    val trend: List<Pair<String, Float>> = emptyList(),
)

/**
 * 身体数据页的状态。
 *
 * 只做「读全量 + 写当天/指定日期」两件事，统计页仍走自己的聚合；
 * 这样体重曲线不会因为多开一个页面而重复查询。
 */
class BodyMetricsViewModel(
    private val repo: WorkoutRepository,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {

    /**
     * 日期标签格式化。
     *
     * 每次新建而不是复用字段：[uiState] 在 `flowOn(IO)` 里跑，`stateIn` 重订阅时
     * 可能有两个收集者同时调同一个 SimpleDateFormat —— 它不是线程安全的，
     * 并发下会抛 ArrayIndexOutOfBounds 或产出错乱的日期串。一个月最多 30 次，
     * 新建的开销可以忽略。
     */
    private fun formatDay(ts: Long): String =
        SimpleDateFormat("M/d", Locale.CHINA).format(Date(ts))

    /** 保存闸门，见 [save] */
    private var saving = false

    val uiState: StateFlow<BodyMetricsUiState> = combine(
        repo.observeBodyMetrics(),
        settingsRepo.settings,
    ) { metrics, settings ->
        val sorted = metrics.sortedBy { it.date }
        val latest = sorted.lastOrNull()
        val previous = sorted.dropLast(1).lastOrNull()
        val unit = settings.weightUnit
        BodyMetricsUiState(
            metrics = metrics,
            unitLabel = unit.label,
            latest = latest,
            weightDelta = if (latest != null && previous != null) {
                unit.fromKg(latest.weightKg - previous.weightKg)
            } else {
                null
            },
            bodyFatDelta = if (latest?.bodyFatPercent != null && previous?.bodyFatPercent != null) {
                latest.bodyFatPercent - previous.bodyFatPercent
            } else {
                null
            },
            trend = sorted.takeLast(30).map {
                formatDay(it.date) to unit.fromKg(it.weightKg)
            },
        )
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BodyMetricsUiState())

    /**
     * 保存一条身体数据。
     *
     * @param date 当天/被编辑那条的 0 点时间戳；同一天只会有一条
     * @param bodyFat null = 清除体脂
     * @param note 空串 = 清空备注
     */
    fun save(
        date: Long,
        weightKg: Float,
        bodyFat: Float?,
        note: String,
        onResult: (Boolean, String?) -> Unit = { _, _ -> },
    ) {
        // 防连点：按日归并不会建重复行，但连点会多跑一次「查-写」事务并重复回写 UI。
        // 和模板/计划/开始训练同一套约定，闸门用 invokeOnCompletion 保证取消也能复位。
        if (saving) return
        saving = true
        viewModelScope.launch {
            withContext(NonCancellable) {
                val result = runCatching { repo.saveBodyMetric(date, weightKg, bodyFat, note.trim()) }
                onResult(result.isSuccess, result.exceptionOrNull()?.message)
            }
        }.invokeOnCompletion { saving = false }
    }

    fun delete(metric: BodyMetric, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                runCatching { repo.deleteBodyMetric(metric.id) }
                onDone()
            }
        }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer {
                BodyMetricsViewModel(container.workoutRepository, container.settingsRepository)
            }
        }
    }
}

/** 当天本地 0 点；身体数据的业务键和首页记录体重保持一致 */
fun todayStart(): Long = Calendar.getInstance().apply {
    timeInMillis = Clock.now()
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** 库里的 kg → 界面当前单位 */
fun displayWeight(kg: Float, unitLabel: String): Float =
    WeightUnit.from(unitLabel).fromKg(kg)

/** 界面当前单位 → 库里的 kg */
fun toStoredKg(value: Float, unitLabel: String): Float =
    WeightUnit.from(unitLabel).toKg(value)
