package com.gymstatistics

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gymstatistics.ai.DeepSeekFoodAnalyzer
import com.gymstatistics.ai.formatNetworkErrorMessage
import com.gymstatistics.data.AiSettingsRepository
import com.gymstatistics.data.BackupBundle
import com.gymstatistics.data.BackupExtras
import com.gymstatistics.data.BodyData
import com.gymstatistics.data.BodyMetric
import com.gymstatistics.data.DEFAULT_AI_ENDPOINT
import com.gymstatistics.data.DEFAULT_AI_MODEL
import com.gymstatistics.data.ExerciseRecord
import com.gymstatistics.data.FoodAnalysisImageStore
import com.gymstatistics.data.FoodAnalysisRecord
import com.gymstatistics.data.FoodAnalysisRepository
import com.gymstatistics.data.ImportMode
import com.gymstatistics.data.ImportResult
import com.gymstatistics.data.MuscleSelection
import com.gymstatistics.data.NutritionFavoritesRepository
import com.gymstatistics.data.PlannedExercise
import com.gymstatistics.data.SessionRecord
import com.gymstatistics.data.TrainingPlan
import com.gymstatistics.data.TrainingPlanDay
import com.gymstatistics.data.WorkoutData
import com.gymstatistics.data.WorkoutMode
import com.gymstatistics.data.WorkoutPreferencesRepository
import com.gymstatistics.data.WorkoutRepository
import com.gymstatistics.data.buildWorkoutsCsv
import com.gymstatistics.data.clearPlanDay
import com.gymstatistics.data.completedPlanExerciseIds
import com.gymstatistics.data.countDuplicateFoodAnalyses
import com.gymstatistics.data.effectivePlanDay
import com.gymstatistics.data.effectivePlanWeekday
import com.gymstatistics.data.encodeBackupJson
import com.gymstatistics.data.exerciseRecordForPlan
import com.gymstatistics.data.importBodyData
import com.gymstatistics.data.mergeFoodAnalyses
import com.gymstatistics.data.mergeNutritionFavorites
import com.gymstatistics.data.mergeSuppressedFatigue
import com.gymstatistics.data.normalizeActionName
import com.gymstatistics.data.normalizeWorkoutIds
import com.gymstatistics.data.planDayIndex
import com.gymstatistics.data.rebaseWorkoutChanges
import com.gymstatistics.data.reorderManualExercises
import com.gymstatistics.data.saveBodyDay
import com.gymstatistics.data.setPlanDayOverride as applyPlanDayOverride
import com.gymstatistics.data.setPlanDayTitle as applyPlanDayTitle
import com.gymstatistics.data.swapPlanDays
import com.gymstatistics.data.syncPlannedExerciseFromRecord
import com.gymstatistics.server.LanSyncServer
import com.gymstatistics.server.generateSyncToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

data class SyncUiState(
    val syncEnabled: Boolean = false,
    val syncUrl: String? = null,
    val syncToken: String? = null,
)

data class FoodAnalysisUiState(
    val foodAnalyses: List<FoodAnalysisRecord> = emptyList(),
    val deepSeekKeyConfigured: Boolean = false,
    val aiEndpoint: String = DEFAULT_AI_ENDPOINT,
    val aiModel: String = DEFAULT_AI_MODEL,
    val foodAnalysisLoading: Boolean = false,
    val foodAnalysisResult: FoodAnalysisRecord? = null,
    val foodAnalysisError: String? = null,
)

data class UiState(
    val data: WorkoutData = WorkoutData(),
    val loaded: Boolean = false,
    val syncEnabled: Boolean = false,
    val syncUrl: String? = null,
    val syncToken: String? = null,
    val message: String? = null,
    val foodAnalyses: List<FoodAnalysisRecord> = emptyList(),
    val deepSeekKeyConfigured: Boolean = false,
    val aiEndpoint: String = DEFAULT_AI_ENDPOINT,
    val aiModel: String = DEFAULT_AI_MODEL,
    val foodAnalysisLoading: Boolean = false,
    val foodAnalysisResult: FoodAnalysisRecord? = null,
    val foodAnalysisError: String? = null,
)

class GymViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        const val SYNC_PORT = 8931
    }

    private val repo = WorkoutRepository(app)
    private val foodRepo = FoodAnalysisRepository(app)
    private val nutritionFavoritesRepo = NutritionFavoritesRepository(app)
    private val imageStore = FoodAnalysisImageStore(app)
    private val aiSettings = AiSettingsRepository(app)
    private val workoutPrefs = WorkoutPreferencesRepository(app)
    private val foodAnalyzer = DeepSeekFoodAnalyzer(app)
    private var server: LanSyncServer? = null
    private var saveTail: Job? = null
    private var savedData = WorkoutData()
    private class PendingWrite(
        val change: (WorkoutData) -> WorkoutData,
        val optimistic: Boolean,
        val completed: (Exception?) -> Unit,
    )
    private val pendingWrites = mutableListOf<PendingWrite>()
    private var seedDemo = false
    private var autoSync = false

    private val initialLoad: Job

    var workoutData by mutableStateOf(WorkoutData())
        private set
    var loaded by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    private val workoutModeState = mutableStateOf(workoutPrefs.getWorkoutMode())
    val workoutMode: WorkoutMode
        get() = workoutModeState.value
    private val confirmExitTrainingState = mutableStateOf(workoutPrefs.getConfirmExitTrainingOnPlanComplete())
    val confirmExitTrainingOnPlanComplete: Boolean
        get() = confirmExitTrainingState.value
    var lastWorkoutUnit by mutableStateOf(workoutPrefs.getLastUnit())
        private set
    var syncState by mutableStateOf(SyncUiState())
        private set
    var foodState by mutableStateOf(FoodAnalysisUiState())
        private set

    val uiState: UiState
        get() = UiState(
            data = workoutData,
            loaded = loaded,
            syncEnabled = syncState.syncEnabled,
            syncUrl = syncState.syncUrl,
            syncToken = syncState.syncToken,
            message = message,
            foodAnalyses = foodState.foodAnalyses,
            deepSeekKeyConfigured = foodState.deepSeekKeyConfigured,
            aiEndpoint = foodState.aiEndpoint,
            aiModel = foodState.aiModel,
            foodAnalysisLoading = foodState.foodAnalysisLoading,
            foodAnalysisResult = foodState.foodAnalysisResult,
            foodAnalysisError = foodState.foodAnalysisError,
        )

    init {
        initialLoad = viewModelScope.launch {
            val report = repo.loadWithReport()
            var data = report.data
            if (seedDemo && data.sessions.isEmpty()) {
                data = demoData()
                repo.save(data)
            }
            savedData = data
            val corruptNotice = report.corruptBackupName?.let {
                "本地训练数据文件已损坏，已备份为 $it，可通过备份重新导入"
            }
            workoutData = data
            loaded = true
            if (corruptNotice != null) message = corruptNotice
            foodState = foodState.copy(
                foodAnalyses = foodRepo.load().sortedByDescending { it.createdAt },
                deepSeekKeyConfigured = aiSettings.getApiKey() != null,
                aiEndpoint = aiSettings.getEndpoint(),
                aiModel = aiSettings.getModel(),
            )
            if (pendingWrites.isNotEmpty()) publishPendingWrites()
            if (autoSync) setSync(true)
        }
    }

    /** Handles optional launch extras used by the automated test harness. */
    fun onLaunch(seedDemo: Boolean, autoSync: Boolean) {
        // Called right after construction; the load coroutine in init() reads these
        // flags once its IO work resumes, so seeding/sync run after load.
        this.seedDemo = seedDemo
        this.autoSync = autoSync
    }

    fun setWorkoutMode(mode: WorkoutMode) {
        workoutModeState.value = mode
        workoutPrefs.setWorkoutMode(mode)
    }

    fun setConfirmExitTrainingOnPlanComplete(confirm: Boolean) {
        confirmExitTrainingState.value = confirm
        workoutPrefs.setConfirmExitTrainingOnPlanComplete(confirm)
    }

    /** Add a session by date, merging exercises into an existing same-date session. */
    fun addSession(date: String, note: String, exercises: List<ExerciseRecord>) {
        if (date.isBlank() || exercises.isEmpty()) {
            message = "请填写日期并至少添加一个动作"
            return
        }
        val clean = exercises.filter { it.name.isNotBlank() }
        if (clean.isEmpty()) {
            message = "请填写动作名称"
            return
        }
        val current = workoutData
        val existing = current.sessions.find { it.date == date }
        val newSessions = if (existing != null) {
            val merged = existing.copy(
                exercises = existing.exercises + clean,
                note = if (note.isBlank()) existing.note else note,
            )
            current.sessions.map { if (it.id == existing.id) merged else it }
        } else {
            current.sessions + SessionRecord(
                id = UUID.randomUUID().toString(),
                date = date,
                note = note,
                exercises = clean,
            )
        }
        persist(current.copy(sessions = newSessions))
        message = "已保存 ${clean.size} 个动作"
    }

    fun deleteSession(sessionId: String) {
        enqueueWrite({ current -> current.copy(sessions = current.sessions.filter { it.id != sessionId }) }, optimistic = true)
    }

    /** Add a single action to the day (merge into same-date session). */
    fun addExercise(date: String, note: String, exercise: ExerciseRecord, completed: (Exception?) -> Unit = {}) {
        if (date.isBlank() || exercise.name.isBlank()) {
            val error = IllegalArgumentException("请填写动作名称")
            message = error.message
            completed(error)
            return
        }
        val withId = exercise.copy(
            id = if (exercise.id.isEmpty()) UUID.randomUUID().toString() else exercise.id,
            note = note.trim(),
        )
        val current = workoutData
        val existing = current.sessions.find { it.date == date }
        val newSessions = if (existing != null) {
            val merged = existing.copy(
                exercises = existing.exercises + withId,
            )
            current.sessions.map { if (it.id == existing.id) merged else it }
        } else {
            current.sessions + SessionRecord(
                id = UUID.randomUUID().toString(),
                date = date,
                exercises = listOf(withId),
            )
        }
        persist(current.copy(sessions = newSessions)) { error ->
            if (error == null) {
                rememberWorkoutUnit(withId.unit)
                message = "已保存 ${exercise.name}"
            }
            completed(error)
        }
    }

    private fun rememberWorkoutUnit(unit: String) {
        val clean = unit.trim()
        lastWorkoutUnit = clean
        workoutPrefs.setLastUnit(clean)
    }

    fun reorderExercises(date: String, exerciseId: String, direction: Int) {
        val current = workoutData
        val session = current.sessions.firstOrNull { it.date == date } ?: return
        val reordered = reorderManualExercises(session.exercises, exerciseId, direction)
        if (reordered == session.exercises) return
        val sessions = current.sessions.map { if (it.id == session.id) session.copy(exercises = reordered) else it }
        persist(current.copy(sessions = sessions))
    }

    fun saveTrainingPlan(plan: TrainingPlan) {
        val normalizedDays = (1..7).map { weekday ->
            plan.days.firstOrNull { it.weekday == weekday } ?: TrainingPlanDay(weekday)
        }
        persist(workoutData.copy(trainingPlan = plan.copy(days = normalizedDays)))
        message = "训练计划已保存"
    }

    fun addPlannedExercise(weekday: Int, exercise: PlannedExercise) {
        if (weekday !in 1..7 || exercise.name.isBlank()) {
            message = "请填写计划动作名称"
            return
        }
        val plan = workoutData.trainingPlan ?: TrainingPlan()
        val day = plan.days.firstOrNull { it.weekday == weekday } ?: TrainingPlanDay(weekday)
        val idAlreadyUsed = plan.days.any { candidate -> candidate.exercises.any { it.id == exercise.id } }
        val withId = exercise.copy(
            id = if (exercise.id.isBlank() || idAlreadyUsed) UUID.randomUUID().toString() else exercise.id,
            name = exercise.name.trim(),
        )
        rememberWorkoutUnit(withId.unit)
        saveTrainingPlan(plan.copy(days = plan.days.map { if (it.weekday == weekday) day.copy(exercises = day.exercises + withId) else it }))
    }

    fun updatePlannedExercise(weekday: Int, exercise: PlannedExercise) {
        if (weekday !in 1..7 || exercise.name.isBlank()) {
            message = "请填写计划动作名称"
            return
        }
        val plan = workoutData.trainingPlan ?: TrainingPlan()
        if (plan.days.any { day -> day.weekday != weekday && day.exercises.any { it.id == exercise.id } }) {
            message = "计划动作 ID 重复，无法保存"
            return
        }
        rememberWorkoutUnit(exercise.unit)
        saveTrainingPlan(plan.copy(days = plan.days.map { day ->
            if (day.weekday != weekday) day else day.copy(
                exercises = day.exercises.map { if (it.id == exercise.id) exercise.copy(name = exercise.name.trim()) else it },
            )
        }))
    }

    fun deletePlannedExercise(weekday: Int, plannedExerciseId: String) {
        val plan = workoutData.trainingPlan ?: return
        saveTrainingPlan(plan.copy(days = plan.days.map { day ->
            if (day.weekday == weekday) day.copy(exercises = day.exercises.filterNot { it.id == plannedExerciseId }) else day
        }))
    }

    fun reorderPlannedExercises(weekday: Int, plannedExerciseId: String, direction: Int) {
        val plan = workoutData.trainingPlan ?: return
        val updatedDays = plan.days.map { day ->
            if (day.weekday != weekday) return@map day
            val index = day.exercises.indexOfFirst { it.id == plannedExerciseId }
            val target = index + direction
            if (index < 0 || target !in day.exercises.indices) return@map day
            val exercises = day.exercises.toMutableList()
            val moved = exercises.removeAt(index)
            exercises.add(target, moved)
            day.copy(exercises = exercises)
        }
        saveTrainingPlan(plan.copy(days = updatedDays))
    }

    fun copyTrainingPlanDay(sourceWeekday: Int, targetWeekday: Int) {
        copyTrainingPlanDayToWeekdays(sourceWeekday, setOf(targetWeekday))
    }

    fun copyTrainingPlanDayToWeekdays(sourceWeekday: Int, targetWeekdays: Set<Int>) {
        if (sourceWeekday !in 1..7) return
        val targets = targetWeekdays.filter { it in 1..7 && it != sourceWeekday }.sorted()
        if (targets.isEmpty()) return
        val plan = workoutData.trainingPlan ?: TrainingPlan()
        val updated = com.gymstatistics.data.copyPlanDayToWeekdays(plan, sourceWeekday, targets.toSet())
        saveTrainingPlan(updated)
        val names = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val targetText = targets.joinToString("、") { names[it] }
        message = "已复制${names[sourceWeekday]}计划到$targetText"
    }

    fun swapTrainingPlanDays(firstWeekday: Int, secondWeekday: Int) {
        if (firstWeekday !in 1..7 || secondWeekday !in 1..7 || firstWeekday == secondWeekday) return
        val plan = workoutData.trainingPlan ?: TrainingPlan()
        val updated = swapPlanDays(plan, firstWeekday, secondWeekday)
        saveTrainingPlan(updated)
        val names = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
        message = "已互换${names[firstWeekday]}与${names[secondWeekday]}的计划"
    }

    fun clearTrainingPlanDay(weekday: Int) {
        if (weekday !in 1..7) return
        val plan = workoutData.trainingPlan ?: return
        val updated = clearPlanDay(plan, weekday)
        saveTrainingPlan(updated)
        val names = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
        message = "已清空${names[weekday]}的计划动作"
    }

    fun setPlanRestDay(weekday: Int, restDay: Boolean) {
        val plan = workoutData.trainingPlan ?: TrainingPlan()
        saveTrainingPlan(plan.copy(days = plan.days.map { if (it.weekday == weekday) it.copy(restDay = restDay) else it }))
    }

    fun setPlanDayTitle(weekday: Int, title: String) {
        if (weekday !in 1..7) return
        val plan = workoutData.trainingPlan ?: TrainingPlan()
        val updated = applyPlanDayTitle(plan, weekday, title)
        saveTrainingPlan(updated)
        val names = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val clean = title.trim()
        message = if (clean.isEmpty()) "已清除${names[weekday]}主题" else "已设置${names[weekday]}主题：$clean"
    }

    fun setPlanDayOverride(date: String, targetWeekday: Int?) {
        val parsedDate = runCatching { java.time.LocalDate.parse(date) }.getOrNull() ?: return
        val plan = workoutData.trainingPlan ?: TrainingPlan()
        val updated = applyPlanDayOverride(plan, parsedDate, targetWeekday)
        saveTrainingPlan(updated)
        val names = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val effective = effectivePlanWeekday(updated, parsedDate)
        message = if (effective == planDayIndex(parsedDate)) {
            "已恢复当天默认计划"
        } else {
            "已将当天临时切换为${names[effective]}计划"
        }
    }

    fun completePlannedExercise(date: String, plannedExerciseId: String) {
        val parsedDate = runCatching { java.time.LocalDate.parse(date) }.getOrNull() ?: return
        val plan = workoutData.trainingPlan ?: return
        val day = effectivePlanDay(plan, parsedDate) ?: return
        val planned = day.exercises.firstOrNull { it.id == plannedExerciseId } ?: return
        val existing = workoutData.sessions.firstOrNull { it.date == date }
        if (plannedExerciseId in completedPlanExerciseIds(existing)) {
            message = "该计划动作已记录"
            return
        }
        val record = exerciseRecordForPlan(planned, UUID.randomUUID().toString())
        val sessions = if (existing == null) {
            workoutData.sessions + SessionRecord(UUID.randomUUID().toString(), date, exercises = listOf(record))
        } else {
            workoutData.sessions.map { if (it.id == existing.id) it.copy(exercises = it.exercises + record) else it }
        }
        persist(workoutData.copy(sessions = sessions))
        message = "已记录计划动作 ${planned.name}"
    }

    fun completePlannedExerciseWithRecord(
        date: String,
        plannedExerciseId: String,
        record: ExerciseRecord,
        syncToPlan: Boolean = false,
        completed: (Exception?) -> Unit = {},
    ) {
        val trimmedName = record.name.trim()
        if (trimmedName.isEmpty()) {
            val err = IllegalArgumentException("请填写动作名称")
            message = err.message
            completed(err)
            return
        }
        val parsedDate = runCatching { java.time.LocalDate.parse(date) }.getOrNull()
        val existing = workoutData.sessions.firstOrNull { it.date == date }
        if (plannedExerciseId in completedPlanExerciseIds(existing)) {
            message = "该计划动作已记录"
            completed(null)
            return
        }
        val linkedRecord = record.copy(
            id = record.id.ifBlank { UUID.randomUUID().toString() },
            name = trimmedName,
            unit = record.unit.trim(),
            note = record.note.trim(),
            plannedExerciseId = plannedExerciseId,
        )
        rememberWorkoutUnit(linkedRecord.unit)
        enqueueWrite(
            change = { current ->
                val currentSession = current.sessions.firstOrNull { it.date == date }
                if (plannedExerciseId in completedPlanExerciseIds(currentSession)) {
                    current
                } else {
                    val withRecord = if (currentSession == null) {
                        current.sessions + SessionRecord(UUID.randomUUID().toString(), date, exercises = listOf(linkedRecord))
                    } else {
                        current.sessions.map {
                            if (it.id == currentSession.id) it.copy(exercises = it.exercises + linkedRecord) else it
                        }
                    }
                    val syncedMuscles = withRecord.map { day ->
                        day.copy(exercises = day.exercises.map { ex ->
                            if (ex.name == linkedRecord.name && linkedRecord.muscles.isNotEmpty()) {
                                ex.copy(muscles = linkedRecord.muscles)
                            } else ex
                        })
                    }
                    val weekday = parsedDate?.let { effectivePlanWeekday(current.trainingPlan, it) }
                    val updatedPlan = if (syncToPlan && weekday != null && current.trainingPlan != null) {
                        syncPlannedExerciseFromRecord(current.trainingPlan, weekday, plannedExerciseId, linkedRecord)
                    } else {
                        current.trainingPlan
                    }
                    current.copy(sessions = syncedMuscles, trainingPlan = updatedPlan)
                }
            },
            optimistic = true,
            completed = { error ->
                if (error == null) {
                    message = if (syncToPlan) {
                        "已记录 ${linkedRecord.name} 并同步到周计划"
                    } else {
                        "已记录计划动作 ${linkedRecord.name}"
                    }
                } else {
                    message = error.message ?: "保存失败"
                }
                completed(error)
            },
        )
    }

    fun cancelPlannedExercise(date: String, plannedExerciseId: String) {
        val current = workoutData
        val session = current.sessions.firstOrNull { it.date == date } ?: return
        val remaining = session.exercises.filterNot { it.plannedExerciseId == plannedExerciseId }
        if (remaining.size == session.exercises.size) return
        val sessions = if (remaining.isEmpty()) {
            current.sessions.filterNot { it.id == session.id }
        } else {
            current.sessions.map { if (it.id == session.id) session.copy(exercises = remaining) else it }
        }
        persist(current.copy(sessions = sessions))
        message = "已取消计划动作"
    }

    fun associateExerciseWithPlan(date: String, exerciseId: String, plannedExerciseId: String) {
        val current = workoutData
        val session = current.sessions.firstOrNull { it.date == date } ?: return
        if (plannedExerciseId in completedPlanExerciseIds(session)) {
            message = "该计划动作已关联其他记录"
            return
        }
        val exercise = session.exercises.firstOrNull { it.id == exerciseId } ?: return
        val changed = session.copy(exercises = session.exercises.map {
            if (it.id == exercise.id) it.copy(plannedExerciseId = plannedExerciseId) else it
        })
        persist(current.copy(sessions = current.sessions.map { if (it.id == session.id) changed else it }))
        message = "已关联计划动作"
    }

    /** Update a single action; its muscle selection applies to every same-name action. */
    fun updateExercise(
        date: String,
        exerciseId: String,
        updated: ExerciseRecord,
        note: String,
        syncToPlan: Boolean = false,
    ) {
        val current = workoutData
        val session = current.sessions.find { it.date == date } ?: return
        var linkedPlanId: String? = null
        var editedRecord: ExerciseRecord? = null
        val newExercises = session.exercises.map {
            if (it.id == exerciseId) {
                val edited = updated.copy(id = exerciseId, note = note.trim())
                val resolved = edited.copy(plannedExerciseId = updated.plannedExerciseId ?: it.plannedExerciseId)
                linkedPlanId = resolved.plannedExerciseId
                editedRecord = resolved
                resolved
            } else it
        }
        val newSession = session.copy(exercises = newExercises)
        val changedSessions = current.sessions.map { if (it.id == session.id) newSession else it }
        val newSessions = changedSessions.map { day ->
            day.copy(exercises = day.exercises.map { exercise ->
                if (exercise.name == updated.name) exercise.copy(muscles = updated.muscles) else exercise
            })
        }
        val weekday = runCatching { java.time.LocalDate.parse(date) }.getOrNull()?.let { effectivePlanWeekday(current.trainingPlan, it) }
        val updatedPlan = if (syncToPlan && weekday != null && linkedPlanId != null && editedRecord != null && current.trainingPlan != null) {
            syncPlannedExerciseFromRecord(current.trainingPlan, weekday, linkedPlanId!!, editedRecord!!)
        } else {
            current.trainingPlan
        }
        rememberWorkoutUnit(updated.unit)
        persist(current.copy(sessions = newSessions, trainingPlan = updatedPlan))
        message = if (syncToPlan && updatedPlan != current.trainingPlan) {
            "已更新 ${updated.name} 并同步到周计划"
        } else {
            "已更新 ${updated.name}"
        }
    }

    /** Update muscle groups for every occurrence of an action with the same name. */
    fun updateMusclesForAction(name: String, muscles: List<MuscleSelection>) {
        if (name.isBlank()) return
        val clean = muscles.distinctBy { it.id }
        val current = workoutData
        val newSessions = current.sessions.map { day ->
            day.copy(exercises = day.exercises.map { exercise ->
                if (exercise.name == name) exercise.copy(muscles = clean) else exercise
            })
        }
        persist(current.copy(sessions = newSessions))
        message = "已更新 $name 的锻炼肌群"
    }

    /** Rename an action or merge it into an existing action across sessions, plan, muscles, and fatigue settings. */
    fun renameOrMergeAction(fromName: String, toName: String): String? {
        val target = normalizeActionName(toName)
        if (target.isBlank()) {
            message = "请输入新的动作名称"
            return null
        }
        val result = com.gymstatistics.data.renameOrMergeAction(workoutData, fromName, target)
        if (!result.changed) {
            return if (fromName == result.targetName) result.targetName else null
        }
        persist(result.data)
        message = if (result.mergedIntoExisting) {
            "已将「$fromName」合并到「${result.targetName}」（更新 ${result.affectedExerciseCount} 条记录）"
        } else {
            "已将「$fromName」重命名为「${result.targetName}」（更新 ${result.affectedExerciseCount} 条记录）"
        }
        return result.targetName
    }

    fun showMessage(text: String) {
        message = text
    }

    suspend fun exportBackupJson(): String {
        initialLoad.join()
        val favorites = runCatching { nutritionFavoritesRepo.load() }.getOrDefault(emptySet())
        val exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())
        return encodeBackupJson(
            data = workoutData,
            extras = BackupExtras(
                nutritionFavorites = favorites,
                foodAnalyses = foodState.foodAnalyses,
            ),
            exportedAt = exportedAt,
        )
    }

    suspend fun exportWorkoutsCsv(): String {
        initialLoad.join()
        return "\uFEFF" + buildWorkoutsCsv(workoutData)
    }

    /** Delete a single action (by id) from the day's session; drop the session if empty. */
    fun deleteExercise(date: String, exerciseId: String) {
        val current = workoutData
        val session = current.sessions.find { it.date == date } ?: return
        val newExercises = session.exercises.filter { it.id != exerciseId }
        val newSessions = if (newExercises.isEmpty()) {
            current.sessions.filter { it.id != session.id }
        } else {
            current.sessions.map { if (it.id == session.id) session.copy(exercises = newExercises) else it }
        }
        persist(current.copy(sessions = newSessions))
    }

    fun clearMessage() {
        message = null
    }

    fun setDeepSeekApiKey(key: String) {
        saveAiSettings(key, foodState.aiEndpoint, foodState.aiModel)
    }

    fun saveAiSettings(key: String, endpoint: String, model: String) {
        val alreadyConfigured = aiSettings.getApiKey() != null
        if (!alreadyConfigured && key.isBlank()) {
            message = "API Key 不能为空"
            return
        }
        runCatching {
            val savedEndpoint = aiSettings.setEndpoint(endpoint)
            val savedModel = aiSettings.setModel(model)
            if (key.isNotBlank()) aiSettings.setApiKey(key)
            savedEndpoint to savedModel
        }
            .onSuccess { (savedEndpoint, savedModel) ->
                foodState = foodState.copy(
                    deepSeekKeyConfigured = aiSettings.getApiKey() != null,
                    aiEndpoint = savedEndpoint,
                    aiModel = savedModel,
                )
                message = "AI 配置已保存"
            }
            .onFailure { error ->
                message = error.message ?: "AI 配置保存失败"
            }
    }

    fun clearDeepSeekApiKey() {
        aiSettings.clearApiKey()
        foodState = foodState.copy(deepSeekKeyConfigured = false)
        message = "API Key 已删除"
    }

    suspend fun fetchAiModels(apiKeyInput: String, endpointInput: String): Result<List<String>> {
        val effectiveKey = apiKeyInput.trim().ifEmpty { aiSettings.getApiKey().orEmpty() }
        if (effectiveKey.isBlank()) {
            return Result.failure(IllegalArgumentException("请先输入或配置 API Key"))
        }
        return runCatching {
            foodAnalyzer.fetchModels(apiKey = effectiveKey, endpoint = endpointInput)
        }.recoverCatching { error ->
            if (error is CancellationException) throw error
            throw IllegalStateException(formatNetworkErrorMessage(error), error)
        }
    }

    fun analyzeFoodImage(uri: Uri) {
        val key = aiSettings.getApiKey()
        if (key.isNullOrBlank()) {
            message = "请先配置 API Key"
            return
        }
        val endpoint = aiSettings.getEndpoint()
        val model = aiSettings.getModel()
        foodState = foodState.copy(foodAnalysisLoading = true, foodAnalysisError = null, foodAnalysisResult = null)
        viewModelScope.launch {
            runCatching { foodAnalyzer.analyze(uri, key, endpoint = endpoint, model = model) }
                .onSuccess { result ->
                    foodState = foodState.copy(foodAnalysisLoading = false, foodAnalysisResult = result)
                }
                .onFailure { error ->
                    val detail = formatNetworkErrorMessage(error)
                    foodState = foodState.copy(
                        foodAnalysisLoading = false,
                        foodAnalysisError = detail,
                    )
                    message = detail
                }
        }
    }

    fun clearFoodAnalysisResult() {
        foodState = foodState.copy(foodAnalysisResult = null, foodAnalysisError = null)
    }

    fun saveFoodAnalysis(
        record: FoodAnalysisRecord,
        sourceImage: Uri?,
        onImageSaveFailed: () -> Unit,
        onSaved: () -> Unit,
    ) {
        viewModelScope.launch {
            val imageName = sourceImage?.let { withContext(Dispatchers.IO) { imageStore.save(it, record.id) } }
            if (sourceImage != null && imageName == null) {
                onImageSaveFailed()
                return@launch
            }
            persistFoodAnalysis(record.copy(imageFileName = imageName ?: record.imageFileName))
            onSaved()
        }
    }

    fun saveFoodAnalysis(record: FoodAnalysisRecord) = saveFoodAnalysisWithoutImage(record)

    fun saveFoodAnalysisWithoutImage(record: FoodAnalysisRecord) {
        viewModelScope.launch { persistFoodAnalysis(record) }
    }

    private suspend fun persistFoodAnalysis(record: FoodAnalysisRecord) {
        val records = (foodState.foodAnalyses.filterNot { it.id == record.id } + record)
            .sortedByDescending { it.createdAt }
        foodState = foodState.copy(foodAnalyses = records, foodAnalysisResult = null)
        message = "已保存食物分析"
        foodRepo.saveAll(records)
    }

    fun deleteFoodAnalysis(id: String) {
        val removed = foodState.foodAnalyses.firstOrNull { it.id == id }
        val records = foodState.foodAnalyses.filterNot { it.id == id }
        foodState = foodState.copy(foodAnalyses = records)
        message = "已删除食物分析"
        viewModelScope.launch {
            imageStore.delete(removed?.imageFileName.orEmpty())
            foodRepo.saveAll(records)
        }
    }

    /** Turn the fatigue warning for this action on/off (persisted). */
    fun setFatigueSuppressed(name: String, suppressed: Boolean) {
        val current = workoutData
        val newSet = if (suppressed) current.suppressedFatigue + name else current.suppressedFatigue - name
        persist(current.copy(suppressedFatigue = newSet))
    }

    fun saveBodyRecord(date: String, values: Map<String, Double>, onSaved: (Boolean) -> Unit) =
        changeBodyData(onSaved) { saveBodyDay(it, date, values) }

    fun saveBodyMetric(metric: BodyMetric, onSaved: (Boolean) -> Unit) =
        changeBodyData(onSaved) { com.gymstatistics.data.updateBodyMetric(it, metric) }

    fun deleteBodyRecord(date: String, onSaved: (Boolean) -> Unit) =
        changeBodyData(onSaved) { it.copy(records = it.records.filterNot { record -> record.date == date }) }

    private fun changeBodyData(onSaved: (Boolean) -> Unit, transform: (BodyData) -> BodyData) {
        if (!loaded) { onSaved(false); return }
        enqueueWrite(
            change = { current -> current.copy(bodyData = transform(current.bodyData ?: BodyData())) },
            optimistic = false,
            completed = { onSaved(it == null) },
        )
    }

    /** Import sessions from an external source (a file or a PC POST), handling duplicates. */
    private fun mergeImport(
        current: WorkoutData,
        incoming: List<SessionRecord>,
        mode: ImportMode,
        overwriteDuplicates: Boolean,
        trainingPlan: TrainingPlan? = null,
        bodyData: BodyData? = null,
        suppressedFatigue: Set<String>? = null,
    ): Pair<WorkoutData, ImportResult> {
        val bodyImport = importBodyData(current.bodyData ?: BodyData(), bodyData, mode, overwriteDuplicates)
        val sessions = current.sessions.toMutableList()
        val usedExerciseIds = sessions
            .flatMap { it.exercises }
            .mapNotNull { it.id.takeIf(String::isNotBlank) }
            .toMutableSet()
        var added = 0; var duplicates = 0; var skipped = 0; var overwritten = 0
        val incomingByDate = incoming.filter { sessionMatchesMode(it, mode) }.groupBy { it.date }
        for ((date, inc) in incomingByDate) {
            val normalizedIncoming = inc.map { session ->
                session.copy(exercises = session.exercises.map { exercise ->
                    var id = exercise.id
                    if (id.isBlank() || !usedExerciseIds.add(id)) {
                        do {
                            id = UUID.randomUUID().toString()
                        } while (!usedExerciseIds.add(id))
                    }
                    exercise.copy(id = id)
                })
            }
            val idx = sessions.indexOfFirst { it.date == date }
            if (idx >= 0) {
                duplicates += inc.size
                if (overwriteDuplicates) {
                    val existing = sessions[idx]
                    sessions[idx] = existing.copy(exercises = existing.exercises + normalizedIncoming.flatMap { it.exercises })
                    overwritten += inc.size
                } else {
                    skipped += inc.size
                }
            } else {
                sessions.addAll(normalizedIncoming)
                added += inc.size
            }
        }
        val newData = current.copy(
            sessions = sessions,
            suppressedFatigue = mergeSuppressedFatigue(current.suppressedFatigue, suppressedFatigue, mode),
            trainingPlan = if (mode is ImportMode.ALL && trainingPlan != null) trainingPlan else current.trainingPlan,
            bodyData = if (bodyData == null) current.bodyData else bodyImport.data,
        )
        val counts = ImportResult(added + bodyImport.counts.added, duplicates + bodyImport.counts.duplicates, skipped + bodyImport.counts.skipped, overwritten + bodyImport.counts.overwritten)
        return newData to counts
    }

    /** File UI and HTTP callers wait for the atomic save before reporting success. */
    suspend fun importBackup(
        bundle: BackupBundle,
        mode: ImportMode,
        overwrite: Boolean,
    ): ImportResult = withContext(Dispatchers.Main.immediate) {
        val workoutCounts = suspendCoroutine<ImportResult> { continuation ->
            var counts = ImportResult()
            enqueueWrite(change = { current ->
                val merged = mergeImport(
                    current = current,
                    incoming = bundle.sessions,
                    mode = mode,
                    overwriteDuplicates = overwrite,
                    trainingPlan = if (mode is ImportMode.ALL) bundle.trainingPlan else null,
                    bodyData = bundle.bodyData,
                    suppressedFatigue = bundle.suppressedFatigue,
                )
                counts = merged.second
                merged.first
            }, optimistic = false, completed = { error ->
                if (error == null) continuation.resume(counts)
                else continuation.resumeWithException(error)
            })
        }

        val foodOutcome = mergeFoodAnalyses(foodState.foodAnalyses, bundle.foodAnalyses, mode, overwrite)
        if (bundle.foodAnalyses != null && foodOutcome.records != foodState.foodAnalyses) {
            foodRepo.saveAll(foodOutcome.records)
            foodState = foodState.copy(foodAnalyses = foodOutcome.records)
        }

        if (mode is ImportMode.ALL && bundle.nutritionFavorites != null) {
            val currentFavs = runCatching { nutritionFavoritesRepo.load() }.getOrDefault(emptySet())
            val mergedFavs = mergeNutritionFavorites(currentFavs, bundle.nutritionFavorites, mode)
            if (mergedFavs != currentFavs) {
                nutritionFavoritesRepo.save(mergedFavs)
            }
        }

        val totalCounts = ImportResult(
            added = workoutCounts.added + foodOutcome.counts.added,
            duplicates = workoutCounts.duplicates + foodOutcome.counts.duplicates,
            skipped = workoutCounts.skipped + foodOutcome.counts.skipped,
            overwritten = workoutCounts.overwritten + foodOutcome.counts.overwritten,
        )
        message = "已导入:新增 ${totalCounts.added} 条,重复 ${totalCounts.duplicates} 条(跳过 ${totalCounts.skipped}/合并或覆盖 ${totalCounts.overwritten})"
        totalCounts
    }

    suspend fun importBackup(incoming: List<SessionRecord>, mode: ImportMode, overwrite: Boolean, plan: TrainingPlan?, body: BodyData?): ImportResult =
        importBackup(
            bundle = BackupBundle(sessions = incoming, trainingPlan = plan, bodyData = body),
            mode = mode,
            overwrite = overwrite,
        )

    /** Number of incoming dates/items that already exist on the phone (drives the duplicate prompt). */
    fun importPreview(bundle: BackupBundle, mode: ImportMode): Int {
        val incomingDates = bundle.sessions.filter { sessionMatchesMode(it, mode) }.map { it.date }.toSet()
        val existing = workoutData.sessions.map { it.date }.toSet()
        val bodyDates = bundle.bodyData?.records.orEmpty().filter { mode is ImportMode.ALL || it.date == (mode as ImportMode.DATE).date }.map { it.date }.toSet()
        val existingBody = workoutData.bodyData?.records.orEmpty().map { it.date }.toSet()
        val foodDups = countDuplicateFoodAnalyses(foodState.foodAnalyses, bundle.foodAnalyses, mode)
        return incomingDates.count { it in existing } + bodyDates.count { it in existingBody } + foodDups
    }

    fun importPreview(incoming: List<SessionRecord>, mode: ImportMode, bodyData: BodyData? = null): Int =
        importPreview(BackupBundle(sessions = incoming, bodyData = bodyData), mode)

    private fun sessionMatchesMode(s: SessionRecord, mode: ImportMode): Boolean =
        when (mode) {
            is ImportMode.ALL -> true
            is ImportMode.DATE -> s.date == mode.date
        }

    fun setSync(enabled: Boolean) {
        if (enabled) {
            val existing = server
            if (existing == null) {
                viewModelScope.launch {
                    try {
                        val token = generateSyncToken()
                        val started = withContext(Dispatchers.IO) {
                            val s = LanSyncServer(
                                context = getApplication(),
                                port = SYNC_PORT,
                                dataProvider = { workoutData },
                                importHandler = { bundle, mode, overwrite ->
                                    runBlocking { importBackup(bundle, mode, overwrite) }
                                },
                                authToken = token,
                                extrasProvider = {
                                    val favorites = runBlocking {
                                        runCatching { nutritionFavoritesRepo.load() }.getOrDefault(emptySet())
                                    }
                                    BackupExtras(
                                        nutritionFavorites = favorites,
                                        foodAnalyses = foodState.foodAnalyses,
                                    )
                                },
                            )
                            s.start(500, false)
                            s
                        }
                        server = started
                        val ip = withContext(Dispatchers.IO) { lanIp(getApplication()) }
                        syncState = SyncUiState(
                            syncEnabled = true,
                            syncToken = started.authToken,
                            syncUrl = "http://$ip:$SYNC_PORT/?token=${started.authToken}",
                        )
                    } catch (e: Exception) {
                        message = "同步开启失败: ${e.message}"
                    }
                }
            } else {
                viewModelScope.launch {
                    val ip = withContext(Dispatchers.IO) { lanIp(getApplication()) }
                    syncState = SyncUiState(
                        syncEnabled = true,
                        syncToken = existing.authToken,
                        syncUrl = "http://$ip:$SYNC_PORT/?token=${existing.authToken}",
                    )
                }
            }
        } else {
            val running = server
            server = null
            syncState = SyncUiState()
            if (running != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    try { running.stop() } catch (_: Exception) {}
                }
            }
        }
    }

    private fun persist(newData: WorkoutData, completed: (Exception?) -> Unit = {}) {
        val before = workoutData
        val after = normalizeWorkoutIds(newData)
        enqueueWrite({ current -> rebaseWorkoutChanges(before, after, current) }, optimistic = true, completed = completed)
    }

    /** Body changes and imports are published only after the write succeeds. */
    private fun enqueueWrite(change: (WorkoutData) -> WorkoutData, optimistic: Boolean, completed: (Exception?) -> Unit = {}) {
        pendingWrites.add(PendingWrite(change, optimistic, completed))
        if (loaded) publishPendingWrites()
        if (saveTail?.isActive == true) return
        saveTail = viewModelScope.launch {
            initialLoad.join()
            while (pendingWrites.isNotEmpty()) {
                val request = pendingWrites.first()
                val error = try {
                    val updated = normalizeWorkoutIds(request.change(savedData))
                    repo.save(updated)
                    savedData = updated
                    null
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { e }
                pendingWrites.removeAt(0)
                publishPendingWrites()
                if (error != null) message = "保存失败：${error.message ?: "请重试"}"
                request.completed(error)
            }
        }
    }

    private fun publishPendingWrites() {
        workoutData = pendingWrites.filter { it.optimistic }.fold(savedData) { current, request -> request.change(current) }
    }

    private fun demoData(): WorkoutData {
        val d = { offset: Long -> java.time.LocalDate.now().minusDays(offset).toString() }
        fun uid() = UUID.randomUUID().toString()

        // 6 trend actions spanning ~30 days, two groups of 3.
        val offsets = listOf(0L, 2L, 4L, 6L, 8L, 10L, 12L, 14L, 16L, 18L, 20L, 22L, 24L, 26L, 28L)
        // Group 1: data varies, count stays 8.
        val dataWave = listOf(60.0, 65.0, 62.0, 68.0, 63.0, 72.0, 66.0, 70.0, 64.0, 74.0, 68.0, 71.0, 63.0, 69.0, 67.0) // 上下起伏
        val dataDesc = listOf(85.0, 84.0, 82.0, 80.0, 78.0, 76.0, 74.0, 72.0, 70.0, 68.0, 66.0, 64.0, 62.0, 60.0, 58.0) // 逐渐下降
        val dataAsc = listOf(50.0, 51.0, 53.0, 54.0, 56.0, 58.0, 60.0, 62.0, 63.0, 65.0, 67.0, 69.0, 70.0, 72.0, 73.0) // 逐渐上升
        // Group 2: data stays 70, count varies.
        val cntWave = listOf(8, 10, 9, 12, 10, 11, 13, 11, 12, 14, 12, 13, 11, 12, 10) // 上下起伏
        val cntDesc = listOf(14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 2, 1)        // 逐渐下降
        val cntAsc = listOf(4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18)     // 逐渐上升

        val byDate = LinkedHashMap<String, MutableList<ExerciseRecord>>()
        fun put(date: String, vararg ex: ExerciseRecord) {
            byDate.getOrPut(date) { mutableListOf() }.addAll(ex)
        }

        offsets.forEachIndexed { i, off ->
            put(
                d(off),
                ExerciseRecord("起伏数据", uid(), dataWave[i], "kg", 8, 3),
                ExerciseRecord("渐降数据", uid(), dataDesc[i], "kg", 8, 3),
                ExerciseRecord("渐升数据", uid(), dataAsc[i], "kg", 8, 3),
                ExerciseRecord("恒定起伏", uid(), 70.0, "kg", cntWave[i], 3),
                ExerciseRecord("恒定渐降", uid(), 70.0, "kg", cntDesc[i], 3),
                ExerciseRecord("恒定渐升", uid(), 70.0, "kg", cntAsc[i], 3),
            )
        }
        // 卧推 with two units (kg + lbs) on recent days, to show unit-split charts.
        put(d(0), ExerciseRecord("卧推", uid(), 70.0, "kg", 8, 4), ExerciseRecord("卧推", uid(), 155.0, "lbs", 8, 3))
        put(d(2), ExerciseRecord("卧推", uid(), 65.0, "kg", 10, 3), ExerciseRecord("卧推", uid(), 145.0, "lbs", 10, 3))
        put(d(6), ExerciseRecord("卧推", uid(), 60.0, "kg", 12, 3), ExerciseRecord("卧推", uid(), 135.0, "lbs", 12, 2))

        val sessions = byDate.map { (date, exs) -> SessionRecord(id = uid(), date = date, note = "", exercises = exs) }
        return WorkoutData(sessions = sessions)
    }
}

private fun lanIp(context: Context): String {
    try {
        // 1) Prefer a site-local IPv4 (e.g. 192.168.x.x) — directly usable by a LAN PC.
        val interfaces = NetworkInterface.getNetworkInterfaces()
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
            for (addr in nif.inetAddresses) {
                val h = addr.hostAddress ?: continue
                if (h.contains(".") && addr.isSiteLocalAddress) return h
            }
        }
        // 2) Fallback: any non-loopback IPv4.
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback) continue
            for (addr in nif.inetAddresses) {
                val h = addr.hostAddress ?: continue
                if (h.contains(".")) return h
            }
        }
        // 3) Last resort: any site-local address (could be IPv6 ULA).
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback) continue
            for (addr in nif.inetAddresses) {
                if (addr.isSiteLocalAddress) return addr.hostAddress ?: continue
            }
        }
    } catch (_: Exception) {
    }
    return "127.0.0.1"
}
