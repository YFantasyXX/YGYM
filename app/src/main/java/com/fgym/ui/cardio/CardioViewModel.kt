package com.fgym.ui.cardio

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fgym.AppContainer
import com.fgym.data.CardioRepository
import com.fgym.data.CardioType
import com.fgym.data.db.CardioSession
import com.fgym.util.CardioClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class CardioUiState(
    val recent: List<CardioSession> = emptyList(),
    val weekCount: Int = 0,
    val weekDurationMs: Long = 0L,
    val weekDistanceKm: Float = 0f,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CardioViewModel(private val repo: CardioRepository) : ViewModel() {

    /**
     * 本周起点做成流：App 常驻跨过周日后，构造时算一次的值会停在上一周。
     * 回到列表页时调 [refreshWeekWindow] 重新取。
     */
    private val weekAnchor = MutableStateFlow(weekStart())

    /**
     * 保存闸门。
     *
     * [save] 是直接 INSERT——连点两下就是两条重复的有氧记录，
     * 统计里的次数/时长/距离全翻倍。对话框关得再快也挡不住双击那一帧，
     * 所以必须在这里拦。update 共用同一把闸：同时只允许一次写。
     */
    private var saving = false

    fun refreshWeekWindow() {
        weekAnchor.value = weekStart()
    }

    val uiState: StateFlow<CardioUiState> = weekAnchor.flatMapLatest { since ->
        combine(
            repo.observeRecent(200),
            repo.observeSince(since),
        ) { recent, week ->
            CardioUiState(
                recent = recent,
                weekCount = week.size,
                weekDurationMs = week.sumOf { it.durationMs },
                weekDistanceKm = week.sumOf { it.distanceKm.toDouble() }.toFloat(),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CardioUiState())

    /** 进行中的那段；列表页据此显示「继续」而不是「开始」 */
    private val _active = MutableStateFlow<CardioClock.Active?>(null)
    val active: StateFlow<CardioClock.Active?> = _active.asStateFlow()

    fun refreshActive(context: Context) {
        _active.value = CardioClock.read(context)
    }

    /**
     * 保存一段有氧。
     *
     * [CardioClock] 的清理放在调用方（计时页）里做，不在这里：
     * 保存失败时秒表还得能继续走，不然这段就白做了。
     */
    fun save(
        type: CardioType,
        startedAt: Long,
        durationMs: Long,
        distanceKm: Float,
        note: String,
        manual: Boolean,
        settings: String = "",
        curve: String = "",
        onDone: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            runCatching {
                repo.add(
                    type = type,
                    startedAt = startedAt,
                    durationMs = durationMs,
                    distanceKm = distanceKm,
                    note = note,
                    manual = manual,
                    settings = settings,
                    curve = curve,
                )
            }
                .onSuccess { onDone() }
                // 失败必须回调：调用方已经把「完成」弹窗关掉、秒表按了暂停。
                // 早先只调 onDone，失败时界面既不提示也不恢复计时，用户以为
                // 存上了，实际一条记录都没写。
                .onFailure { onError(it.message ?: "保存失败") }
        }.invokeOnCompletion { saving = false }
    }

    fun update(
        session: CardioSession,
        onDone: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            runCatching { repo.update(session) }
                .onSuccess { onDone() }
                .onFailure { onError(it.message ?: "保存失败") }
        }.invokeOnCompletion { saving = false }
    }

    fun delete(id: Long, onDone: () -> Unit = {}, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { repo.delete(id) }
                .onSuccess { onDone() }
                .onFailure { onError(it.message ?: "删除失败") }
        }
    }

    private fun weekStart(): Long = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer { CardioViewModel(container.cardioRepository) }
        }
    }
}
