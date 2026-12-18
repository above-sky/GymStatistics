package com.gymstatistics.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutPreferencesTest {

    @Test
    fun parsesAndSerializesWorkoutModeWithManualDefault() {
        assertEquals(WorkoutMode.MANUAL, parseWorkoutMode(null))
        assertEquals(WorkoutMode.MANUAL, parseWorkoutMode(""))
        assertEquals(WorkoutMode.MANUAL, parseWorkoutMode("unknown"))
        assertEquals(WorkoutMode.MANUAL, parseWorkoutMode("manual"))
        assertEquals(WorkoutMode.PLAN, parseWorkoutMode("plan"))
        assertEquals(WorkoutMode.PLAN, parseWorkoutMode("  PLAN  "))

        assertEquals("MANUAL", serializeWorkoutMode(WorkoutMode.MANUAL))
        assertEquals("PLAN", serializeWorkoutMode(WorkoutMode.PLAN))
    }

    @Test
    fun parsesAndSerializesLastUsedUnitWithKgDefaultAndBlankDistinction() {
        assertEquals(DEFAULT_WORKOUT_UNIT, parseStoredWorkoutUnit(null, hasStoredValue = false))
        assertEquals(DEFAULT_WORKOUT_UNIT, parseStoredWorkoutUnit("", hasStoredValue = false))
        assertEquals("", parseStoredWorkoutUnit("", hasStoredValue = true))
        assertEquals("", parseStoredWorkoutUnit("   ", hasStoredValue = true))
        assertEquals("lbs", parseStoredWorkoutUnit("  lbs ", hasStoredValue = true))
        assertEquals("磅", parseStoredWorkoutUnit("磅", hasStoredValue = true))

        assertEquals("kg", serializeWorkoutUnit(" kg "))
        assertEquals("", serializeWorkoutUnit("   "))
    }

    @Test
    fun parsesConfirmExitTrainingPreferenceWithTrueDefault() {
        assertEquals(true, DEFAULT_CONFIRM_EXIT_TRAINING_ON_PLAN_COMPLETE)
        assertEquals(true, parseConfirmExitTraining(stored = false, hasStoredValue = false))
        assertEquals(true, parseConfirmExitTraining(stored = true, hasStoredValue = true))
        assertEquals(false, parseConfirmExitTraining(stored = false, hasStoredValue = true))
    }
}
