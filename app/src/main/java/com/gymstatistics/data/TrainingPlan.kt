package com.gymstatistics.data

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.UUID

@Serializable
data class TrainingPlan(
    val name: String = "我的训练计划",
    val days: List<TrainingPlanDay> = (1..7).map { TrainingPlanDay(it) },
    val dayOverrides: Map<String, Int> = emptyMap(),
)

@Serializable
data class TrainingPlanDay(
    val weekday: Int,
    val restDay: Boolean = false,
    val exercises: List<PlannedExercise> = emptyList(),
    val title: String = "",
)

@Serializable
data class PlannedExercise(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val data: Double? = null,
    val unit: String = "",
    val count: Int? = null,
    val sets: Int? = null,
    val note: String = "",
    val muscles: List<MuscleSelection> = emptyList(),
)

/** Monday is 1 and Sunday is 7, independent of the app's date-bar ordering. */
fun planDayIndex(date: LocalDate): Int = date.dayOfWeek.value

fun completedPlanExerciseIds(session: SessionRecord?): Set<String> =
    session?.exercises?.mapNotNull { it.plannedExerciseId }?.toSet().orEmpty()

/** Manual-mode order: ordinary records first, plan-generated records last in their existing order. */
fun displayOrderForManualMode(exercises: List<ExerciseRecord>): List<ExerciseRecord> =
    exercises.filter { it.plannedExerciseId == null } + exercises.filter { it.plannedExerciseId != null }

/** Move only an ordinary manual record; plan-generated records remain a stable tail. */
fun reorderManualExercises(exercises: List<ExerciseRecord>, exerciseId: String, direction: Int): List<ExerciseRecord> {
    val manual = exercises.filter { it.plannedExerciseId == null }.toMutableList()
    val planned = exercises.filter { it.plannedExerciseId != null }
    val index = manual.indexOfFirst { it.id == exerciseId }
    val target = index + direction
    if (index < 0 || target !in manual.indices) return manual + planned
    val moved = manual.removeAt(index)
    manual.add(target, moved)
    return manual + planned
}

fun exerciseRecordForPlan(planned: PlannedExercise, actualId: String): ExerciseRecord =
    ExerciseRecord(
        name = planned.name,
        id = actualId,
        data = planned.data,
        unit = planned.unit,
        count = planned.count,
        sets = planned.sets,
        note = planned.note,
        muscles = planned.muscles,
        plannedExerciseId = planned.id,
    )

fun copyPlanDay(source: TrainingPlanDay, targetWeekday: Int): TrainingPlanDay =
    source.copy(
        weekday = targetWeekday,
        exercises = source.exercises.map { it.copy(id = UUID.randomUUID().toString()) },
    )

/** Copies [sourceWeekday] into each valid target weekday (excluding itself), assigning fresh IDs per day. */
fun copyPlanDayToWeekdays(
    plan: TrainingPlan,
    sourceWeekday: Int,
    targetWeekdays: Set<Int>,
): TrainingPlan {
    if (sourceWeekday !in 1..7) return plan
    val validTargets = targetWeekdays.filter { it in 1..7 && it != sourceWeekday }.toSet()
    if (validTargets.isEmpty()) return plan
    val normalizedDays = (1..7).map { weekday ->
        plan.days.firstOrNull { it.weekday == weekday } ?: TrainingPlanDay(weekday)
    }
    val source = normalizedDays.first { it.weekday == sourceWeekday }
    val updatedDays = normalizedDays.map { day ->
        if (day.weekday in validTargets) copyPlanDay(source, day.weekday) else day
    }
    return plan.copy(days = updatedDays)
}

fun latestExerciseForName(sessions: List<SessionRecord>, name: String): ExerciseRecord? =
    sessions
        .asSequence()
        .sortedByDescending { it.date }
        .flatMap { it.exercises.asSequence() }
        .firstOrNull { it.name == name }

/** Records on a date that do not belong to any active planned exercise in [planDay]. */
fun unplannedExercisesForDay(session: SessionRecord?, planDay: TrainingPlanDay?): List<ExerciseRecord> {
    val activePlanIds = planDay?.exercises?.map { it.id }?.toSet().orEmpty()
    return session?.exercises.orEmpty().filter { record ->
        val linkedId = record.plannedExerciseId
        linkedId == null || linkedId !in activePlanIds
    }
}

/** True when [record] matches [planned]'s target fields (ignoring IDs and unrelated metadata). */
fun matchesPlannedExerciseValues(planned: PlannedExercise, record: ExerciseRecord): Boolean =
    planned.name.trim() == record.name.trim() &&
        planned.data == record.data &&
        planned.unit.trim() == record.unit.trim() &&
        planned.count == record.count &&
        planned.sets == record.sets &&
        planned.note.trim() == record.note.trim() &&
        planned.muscles == record.muscles

/** Updates the matching planned exercise in [weekday] from an actual [record], keeping its ID. */
fun syncPlannedExerciseFromRecord(
    plan: TrainingPlan,
    weekday: Int,
    plannedExerciseId: String,
    record: ExerciseRecord,
): TrainingPlan {
    if (weekday !in 1..7 || plannedExerciseId.isBlank() || record.name.isBlank()) return plan
    val normalizedDays = (1..7).map { dayIndex ->
        plan.days.firstOrNull { it.weekday == dayIndex } ?: TrainingPlanDay(dayIndex)
    }
    var changed = false
    val updatedDays = normalizedDays.map { day ->
        if (day.weekday != weekday) {
            day
        } else {
            day.copy(
                exercises = day.exercises.map { planned ->
                    if (planned.id != plannedExerciseId) {
                        planned
                    } else {
                        changed = true
                        planned.copy(
                            name = record.name.trim(),
                            data = record.data,
                            unit = record.unit.trim(),
                            count = record.count,
                            sets = record.sets,
                            note = record.note.trim(),
                            muscles = record.muscles,
                        )
                    }
                },
            )
        }
    }
    return if (changed) plan.copy(days = updatedDays) else plan
}

/** Swaps exercises and rest-day flag between two valid distinct weekdays without overwriting either. */
fun swapPlanDays(plan: TrainingPlan, firstWeekday: Int, secondWeekday: Int): TrainingPlan {
    if (firstWeekday !in 1..7 || secondWeekday !in 1..7 || firstWeekday == secondWeekday) return plan
    val normalizedDays = (1..7).map { weekday ->
        plan.days.firstOrNull { it.weekday == weekday } ?: TrainingPlanDay(weekday)
    }
    val first = normalizedDays.first { it.weekday == firstWeekday }
    val second = normalizedDays.first { it.weekday == secondWeekday }
    val updatedDays = normalizedDays.map { day ->
        when (day.weekday) {
            firstWeekday -> second.copy(weekday = firstWeekday)
            secondWeekday -> first.copy(weekday = secondWeekday)
            else -> day
        }
    }
    return plan.copy(days = updatedDays)
}

/** Clears all planned exercises on [weekday] while preserving other days and rest-day status. */
fun clearPlanDay(plan: TrainingPlan, weekday: Int): TrainingPlan {
    if (weekday !in 1..7) return plan
    val normalizedDays = (1..7).map { dayIndex ->
        plan.days.firstOrNull { it.weekday == dayIndex } ?: TrainingPlanDay(dayIndex)
    }
    val updatedDays = normalizedDays.map { day ->
        if (day.weekday == weekday) day.copy(exercises = emptyList()) else day
    }
    return plan.copy(days = updatedDays)
}

/** Resolves the active weekday (1..7) for [date], honoring any per-date temporary override. */
fun effectivePlanWeekday(plan: TrainingPlan?, date: LocalDate): Int {
    val override = plan?.dayOverrides?.get(date.toString())
    return if (override != null && override in 1..7) override else planDayIndex(date)
}

/** Resolves the active [TrainingPlanDay] for [date], honoring temporary per-date overrides. */
fun effectivePlanDay(plan: TrainingPlan?, date: LocalDate): TrainingPlanDay? {
    val targetWeekday = effectivePlanWeekday(plan, date)
    return plan?.days?.firstOrNull { it.weekday == targetWeekday }
}

/** Sets or clears a per-date temporary weekday override without mutating weekly day templates. */
fun setPlanDayOverride(plan: TrainingPlan, date: LocalDate, targetWeekday: Int?): TrainingPlan {
    val key = date.toString()
    val defaultWeekday = planDayIndex(date)
    val nextOverrides = plan.dayOverrides.toMutableMap()
    if (targetWeekday == null || targetWeekday !in 1..7 || targetWeekday == defaultWeekday) {
        nextOverrides.remove(key)
    } else {
        nextOverrides[key] = targetWeekday
    }
    return plan.copy(dayOverrides = nextOverrides)
}

/** Updates the optional theme title of [weekday] (trimmed; empty string clears it). */
fun setPlanDayTitle(plan: TrainingPlan, weekday: Int, title: String): TrainingPlan {
    if (weekday !in 1..7) return plan
    val cleanTitle = title.trim()
    val normalizedDays = (1..7).map { dayIndex ->
        plan.days.firstOrNull { it.weekday == dayIndex } ?: TrainingPlanDay(dayIndex)
    }
    val updatedDays = normalizedDays.map { day ->
        if (day.weekday == weekday) day.copy(title = cleanTitle) else day
    }
    return plan.copy(days = updatedDays)
}

/** Summarizes unique muscle names targeted by [day] for display when no custom title is set. */
fun planDayMuscleSummary(day: TrainingPlanDay, maxCount: Int = 3): String {
    val names = day.exercises
        .flatMap { it.muscles }
        .map { it.name.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
    if (names.isEmpty() || maxCount <= 0) return ""
    val shown = names.take(maxCount).joinToString("、")
    return if (names.size > maxCount) "${shown}等" else shown
}

/** Finds the most recent recorded exercise with [name] strictly before [beforeDate] (ISO yyyy-MM-dd). */
fun latestExerciseBeforeDate(
    sessions: List<SessionRecord>,
    name: String,
    beforeDate: String,
): ExerciseRecord? {
    val trimmedName = name.trim()
    if (trimmedName.isEmpty()) return null
    return sessions
        .asSequence()
        .filter { it.date.isNotBlank() && it.date < beforeDate }
        .sortedByDescending { it.date }
        .flatMap { it.exercises.asSequence() }
        .firstOrNull { it.name.trim() == trimmedName }
}

/** Returns fatigued muscle names trained within [FATIGUE_WINDOW_DAYS] before [date], respecting suppression. */
fun plannedExerciseFatigueMuscles(
    planned: PlannedExercise,
    allActions: List<ActionSummary>,
    suppressedFatigue: Set<String>,
    date: LocalDate,
): List<String> {
    val trimmedName = planned.name.trim()
    if (trimmedName.isEmpty() || trimmedName in suppressedFatigue) return emptyList()
    val muscles = planned.muscles.ifEmpty {
        allActions.firstOrNull { it.name == trimmedName }?.muscles.orEmpty()
    }
    if (muscles.isEmpty()) return emptyList()
    val probe = ActionSummary(
        name = trimmedName,
        records = listOf(ActionRecord(date = date.toString(), data = planned.data, unit = planned.unit, count = planned.count, sets = planned.sets, muscles = muscles)),
    )
    return fatigueWarningsFor(probe, allActions, date).map { it.muscle.name }
}

/**
 * True when completing [justCompletedPlanId] transitions [date]'s effective plan day
 * from having pending exercises to having all planned exercises completed.
 */
fun isCompletingLastPlannedExercise(
    plan: TrainingPlan?,
    sessionBefore: SessionRecord?,
    date: LocalDate,
    justCompletedPlanId: String,
): Boolean {
    if (justCompletedPlanId.isBlank()) return false
    val day = effectivePlanDay(plan, date) ?: return false
    if (day.exercises.isEmpty()) return false
    val planIds = day.exercises.map { it.id }.toSet()
    if (justCompletedPlanId !in planIds) return false
    val completedBefore = completedPlanExerciseIds(sessionBefore).intersect(planIds)
    if (completedBefore.size == planIds.size) return false
    return (completedBefore + justCompletedPlanId).size == planIds.size
}
