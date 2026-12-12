package com.fgym.ui.exercises

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fgym.AppContainer
import com.fgym.data.WorkoutRepository
import com.fgym.data.db.Exercise
import com.fgym.data.db.ExerciseCategory
import com.fgym.data.db.Equipment
import com.fgym.data.db.SetLog
import com.fgym.data.prefs.ExerciseSort
import com.fgym.data.prefs.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asStateFlow

@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class ExercisesViewModel(
    private val repo: WorkoutRepository,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {

    private val _keyword = MutableStateFlow("")
    private val _category = MutableStateFlow<String?>(null)
    private val _equipment = MutableStateFlow<String?>(null)

    /**
     * 关键词以 ViewModel 为唯一来源。
     *
     * 界面里另存一份 remember 的话，从动作详情返回时组合被重建、输入框清空，
     * 但 ViewModel 仍在用旧词过滤 —— 列表被筛着、搜索框却是空的，看起来像坏了。
     */
    val keyword = _keyword.asStateFlow()

    /** 分类：预设顺序优先，再补充数据库中出现的自定义分类 */
    val categories = repo.observeExerciseCategories()
        .map { dbList ->
            (ExerciseCategory.all + dbList.filterNot { it in ExerciseCategory.all }).distinct()
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            ExerciseCategory.all,
        )

    /** 器械：跟随当前分类，只列出该分类下实际存在的器械 */
    val equipments = _category
        .flatMapLatest { cat -> repo.observeExerciseEquipments(cat) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // 切换分类后，若已选器械在新分类里不存在则自动取消
        viewModelScope.launch {
            equipments.collect { list ->
                _equipment.value?.let { current ->
                    if (current !in list) _equipment.value = null
                }
            }
        }
    }

    /**
     * 查询用的关键词做过防抖：搜索是全表 LIKE（700+ 条），逐字符下发会连发多次查询、
     * 反复取消再订阅 Room Flow，低端机上输入会顿。[keyword] 仍是原始流，输入框跟手不受影响。
     *
     * 只防抖关键词，分类/器械切换立刻生效（它们是离散点击，不存在连发）。
     *
     * 空串不延迟：那是首屏和「清空搜索」两种情况。固定 150ms 会让首帧先渲染一次
     * 空列表，闪一下「共 0 个动作 / 没有找到相关动作」。
     */
    private val keywordForQuery = _keyword.debounce { kw -> if (kw.isEmpty()) 0L else 150L }

    /**
     * 排序方式。
     *
     * 存进设置而不是界面里的 remember：动作库是个「常来翻」的页面，
     * 每次冷启动都掉回分类顺序，等于每次都要重新点一遍。
     */
    private val _sort = MutableStateFlow(ExerciseSort.DEFAULT)
    val sort = _sort.asStateFlow()

    init {
        // 冷启动先按默认顺序渲染，真实偏好到位后再切一次：
        // 直接读 settings.value 会拿到占位值，界面顺序会跳两下。
        //
        // 必须放在 _sort 声明**之后**：viewModelScope 是 Main.immediate，
        // launch 会在构造过程中就地执行，前面的 init 里跑就会读到还没赋值的字段。
        viewModelScope.launch {
            _sort.value = settingsRepo.awaitSettings().exerciseSort
        }
    }

    /**
     * 使用频次只在「常练 / 最近」下订阅。
     *
     * 这条查询要把整张 set_logs 按动作聚合；默认排序根本不看它，
     * 白订着的话，训练中每勾一组都会重跑一遍聚合。
     */
    private val usage = _sort.flatMapLatest { mode ->
        if (mode == ExerciseSort.DEFAULT) flowOf(emptyList()) else repo.observeExerciseUsage()
    }

    val exercises = combine(keywordForQuery, _category, _equipment) { kw, cat, eq -> Triple(kw, cat, eq) }
        .flatMapLatest { (kw, cat, eq) ->
            // 口语叫法和库里的标准译名对不上：搜「倒蹬」要能出「雪橇 45° 腿举」。
            // 命中别名时两路一起查再合并，排序交回给下面的 sorted()
            val alt = com.fgym.util.SearchAliases.expand(kw)
            if (alt == null) {
                repo.observeExercises(kw, cat, eq)
            } else {
                kotlinx.coroutines.flow.combine(
                    repo.observeExercises(kw, cat, eq),
                    repo.observeExercises(alt, cat, eq),
                ) { direct, expanded -> (direct + expanded).distinctBy { it.id } }
            }
        }
        .combine(combine(usage, _sort) { rows, mode -> rows to mode }) { list, option ->
            sorted(list, option.first, option.second)
        }
        // 775 条排序不该占着主线程；Room 的查询本身已经在 IO 上
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * 按使用情况重排。
     *
     * 没练过的动作不参与排序，统一沉底并按名字排——用 0 当「最近时间」时
     * 它们会挤在一起，名字排序至少让「想找一个没练过的」还能靠拼音顺序找。
     */
    private fun sorted(
        list: List<Exercise>,
        rows: List<com.fgym.data.db.ExerciseUsageRow>,
        mode: ExerciseSort,
    ): List<Exercise> {
        if (mode == ExerciseSort.DEFAULT || rows.isEmpty()) return list
        val byId = rows.associateBy { it.exerciseId }
        return when (mode) {
            ExerciseSort.RECENT -> list.sortedWith(
                compareByDescending<Exercise> { byId[it.id]?.lastTrainedAt ?: 0L }
                    .thenBy { it.name },
            )
            ExerciseSort.FREQUENT -> list.sortedWith(
                compareByDescending<Exercise> { byId[it.id]?.setCount ?: 0 }
                    .thenBy { it.name },
            )
            ExerciseSort.DEFAULT -> list
        }
    }

    /**
     * 动作库总条数（不受搜索与筛选影响）。
     *
     * 和 [exercises] 分开算：列表会给筛选后的结果，用户想看「库里到底有多少条」
     * 时需要一个不受筛选影响的基准。
     */
    val totalCount = repo.observeExerciseCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val selectedCategory = _category.asStateFlow()
    val selectedEquipment = _equipment.asStateFlow()

    fun setKeyword(value: String) { _keyword.value = value }
    fun setCategory(value: String?) { _category.value = value }
    fun setEquipment(value: String?) { _equipment.value = value }

    fun setSort(value: ExerciseSort) {
        if (_sort.value == value) return
        _sort.value = value
        viewModelScope.launch { settingsRepo.setExerciseSort(value) }
    }

    suspend fun getExercise(id: Long): Exercise? = repo.getExercise(id)

    suspend fun getLastPerformance(id: Long): List<SetLog> = repo.lastPerformance(id)

    fun addExercise(
        name: String,
        category: String,
        equipment: String,
        muscle: String,
        secondary: List<String> = emptyList(),
    ) {
        viewModelScope.launch {
            repo.addCustomExercise(name, category, equipment, muscle, secondary)
        }
    }

    suspend fun getBestSet(exerciseId: Long): SetLog? = repo.bestSetFor(exerciseId)

    /** 该动作的 e1RM 曲线（一次训练一个点） */
    suspend fun getE1rmHistory(exerciseId: Long): List<com.fgym.data.db.E1rmPoint> =
        repo.e1rmHistory(exerciseId)

    /** 这条曲线是按群体均值还是个人校准算的，以及样本量 */
    suspend fun getCurveHint(exerciseId: Long): com.fgym.data.CurveHint =
        repo.curveHint(exerciseId)

    fun updateExercise(exercise: Exercise) {
        viewModelScope.launch { repo.updateExercise(exercise) }
    }

    fun deleteExercise(id: Long, onDone: (archived: Boolean) -> Unit = {}) {
        viewModelScope.launch {
            // 练过的动作只会被归档（历史记录保留），没练过的才真删
            val archived = runCatching { repo.deleteCustomExercise(id) }.getOrDefault(false)
            onDone(archived)
        }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer {
                ExercisesViewModel(
                    container.workoutRepository,
                    container.settingsRepository,
                )
            }
        }
    }
}
