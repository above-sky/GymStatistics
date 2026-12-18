package com.gymstatistics

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gymstatistics.data.WorkoutMode
import com.gymstatistics.ui.ExitTrainingConfirmDialog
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
                var showExitConfirm by remember { mutableStateOf(false) }
                if (showExitConfirm) {
                    ExitTrainingConfirmDialog(
                        onConfirmExit = {
                            showExitConfirm = false
                            WorkoutOverlay.stop(applicationContext)
                            Toast.makeText(applicationContext, "已退出训练模式", Toast.LENGTH_SHORT).show()
                            finishAndRemoveTask()
                        },
                        onContinueTraining = {
                            showExitConfirm = false
                            finishAndRemoveTask()
                        },
                    )
                } else {
                    WorkoutEntryDialog(
                        model,
                        date,
                        showDateShortcut = true,
                        showPlannedQuickBar = model.workoutMode == WorkoutMode.PLAN,
                        onSaved = { name -> Toast.makeText(applicationContext, "已记录 $name", Toast.LENGTH_SHORT).show() },
                        onLastPlanCompleted = {
                            if (model.confirmExitTrainingOnPlanComplete) {
                                showExitConfirm = true
                            } else {
                                WorkoutOverlay.stop(applicationContext)
                                Toast.makeText(applicationContext, "已完成当天全部计划，已退出训练模式", Toast.LENGTH_SHORT).show()
                                finishAndRemoveTask()
                            }
                        },
                        onDismiss = { finishAndRemoveTask() },
                    )
                }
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
