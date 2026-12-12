package com.fgym.data

import com.fgym.data.db.ActiveSessionSummary
import com.fgym.data.db.AppDatabase
import com.fgym.data.db.BodyMetric
import com.fgym.data.db.CardioSession
import com.fgym.data.db.CategorySetRow
import com.fgym.data.db.LifetimeTotals
import com.fgym.data.db.CategoryVolume
import com.fgym.data.db.Exercise
import com.fgym.data.db.ExercisePr
import com.fgym.data.db.PlanDay
import com.fgym.data.db.PlanEntity
import com.fgym.data.db.PreviousSetRow
import com.fgym.data.db.SessionExercise
import com.fgym.data.db.SessionExerciseWithSets
import com.fgym.data.db.ExerciseUsageRow
import com.fgym.data.db.SessionSpanRow
import com.fgym.data.db.SessionSummary
import com.fgym.data.db.SetLog
import com.fgym.data.db.SetSegment
import com.fgym.data.db.TemplateExercise
import com.fgym.data.db.TemplateWithExercises
import com.fgym.data.db.WorkoutSession
import com.fgym.data.db.WorkoutTemplate
import androidx.room.withTransaction
import com.fgym.data.seed.ExerciseSeed
import com.fgym.data.prefs.ManualPrefill
import com.fgym.data.prefs.TemplateStartMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.fgym.data.db.TemplateFolder
import com.fgym.util.Clock
import kotlin.math.roundToInt

/** 完整备份 CSV 的表头；导入按列名定位，不依赖顺序 */
private const val CSV_HEADER =
    "type,date,exercise,category,set,segment,reps,weight_kg,rpe,warmup,pr," +
        "duration_min,distance_km,body_fat,note,volume_kg"

/**
 * 同时保留几个未完成训练。
 *
 * 5 个足够覆盖「今天练两个部位、昨晚没练完、前天试了新计划」这种真实情况；
 * 再多就不是「待续」而是没清理的垃圾，首页也会变长。
 */
private const val MAX_DRAFTS = 5

/**
 * 删组前的快照，供「撤销」把这一组原位放回去。
 *
 * 放内存里而不是软删除表：误删的窗口就几秒，进程被杀后还留着半删除态的行
 * 反而会让统计多算一次；内存快照死了就死了，数据本来就是删掉的。
 */
data class DeletedSetSnapshot(
    val set: SetLog,
    val segments: List<SetSegment>,
)

/** 删除整场训练前的快照；恢复时按旧 id 建立映射，重新插入一套新的行 */
data class DeletedSessionSnapshot(
    val session: WorkoutSession,
    val exercises: List<SessionExercise>,
    val sets: List<SetLog>,
    val segments: List<SetSegment>,
)

/**
 * 本场是减载场时给界面的提示。
 *
 * 只带一个百分比：降多少在计划里定，训练页只负责「提示 + 一键应用」，
 * 不自动改用户填好的数字。
 */
data class DeloadInfo(val percent: Int)

/**
 * 某个动作在某一次训练里的完整表现。
 * [sets] 已按组号排序，且不含热身组。
 */
data class ExerciseHistoryEntry(
    val sessionId: Long,
    val startedAt: Long,
    val sets: List<SetLog>,
    /** 这次训练该动作的总容量（自重动作按体重折算，见 [Load]） */
    val volumeKg: Float = 0f,
)

/**
 * 统一数据仓库：动作库 / 模板 / 训练记录 / 身体数据
 */
class WorkoutRepository(private val dbProvider: () -> AppDatabase) {

    /** 每次按当前库取实例：恢复备份会重建 AppDatabase，缓存 DAO 会指向已关闭的库 */
    private val db: AppDatabase get() = dbProvider()

    private val exerciseDao get() = db.exerciseDao()
    private val templateDao get() = db.templateDao()
    private val sessionDao get() = db.sessionDao()
    private val cardioDao get() = db.cardioDao()
    private val sessionExerciseDao get() = db.sessionExerciseDao()
    private val setLogDao get() = db.setLogDao()
    private val setSegmentDao get() = db.setSegmentDao()
    private val bodyMetricDao get() = db.bodyMetricDao()
    private val planDao get() = db.planDao()

    // ---------- 统计数据的失效信号 ----------

    /**
     * 数据版本号：任何「会改变统计结果」的写入都把它 +1。
     *
     * 统计页据此重算，而不是让 PR 去 observe 整张 set_logs 表——
     * 后者意味着训练中每填一次重量都要重跑一遍全历史聚合，
     * 而一次训练里真正会改变 PR 的时刻只有「勾选完成 / 删除 / 结束训练」这几次。
     */
    private val dataVersion = MutableStateFlow(0)

    fun observeDataVersion(): StateFlow<Int> = dataVersion

    /**
     * 当前激活的训练计划状态；没开计划时为 null。
     *
     * 四路合并：数据版本（练完 / 删记录后要重算）、计划本身（游标）、
     * 计划里的天（增删排序）、模板列表（改名后提示要跟着变）。
     */
    fun observeActivePlan(): Flow<TrainingPlan?> = combine(
        dataVersion,
        planDao.observePlans(),
        planDao.observeDays(),
        templateDao.observeAll(),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        resolveActivePlan(
            plans = values[1] as List<PlanEntity>,
            days = values[2] as List<PlanDay>,
            templates = values[3] as List<WorkoutTemplate>,
        )
    }

    /** PR 列表缓存；[invalidateStats] 时置空 */
    @Volatile
    private var prCache: List<ExercisePr>? = null

    /**
     * rep-max 曲线校准结果（key 是 `LiftPattern.value`）；[invalidateStats] 时置空。
     *
     * 算一次要扫全库 set_logs 做 GROUP BY，不能每次算 e1RM 都跑——
     * 而一次训练里真正会改变校准的时刻只有「结束训练 / 改重量 / 删除」这几次。
     */
    @Volatile
    private var calibrationCache: Map<Int, PatternCalibration>? = null

    private val prMutex = Mutex()
    private val calibrationMutex = Mutex()

    /**
     * 统计缓存的代次。
     *
     * 缓存是「先查库、再赋值」：查库期间数据可能又变了（训练中连续打勾），
     * 如果照样把结果写回去，缓存里就是旧数据，而且没有任何东西会再让它失效——
     * 表现是 PR / 校准值卡在某个中间状态，直到下一次写入。
     * 所以算完先比对代次，变了就丢弃这次结果。
     */
    @Volatile
    private var statsVersion = 0

    /** 写入 set_logs / sessions 之后调用 */
    private fun invalidateStats() {
        prCache = null
        calibrationCache = null
        statsVersion++
        // dataVersion.value += 1 是「读-改-写」：两处并发失效时可能少加一次，
        // 计划状态就会漏一次刷新
        dataVersion.update { it + 1 }
    }

    /**
     * 通知「数据变了」。
     *
     * 正常写入都会自己调 [invalidateStats]；只有 lite 的测试工具会绕过仓库直接写库
     * （为了伪造历史时间戳），写完之后必须从这里补一次，否则首页和统计不会重新取数。
     */
    fun notifyDataChanged() = invalidateStats()

    // ---------- 动作库 ----------

    fun observeExercises(
        keyword: String = "",
        category: String? = null,
        equipment: String? = null,
    ): Flow<List<Exercise>> = exerciseDao.observeFiltered(keyword.trim(), category, equipment)

    /** 动作库总条数，不受筛选影响；界面用来显示「共 N 个」 */
    fun observeExerciseCount(): Flow<Int> = exerciseDao.observeCount()

    /** 数据库里实际存在的分类 / 器械，供筛选条动态展示 */
    fun observeExerciseCategories(): Flow<List<String>> = exerciseDao.observeCategories()

    fun observeExerciseEquipments(category: String? = null): Flow<List<String>> =
        exerciseDao.observeEquipments(category)

    suspend fun getExercise(id: Long): Exercise? = exerciseDao.getById(id)

    /**
     * 新建自定义动作。
     *
     * [secondary] 是同一次多选里除第一个之外的肌群：库里本来就有 `secondaryMuscles`
     * 这一列（内置动作都在用），统计时按 0.5 权重算，所以多选不必改表结构。
     */
    suspend fun addCustomExercise(
        name: String,
        category: String,
        equipment: String,
        muscle: String,
        secondary: List<String> = emptyList(),
        note: String = "",
    ): Long = exerciseDao.insert(
        Exercise(
            name = name.trim(),
            category = category,
            equipment = equipment,
            primaryMuscle = muscle.trim(),
            secondaryMuscles = secondary
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != muscle.trim() }
                .distinct()
                .joinToString(","),
            // 新建时就定档：否则这条动作的 e1RM 会一直走七公式兜底，
            // 和同一部位的内置动作算出来的口径对不上
            pattern = LiftPattern.infer(name.trim(), category, equipment).value,
            note = note.trim(),
            isCustom = true,
        )
    )

    suspend fun updateExercise(exercise: Exercise) {
        // 只有「名字 / 分类 / 器械」真的改了才重算分档：
        // 把「我的动作 1」改成「杠铃硬拉」，曲线应该换成硬拉类；
        // 但改个默认休息时长也重算的话，会把种子数据里手工纠正过的档位
        // （比如「哑铃上拉」被显式标成拉类）冲掉
        val existing = exerciseDao.getById(exercise.id)
        val renamed = existing == null ||
            existing.name != exercise.name ||
            existing.category != exercise.category ||
            existing.equipment != exercise.equipment
        val pattern = if (renamed) {
            LiftPattern.infer(exercise.name, exercise.category, exercise.equipment)
        } else {
            LiftPattern.fromValue(exercise.pattern)
        }
        exerciseDao.update(exercise.copy(pattern = pattern.value))
        // 器械变了会改变容量折算 / e1RM 口径（自重不算 1RM），
        // 名字或分类变了会改变分档进而改变校准曲线。
        // 统计页靠 dataVersion 驱动重算，不失效就会一直显示旧口径。
        if (renamed) invalidateStats()
    }

    /**
     * 删除自定义动作。
     *
     * 练过（有 set_logs）的动作只归档，不真删：硬删会顺着外键 CASCADE
     * 把历史训练里的这个动作和它的每一组一起抹掉，容量/PR/曲线全变。
     * 返回 true 表示「练过，已归档」，界面可以据此换个说法。
     */
    suspend fun deleteCustomExercise(id: Long): Boolean = db.withTransaction {
        if (exerciseDao.setCountOfExercise(id) > 0) {
            exerciseDao.archiveCustom(id)
            true
        } else {
            exerciseDao.deleteCustom(id)
            false
        }
    }

    /** 首次启动写入种子数据；老版本升级补齐新增的内置动作 */
    suspend fun seedIfEmpty() = seedMissing()

    /**
     * 增量补齐动作库。
     *
     * 只用 `count() == 0` 判断的话，老用户永远拿不到后来新增的动作——
     * 库里有 57 条，count 不是 0，整段跳过。所以改成按名字对比：
     * 缺的插入，已有的顺手补上次要肌群（只补空值，不覆盖用户改过的）。
     *
     * 整个循环只查一次名字表，插入走同一事务，是幂等的：
     * 每次冷启动跑一遍，第二次就全是 no-op。
     */
    suspend fun seedMissing() {
        val existing = exerciseDao.allNames().toHashSet()
        val missing = ExerciseSeed.exercises.filter { it.name !in existing }
        // 内置动作库现在 775 条，首次启动要一次插完；逐条提交在低端机上要几百毫秒
        if (missing.isNotEmpty()) {
            runCatching {
                db.withTransaction { exerciseDao.insertAll(missing) }
            }.onFailure {
                // @Insert 默认 ABORT：775 条里有一条撞上约束，整批回滚，
                // 用户的动作库就永远停在旧条数，而且启动协程没有上游 catch，
                // 现场一点痕迹都不留。退化成逐条，能进多少进多少。
                missing.forEach { item ->
                    runCatching { exerciseDao.insert(item) }
                }
            }
        }
        // 只给「次肌群还是空」的老行回填。动作库到 775 条之后，无条件回填等于
        // 每次冷启动跑 775 次空 UPDATE——`backfillSecondaryMuscles` 自带
        // `secondaryMuscles = ''` 条件，第二遍起全是 no-op，但每条仍是一次事务。
        val blank = exerciseDao.namesWithBlankSecondary()
        if (blank.isEmpty()) return
        val byName = ExerciseSeed.exercises.associateBy { it.name }
        db.withTransaction {
            blank.forEach { name ->
                val seed = byName[name] ?: return@forEach
                if (seed.secondaryMuscles.isNotEmpty()) {
                    exerciseDao.backfillSecondaryMuscles(name, seed.secondaryMuscles)
                }
            }
        }
    }

    /**
     * 启动清理：未完成训练最多保留 [MAX_DRAFTS] 个。
     *
     * 以前只保留 1 个：开第二个训练时，第一个会被静默收尾或删掉，
     * 用户想「先放着待会接着练」根本没这个机会。
     * 现在允许多个并存，只把最旧的溢出项处理掉：
     * - 打过勾的收尾成已结束训练（历史里能看到，不丢数据）；
     * - 一组都没做过的直接删（只是打开过训练页）。
     *
     * 整段必须在一个事务里：中途失败会留下「删了一半 + 收尾了一半」的库。
     */
    suspend fun cleanupStaleDrafts() {
        val drafts = sessionDao.allDrafts()
        if (drafts.size <= MAX_DRAFTS) return
        val overflow = drafts.drop(MAX_DRAFTS)
        db.withTransaction {
            overflow.forEach { session ->
                if (sessionDao.hasCompletedSets(session.id)) {
                    sessionDao.finish(
                        id = session.id,
                        endTime = endTimeOf(session.id, session),
                        name = session.name,
                        note = session.note,
                    )
                } else {
                    sessionDao.delete(session.id)
                }
            }
        }
        invalidateStats()
    }

    /** 全部未完成训练（含当前活跃的那个），按「最近打开」排序 */
    fun observeDrafts(): Flow<List<com.fgym.data.db.DraftSummary>> =
        sessionDao.observeDrafts()

    /**
     * 把某个草稿选为「接着练的那个」。
     *
     * 只改 `lastOpenedAt`：训练页的 `getActiveDraft` 按这个时间取最新，
     * 用户点「继续」后进去的就是它。不改 startTime——那是这场训练真实开始的时间。
     */
    suspend fun activateDraft(id: Long) {
        sessionDao.markDraftOpened(id, System.currentTimeMillis())
    }

    /** 结束一个草稿并存成训练记录：打勾的组算，没打勾的留空 */
    suspend fun finishDraft(id: Long) {
        db.withTransaction {
            val session = sessionDao.getById(id) ?: return@withTransaction
            // 已经结束过的别再走一遍：下面会推进计划游标，重复执行会让
            // 「同模板在计划里出现多次」的情况被推两格。ViewModel 侧另有
            // 防连点闸门，这里是最后一道幂等保护（备份恢复/外部重复调用也挡得住）。
            if (session.endTime != null) return@withTransaction
            sessionDao.finish(id, endTimeOf(id, session), session.name, session.note)
            advancePlanAfter(session)
        }
        invalidateStats()
    }

    // ---------- 模板 ----------

    fun observeTemplates(): Flow<List<WorkoutTemplate>> = templateDao.observeAll()

    fun observeTemplatesWithExercises(): Flow<List<TemplateWithExercises>> =
        templateDao.observeAllWithExercises()

    suspend fun getTemplate(id: Long): TemplateWithExercises? = templateDao.getWithExercises(id)

    /**
     * 新建/更新模板及其动作条目。
     *
     * 整段必须在一个事务里：先删光旧条目再逐条插入，中途失败（磁盘满、
     * 进程被杀、外键约束）会把用户的模板动作清空一半，而模板本身还在。
     */
    suspend fun saveTemplate(
        templateId: Long?,
        name: String,
        note: String,
        items: List<TemplateExerciseDraft>,
        folderId: Long? = null,
    ): Long = db.withTransaction {
        val id = if (templateId == null) {
            templateDao.insert(
                WorkoutTemplate(
                    name = name.trim(),
                    note = note.trim(),
                    folderId = folderId,
                    sortOrder = 0,
                )
            )
        } else {
            val current = templateDao.getWithExercises(templateId)?.template
            templateDao.update(
                WorkoutTemplate(
                    id = templateId,
                    name = name.trim(),
                    note = note.trim(),
                    // createdAt 必须沿用：模板列表按 `sortOrder, createdAt DESC` 排，
                    // 而所有模板的 sortOrder 都是 0，重建这一行会把刚编辑过的顶到最前面
                    createdAt = current?.createdAt ?: System.currentTimeMillis(),
                    folderId = current?.folderId ?: folderId,
                    sortOrder = current?.sortOrder ?: 0,
                )
            )
            templateId
        }
        templateDao.deleteExercisesOfTemplate(id)
        items.forEachIndexed { index, draft ->
            templateDao.insertExercise(
                TemplateExercise(
                    templateId = id,
                    exerciseId = draft.exerciseId,
                    sortOrder = index,
                    targetSets = draft.targetSets,
                    // 旧文本列继续写，方便回滚到旧版本时仍能看到目标次数
                    targetReps = draft.range.label,
                    targetRepsMin = draft.range.min,
                    targetRepsMax = draft.range.max,
                    targetWeightKg = draft.targetWeightKg,
                    setPresets = SetPresets.encode(draft.setPresets),
                    isWarmup = draft.isWarmup,
                    restSeconds = draft.restSeconds,
                    progression = draft.progression.value,
                    supersetGroup = draft.supersetGroup,
                )
            )
        }
        id
    }

    suspend fun deleteTemplate(template: WorkoutTemplate) = templateDao.delete(template)

    // ---------- 模板文件夹 ----------

    fun observeFolders(): Flow<List<TemplateFolder>> = templateDao.observeFolders()

    /** 首页快捷开始用：排除隐藏文件夹里的模板 */
    fun observeHomeTemplates(): Flow<List<WorkoutTemplate>> = templateDao.observeHomeTemplates()

    suspend fun setFolderShowOnHome(id: Long, show: Boolean) =
        templateDao.setFolderShowOnHome(id, show)

    // ---------- 训练计划 ----------

    fun observePlans(): Flow<List<PlanEntity>> = planDao.observePlans()

    fun observePlanDays(): Flow<List<PlanDay>> = planDao.observeDays()

    /** 新建计划；[activate] 时顺手关掉别的计划（同时只能开一个） */
    suspend fun createPlan(
        name: String,
        days: List<Long?>,
        activate: Boolean = true,
    ): Long = db.withTransaction {
        if (activate) planDao.deactivateAll()
        val planId = planDao.insertPlan(
            PlanEntity(
                name = name.trim().ifBlank { "训练计划" },
                isActive = activate,
                nextIndex = 0,
                dayStartedAt = TrainingCycle.startOfDay(System.currentTimeMillis()),
            )
        )
        days.forEachIndexed { index, templateId ->
            planDao.insertDay(PlanDay(planId = planId, position = index, templateId = templateId))
        }
        planId
    }

    /**
     * 保存计划（改名 + 整体替换每天）。
     *
     * 替换的是「天」而不是模板本身，所以改计划不会碰训练记录。
     * 游标按**今天该练的模板**搬过去：把休息日挪到前面、或者加一天，
     * 今天该练的东西不会跟着下标漂走。
     */
    suspend fun updatePlan(
        planId: Long,
        name: String,
        days: List<Long?>,
        deloadEvery: Int = -1,
        deloadPercent: Int = -1,
    ) = db.withTransaction {
        val plan = planDao.plan(planId) ?: return@withTransaction
        val oldDays = planDao.daysOf(planId).sortedBy { it.position }
        val oldSlots = oldDays.map { PlanDaySlot(it.templateId, "") }
        val currentIndex = TrainingCycle.currentIndex(plan.nextIndex, plan.dayStartedAt, oldSlots)
        val todayTemplate = oldDays.getOrNull(currentIndex)?.templateId

        planDao.renamePlan(planId, name.trim().ifBlank { plan.name })
        planDao.deleteDays(planId)
        days.forEachIndexed { index, templateId ->
            planDao.insertDay(PlanDay(planId = planId, position = index, templateId = templateId))
        }

        val newIndex = if (days.isEmpty()) {
            0
        } else if (todayTemplate != null) {
            // 同一模板可能在计划里出现多次；indexOfFirst 会把游标挪到第一个，
            // 今天该练的却可能是后面那次。选离原位置最近的那个出现位置。
            val candidates = days.mapIndexedNotNull { i, id -> i.takeIf { id == todayTemplate } }
            candidates.minByOrNull { kotlin.math.abs(it - currentIndex) } ?: 0
        } else {
            plan.nextIndex.coerceIn(0, days.lastIndex)
        }
        planDao.setProgress(planId, newIndex, plan.dayStartedAt)
        // -1 表示「这次没改减载设置」，保持原值；0 是明确关闭
        if (deloadEvery >= 0) {
            planDao.setDeload(planId, deloadEvery, deloadPercent.coerceIn(5, 50))
        }
    }

    /**
     * 本场是不是减载场。
     *
     * 判定用「这个计划已完成多少场」而不是自然周：计划是按天循环的，
     * 断练两周回来还是那一天，按日历排减载会在休息期里空转。
     *
     * 周期 = deloadEvery + 1（练 N 场 + 减载 1 场）。当前场还没结束，
     * 所以不计入已完成数——练到第 N 场时显示「下一场减载」正是这里。
     */
    suspend fun deloadInfoFor(sessionId: Long): DeloadInfo? {
        val session = sessionDao.getById(sessionId) ?: return null
        val templateId = session.templateId ?: return null
        val plan = planDao.activePlan() ?: return null
        if (plan.deloadEvery <= 0) return null
        val days = planDao.daysOf(plan.id)
        if (days.none { it.templateId == templateId }) return null
        val done = planDao.countCompletedSessions(plan.id)
        if (done <= 0) return null
        val period = plan.deloadEvery + 1
        return if (done % period == plan.deloadEvery) {
            DeloadInfo(percent = plan.deloadPercent.coerceIn(5, 50))
        } else {
            null
        }
    }

    /**
     * 把本场所有「还没打勾、有重量」的组按比例降重，取整到 2.5 kg。
     *
     * 只动未完成的组：已经做完的记录是事实，不该被一个按钮改写。
     * 自重动作的重量栏是额外负重，0 不参与降重（乘 0.9 还是 0）。
     */
    suspend fun applyDeload(sessionId: Long, percent: Int): Int {
        val factor = 1f - percent.coerceIn(5, 50) / 100f
        var changed = 0
        db.withTransaction {
            val details = sessionDao.getWithDetails(sessionId) ?: return@withTransaction
            details.exercises.forEach { item ->
                item.sets.filter { !it.completed && it.weightKg > 0f }.forEach { set ->
                    val rounded = (set.weightKg * factor / 2.5f).roundToInt() * 2.5f
                    if (rounded != set.weightKg) {
                        setLogDao.updateWeightReps(set.id, rounded, set.reps)
                        changed++
                    }
                }
            }
        }
        invalidateStats()
        return changed
    }

    suspend fun deletePlan(planId: Long) = planDao.deletePlan(planId)

    /**
     * 开启 / 关闭计划。
     *
     * 同时只能开一个：开新的会把别的关掉。开启时进度从第 1 天重新算——
     * 「打开一个计划」的语义就是从头开始照着练，而不是接着上次某个半截状态。
     */
    suspend fun setActivePlan(planId: Long?) = db.withTransaction {
        val current = planDao.activePlan()
        if (current?.id == planId) return@withTransaction
        planDao.deactivateAll()
        if (planId != null) {
            planDao.activate(planId)
            planDao.setProgress(
                id = planId,
                nextIndex = 0,
                dayStartedAt = TrainingCycle.startOfDay(System.currentTimeMillis()),
            )
        }
    }

    /** 回到第 1 天（按计划重新开始） */
    suspend fun resetPlanProgress(planId: Long) = planDao.setProgress(
        id = planId,
        nextIndex = 0,
        dayStartedAt = TrainingCycle.startOfDay(System.currentTimeMillis()),
    )

    /**
     * 休息日再加一天。
     *
     * 休息日默认占满一个自然日自动流过；想多休一天就调这个：
     * 把这段休息的起点推到明天零点，休息就顺延一天（想休几天点几次）。
     *
     * 只动**进度**，不动计划结构（哪几天、什么模板），所以不会把计划排乱。
     * 不是休息日时什么都不做——训练日本来就停着等你练，不需要加休。
     */
    suspend fun extendRestDay(planId: Long) = db.withTransaction {
        val plan = planDao.plan(planId) ?: return@withTransaction
        val days = planDao.daysOf(planId).sortedBy { it.position }
        if (days.isEmpty()) return@withTransaction
        val slots = days.map { PlanDaySlot(it.templateId, "") }
        val cur = TrainingCycle.cursor(plan.nextIndex, plan.dayStartedAt, slots)
        if (slots.getOrNull(cur.index)?.isRest != true) return@withTransaction
        val now = System.currentTimeMillis()
        // 从「今天」起算往后推一天：已经过去的时间不管，
        // 否则连点两次反而会让休息越点越短
        val base = maxOf(cur.dayStartedAt, TrainingCycle.startOfDay(now))
        planDao.setProgress(
            id = planId,
            nextIndex = plan.nextIndex,
            dayStartedAt = TrainingCycle.startOfNextDay(base),
        )
    }

    /**
     * 跳过今天这一天：不算完成训练，直接进下一天。
     *
     * 漏练**不需要**点任何东西——训练日会一直停在这一天等你，练完才往前。
     * 这个按钮只给「这次主动不练了」用（比如这周临时有事，放弃这一轮）。
     */
    suspend fun skipPlanDay(planId: Long) = db.withTransaction {
        val plan = planDao.plan(planId) ?: return@withTransaction
        val days = planDao.daysOf(planId).sortedBy { it.position }
        if (days.isEmpty()) return@withTransaction
        val slots = days.map { PlanDaySlot(it.templateId, "") }
        val cur = TrainingCycle.cursor(plan.nextIndex, plan.dayStartedAt, slots)
        val next = (cur.index + 1) % days.size
        val now = System.currentTimeMillis()
        // 下一格是休息日：休息从今天就开始（今天已经换到它了）。
        // 下一格是训练日：它不按时间走，起点无所谓。
        val startedAt = if (slots[next].isRest) {
            TrainingCycle.startOfDay(now)
        } else {
            TrainingCycle.startOfNextDay(now)
        }
        planDao.setProgress(id = planId, nextIndex = next, dayStartedAt = startedAt)
    }

    suspend fun createFolder(name: String): Long =
        templateDao.insertFolder(TemplateFolder(name = name.trim()))

    suspend fun renameFolder(id: Long, name: String) =
        templateDao.renameFolder(id, name.trim())

    suspend fun deleteFolder(id: Long) {
        templateDao.clearFolder(id)
        templateDao.deleteFolder(id)
    }

    /** 把模板移动到指定文件夹的指定位置 */
    suspend fun moveTemplate(templateId: Long, folderId: Long?, order: Int) =
        templateDao.updateTemplatePlacement(templateId, folderId, order)

    /** 某分组末尾的下一个 sortOrder（分组不存在 / 为空时是 0） */
    suspend fun nextTemplateOrder(folderId: Long?): Int =
        templateDao.nextSortOrder(folderId)

    /**
     * 批量重排某分组内的模板顺序。
     *
     * 必须包在一个事务里：N 条独立 UPDATE 会让 Room 发出 N 次失效通知，
     * 拖动过程中界面会收到「写了一半」的中间顺序，卡片来回跳。
     */
    suspend fun reorderTemplates(folderId: Long?, orderedIds: List<Long>) {
        db.withTransaction {
            orderedIds.forEachIndexed { index, id ->
                templateDao.updateTemplatePlacement(id, folderId, index)
            }
        }
    }

    data class TemplateExerciseDraft(
        val exerciseId: Long,
        val targetSets: Int,
        val range: RepRange,
        val targetWeightKg: Float? = null,
        val isWarmup: Boolean = false,
        val restSeconds: Int? = null,
        val progression: ProgressionMode = ProgressionMode.OFF,
        val supersetGroup: Int? = null,
        /** 逐组预设；空列表 = 收起，全组统一用 targetWeightKg / range */
        val setPresets: List<SetPreset> = emptyList(),
    )

    // ---------- 训练进行 ----------

    fun observeActiveSession(): Flow<ActiveSessionSummary?> = sessionDao.observeActiveSummary()

    suspend fun getActiveDraft(): List<SessionExerciseWithSets>? =
        sessionDao.getActiveDraft()?.exercises?.sortedBySessionOrder()

    /** 进行中草稿的 session id（草稿可能还没有任何动作） */
    suspend fun getActiveSessionId(): Long? =
        sessionDao.getActiveDraft()?.session?.id

    /**
     * 开始一次新训练（可从模板带入动作）；已有进行中的草稿时直接复用。
     *
     * 「清空旧草稿 + 按新模板重建」必须是一个事务：中途失败会留下一个
     * 半空的草稿——旧动作删了、新动作没进来，用户看到的是空白训练页。
     *
     * [templateStart] 只影响「从模板带动作」这一步：
     * - [TemplateStartMode.LAST] 同步上次训练（组数、每组重量次数）
     * - [TemplateStartMode.TEMPLATE] 严格按模板的目标组数与目标次数
     */
    suspend fun startSession(
        templateId: Long? = null,
        name: String = "",
        templateStart: TemplateStartMode = TemplateStartMode.LAST,
    ): Long =
        db.withTransaction {
            // 自重折算用的体重快照：在这一场开始时定下来，之后减重/增重都不再改写历史。
            // 取不到（从没记过体重）就留 null，统计回落当前体重。
            val bodyweight = latestWeightKg()
            val existing = sessionDao.getActiveDraft()
            if (existing != null) {
                // 旧版本建的草稿没有快照。补一次：只在为空时写，
                // 已经打过勾的老草稿也能拿到「今天开始练时的体重」，比留空更接近事实
                bodyweight?.let { sessionDao.setBodyWeightIfMissing(existing.session.id, it) }
                val hasCompleted = existing.exercises.any { item -> item.sets.any { it.completed } }
                val sameTemplate = existing.session.templateId == templateId
                // 多草稿：已经练出内容、这次点的又是另一个模板 → **不复用**，往下新建一份。
                // 旧草稿留在「未完成训练」里随时能切回来；把用户强行按回上一场才是错的。
                // 其余情况仍复用：
                // - templateId == null：首页「开始训练」，接着上次
                // - sameTemplate：同一个模板，继续练
                // - !hasCompleted：只是打开过、还没练，按这次要练的重建
                val canReuse = templateId == null || sameTemplate || !hasCompleted
                if (canReuse) {
                    // 进入这一份草稿就算「打开过」：多草稿并存时，它会把这一份顶到最前面。
                    // 只在复用时写——决定新建时不能刷新旧草稿，否则两场时间相同，
                    // 训练页取活跃草稿可能又拿回旧的。
                    sessionDao.markDraftOpened(existing.session.id, System.currentTimeMillis())
                    // 「一组都没完成」的草稿 (= 待开始) 要按当前设置重建预填，不能把旧值
                    // 一直留着：预填规则一旦修好（比如 vc186 不再让模板里的 8kg 盖掉
                    // 上次真实的 20/40kg），修复前建好的草稿还是旧值，用户再点「开始训练」
                    // 只会继续走进这个分支，看上去就是「修了没用 / 还是 8kg」。
                    // 判定条件收紧到 hasCompleted == false：只要打过一组就绝不动用户的记录。
                    if (!hasCompleted && templateId != null) {
                        existing.exercises.forEach { sessionExerciseDao.delete(it.sessionExercise.id) }
                        // 换模板时把会话的 templateId 也改过去，否则下次进来
                        // 「这次练的是哪个模板」还是旧的，预填和计划推进都会错
                        if (!sameTemplate) sessionDao.setTemplateId(existing.session.id, templateId)
                        applyTemplate(existing.session.id, templateId, templateStart)
                        invalidateStats()
                    } else if (templateId != null && existing.exercises.isEmpty()) {
                        applyTemplate(existing.session.id, templateId, templateStart)
                    }
                    return@withTransaction existing.session.id
                }
            }
            val sessionId = sessionDao.insert(
                WorkoutSession(
                    name = name,
                    templateId = templateId,
                    startTime = System.currentTimeMillis(),
                    endTime = null,
                    bodyWeightKg = bodyweight,
                    lastOpenedAt = System.currentTimeMillis(),
                )
            )
            if (templateId != null) applyTemplate(sessionId, templateId, templateStart)
            sessionId
        }

    /** 把模板中的动作（含目标组数）写入训练 */
    private suspend fun applyTemplate(
        sessionId: Long,
        templateId: Long,
        templateStart: TemplateStartMode = TemplateStartMode.LAST,
    ) {
        val tpl = templateDao.getWithExercises(templateId) ?: return
        tpl.items.forEach { item ->
            val range = item.templateExercise.let {
                it.targetRepsMin?.let { min -> it.targetRepsMax?.let { max -> RepRange(min, max) } }
            } ?: RepRange.parseOrDefault(item.templateExercise.targetReps)
            val seId = sessionExerciseDao.insert(
                SessionExercise(
                    sessionId = sessionId,
                    exerciseId = item.exercise.id,
                    sortOrder = item.templateExercise.sortOrder,
                    restSeconds = item.templateExercise.restSeconds,
                    plannedSets = item.templateExercise.targetSets,
                    plannedReps = range.label,
                    plannedRepsMin = range.min,
                    plannedRepsMax = range.max,
                    supersetGroup = item.templateExercise.supersetGroup,
                )
            )
            val warmup = item.templateExercise.isWarmup

            // 逐组预设（展开状态）优先级最高：用户既然一组一组设了重量次数，
            // 就不该再被「上次」或「统一目标」盖掉——这正是展开的意义。
            // 组数也直接用预设的长度（展开时改组数会同步增删预设行）。
            // 收起状态（presets 空）保持原来的 LAST / TEMPLATE 逻辑不变。
            val presets = SetPresets.decode(item.templateExercise.setPresets)
            if (presets.isNotEmpty()) {
                setLogDao.insertAll(
                    presets.mapIndexed { index, preset ->
                        SetLog(
                            sessionExerciseId = seId,
                            setNumber = index + 1,
                            weightKg = preset.weightKg,
                            reps = preset.reps,
                            isWarmup = warmup,
                        )
                    }
                )
                return@forEach
            }

            // 热身行只对齐上次的热身组。模板里同一个动作通常有「热身」「正式」两行，
            // 以前两行共用同一份参考，热身区连组数都抄了正式组的，看起来就是两组重叠
            val last = lastReferenceSets(item.exercise.id, warmup = warmup)
            when (templateStart) {
                // 同步上次：组数也照上次实际做了几组（临时加练的一组不会丢）。
                //
                // 重量不能被模板的 targetWeightKg 无条件盖掉——这个模式在设置里的
                // 说明就是「组数、重量、次数都照上次」。热身组尤其明显：模板里存的是
                // 当初建模板时的那个数字（比如 8kg），上次实际热身已经是 20/40kg，
                // 结果次数照上次（15/12）、重量却一直是模板里的 8，用户看到的就是
                // 「引用上次永远是 8kg」。只有上次这一档根本没做过时才用模板兜底。
                TemplateStartMode.LAST -> setLogDao.insertAll(
                    referenceSets(
                        sessionExerciseId = seId,
                        count = last.size.takeIf { it > 0 } ?: item.templateExercise.targetSets,
                        reference = last,
                        weightOverride = if (last.any { it.weightKg > 0f }) {
                            null
                        } else {
                            item.templateExercise.targetWeightKg
                        },
                        // 热身第一次没有历史时，次数用目标下限兜底：
                        // 热身就那么一两组，留 0 要一组组手填，正式组的 0 才是「还没记」
                        repsOverride = if (warmup && last.isEmpty()) range.min else null,
                        isWarmup = warmup,
                    )
                )
                // 按模板：组数是模板的目标组数，次数取目标区间下限
                // （先做到下限，做得动再往上加；重量仍以模板目标重量优先）
                TemplateStartMode.TEMPLATE -> setLogDao.insertAll(
                    referenceSets(
                        sessionExerciseId = seId,
                        count = item.templateExercise.targetSets,
                        reference = emptyList(),
                        weightOverride = item.templateExercise.targetWeightKg
                            ?: last.firstOrNull()?.weightKg,
                        repsOverride = range.min,
                        isWarmup = warmup,
                    )
                )
            }
        }
    }

    /**
     * 往一次训练里加动作。
     *
     * [completed] 只对「编辑已完成的训练」有意义：那时候补录的动作不是草稿，
     * 新加的组直接算作已完成，否则会以灰色「未完成」的样子混在历史里，
     * 既不进容量也不进 PR。
     *
     * [targetSets] 传了就按它来（测试工具造数据用），否则按 [prefill] 的来源决定：
     * 上次 / 历史最好那次的组数，都没有就 3 组。
     */
    suspend fun addExerciseToSession(
        sessionId: Long,
        exerciseId: Long,
        targetSets: Int? = null,
        completed: Boolean = false,
        prefill: ManualPrefill = ManualPrefill.LAST,
    ): Long = db.withTransaction {
        val order = sessionExerciseDao.nextSortOrder(sessionId)
        val seId = sessionExerciseDao.insert(
            SessionExercise(sessionId = sessionId, exerciseId = exerciseId, sortOrder = order)
        )
        val reference = when (prefill) {
            ManualPrefill.LAST -> lastReferenceSets(exerciseId)
            ManualPrefill.BEST -> bestReferenceSets(exerciseId)
            ManualPrefill.EMPTY -> emptyList()
        }
        setLogDao.insertAll(
            referenceSets(
                sessionExerciseId = seId,
                count = targetSets ?: reference.size.takeIf { it > 0 } ?: 3,
                reference = reference,
                completed = completed,
            )
        )
        // 未完成的组不进统计，只有补录成已完成的才需要刷新缓存
        if (completed) invalidateStats()
        seId
    }

    suspend fun removeSessionExercise(id: Long) {
        sessionExerciseDao.delete(id)
        invalidateStats()
    }

    /**
     * 训练中替换动作（器械被占时最常用）。
     *
     * 只改 exerciseId：已完成的组、组数、排序、超级组编号全部保留，
     * 等于「这个位置换成另一个动作接着练」。重量沿用原值不改，
     * 因为换成同类动作时重量通常接近，改了反而要多调一次。
     */
    suspend fun replaceSessionExercise(sessionExerciseId: Long, newExerciseId: Long) {
        sessionExerciseDao.replaceExercise(sessionExerciseId, newExerciseId)
        invalidateStats()
    }

    /**
     * 把某动作和它下面的动作组成超级组（原来没有组就新开一个编号）。
     *
     * 两次写入必须同事务：只写上第一个的话，那个动作会挂着一个「只有自己」
     * 的超级组编号，休息逻辑会把它当成组末，组间休息直接错掉。
     */
    suspend fun linkSuperset(sessionId: Long, sessionExerciseId: Long, nextId: Long): Int =
        db.withTransaction {
            val group = sessionExerciseDao.nextSupersetGroup(sessionId)
            sessionExerciseDao.setSupersetGroup(sessionExerciseId, group)
            sessionExerciseDao.setSupersetGroup(nextId, group)
            group
        }

    /** 退出超级组；同组不足两人时把剩下的也清掉，避免留下孤零零的编号 */
    suspend fun unlinkSuperset(sessionId: Long, sessionExerciseId: Long) {
        val members = sessionExerciseDao.getForSession(sessionId)
        val group = members.firstOrNull { it.id == sessionExerciseId }?.supersetGroup ?: return
        val rest = members.filter { it.supersetGroup == group && it.id != sessionExerciseId }
        sessionExerciseDao.setSupersetGroup(sessionExerciseId, null)
        if (rest.size < 2) {
            rest.forEach { sessionExerciseDao.setSupersetGroup(it.id, null) }
        }
    }

    suspend fun addSet(
        sessionExerciseId: Long,
        weightKg: Float = 0f,
        reps: Int = 0,
        completed: Boolean = false,
    ) {
        // 组号由 SQL 在插入时算（appendSet），避免 MAX+1 与 INSERT 之间
        // 被另一次点击插进同号组
        setLogDao.appendSet(
            sessionExerciseId = sessionExerciseId,
            weightKg = weightKg,
            reps = reps,
            completed = completed,
            loggedAt = System.currentTimeMillis(),
        )
        if (completed) invalidateStats()
    }

    suspend fun updateSet(log: SetLog) {
        setLogDao.update(log)
        // 重量 / 次数 / 是否完成都走这里，是 PR 失效最主要的入口
        invalidateStats()
    }

    /**
     * 只改「完成」这一列。
     *
     * 打勾时不能用整行 [updateSet]：界面手里的那行快照可能还没拿到刚填的重量，
     * 整行写回会把重量/次数覆盖成旧值（「打勾后数值归零」就是这么来的）。
     */
    suspend fun setSetCompleted(
        id: Long,
        completed: Boolean,
        durationMs: Long = 0L,
        at: Long = System.currentTimeMillis(),
    ) {
        // 取消勾选时把完成时刻清回 0：这一组不算做过，留着旧时刻会让
        // 「训练结束时间」还停在这一组上
        setLogDao.updateCompleted(id, completed, durationMs, if (completed) at else 0L)
        invalidateStats()
    }

    /** 只改「PR」这一列，原因同上 */
    suspend fun setSetPr(id: Long, isPr: Boolean) {
        setLogDao.updatePr(id, isPr)
        invalidateStats()
    }

    /**
     * 只改「热身」这一列。
     *
     * 热身组不计容量、不进 PR 榜，所以改完必须重算统计——把一组误标成热身
     * 再取消，中间的统计也得跟着来回，不能只在「变成热身」时才算。
     */
    suspend fun setSetWarmup(id: Long, isWarmup: Boolean) {
        setLogDao.updateWarmup(id, isWarmup)
        invalidateStats()
    }

    /** 只改 RPE；null = 清除。RPE 不参与 PR/容量口径，不需要重算统计缓存 */
    suspend fun setSetRpe(id: Long, rpe: Float?) {
        setLogDao.updateRpe(id, rpe)
    }

    /** 只改重量和次数，不碰完成 / PR / 热身标记 */
    suspend fun setSetWeightReps(id: Long, weightKg: Float, reps: Int) {
        setLogDao.updateWeightReps(id, weightKg, reps)
        invalidateStats()
    }

    suspend fun deleteSet(id: Long) {
        db.withTransaction {
            // 显式清一遍递减段：外键是 CASCADE，但依赖 pragma 是否开启，
            // 自己删一次不吃亏，也不会因为关掉外键就留孤儿行
            setSegmentDao.deleteForSet(id)
            setLogDao.delete(id)
        }
        invalidateStats()
    }

    /** 删除某一组并把剩余组重新编号，避免出现 1、2、4 这样的空缺。
     *
     * 返回被删那组的快照，界面用它做「撤销」。[invalidateStats] 放在事务外：
     * 事务里抛异常回滚时，缓存不该被标脏。
     */
    suspend fun deleteSetAndRenumber(id: Long): DeletedSetSnapshot? {
        val snapshot = db.withTransaction {
            val target = setLogDao.getById(id) ?: return@withTransaction null
            val segments = setSegmentDao.getForSet(id)
            val sessionExerciseId = target.sessionExerciseId
            setSegmentDao.deleteForSet(id)
            setLogDao.delete(id)
            val remaining = setLogDao.getForSessionExercise(sessionExerciseId)
                .sortedBy { it.setNumber }
            remaining.forEachIndexed { index, item ->
                if (item.setNumber != index + 1) {
                    // 只改这一列：整行写回会把并发的打勾 / 改重量覆盖成旧快照
                    setLogDao.updateSetNumber(item.id, index + 1)
                }
            }
            DeletedSetSnapshot(target, segments)
        }
        invalidateStats()
        return snapshot
    }

    /**
     * 撤销删组：把快照放回原来的位置，并把后面的组号重新排开。
     *
     * 不直接把原 id 写回去（它已经没了，且自增主键不能复用）：
     * 新插一行、保留原组号，再按顺序整体重排。动作已经被删（整场训练没了）
     * 时外键会拒绝插入，runCatching 吞掉即可——那种情况本来也无处可放。
     */
    suspend fun restoreDeletedSet(snapshot: DeletedSetSnapshot) {
        runCatching {
            db.withTransaction {
                val parentId = snapshot.set.sessionExerciseId
                val others = setLogDao.getForSessionExercise(parentId)
                    .sortedBy { it.setNumber }
                // 先以 0 号插入，避免和现有组号撞在一起，交给下面的整体重排
                val newId = setLogDao.insert(snapshot.set.copy(id = 0, setNumber = 0))
                snapshot.segments.forEachIndexed { index, seg ->
                    setSegmentDao.insert(seg.copy(id = 0, setLogId = newId, seq = index + 1))
                }
                val inserted = setLogDao.getById(newId) ?: return@withTransaction
                val ordered = others.toMutableList()
                val at = (snapshot.set.setNumber - 1).coerceIn(0, ordered.size)
                ordered.add(at, inserted)
                ordered.forEachIndexed { index, item ->
                    if (item.setNumber != index + 1) {
                        setLogDao.updateSetNumber(item.id, index + 1)
                    }
                }
            }
        }
        invalidateStats()
    }

    suspend fun getSet(id: Long): SetLog? = setLogDao.getById(id)

    // ---------- 递减组 ----------

    /**
     * 这次训练的全部递减段，按主组 id 分组。
     *
     * 不塞进 [SessionExerciseWithSets]：那个关系类被训练页、历史页、分享卡片到处用，
     * 给它加一个 List 字段会让所有调用点都要改，而且 [SetLog] 是实体、塞不进关系字段。
     */
    fun observeSegments(sessionId: Long): Flow<Map<Long, List<SetSegment>>> =
        setSegmentDao.observeForSession(sessionId).map { list -> list.groupBy { it.setLogId } }

    suspend fun getSegments(sessionId: Long): Map<Long, List<SetSegment>> =
        setSegmentDao.getForSession(sessionId).groupBy { it.setLogId }

    /**
     * 给某一组追加一段递减（默认沿用这一组的重量次数，界面只改重量）。
     *
     * 段不参与组数统计，也不单独打勾：勾的是主组，整组算一组。
     */
    suspend fun addSegment(setLogId: Long, weightKg: Float, reps: Int) {
        setSegmentDao.appendSegment(setLogId, weightKg, reps)
        // 容量变了，统计要重算
        invalidateStats()
    }

    suspend fun updateSegment(id: Long, weightKg: Float, reps: Int) {
        setSegmentDao.updateValues(id, weightKg, reps)
        invalidateStats()
    }

    /** 删一段，并把后面的段号补上，避免出现 a、c */
    suspend fun deleteSegmentAndRenumber(id: Long) = db.withTransaction {
        val target = setSegmentDao.getById(id) ?: return@withTransaction
        setSegmentDao.delete(id)
        setSegmentDao.getForSet(target.setLogId).sortedBy { it.seq }.forEachIndexed { index, item ->
            if (item.seq != index + 1) {
                setSegmentDao.updateSeq(item.id, index + 1)
            }
        }
        invalidateStats()
    }

    /** 第一组完成时记录实际开始计时时刻 */
    suspend fun markSessionStarted(id: Long, time: Long = System.currentTimeMillis()) =
        sessionDao.markStarted(id, time)

    /**
     * 完成训练。
     *
     * 结束时刻记的是**最后一组打勾的时刻**，不是点「完成训练」的那一刻：
     * 练完最后一组先去洗澡、收拾东西，十几分钟后才想起点完成，中间那段空闲
     * 不该算进训练时长（历史里的时长 = endTime − startTime）。
     * 一组都没打过勾（空训练、或者计划组一个没做）才退回「现在」。
     */
    suspend fun finishSession(id: Long, name: String, note: String) {
        // 结束 + 推进计划必须一起成功：中途失败会留下「训练已结束、游标没动」，
        // 用户下次进来还看到今天该练这一天，再练一次等于同一天练两遍
        db.withTransaction {
            val session = sessionDao.getById(id)
            sessionDao.finish(id, endTimeOf(id, session), name.trim(), note.trim())
            // 结束一次训练才推进计划：这才是「这一轮练到哪」的权威时刻，
            // 中途放弃的草稿不该让计划往前走一天
            session?.let { advancePlanAfter(it) }
        }
        // endTime 从 null 变成有值，周容量 / 分类容量的统计口径会跟着变
        invalidateStats()
    }

    /** 放弃草稿 */
    suspend fun discardSession(id: Long) {
        db.withTransaction { sessionDao.delete(id) }
        invalidateStats()
    }

    /**
     * 这次训练该记成哪一刻结束：最后一组打勾的时刻，夹在 [开始, 现在] 之间。
     *
     * 夹上界只为兜住「系统时间被往回调过」；夹下界是因为早于开始时刻的话
     * 历史里的时长会变成负数。没有可用的组时刻（v16 及更早的老数据、
     * 一组都没打勾）就记「现在」，跟以前一样。
     */
    private suspend fun endTimeOf(sessionId: Long, session: WorkoutSession?): Long {
        val now = System.currentTimeMillis()
        val start = (session?.activeStartedAt ?: session?.startTime) ?: return now
        val lastSetAt = setLogDao.lastCompletedAt(sessionId) ?: return now
        // coerceIn 要求下界 ≤ 上界，时钟被调回去时先自己挡住
        if (start >= now) return now
        return lastSetAt.coerceIn(start, now)
    }

    /**
     * 一次性取当前会话详情（非 Flow）。
     *
     * 训练页首屏用它把动作和「上次表现」都查齐再上屏：如果让列表先渲染、
     * 参考数据后到，进阶建议条会凭空出现把卡片撑高约 50dp，
     * 正在打勾的那一组就被推下去了。
     */
    suspend fun getSessionDetails(id: Long): List<SessionExerciseWithSets>? =
        sessionDao.getWithDetails(id)?.exercises?.sortedBySessionOrder()

    fun observeSessionDetails(id: Long): Flow<List<SessionExerciseWithSets>> =
        sessionDao.observeSession(id).map {
            it?.exercises?.sortedBySessionOrder() ?: emptyList()
        }

    suspend fun getSession(id: Long): WorkoutSession? = sessionDao.getById(id)

    suspend fun updateSessionName(id: Long, name: String, note: String) =
        sessionDao.rename(id, name, note)

    // ---------- 历史 ----------

    /**
     * 历史列表。
     *
     * 包一层体重流：容量里的「自重按体重折算」是写在查询里的子查询，
     * Room 只监听主查询的 FROM 表，不会监听子查询里的 body_metrics。
     * 用 flatMapLatest 重新订阅，查询会重新执行，记完体重容量立刻变。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeHistory(): Flow<List<SessionSummary>> =
        observeLatestWeight().distinctUntilChanged()
            // 历史页的搜索列表只渲染最近 200 条；CSV 导出另外走全量（见 buildCsvExport）。
            // 日历/月汇总/当天列表**不能**用这份数据，它们走 observeHistoryInRange，
            // 否则练满 200 场之后往回翻月，更早的训练会「凭空消失」。
            .flatMapLatest { sessionDao.observeSummaries(HISTORY_LIMIT) }

    /**
     * 某段时间内已完成的训练摘要（半开区间 `[start, end)`）。
     *
     * 历史页的日历按月查这个：翻到哪个月就只取哪个月的数据，
     * 不再受 [HISTORY_LIMIT] 截断。
     *
     * 和 [observeHistory] 一样要包一层体重流：容量里的「自重按体重折算」
     * 是写在查询里的子查询，Room 只监听主查询的 FROM 表，不会监听
     * body_metrics —— 不重新订阅的话，记完体重当月容量不会变。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeHistoryInRange(start: Long, end: Long): Flow<List<SessionSummary>> =
        observeLatestWeight().distinctUntilChanged()
            .flatMapLatest { sessionDao.observeSummariesInRange(start, end) }

    /**
     * 关键词搜索（训练名 / 备注 / 动作名），全历史，不受 [HISTORY_LIMIT] 截断。
     *
     * 关键词里的 `%` `_` `\` 要转义成普通字符，否则用户搜「100%」会命中全部记录。
     * 转义放在这里而不是 SQL 里：SQL 里做字符串替换既难读又容易漏，
     * Dao 那边只负责声明 `ESCAPE '\'`。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun searchHistory(keyword: String): Flow<List<SessionSummary>> {
        val escaped = keyword
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return observeLatestWeight().distinctUntilChanged()
            .flatMapLatest { sessionDao.searchSummaries(escaped) }
    }

    /**
     * 删除一条训练记录。
     *
     * 如果删掉的是计划里的训练，游标要退回那一天——否则「删了刚才那次」之后
     * 计划还停在下一格，等于白练了一次。
     */
    suspend fun deleteSession(id: Long): DeletedSessionSnapshot? {
        // 删除 + 计划游标回退必须原子：中途失败会留下「训练已删、游标还停在下一格」，
        // 用户下次进来看到该练的那天被跳过
        val snapshot = db.withTransaction {
            val session = sessionDao.getById(id) ?: return@withTransaction null
            val templateId = session.templateId
            // 快照必须在删除前取：级联删除一执行，子树就没了
            val exercises = sessionExerciseDao.getForSession(id)
            val sets = setLogDao.getForSession(id)
            val segments = setSegmentDao.getForSession(id)
            sessionDao.delete(id)
            if (templateId != null) {
                val plan = planDao.activePlan()
                if (plan != null) {
                    val days = planDao.daysOf(plan.id).sortedBy { it.position }
                    val positions = days.mapIndexedNotNull { i, day ->
                        i.takeIf { day.templateId == templateId }
                    }
                    if (positions.isNotEmpty()) {
                        // 同一模板可能在计划里出现多次（如「推A/拉/腿/推A」）。
                        // 只 indexOfFirst 会永远退回第一个——按这个模板此前练过几次，
                        // 定位到被删那次对应的第几个位置；次数超出（模板被改过）就取最后一个。
                        val occurred = sessionDao.countTemplateSessionsBefore(
                            templateId = templateId,
                            before = session.activeStartedAt ?: session.startTime,
                        )
                        val index = positions.getOrNull(occurred) ?: positions.last()
                        planDao.setProgress(
                            id = plan.id,
                            nextIndex = index,
                            dayStartedAt = TrainingCycle.startOfDay(System.currentTimeMillis()),
                        )
                    }
                }
            }
            DeletedSessionSnapshot(session, exercises, sets, segments)
        }
        invalidateStats()
        return snapshot
    }

    /**
     * 撤销删训练：按快照重建这一场（新 id），再把计划游标推回去。
     *
     * 快照里的 `templateId` 可能已经被删；此时外键会拒绝插入，整段 runCatching
     * 吞掉——数据本身已经从历史里消失过一次，撤销失败不该再让界面崩一次。
     */
    suspend fun restoreDeletedSession(snapshot: DeletedSessionSnapshot) {
        runCatching {
            db.withTransaction {
                val newSessionId = sessionDao.insert(snapshot.session.copy(id = 0))
                val exerciseIdMap = HashMap<Long, Long>(snapshot.exercises.size)
                snapshot.exercises.forEach { ex ->
                    val newId = sessionExerciseDao.insert(ex.copy(id = 0, sessionId = newSessionId))
                    exerciseIdMap[ex.id] = newId
                }
                snapshot.sets.forEach { set ->
                    val newExerciseId = exerciseIdMap[set.sessionExerciseId] ?: return@forEach
                    val newSetId = setLogDao.insert(
                        set.copy(id = 0, sessionExerciseId = newExerciseId)
                    )
                    snapshot.segments
                        .filter { it.setLogId == set.id }
                        .forEachIndexed { index, seg ->
                            setSegmentDao.insert(
                                seg.copy(id = 0, setLogId = newSetId, seq = index + 1)
                            )
                        }
                }
                // 删除时把游标退回了这一天，恢复后要再往前走一次
                sessionDao.getById(newSessionId)?.let { advancePlanAfter(it) }
            }
        }
        invalidateStats()
    }

    // ---------- 统计 ----------

    /** 近 N 天每场训练的开始时刻与净时长（复盘卡只数次数/天数/时长） */
    suspend fun sessionSpansSince(since: Long): List<SessionSpanRow> =
        sessionDao.sessionSpanRows(since)

    suspend fun volumeByCategory(since: Long): List<CategoryVolume> =
        sessionDao.volumeByCategory(since)

    /** 窗口期内各分类的正式组数（本周训练量卡） */
    suspend fun categorySetsSince(since: Long): List<CategorySetRow> =
        sessionDao.categorySetRows(since)

    /** 生涯累计场次与时长 */
    suspend fun lifetimeTotals(): LifetimeTotals = sessionDao.lifetimeTotals()

    /**
     * 各动作 PR，按估算 1RM 从高到低。
     *
     * 计算一次后缓存，直到 [invalidateStats] 把缓存置空。
     * [refresh] 为 true 时强制重算。
     */
    suspend fun personalRecords(refresh: Boolean = false): List<ExercisePr> = prMutex.withLock {
        if (!refresh) prCache?.let { return@withLock it }
        val version = statsVersion
        val result = computePersonalRecords()
        // 算的过程中数据又变了：这次结果已经是旧的，别写进缓存
        if (version == statsVersion) prCache = result
        result
    }

    private suspend fun computePersonalRecords(): List<ExercisePr> {
        val rows = sessionDao.workingSetsForPr()
        // 循环外取一次：这里是全库聚合的热路径，别每组去拿锁
        val curves = calibration()
        // 自重动作的容量要加体重，全库聚合只取一次（老数据没有快照时用它兜底）
        val fallbackWeight = latestWeightKg()
        val acc = HashMap<Long, PrAcc>()
        rows.forEach { row ->
            val item = acc.getOrPut(row.exerciseId) {
                PrAcc(row.exerciseId, row.exerciseName)
            }
            val isBodyweight = Load.isBodyweight(row.equipment)
            // 每行带自己那场训练的体重快照；没有才回落到当前体重
            val bodyweight = row.bodyWeightKg ?: fallbackWeight
            // 容量按有效负荷算（自重 + 额外负重）
            val volume = Load.effectiveKg(row.weightKg, row.equipment, bodyweight) * row.reps
            if (volume > item.bestVolume) {
                item.bestVolume = volume
                item.volumeWeight = Load.effectiveKg(row.weightKg, row.equipment, bodyweight)
                item.volumeReps = row.reps
            }
            // 1RM 只对外部重量有意义：自重动作的「总负荷」含体重，
            // 换算出来的数字和杠铃 1RM 不是一回事，宁可不给
            if (!isBodyweight) {
                val pattern = LiftPattern.fromValue(row.pattern)
                val e1rm = OneRepMax.estimate(
                    weightKg = row.weightKg,
                    reps = row.reps,
                    curve = curves[pattern.value] ?: pattern,
                )
                if (e1rm != null && e1rm > item.estOneRm) {
                    item.estOneRm = e1rm
                    item.bestWeight = row.weightKg
                    item.bestReps = row.reps
                }
            }
        }
        return acc.values
            .filter { it.bestVolume > 0f }
            .map { it.toPr() }
            .sortedWith(
                compareByDescending<ExercisePr> { it.estOneRm ?: -1f }
                    .thenByDescending { it.bestVolume }
            )
    }

    /** 聚合中间态：一趟扫完同时维护「最高 e1RM」和「最大容量」两个口径 */
    private class PrAcc(val exerciseId: Long, val exerciseName: String) {
        var estOneRm = 0f
        var bestWeight = 0f
        var bestReps = 0
        var bestVolume = 0f
        var volumeWeight = 0f
        var volumeReps = 0

        fun toPr(): ExercisePr {
            val hasE1rm = estOneRm > 0f
            return ExercisePr(
                exerciseId = exerciseId,
                exerciseName = exerciseName,
                estOneRm = if (hasE1rm) estOneRm else null,
                // 没有可估算的组（全是 12 次以上）时，用最大容量那组兜底展示
                bestWeightKg = if (hasE1rm) bestWeight else volumeWeight,
                bestReps = if (hasE1rm) bestReps else volumeReps,
                bestVolume = bestVolume,
            )
        }
    }

    /**
     * 该动作最近一次已完成训练的工作组（预填与「上次」显示共用）。
     *
     * 含 PR 组：那组也是那天真实做过的一组。进阶建议拿到之后会自己把 PR 滤掉，
     * 见 [com.fgym.data.Progression.suggest]。
     */
    suspend fun lastSessionSets(exerciseId: Long): List<SetLog> =
        sessionDao.lastSessionSets(exerciseId)

    private companion object {
        /** 历史页一次加载多少条；再多列表也滚不到，反而拖慢首帧 */
        const val HISTORY_LIMIT = 200
    }

    /**
     * 各分档的 rep-max 曲线校准结果。
     *
     * 只包含真的攒出样本的档；没出现的档由调用方回落到 [LiftPattern] 原始表。
     * 算一次后缓存，[invalidateStats] 时作废。
     */
    suspend fun calibration(): Map<Int, PatternCalibration> {
        calibrationCache?.let { return it }
        return calibrationMutex.withLock {
            calibrationCache ?: run {
                val version = statsVersion
                val result = RepMaxCalibration.calibrate(sessionDao.repMaxPoints())
                // 同 personalRecords：算的是旧快照就别往缓存里塞
                if (version == statsVersion) calibrationCache = result
                result
            }
        }
    }

    /** 某一档的曲线：有个人校准就用校准版，否则用群体默认表 */
    suspend fun curveFor(pattern: LiftPattern): RepMaxCurve {
        if (pattern == LiftPattern.UNKNOWN) return pattern
        return calibration()[pattern.value] ?: pattern
    }

    /**
     * 动作详情页用的曲线 + 由来。
     *
     * 校准是后台生效的，界面上必须给出「这个数按什么算的」——
     * 同一个动作在旧版本和新版本之间数字变了，用户没法判断是 bug 还是校准。
     * 这里把 [PatternCalibration] 一并带出去，界面要画「群体 vs 你的」对比。
     */
    suspend fun curveHint(exerciseId: Long): CurveHint {
        val pattern = patternOf(exerciseId)
        if (pattern == LiftPattern.UNKNOWN) {
            return CurveHint(pattern, "通用公式（七公式融合）", pattern, null)
        }
        val calibration = calibration()[pattern.value] ?: return CurveHint(
            pattern,
            "${pattern.label} rep-max 曲线（群体均值）",
            pattern,
            null,
        )
        return CurveHint(
            curve = calibration,
            text = "${pattern.label} rep-max 曲线 · 个人校准 " +
                "${calibration.actionCount} 个动作 / ${calibration.setCount} 组",
            pattern = pattern,
            calibration = calibration,
        )
    }

    /**
     * 某动作的 e1RM 曲线。
     *
     * 一次训练一个点：取该次里估算 1RM 最高的那一组。
     * 如果按组画，4 组递减会变成一串锯齿，看不出趋势。
     */
    suspend fun e1rmHistory(exerciseId: Long): List<com.fgym.data.db.E1rmPoint> {
        // 曲线按动作查一次，不要每组去 join exercises
        val curve = curveFor(patternOf(exerciseId))
        val rows = sessionDao.e1rmRowsForExercise(exerciseId)
        return rows.groupBy { it.sessionId }
            .mapNotNull { (sessionId, sets) ->
                val best = sets.mapNotNull { row ->
                    OneRepMax.estimate(row.weightKg, row.reps, curve)?.let { row to it }
                }.maxByOrNull { it.second } ?: return@mapNotNull null
                com.fgym.data.db.E1rmPoint(
                    sessionId = sessionId,
                    startTime = best.first.startTime,
                    e1rm = best.second,
                    weightKg = best.first.weightKg,
                    reps = best.first.reps,
                )
            }
            .sortedBy { it.startTime }
    }

    /**
     * 窗口期内各肌群的有效组数。
     *
     * 折算规则：主动作肌群算 1 组，次要肌群算 0.5 组。
     * 直接按「每个动作只算主肌群」会严重低估上肢推拉类动作的负荷。
     */
    suspend fun muscleLoads(since: Long): List<com.fgym.data.db.MuscleLoad> {
        val rows = sessionDao.muscleSetRows(since)
        val sets = HashMap<String, Float>()
        val lastAt = HashMap<String, Long>()
        rows.forEach { row ->
            // 主肌群为空时用分类兜底：自定义动作允许不填肌群，
            // 但那部分组不能从负荷图里消失——宁可粗一点，也别让人以为没记上
            val primary = row.primaryMuscle.trim().ifEmpty { row.category.trim() }
            if (primary.isNotEmpty()) {
                sets[primary] = (sets[primary] ?: 0f) + row.sets
                lastAt[primary] = maxOf(lastAt[primary] ?: 0L, row.lastTrainedAt)
            }
            row.secondaryMuscles.split(',', '，')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { muscle ->
                    sets[muscle] = (sets[muscle] ?: 0f) + row.sets * 0.5f
                    lastAt[muscle] = maxOf(lastAt[muscle] ?: 0L, row.lastTrainedAt)
                }
        }
        return sets.map { (muscle, count) ->
            com.fgym.data.db.MuscleLoad(
                muscle = muscle,
                sets = count,
                lastTrainedAt = lastAt[muscle] ?: 0L,
            )
        }.sortedByDescending { it.sets }
    }

    /**
     * 解析当前激活的计划。
     *
     * 传入列表让 Flow 版能一次拿全（避免每条流各查一次库），单次读取时传 null。
     */
    suspend fun resolveActivePlan(
        plans: List<PlanEntity>? = null,
        days: List<PlanDay>? = null,
        templates: List<WorkoutTemplate>? = null,
        now: Long = Clock.now(),
    ): TrainingPlan? {
        val plan = (plans ?: planDao.observePlans().first()).firstOrNull { it.isActive } ?: return null
        val allDays = days ?: planDao.observeDays().first()
        val myDays = allDays.filter { it.planId == plan.id }
        if (myDays.isEmpty()) return null
        val templateList = templates ?: templateDao.observeAll().first()
        val ids = myDays.mapNotNull { it.templateId }
        val last = if (ids.isEmpty()) null else sessionDao.lastSessionForTemplates(ids)
        return TrainingCycle.resolve(
            plan = plan,
            days = myDays,
            templateNames = templateList.associate { it.id to it.name },
            lastTrainedAt = last?.startTime,
            now = now,
        )
    }

    /**
     * 结束训练后推进计划。
     *
     * 只在「这次练的正是今天该练的那个模板」时推进：临时加练别的模板、
     * 或者计划外的自由训练，都不该让计划往前走一天。
     * 休息日点「提前练」练了下一个训练日，也算这一天过完了。
     */
    suspend fun advancePlanAfter(session: WorkoutSession) {
        val templateId = session.templateId ?: return
        val plan = planDao.activePlan() ?: return
        val days = planDao.daysOf(plan.id).sortedBy { it.position }
        if (days.isEmpty()) return

        val slots = days.map { PlanDaySlot(it.templateId, "") }
        val today = TrainingCycle.currentIndex(plan.nextIndex, plan.dayStartedAt, slots)

        val done = when {
            days[today].templateId == templateId -> today
            days[today].templateId == null -> {
                // 休息日提前开练：找休息结束后的第一个训练日
                var i = today
                var guard = 0
                while (guard++ < days.size && days[i].templateId == null) {
                    i = (i + 1) % days.size
                }
                if (days[i].templateId == templateId) i else -1
            }
            else -> -1
        }
        if (done < 0) return

        planDao.setProgress(
            id = plan.id,
            nextIndex = (done + 1) % days.size,
            // 下一格从明天算起：今晚再练一次也不会把休息日跳过去
            dayStartedAt = TrainingCycle.startOfNextDay(System.currentTimeMillis()),
        )
    }

    fun observeSessionCount(since: Long): Flow<Int> = sessionDao.observeSessionCount(since)

    /** 动作库排序用的使用频次；只随 set_logs 变化，界面订阅时才跑 */
    fun observeExerciseUsage(): Flow<List<ExerciseUsageRow>> = exerciseDao.observeUsage()

    /**
     * 某动作最近一次完成记录（作为"上次数据"参考）。
     *
     * 取「上一次训练」而不是「最近 5 组」：跨两次训练的数据混在一起，
     * 会出现「上次 60×8 / 60×8 / 62.5×6 / 60×8」这种看不出是哪次的组合，
     * 进阶判断「是否全部达到上限」也会被上一轮的组干扰。
     */
    suspend fun lastPerformance(exerciseId: Long): List<SetLog> =
        sessionDao.lastSessionSets(exerciseId)

    /**
     * 历史详情里「上次这个动作」的对照值。
     *
     * 训练页的 [lastPerformance] 取的是「此刻之前最近一次」，看历史时这个口径是错的：
     * 打开最近一次训练，它会把这场自己当成「上次」。所以这里显式带上
     * 本次会话的 id 与开始时刻，只往前找。
     */
    suspend fun previousBestSet(
        exerciseId: Long,
        before: Long,
        excludeSessionId: Long,
    ): PreviousSetRow? = sessionDao.previousBestSet(exerciseId, before, excludeSessionId)

    /**
     * 预填用的「上次这一档的组」。
     *
     * [warmup] 区分热身和正式：模板里同一个动作可以同时有热身行和正式行。
     * 两行以前都去拿 [sessionDao.lastSessionSets]，而那条 SQL 写死了 `isWarmup = 0`，
     * 结果热身区拿到的组数、次数全是正式组的 —— 界面上看就是热身和正式重叠。
     *
     * 正式组就是「上次练这个动作时每一组实际做了什么」，**含 PR 组**：
     * 那组虽然是极限组，但它确实是上次最好的一组，下次照着预填才有意义。
     * 怕被极限组带偏的是进阶建议，它在 Progression 里单独把 PR 滤掉了。
     * 万一这个动作从来没练成过正式组（只做过热身），退回最近一次任何完成组，
     * 免得预填整片归零、界面还显示「首次训练」。
     * 热身只回上次的热身组，没有就返回空 —— 那个兜底对热身没有意义。
     */
    suspend fun lastReferenceSets(exerciseId: Long, warmup: Boolean = false): List<SetLog> =
        if (warmup) {
            sessionDao.lastSessionWarmupSets(exerciseId)
        } else {
            sessionDao.lastSessionSets(exerciseId)
                .ifEmpty { sessionDao.lastSessionAnySets(exerciseId) }
        }

    /**
     * 预填用的「历史最好参考组」。
     *
     * 取单组容量最大的那次训练的完整组序列（口径见 [SetLogDao.bestSessionSets]），
     * 这样每组都能对齐到「状态最好那天第 n 组做了多少」。
     */
    suspend fun bestReferenceSets(exerciseId: Long): List<SetLog> =
        sessionDao.bestSessionSets(exerciseId)

    /**
     * 预填来源追踪（只在 lite 的测试工具里用）。
     *
     * 把「上次正式 / 上次热身 / 任意完成组 / 历史最好 / 当前草稿」几次查询
     * 一次摊开。以前排查「明明上次是 50 却填了 43」只能造数据、逐条 SQL 试，
     * 现在直接把每条候选和最终兜底规则一起打印出来，能一眼看出是 SQL 口径不对、
     * 还是旧草稿把新规则盖住了。
     */
    suspend fun prefillTrace(exerciseId: Long): String {
        val exercise = exerciseDao.getById(exerciseId)
        if (exercise == null) return "找不到动作 #$exerciseId"
        val formal = sessionDao.lastSessionSets(exerciseId)
        val warmup = sessionDao.lastSessionWarmupSets(exerciseId)
        val any = sessionDao.lastSessionAnySets(exerciseId)
        val best = sessionDao.bestSessionSets(exerciseId)
        val draft = getActiveDraft()
            ?.firstOrNull { it.sessionExercise.exerciseId == exerciseId }
        val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)

        fun sets(label: String, list: List<SetLog>): String = buildString {
            appendLine("$label：${list.size} 组")
            list.forEach { s ->
                append("  #").append(s.setNumber)
                    .append("  ").append(s.weightKg).append(" kg × ").append(s.reps)
                if (s.isWarmup) append(" [热身]")
                if (s.isPr) append(" [PR]")
                if (!s.completed) append(" [未完成]")
                appendLine()
            }
        }

        return buildString {
            appendLine("动作：${exercise.name} (#${exercise.id})")
            appendLine("器械：${exercise.equipment} · 主部位：${exercise.primaryMuscle}")
            appendLine("规则：正式=lastSessionSets，空则 lastSessionAnySets；热身只取 warmup")
            appendLine("────────────")
            append(sets("上次正式组", formal))
            append(sets("上次热身组", warmup))
            append(sets("最近任意完成组（兜底）", any))
            append(sets("历史最好那次", best))
            appendLine("────────────")
            if (draft == null) {
                appendLine("当前草稿：没有这个动作的进行中草稿")
            } else {
                appendLine("当前草稿：sessionExercise=#${draft.sessionExercise.id}  " +
                    "计划 ${draft.sessionExercise.plannedSets} 组")
                draft.sets.forEach { s ->
                    append("  #").append(s.setNumber)
                        .append("  ").append(s.weightKg).append(" kg × ").append(s.reps)
                    if (s.completed) append(" [已完成]") else append(" [待开始]")
                    appendLine()
                }
            }
            val source = when {
                formal.isNotEmpty() -> "上次正式组"
                any.isNotEmpty() -> "最近任意完成组（正式组为空，走兜底）"
                else -> "无历史数据，使用模板目标值"
            }
            appendLine("正式组预填来源：$source")
            appendLine("热身组预填来源：${if (warmup.isNotEmpty()) "上次热身组" else "无历史，留空/模板值"}")
            append("生成时间：").append(fmt.format(java.util.Date()))
        }
    }

    /**
     * 按组号把上次的重量次数铺进新加的 [count] 组：
     * 第 n 组对齐上次第 n 组，上次没有这一组就沿用它之前最后一组。
     *
     * 这样练的时候每组都是「上次这一组练了什么」，不用自己回想；
     * [weightOverride] 非空（模板里写了目标重量）时重量统一用它，次数仍照上次填。
     * [repsOverride] 非空时次数也统一用它——「按模板设置」就是把目标次数铺满每一组。
     */
    private fun referenceSets(
        sessionExerciseId: Long,
        count: Int,
        reference: List<SetLog>,
        weightOverride: Float? = null,
        repsOverride: Int? = null,
        completed: Boolean = false,
        isWarmup: Boolean = false,
    ): List<SetLog> {
        val sorted = reference.sortedBy { it.setNumber }
        return (1..count).map { n ->
            val ref = sorted.firstOrNull { it.setNumber == n }
                ?: sorted.lastOrNull { it.setNumber < n }
                ?: sorted.firstOrNull()
            SetLog(
                sessionExerciseId = sessionExerciseId,
                setNumber = n,
                weightKg = weightOverride ?: ref?.weightKg ?: 0f,
                reps = repsOverride ?: ref?.reps ?: 0,
                completed = completed,
                isWarmup = isWarmup,
            )
        }
    }

    /**
     * 某动作最近 [limit] 次已完成训练的完整记录（新的在前）。
     * 训练中「看历史定重量次数」用，所以连每组的重量次数都要，不做聚合。
     */
    suspend fun exerciseHistory(exerciseId: Long, limit: Int = 12): List<ExerciseHistoryEntry> {
        // 自重动作的容量要加体重：只在这里取一次，别每个条目去查。
        // 这个值只是老数据的兜底——新训练都有自己的体重快照。
        val equipment = exerciseDao.getById(exerciseId)?.equipment.orEmpty()
        val fallbackWeight = if (Load.isBodyweight(equipment)) latestWeightKg() else null
        return sessionDao.historySetsFor(exerciseId, limit)
            .groupBy { it.sessionId }
            .map { (sessionId, rows) ->
                val sets = rows.map { it.log }.sortedBy { it.setNumber }
                // 每场用自己的快照：减重后回看老记录，容量不该跟着变
                val bodyweight = rows.first().bodyWeightKg ?: fallbackWeight
                ExerciseHistoryEntry(
                    sessionId = sessionId,
                    startedAt = rows.first().sessionStart,
                    sets = sets,
                    volumeKg = sets.filter { it.completed }
                        .sumOf {
                            (Load.effectiveKg(it.weightKg, equipment, bodyweight) * it.reps).toDouble()
                        }
                        .toFloat(),
                )
            }
            .sortedByDescending { it.startedAt }
    }

    /** 某次训练里某个动作当前最新的组（界面手里的快照可能还没回包） */
    suspend fun currentSets(sessionExerciseId: Long): List<SetLog> =
        setLogDao.getForSessionExercise(sessionExerciseId)

    // ---------- 身体数据 ----------

    /** 训练内拖动排序：按给定顺序重写 sortOrder */
    suspend fun reorderSessionExercises(sessionId: Long, orderedIds: List<Long>) = db.withTransaction {
        // 单事务写入：否则逐条 UPDATE 会触发 Flow 发射中间态，覆盖本地排序
        orderedIds.forEachIndexed { index, id ->
            sessionExerciseDao.updateSortOrder(id, index)
        }
    }

    /**
     * 该动作历史最佳一组（用于动作库 PR 展示）。
     *
     * 按估算 1RM 挑，不再按重量挑：`ORDER BY weightKg DESC` 会让
     * 100 kg × 1 赢过 95 kg × 8，可后者显然更强。
     * 算不出 1RM（次数 > 12）的组排在后面，只有全都不算不出来时才轮到它们。
     */
    suspend fun bestSetFor(exerciseId: Long): SetLog? {
        val curve = curveFor(patternOf(exerciseId))
        val sets = sessionDao.workingSetsForExercise(exerciseId)
        return sets.maxWithOrNull(
            compareBy<SetLog> { OneRepMax.estimate(it.weightKg, it.reps, curve) ?: -1f }
                .thenBy { it.weightKg * it.reps }
        )
    }

    /** 动作的 rep-max 分档；查不到（或没有该动作）时按通用档处理 */
    suspend fun patternOf(exerciseId: Long): LiftPattern =
        exerciseDao.getById(exerciseId)
            ?.let { LiftPattern.fromValue(it.pattern) }
            ?: LiftPattern.UNKNOWN

    /** 训练动作（可能来自模板）指定的休息时长 */
    suspend fun sessionRestSeconds(sessionExerciseId: Long): Int? =
        sessionExerciseDao.restSecondsOf(sessionExerciseId)

    /** 动作自定义的休息时长（null 表示用全局默认） */
    suspend fun restSecondsFor(exerciseId: Long): Int? = exerciseDao.getById(exerciseId)?.restSeconds

    /**
     * 动作自定义的**热身组**休息时长（null 表示用全局热身休息）。
     *
     * 刻意不去读模板/场次的 `restSeconds`：那两列是正式组的时长，
     * 拿来给热身用就等于「热身也歇 3 分钟」，正是这次要拆开的那个问题。
     */
    suspend fun warmupRestSecondsFor(exerciseId: Long): Int? =
        exerciseDao.getById(exerciseId)?.warmupRestSeconds

    fun observeBodyMetrics(): Flow<List<BodyMetric>> = bodyMetricDao.observeAll()

    fun observeLatestWeight(): Flow<Float?> =
        bodyMetricDao.observeAll().map { list -> list.firstOrNull()?.weightKg }

    /** 最近一次体重（kg）；自重动作的容量按它折算，见 [Load] */
    suspend fun latestWeightKg(): Float? = bodyMetricDao.latestWeightKg()

    /**
     * 首页快速记体重：只改体重，保留当天已有的体脂和备注。
     *
     * 以前这里把 bodyFat 默认成 null 并直接写回，身体数据页记过体脂后，
     * 回首页随手改一次体重就会把体脂抹掉。现在拆成两个入口：
     * 这个只动体重，身体数据页走 [saveBodyMetric]。
     */
    suspend fun saveWeight(date: Long, weightKg: Float) {
        val existing = bodyMetricDao.getByDate(date)
        writeBodyMetric(
            date = date,
            weightKg = weightKg,
            bodyFat = existing?.bodyFatPercent,
            note = existing?.note.orEmpty(),
        )
    }

    /** 身体数据页的完整保存：体重、体脂、备注一起写，空值表示清除。 */
    suspend fun saveBodyMetric(
        date: Long,
        weightKg: Float,
        bodyFat: Float?,
        note: String,
    ) {
        writeBodyMetric(date = date, weightKg = weightKg, bodyFat = bodyFat, note = note)
    }

    private suspend fun writeBodyMetric(
        date: Long,
        weightKg: Float,
        bodyFat: Float?,
        note: String,
    ) {
        // 一天只留一条。**不能用 @Upsert**：主键是自增 id，传进去的 id 是 0，
        // 永远匹配不到已有行，每记一次就会多插一行；而 `ORDER BY date DESC LIMIT 1`
        // 在同一个 date 上取到哪一行并不确定（通常是先插入的那条），
        // 表现就是「刚改的体重没生效，统计还在用旧值」。
        val existing = bodyMetricDao.getByDate(date)
        if (existing == null) {
            bodyMetricDao.insert(
                BodyMetric(
                    date = date,
                    weightKg = weightKg,
                    bodyFatPercent = bodyFat,
                    note = note,
                )
            )
        } else {
            bodyMetricDao.upsert(
                existing.copy(
                    weightKg = weightKg,
                    bodyFatPercent = bodyFat,
                    note = note,
                )
            )
            // 旧版本留下的重复行顺手清掉，否则「最近一次体重」仍可能取到旧的那条
            bodyMetricDao.deleteOthersOfDate(date, keepId = existing.id)
        }
        // 自重动作的容量与 PR 都按体重折算（见 Load）：体重变了，缓存必须跟着失效，
        // 否则统计页会停在旧体重算出来的数字上
        invalidateStats()
    }

    suspend fun deleteBodyMetric(id: Long) {
        bodyMetricDao.delete(id)
        // 删掉的可能正是「最近一次体重」，自重折算与 PR 都要重新算
        invalidateStats()
    }

    // ---------- CSV 导出 ----------

    /**
     * 导出全部训练记录为 CSV 文本。
     *
     * 口径必须和统计页一致：整库全量（不是历史页那 200 条），
     * 容量按有效负荷算（自重动作加体重），数字一律用 `.` 作小数点。
     */
    suspend fun buildCsvExport(): String {
        val sb = StringBuilder()
        sb.append(CSV_HEADER).append('\n')
        // limit = -1 是 SQLite 的「不限条数」；用历史页那套默认值会静默截断
        val fallbackWeight = latestWeightKg()
        sessionDao.observeSummaries(limit = -1).first().forEach { summary ->
            val details = sessionDao.getWithDetails(summary.id) ?: return@forEach
            val segments = setSegmentDao.getForSession(summary.id).groupBy { it.setLogId }
            // 导出的 volume 必须和统计同口径：统计 SQL 已经按「这场训练的体重快照」
            // 折算，这里也用它；老数据没有快照才回落当前体重
            val bodyweight = summary.bodyWeightKg ?: fallbackWeight
            val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date(summary.startTime))
            details.exercises.sortedBySessionOrder().forEach { item ->
                // 热身组不算容量：统计页所有聚合都排了 isWarmup，导出的 volume 列
                // 必须同口径，否则 CSV 里各行求和会和统计页对不上。
                // 但热身组本身要导：它们占训练时间，复盘时得看得见
                item.sets.filter { it.completed }.sortedBy { it.setNumber }.forEach { set ->
                    val volume =
                        Load.effectiveKg(set.weightKg, item.exercise.equipment, bodyweight) * set.reps
                    sb.append(
                        csvLine(
                            "set", date, item.exercise.name, item.exercise.category,
                            set.setNumber, "", set.reps, f1(set.weightKg),
                            f1(set.rpe), if (set.isWarmup) 1 else 0, if (set.isPr) 1 else 0,
                            "", "", "", "", f1(volume),
                        )
                    ).append('\n')
                    // 递减段各自一行，容量各算各的（和统计口径一致）
                    segments[set.id].orEmpty().sortedBy { it.seq }.forEach { segment ->
                        val segmentVolume =
                            Load.effectiveKg(segment.weightKg, item.exercise.equipment, bodyweight) *
                                segment.reps
                        sb.append(
                            csvLine(
                                "set", date, item.exercise.name, item.exercise.category,
                                set.setNumber, segment.label, segment.reps,
                                f1(segment.weightKg), "", "", "", "", "", "", "",
                                f1(segmentVolume),
                            )
                        ).append('\n')
                    }
                }
            }
        }

        // 身体数据：只写日期，不写时分；导入时按当天零点归并
        val dayFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        bodyMetricDao.observeAll().first().sortedBy { it.date }.forEach { metric ->
            sb.append(
                csvLine(
                    "body", dayFormat.format(java.util.Date(metric.date)),
                    "", "", "", "", "", f1(metric.weightKg), "", "", "",
                    "", "", metric.bodyFatPercent?.let { f1(it) } ?: "", metric.note, "",
                )
            ).append('\n')
        }

        // 有氧：运动类型写中文标签，导出后直接看得懂
        val minuteFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        cardioDao.observeAll().first().sortedBy { it.startedAt }.forEach { cardio ->
            sb.append(
                csvLine(
                    "cardio", minuteFormat.format(java.util.Date(cardio.startedAt)),
                    CardioType.from(cardio.type).label, "", "", "", "", "", "", "", "",
                    f1(cardio.durationMs / 60000f), f1(cardio.distanceKm), "", cardio.note, "",
                )
            ).append('\n')
        }
        return sb.toString()
    }

    /** 导入结果：成功条数 + 跳过的行数（旧版 CSV、缺字段、解析失败都算跳过） */
    data class CsvImportResult(
        val bodyMetrics: Int = 0,
        val cardioSessions: Int = 0,
        val skipped: Int = 0,
    ) {
        val total: Int get() = bodyMetrics + cardioSessions
        val summary: String
            get() = buildString {
                append("导入完成：体重 ${bodyMetrics} 条、有氧 ${cardioSessions} 条")
                if (skipped > 0) append("，跳过 $skipped 行")
            }
    }

    /**
     * 导入完整备份 CSV。
     *
     * 只导入体重与有氧：
     * - 训练组要匹配动作库和训练场次，外部改过的行很容易造出「同一组出现两次」
     *   或「动作名对不上」的脏数据，恢复整库应该走数据库备份；
     * - 体重与有氧是单表行，按日期归并即可，出错的代价也小。
     *
     * 这里**不静默吞错误**：缺 type 列时直接抛异常，界面把原因显示出来。
     */
    suspend fun importCsv(text: String): CsvImportResult {
        // BOM：Windows 记事本另存为 UTF-8 会带，留着会让第一个列名变成 "\uFEFFtype"
        val lines = text.removePrefix("\uFEFF")
            .lineSequence()
            .filter { it.isNotBlank() }
            .toList()
        require(lines.size >= 2) { "文件是空的，或只有表头" }

        val header = parseCsvLine(lines.first()).map { it.trim().lowercase() }
        val typeIndex = header.indexOf("type")
        require(typeIndex >= 0) {
            "缺少 type 列：这是旧版「只导出训练组」的 CSV，只支持导入完整备份"
        }
        fun column(name: String) = header.indexOf(name)
        val dateIndex = column("date")
        require(dateIndex >= 0) { "缺少 date 列" }
        val noteIndex = column("note")
        val weightIndex = column("weight_kg")
        val fatIndex = column("body_fat")
        val durationIndex = column("duration_min")
        val distanceIndex = column("distance_km")
        val exerciseIndex = column("exercise")

        val minuteFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        val dayFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)

        var body = 0
        var cardio = 0
        var skipped = 0
        db.withTransaction {
            lines.drop(1).forEach { line ->
                val cells = parseCsvLine(line)
                val type = cells.getOrNull(typeIndex)?.trim()?.lowercase().orEmpty()
                val millis = parseCsvDate(cells.getOrNull(dateIndex), minuteFormat, dayFormat)
                when (type) {
                    "body" -> {
                        val weight = cells.getOrNull(weightIndex)?.trim()?.toFloatOrNull()
                        if (millis == null || weight == null || weight <= 0f) {
                            skipped++
                            return@forEach
                        }
                        val day = TrainingCycle.startOfDay(millis)
                        val fat = cells.getOrNull(fatIndex)?.trim()?.toFloatOrNull()
                        val note = cells.getOrNull(noteIndex).orEmpty()
                        val existing = bodyMetricDao.getByDate(day)
                        if (existing == null) {
                            bodyMetricDao.insert(
                                BodyMetric(
                                    date = day,
                                    weightKg = weight,
                                    bodyFatPercent = fat,
                                    note = note,
                                )
                            )
                        } else {
                            // 导入不抹掉已有的备注/体脂：外部表格里那两列经常是空的
                            bodyMetricDao.upsert(
                                existing.copy(
                                    weightKg = weight,
                                    bodyFatPercent = fat ?: existing.bodyFatPercent,
                                    note = note.ifBlank { existing.note },
                                )
                            )
                        }
                        body++
                    }

                    "cardio" -> {
                        val minutes = cells.getOrNull(durationIndex)?.trim()?.toFloatOrNull()
                        if (millis == null || minutes == null || minutes <= 0f) {
                            skipped++
                            return@forEach
                        }
                        val label = cells.getOrNull(exerciseIndex)?.trim().orEmpty()
                        val typeKey = CardioType.entries.firstOrNull { it.label == label }?.key
                            ?: CardioType.OTHER.key
                        cardioDao.insert(
                            CardioSession(
                                type = typeKey,
                                startedAt = millis,
                                durationMs = (minutes * 60_000f).toLong(),
                                distanceKm = cells.getOrNull(distanceIndex)
                                    ?.trim()?.toFloatOrNull() ?: 0f,
                                note = cells.getOrNull(noteIndex).orEmpty(),
                                // 补录标记：没有实时计时过程
                                manual = true,
                            )
                        )
                        cardio++
                    }

                    // 训练组 / 未知类型：跳过。训练记录请用整库备份恢复
                    else -> skipped++
                }
            }
        }
        invalidateStats()
        return CsvImportResult(bodyMetrics = body, cardioSessions = cardio, skipped = skipped)
    }

    private fun parseCsvDate(
        raw: String?,
        minuteFormat: java.text.SimpleDateFormat,
        dayFormat: java.text.SimpleDateFormat,
    ): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return runCatching { minuteFormat.parse(value)?.time }.getOrNull()
            ?: runCatching { dayFormat.parse(value)?.time }.getOrNull()
    }

    private fun f1(value: Float?): String =
        value?.let { java.lang.String.format(java.util.Locale.US, "%.1f", it) } ?: ""

    /** 拼一行 CSV；带逗号、引号、换行的字段整体加引号 */
    private fun csvLine(vararg cells: Any?): String = cells.joinToString(",") { cell ->
        val text = cell?.toString().orEmpty()
        if (text.contains(',') || text.contains('"') || text.contains('\n') || text.contains('\r')) {
            "\"" + text.replace("\"", "\"\"") + "\""
        } else {
            text
        }
    }

    /**
     * 解析一行 CSV（支持双引号包裹与 `""` 转义）。
     *
     * 不引第三方 CSV 库：导出格式是我们自己定的，字段里只会出现逗号与引号，
     * 一个几十行的状态机足够，而且不会有「库版本升级改变解析行为」的风险。
     */
    private fun parseCsvLine(line: String): List<String> {
        val cells = ArrayList<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                inQuotes && ch == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }

                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    cells.add(current.toString())
                    current.clear()
                }

                else -> current.append(ch)
            }
            i++
        }
        cells.add(current.toString())
        return cells
    }

    private fun escapeCsv(value: String): String =
        if (value.contains(',') || value.contains('"')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value
}

/**
 * Room 的 [androidx.room.Relation] 子查询是 `WHERE x IN (...)`，【没有 ORDER BY】，
 * 返回顺序由 SQLite 决定（实际就是插入顺序/rowid）。
 * 所以 sortOrder 虽然写进了库，读取时却没人理会——拖动排序会被立刻“还原”。
 * 统一在内存里按 sortOrder 排一遍，sortOrder 才真正生效。
 */
private fun List<SessionExerciseWithSets>.sortedBySessionOrder(): List<SessionExerciseWithSets> =
    sortedWith(
        compareBy({ it.sessionExercise.sortOrder }, { it.sessionExercise.id })
    )
