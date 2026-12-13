package com.gymstatistics

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.gymstatistics.data.WorkoutMode
import com.gymstatistics.ui.GymDesignTheme
import com.gymstatistics.ui.WorkoutEntryDialog
import java.time.LocalDate

class WorkoutRecordActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = (application as GymStatisticsApplication).gymViewModel
        val date = LocalDate.ofEpochDay(intent.getLongExtra(RECORD_DATE, LocalDate.now().toEpochDay()))
        setContent {
            GymDesignTheme {
                WorkoutEntryDialog(
                    model,
                    date,
                    showDateShortcut = true,
                    showPlannedQuickBar = model.workoutMode == WorkoutMode.PLAN,
                    onSaved = { name -> Toast.makeText(applicationContext, "已记录 $name", Toast.LENGTH_SHORT).show() },
                    onDismiss = { finishAndRemoveTask() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        WorkoutOverlay.onActivityStarted(this)
    }

    override fun onStop() {
        super.onStop()
        WorkoutOverlay.onActivityStopped(this)
    }

    companion object {
        internal const val RECORD_DATE = "record_date"
    }
}
