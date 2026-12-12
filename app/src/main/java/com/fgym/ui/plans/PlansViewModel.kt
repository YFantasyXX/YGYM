package com.fgym.ui.plans

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fgym.AppContainer
import com.fgym.data.WorkoutRepository
import com.fgym.data.db.PlanDay
import com.fgym.data.db.PlanEntity
import com.fgym.data.db.WorkoutTemplate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 训练计划的列表 / 编辑 */
class PlansViewModel(private val repo: WorkoutRepository) : ViewModel() {

    val plans: StateFlow<List<PlanEntity>> = repo.observePlans()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val days: StateFlow<List<PlanDay>> = repo.observePlanDays()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val templates: StateFlow<List<WorkoutTemplate>> = repo.observeTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** [planId] 为 null 表示新建 */
    /** 和模板保存同一个坑：连点会建出两个计划，且各自 deactivateAll 打乱启用状态 */
    private var saving = false

    fun save(
        planId: Long?,
        name: String,
        dayTemplateIds: List<Long?>,
        deloadEvery: Int = 0,
        deloadPercent: Int = 10,
        onDone: () -> Unit = {},
    ) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            // 包 runCatching：写库异常在 SupervisorJob 下会直接闪退。
            // 失败不调 onDone，对话框留着，用户可重试。
            runCatching {
                if (planId == null) {
                    // 新建时减载设置还没写进实体；先建计划，再补一次设置
                    val id = repo.createPlan(name, dayTemplateIds)
                    if (deloadEvery > 0) {
                        repo.updatePlan(id, name, dayTemplateIds, deloadEvery, deloadPercent)
                    }
                } else {
                    repo.updatePlan(planId, name, dayTemplateIds, deloadEvery, deloadPercent)
                }
            }.onSuccess { onDone() }
        }.invokeOnCompletion { saving = false }
    }

    fun delete(planId: Long) {
        // 写库异常必须就地吞掉：SupervisorJob 下未捕获异常会直接闪退，
        // 用户只是在删一个计划。
        viewModelScope.launch { runCatching { repo.deletePlan(planId) } }
    }

    /** 同时只能开一个：关掉传 null */
    fun setActive(planId: Long?) {
        viewModelScope.launch { runCatching { repo.setActivePlan(planId) } }
    }

    fun reset(planId: Long) {
        viewModelScope.launch { runCatching { repo.resetPlanProgress(planId) } }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer { PlansViewModel(container.workoutRepository) }
        }
    }
}
