package com.fgym.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fgym.AppContainer
import com.fgym.data.WorkoutRepository
import com.fgym.data.TrainingPlan
import com.fgym.data.db.ActiveSessionSummary
import com.fgym.data.db.SessionSummary
import com.fgym.data.db.WorkoutTemplate
import com.fgym.data.prefs.AppSettings
import com.fgym.data.prefs.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class HomeUiState(
    val activeSession: ActiveSessionSummary? = null,
    val templates: List<WorkoutTemplate> = emptyList(),
    val recentSessions: List<SessionSummary> = emptyList(),
    val weekSessionCount: Int = 0,
    val streakWeeks: Int = 0,
    val settings: AppSettings = AppSettings(),
    val weightUnitLabel: String = "kg",
    /** 循环训练计划的当前状态；没启用轮换时为 null */
    val plan: TrainingPlan? = null,
    /** 本周有氧：入口卡片上的一行摘要 */
    val weekCardioCount: Int = 0,
    val weekCardioDurationMs: Long = 0L,
    /** 全部未完成训练，按最近打开排序；第一条通常就是 activeSession */
    val drafts: List<com.fgym.data.db.DraftSummary> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repo: WorkoutRepository,
    private val settingsRepo: SettingsRepository,
    private val cardioRepo: com.fgym.data.CardioRepository,
) : ViewModel() {

    /**
     * 本周起点。
     *
     * 必须是个流而不是构造时算一次的值：App 常驻后台跨过周日后，
     * 固定下来的 since 仍是上一周，本周次数/容量会把上周一起算进去。
     * 界面回到首页时调用 [refreshWeekWindow] 重新取一次。
     */
    private val weekAnchor = MutableStateFlow(weekStart())

    fun refreshWeekWindow() {
        weekAnchor.value = weekStart()
    }

    // combine 有 5 个以上源时只能拿到 Array<Any?>，逐个 as 转换无法避免；
    // 注解放属性上才能覆盖整个 lambda（放单行只对那一行生效）
    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<HomeUiState> = weekAnchor.flatMapLatest { since ->
        combine(
            repo.observeActiveSession(),
            repo.observeHomeTemplates(),
            repo.observeHistory(),
            repo.observeSessionCount(since),
            settingsRepo.settings,
            repo.observeActivePlan(),
            cardioRepo.observeSince(since),
            repo.observeDrafts(),
        ) { values ->
            val active = values[0] as ActiveSessionSummary?
            val templates = values[1] as List<WorkoutTemplate>
            val sessions = values[2] as List<SessionSummary>
            val weekCount = values[3] as Int
            val settings = values[4] as AppSettings
            val plan = values[5] as TrainingPlan?
            val cardio = values[6] as List<com.fgym.data.db.CardioSession>
            val drafts = values[7] as List<com.fgym.data.db.DraftSummary>
            HomeUiState(
                activeSession = active,
                templates = templates,
                recentSessions = sessions.take(5),
                weekSessionCount = weekCount,
                streakWeeks = computeStreak(sessions),
                settings = settings,
                weightUnitLabel = settings.weightUnit.label,
                plan = plan,
                weekCardioCount = cardio.size,
                weekCardioDurationMs = cardio.sumOf { it.durationMs },
                drafts = drafts,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    val latestWeightKg: StateFlow<Float?> = repo.observeLatestWeight()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** 连点「开始训练」会压两层训练页、各自跑一套计时器，所以只放行一次 */
    private var starting = false

    /** 体重保存闸门：按日 upsert 不会建重复行，但连点会重复写库 + 重复刷新 UI */
    private var savingWeight = false

    fun startWorkout(templateId: Long?, onReady: (Long) -> Unit) {
        if (starting) return
        starting = true
        viewModelScope.launch {
            // 冷启动后立刻点「开始」时，settings 可能还停在默认值上，
            // 这里等它读到磁盘那份（有 3 秒兜底，读不出来就用当前值）
            val mode = settingsRepo.awaitSettings().templateStartMode
            runCatching { repo.startSession(templateId = templateId, templateStart = mode) }
                .onSuccess { id ->
                    onReady(id)
                    starting = false
                }
                .onFailure { starting = false }
        }
    }

    fun recordWeight(weightKg: Float) {
        if (savingWeight) return
        savingWeight = true
        viewModelScope.launch {
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            runCatching { repo.saveWeight(today, weightKg) }
        }.invokeOnCompletion { savingWeight = false }
    }

    /**
     * 继续某个未完成训练。
     *
     * 先把 `lastOpenedAt` 写成现在，训练页的 `getActiveDraft` 才会取到它；
     * 顺序不能反——先跳页再标记，页面可能已经用旧值读完了草稿。
     */
    fun continueDraft(id: Long, onReady: () -> Unit) {
        if (starting) return
        starting = true
        viewModelScope.launch {
            runCatching { repo.activateDraft(id) }
            onReady()
            starting = false
        }
    }

    /**
     * 正在结束/删除的草稿 id。
     *
     * 草稿卡片的「结束」没有 loading 态、按钮也不会消失，连点两下就会跑两遍
     * [WorkoutRepository.finishDraft]。而 finishDraft 里带 `advancePlanAfter`，
     * 同一模板在计划里出现多次时第二次仍能匹配上，游标被推进两格——用户看到的
     * 就是「结束一场草稿，计划跳了一天」。
     */
    private val finishingDraftIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    /** 结束一个草稿：打勾的组算进历史，没打勾的留空 */
    fun finishDraft(id: Long) {
        if (!finishingDraftIds.add(id)) return
        viewModelScope.launch {
            runCatching { repo.finishDraft(id) }
        }.invokeOnCompletion { finishingDraftIds.remove(id) }
    }

    /** 放弃草稿：整场删除 */
    fun discardDraft(id: Long) {
        if (!finishingDraftIds.add(id)) return
        viewModelScope.launch {
            runCatching { repo.discardSession(id) }
        }.invokeOnCompletion { finishingDraftIds.remove(id) }
    }

    /** 休息日再多休一天（只改进度，不动计划结构） */
    fun extendRestDay(planId: Long) {
        viewModelScope.launch { repo.extendRestDay(planId) }
    }

    /** 跳过今天这一天，主动放弃这一次训练 */
    fun skipPlanDay(planId: Long) {
        viewModelScope.launch { repo.skipPlanDay(planId) }
    }

    private fun weekStart(): Long = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** 连续周数按「同一份历史列表」缓存；设置变化不该重算一遍日历 */
    private var streakCache: Pair<List<SessionSummary>, Int>? = null

    /** 连续有训练的周数（含本周） */
    private fun computeStreak(sessions: List<SessionSummary>): Int {
        // settings 也在同一条 combine 里：改主题、自动备份回写时间都会让整条流重跑。
        // 列表实例没换就直接用上次的结果，别拿 200 条记录各建一个 Calendar。
        streakCache?.let { (cached, value) -> if (cached === sessions) return value }
        if (sessions.isEmpty()) {
            streakCache = sessions to 0
            return 0
        }
        // 整个循环复用同一个 Calendar：Calendar.getInstance() 每次都要读时区/区域配置
        val cal = Calendar.getInstance().apply { firstDayOfWeek = Calendar.MONDAY }
        fun mondayOf(ts: Long): Long {
            cal.timeInMillis = ts
            cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        val weeks = sessions.map { mondayOf(it.startTime) }.distinct().sortedDescending()

        var streak = 0
        var cursor = mondayOf(System.currentTimeMillis())
        for (w in weeks) {
            if (w == cursor) {
                streak++
                cursor -= 7L * 24 * 3600 * 1000
            } else if (w < cursor) {
                break
            }
        }
        streakCache = sessions to streak
        return streak
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer {
                HomeViewModel(
                    container.workoutRepository,
                    container.settingsRepository,
                    container.cardioRepository,
                )
            }
        }
    }
}
