package com.gymstatistics.data

import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TrainingPlanTest {
    @Test
    fun oldWorkoutJsonDecodesWithoutPlanFields() {
        val data = AppJson.json.decodeFromString<WorkoutData>("{\"sessions\":[]}")

        assertNull(data.trainingPlan)
        assertNull(ExerciseRecord("卧推").plannedExerciseId)
    }

    @Test
    fun dateMapsToMondayThroughSundayPlanIndex() {
        assertEquals(1, planDayIndex(LocalDate.parse("2026-09-21")))
        assertEquals(7, planDayIndex(LocalDate.parse("2026-09-27")))
    }

    @Test
    fun completedPlanIdsComeFromLinkedExercisesOnTheSelectedDate() {
        val session = SessionRecord(
            id = "s1",
            date = "2026-09-21",
            exercises = listOf(ExerciseRecord("卧推", plannedExerciseId = "p1")),
        )

        assertTrue(completedPlanExerciseIds(session).contains("p1"))
        assertFalse(completedPlanExerciseIds(session).contains("p2"))
    }

    @Test
    fun copiedDayGetsIndependentPlanExerciseIds() {
        val source = TrainingPlanDay(
            weekday = 1,
            exercises = listOf(PlannedExercise(id = "p1", name = "卧推")),
        )

        val copied = copyPlanDay(source, targetWeekday = 4)

        assertEquals(4, copied.weekday)
        assertNotEquals("p1", copied.exercises.single().id)
    }

    @Test
    fun copyPlanDayToWeekdaysSupportsMultipleTargetsWithUniqueIdsAndIgnoresInvalid() {
        val plan = TrainingPlan(
            days = (1..7).map { weekday ->
                if (weekday == 1) {
                    TrainingPlanDay(
                        weekday = 1,
                        exercises = listOf(PlannedExercise(id = "src-1", name = "卧推", data = 80.0, unit = "kg", count = 8, sets = 4)),
                    )
                } else {
                    TrainingPlanDay(weekday = weekday)
                }
            },
        )

        val updated = copyPlanDayToWeekdays(plan, sourceWeekday = 1, targetWeekdays = setOf(1, 4, 6, 99))
        val day1 = updated.days.first { it.weekday == 1 }
        val day2 = updated.days.first { it.weekday == 2 }
        val day4 = updated.days.first { it.weekday == 4 }
        val day6 = updated.days.first { it.weekday == 6 }

        assertEquals("src-1", day1.exercises.single().id)
        assertTrue(day2.exercises.isEmpty())
        assertEquals("卧推", day4.exercises.single().name)
        assertEquals("卧推", day6.exercises.single().name)
        assertNotEquals("src-1", day4.exercises.single().id)
        assertNotEquals("src-1", day6.exercises.single().id)
        assertNotEquals(day4.exercises.single().id, day6.exercises.single().id)
    }

    @Test
    fun plannedRecordKeepsPlanIdAndUsesNewActualId() {
        val record = exerciseRecordForPlan(
            PlannedExercise(id = "p1", name = "卧推"),
            actualId = "actual-1",
        )

        assertEquals("p1", record.plannedExerciseId)
        assertEquals("actual-1", record.id)
    }

    @Test
    fun completingAlreadyLinkedPlanActionIsDetectedBeforeAppending() {
        val session = SessionRecord(
            "s1",
            "2026-09-21",
            exercises = listOf(ExerciseRecord("卧推", plannedExerciseId = "p1")),
        )

        assertTrue("p1" in completedPlanExerciseIds(session))
    }

    @Test
    fun deletingLinkedExerciseMakesPlanActionIncompleteAgain() {
        val session = SessionRecord(
            "s1",
            "2026-09-21",
            exercises = listOf(ExerciseRecord("卧推", plannedExerciseId = "p1")),
        )

        assertTrue("p1" in completedPlanExerciseIds(session))
        assertFalse("p1" in completedPlanExerciseIds(session.copy(exercises = emptyList())))
    }

    @Test
    fun manualModeDisplaysPlanGeneratedActionsAtTheEnd() {
        val exercises = listOf(
            ExerciseRecord("计划一", id = "p1", plannedExerciseId = "plan-1"),
            ExerciseRecord("手动一", id = "m1"),
            ExerciseRecord("计划二", id = "p2", plannedExerciseId = "plan-2"),
            ExerciseRecord("手动二", id = "m2"),
        )

        assertEquals(
            listOf("手动一", "手动二", "计划一", "计划二"),
            displayOrderForManualMode(exercises).map { it.name },
        )
    }

    @Test
    fun manualModeReorderingCannotMoveOrReorderPlanGeneratedActions() {
        val exercises = listOf(
            ExerciseRecord("手动一", id = "m1"),
            ExerciseRecord("计划一", id = "p1", plannedExerciseId = "plan-1"),
            ExerciseRecord("手动二", id = "m2"),
            ExerciseRecord("计划二", id = "p2", plannedExerciseId = "plan-2"),
        )

        val reordered = reorderManualExercises(exercises, exerciseId = "m2", direction = -1)

        assertEquals(listOf("手动二", "手动一", "计划一", "计划二"), reordered.map { it.name })
        assertEquals(listOf("plan-1", "plan-2"), reordered.mapNotNull { it.plannedExerciseId })
    }

    @Test
    fun unplannedExercisesForDayIncludesManualAndOrphanedPlanRecords() {
        val planDay = TrainingPlanDay(
            weekday = 1,
            exercises = listOf(PlannedExercise(id = "plan-active", name = "卧推")),
        )
        val session = SessionRecord(
            id = "s1",
            date = "2026-09-21",
            exercises = listOf(
                ExerciseRecord("卧推", id = "e1", plannedExerciseId = "plan-active"),
                ExerciseRecord("手动加练", id = "e2", plannedExerciseId = null),
                ExerciseRecord("旧计划动作", id = "e3", plannedExerciseId = "plan-deleted"),
            ),
        )

        val extra = unplannedExercisesForDay(session, planDay)

        assertEquals(listOf("e2", "e3"), extra.map { it.id })
        assertEquals(listOf("e1", "e2", "e3"), unplannedExercisesForDay(session, null).map { it.id })
    }

    @Test
    fun syncPlannedExerciseFromRecordUpdatesTargetWithoutChangingIdOrOtherDays() {
        val muscle = MuscleSelection("chest", "胸大肌")
        val plan = TrainingPlan(
            days = (1..7).map { weekday ->
                when (weekday) {
                    1 -> TrainingPlanDay(
                        weekday = 1,
                        exercises = listOf(
                            PlannedExercise(id = "p1", name = "卧推", data = 60.0, unit = "kg", count = 10, sets = 3),
                            PlannedExercise(id = "p2", name = "飞鸟", data = 15.0, unit = "kg", count = 12, sets = 3),
                        ),
                    )
                    3 -> TrainingPlanDay(
                        weekday = 3,
                        exercises = listOf(PlannedExercise(id = "p3", name = "深蹲", data = 100.0, unit = "kg", count = 5, sets = 5)),
                    )
                    else -> TrainingPlanDay(weekday = weekday)
                }
            },
        )
        val updatedRecord = ExerciseRecord(
            name = "上斜卧推",
            id = "actual-1",
            data = 65.0,
            unit = "kg",
            count = 8,
            sets = 4,
            note = "递增重量",
            muscles = listOf(muscle),
            plannedExerciseId = "p1",
        )

        assertFalse(matchesPlannedExerciseValues(plan.days.first().exercises.first(), updatedRecord))
        val synced = syncPlannedExerciseFromRecord(plan, weekday = 1, plannedExerciseId = "p1", record = updatedRecord)
        val syncedFirst = synced.days.first { it.weekday == 1 }.exercises.first()
        val untouchedSecond = synced.days.first { it.weekday == 1 }.exercises[1]
        val untouchedWed = synced.days.first { it.weekday == 3 }.exercises.single()

        assertEquals("p1", syncedFirst.id)
        assertTrue(matchesPlannedExerciseValues(syncedFirst, updatedRecord))
        assertEquals("飞鸟", untouchedSecond.name)
        assertEquals("深蹲", untouchedWed.name)
    }

    @Test
    fun swapPlanDaysExchangesExercisesAndRestDayWithoutDataLoss() {
        val plan = TrainingPlan(
            days = (1..7).map { weekday ->
                when (weekday) {
                    2 -> TrainingPlanDay(
                        weekday = 2,
                        restDay = false,
                        exercises = listOf(PlannedExercise(id = "tue-1", name = "引体向上")),
                    )
                    4 -> TrainingPlanDay(
                        weekday = 4,
                        restDay = true,
                        exercises = listOf(PlannedExercise(id = "thu-1", name = "硬拉")),
                    )
                    else -> TrainingPlanDay(weekday = weekday)
                }
            },
        )

        val swapped = swapPlanDays(plan, firstWeekday = 2, secondWeekday = 4)
        val day2 = swapped.days.first { it.weekday == 2 }
        val day4 = swapped.days.first { it.weekday == 4 }

        assertTrue(day2.restDay)
        assertEquals(listOf("硬拉"), day2.exercises.map { it.name })
        assertFalse(day4.restDay)
        assertEquals(listOf("引体向上"), day4.exercises.map { it.name })
        assertEquals(plan, swapPlanDays(plan, firstWeekday = 2, secondWeekday = 2))
    }

    @Test
    fun clearPlanDayRemovesOnlyTargetDayExercises() {
        val plan = TrainingPlan(
            days = (1..7).map { weekday ->
                when (weekday) {
                    1 -> TrainingPlanDay(
                        weekday = 1,
                        restDay = true,
                        exercises = listOf(PlannedExercise(id = "mon-1", name = "卧推")),
                    )
                    2 -> TrainingPlanDay(
                        weekday = 2,
                        exercises = listOf(PlannedExercise(id = "tue-1", name = "深蹲")),
                    )
                    else -> TrainingPlanDay(weekday = weekday)
                }
            },
        )

        val cleared = clearPlanDay(plan, weekday = 1)
        val day1 = cleared.days.first { it.weekday == 1 }
        val day2 = cleared.days.first { it.weekday == 2 }

        assertTrue(day1.exercises.isEmpty())
        assertTrue(day1.restDay)
        assertEquals(listOf("深蹲"), day2.exercises.map { it.name })
    }

    @Test
    fun legacyPlanJsonWithoutTitlesOrOverridesDecodesCleanly() {
        val raw = """{"name":"旧计划","days":[{"weekday":1,"restDay":false,"exercises":[{"id":"p1","name":"卧推"}]}]}"""
        val decoded = AppJson.json.decodeFromString<TrainingPlan>(raw)

        assertTrue(decoded.dayOverrides.isEmpty())
        assertEquals("", decoded.days.single().title)
    }

    @Test
    fun dayOverrideSwitchesEffectivePlanDayWithoutMutatingWeeklyTemplate() {
        val date = LocalDate.parse("2026-09-24") // Thursday (weekday 4)
        val plan = TrainingPlan(
            days = (1..7).map { weekday ->
                when (weekday) {
                    3 -> TrainingPlanDay(weekday = 3, title = "腿部日", exercises = listOf(PlannedExercise(id = "wed-1", name = "深蹲")))
                    4 -> TrainingPlanDay(weekday = 4, restDay = true)
                    else -> TrainingPlanDay(weekday = weekday)
                }
            },
        )

        assertEquals(4, effectivePlanWeekday(plan, date))
        val overridden = setPlanDayOverride(plan, date, targetWeekday = 3)
        assertEquals(3, effectivePlanWeekday(overridden, date))
        assertEquals("腿部日", effectivePlanDay(overridden, date)?.title)
        assertEquals("深蹲", effectivePlanDay(overridden, date)?.exercises?.single()?.name)
        assertTrue(overridden.days.first { it.weekday == 4 }.restDay)

        val restored = setPlanDayOverride(overridden, date, targetWeekday = null)
        assertEquals(4, effectivePlanWeekday(restored, date))
        assertTrue(restored.dayOverrides.isEmpty())
    }

    @Test
    fun planDayTitleAndMuscleSummaryFormatAndTransferOnSwap() {
        val chest = MuscleSelection("chest", "胸大肌")
        val triceps = MuscleSelection("triceps", "肱三头肌")
        val frontDelt = MuscleSelection("delts", "三角肌前束")
        val abs = MuscleSelection("abs", "腹直肌")
        val plan = TrainingPlan(
            days = (1..7).map { weekday ->
                if (weekday == 1) {
                    TrainingPlanDay(
                        weekday = 1,
                        exercises = listOf(
                            PlannedExercise(id = "p1", name = "卧推", muscles = listOf(chest, triceps, frontDelt)),
                            PlannedExercise(id = "p2", name = "卷腹", muscles = listOf(abs, chest)),
                        ),
                    )
                } else {
                    TrainingPlanDay(weekday = weekday)
                }
            },
        )

        assertEquals("胸大肌、肱三头肌、三角肌前束等", planDayMuscleSummary(plan.days.first()))
        val titled = setPlanDayTitle(plan, weekday = 1, title = "  推日（胸肩三头） ")
        assertEquals("推日（胸肩三头）", titled.days.first { it.weekday == 1 }.title)

        val swapped = swapPlanDays(titled, firstWeekday = 1, secondWeekday = 5)
        assertEquals("", swapped.days.first { it.weekday == 1 }.title)
        assertEquals("推日（胸肩三头）", swapped.days.first { it.weekday == 5 }.title)
    }

    @Test
    fun latestExerciseBeforeDateAndFatigueMusclesRespectDateAndSuppression() {
        val chest = MuscleSelection("chest", "胸大肌")
        val sessions = listOf(
            SessionRecord(
                id = "s1",
                date = "2026-09-18",
                exercises = listOf(ExerciseRecord("卧推", data = 60.0, unit = "kg", count = 10, sets = 3, muscles = listOf(chest))),
            ),
            SessionRecord(
                id = "s2",
                date = "2026-09-20",
                exercises = listOf(ExerciseRecord("卧推", data = 62.5, unit = "kg", count = 8, sets = 4, muscles = listOf(chest))),
            ),
            SessionRecord(
                id = "s3",
                date = "2026-09-21",
                exercises = listOf(ExerciseRecord("卧推", data = 65.0, unit = "kg", count = 8, sets = 4, muscles = listOf(chest))),
            ),
        )
        val latest = latestExerciseBeforeDate(sessions, "卧推", beforeDate = "2026-09-21")
        assertEquals(62.5, latest?.data)

        val allActions = buildActions(sessions.filter { it.date < "2026-09-21" })
        val plannedWithoutMuscles = PlannedExercise(id = "p1", name = "卧推")
        assertEquals(
            listOf("胸大肌"),
            plannedExerciseFatigueMuscles(plannedWithoutMuscles, allActions, emptySet(), LocalDate.parse("2026-09-21")),
        )
        assertTrue(
            plannedExerciseFatigueMuscles(plannedWithoutMuscles, allActions, setOf("卧推"), LocalDate.parse("2026-09-21")).isEmpty(),
        )
        assertTrue(
            plannedExerciseFatigueMuscles(plannedWithoutMuscles, allActions, emptySet(), LocalDate.parse("2026-09-23")).isEmpty(),
        )
    }

    @Test
    fun detectsCompletingLastPlannedExerciseIncludingOverridesAndPreventsRepeatTrigger() {
        val date = LocalDate.parse("2026-09-21") // Monday
        val plan = TrainingPlan(
            days = (1..7).map { weekday ->
                when (weekday) {
                    1 -> TrainingPlanDay(
                        weekday = 1,
                        exercises = listOf(
                            PlannedExercise(id = "p1", name = "卧推"),
                            PlannedExercise(id = "p2", name = "飞鸟"),
                        ),
                    )
                    3 -> TrainingPlanDay(
                        weekday = 3,
                        exercises = listOf(PlannedExercise(id = "wed-1", name = "深蹲")),
                    )
                    else -> TrainingPlanDay(weekday = weekday)
                }
            },
        )

        val emptySession = SessionRecord(id = "s1", date = "2026-09-21", exercises = emptyList())
        assertFalse(isCompletingLastPlannedExercise(plan, emptySession, date, "p1"))
        assertFalse(isCompletingLastPlannedExercise(plan, emptySession, date, "unknown"))

        val afterFirst = emptySession.copy(exercises = listOf(ExerciseRecord("卧推", plannedExerciseId = "p1")))
        assertTrue(isCompletingLastPlannedExercise(plan, afterFirst, date, "p2"))

        val alreadyAllDone = afterFirst.copy(
            exercises = afterFirst.exercises + ExerciseRecord("飞鸟", plannedExerciseId = "p2"),
        )
        assertFalse(isCompletingLastPlannedExercise(plan, alreadyAllDone, date, "p2"))

        val overriddenPlan = setPlanDayOverride(plan, date, targetWeekday = 3)
        assertTrue(isCompletingLastPlannedExercise(overriddenPlan, emptySession, date, "wed-1"))
        assertFalse(isCompletingLastPlannedExercise(null, emptySession, date, "p1"))
    }
}
