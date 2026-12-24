import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";

const read = (path) => fs.readFileSync(new URL(`../${path}`, import.meta.url), "utf8");
const gymAppFile = read("app/src/main/java/com/gymstatistics/ui/GymApp.kt");
const homeDayUiFile = read("app/src/main/java/com/gymstatistics/ui/HomeDayContent.kt");
const trainingPlanUiFile = read("app/src/main/java/com/gymstatistics/ui/TrainingPlanScreen.kt");
const workoutEntryDialogsFile = read("app/src/main/java/com/gymstatistics/ui/WorkoutEntryDialogs.kt");
const gymAppSource = [
  gymAppFile,
  homeDayUiFile,
  read("app/src/main/java/com/gymstatistics/ui/DateNavigationBar.kt"),
  trainingPlanUiFile,
  read("app/src/main/java/com/gymstatistics/ui/SettingsSyncScreen.kt"),
  workoutEntryDialogsFile,
  read("app/src/main/java/com/gymstatistics/ui/HistoryScreen.kt"),
].join("\n");
const workoutPrefsSource = read("app/src/main/java/com/gymstatistics/data/WorkoutPreferences.kt");
const workoutRecordActivitySource = read("app/src/main/java/com/gymstatistics/WorkoutRecordActivity.kt");
const viewModelSource = read("app/src/main/java/com/gymstatistics/GymViewModel.kt");
const serverSource = read("app/src/main/java/com/gymstatistics/server/LanSyncServer.kt");
const backupCodecSource = read("app/src/main/java/com/gymstatistics/data/BackupCodec.kt");
const modelsSource = read("app/src/main/java/com/gymstatistics/data/Models.kt");
const planSource = fs.existsSync(new URL("../app/src/main/java/com/gymstatistics/data/TrainingPlan.kt", import.meta.url))
  ? read("app/src/main/java/com/gymstatistics/data/TrainingPlan.kt")
  : "";
const buildSource = read("app/build.gradle.kts");
const readmeSource = read("README.md");

test("training plan models preserve optional compatibility fields", () => {
  assert.match(modelsSource, /val plannedExerciseId: String\? = null/);
  assert.match(modelsSource, /val trainingPlan: TrainingPlan\? = null/);
  assert.match(modelsSource, /data class SyncPayload[\s\S]*val trainingPlan: TrainingPlan\? = null/);
  assert.match(modelsSource, /data class ImportRequest[\s\S]*val trainingPlan: TrainingPlan\? = null/);
});

test("main UI exposes a training plan entry and mode switch", () => {
  assert.match(gymAppSource, /训练计划/);
  assert.match(gymAppSource, /手动模式/);
  assert.match(gymAppSource, /计划模式/);
});

test("plan UI supports history actions, planned completion and source labels", () => {
  assert.match(gymAppSource, /从历史动作选择/);
  assert.match(gymAppSource, /完成并记录/);
  assert.match(gymAppSource, /计划/);
  assert.match(gymAppSource, /plannedExerciseId/);
});

test("main screen switches modes without changing the selected date", () => {
  assert.match(gymAppSource, /WorkoutMode/);
  assert.match(gymAppSource, /WorkoutModeSwitch/);
  assert.match(workoutPrefsSource, /else -> WorkoutMode\.MANUAL/);
  assert.match(gymAppSource, /viewModel\.workoutMode/);
});

test("manual action cards mark plan-generated records", () => {
  assert.match(gymAppSource, /plannedExerciseId/);
  assert.match(gymAppSource, /计划/);
});

test("manual mode keeps plan-generated actions at the end during reordering", () => {
  assert.match(planSource, /fun displayOrderForManualMode\(exercises: List<ExerciseRecord>\)/);
  assert.match(planSource, /fun reorderManualExercises\(exercises: List<ExerciseRecord>, exerciseId: String, direction: Int\)/);
  assert.match(viewModelSource, /fun reorderExercises\(date: String, exerciseId: String, direction: Int\)/);
  assert.match(viewModelSource, /reorderManualExercises\(session\.exercises, exerciseId, direction\)/);
  assert.match(gymAppSource, /displayOrderForManualMode\(session\?\.exercises\.orEmpty\(\)\)/);
});

test("training plan and manual action rows expose long-press drag handles", () => {
  assert.match(gymAppSource, /detectDragGesturesAfterLongPress/);
  assert.match(gymAppSource, /拖动排序/);
  assert.match(gymAppSource, /reorderHandle\(/);
});

test("drag sorting follows the pointer while reordered rows animate", () => {
  assert.match(gymAppSource, /onDragOffsetChanged/);
  assert.match(gymAppSource, /translationY = if \(isDragging\) dragOffset else (?:0f|placementOffset\.value)/);
  assert.match(gymAppSource, /dragOffset -= movedDistance/);
  assert.match(gymAppSource, /dragOffset \+= movedDistance/);
  assert.doesNotMatch(gymAppSource, /animatedDragOffset/);
  assert.match(gymAppSource, /rememberUpdatedState\(onMove\)/);
  assert.match(gymAppSource, /pointerInput\(Unit\)/);
  assert.match(gymAppSource, /key\(exercise\.id\)\s*\{\s*PlanDayExerciseRow\(/);
  assert.doesNotMatch(gymAppSource, /targetState = exercise,/);
  assert.match(gymAppSource, /activeDraggedId/);
  assert.match(gymAppSource, /animateFloatAsState/);
  assert.match(gymAppSource, /\.animateItem\(\)/);
  assert.match(gymAppSource, /placementOffset\.animateTo\(0f/);
});

test("dragged plan and manual actions use opaque rounded card backgrounds", () => {
  const planRow = trainingPlanUiFile.split("private fun PlanDayExerciseRow(")[1].split("private class PlannedExerciseDraft")[0];
  const manualCard = homeDayUiFile.split("private fun ActionItemCard(")[1];
  assert.match(planRow, /val dragBackground = if \(isDragging\) MaterialTheme\.colorScheme\.surfaceContainerHigh\.copy\(alpha = 1f\) else Color\.Transparent/);
  assert.match(planRow, /shape = RoundedCornerShape\(16\.dp\)/);
  assert.match(planRow, /\.background\(dragBackground\)/);
  assert.match(manualCard, /CardDefaults\.cardColors\(containerColor = MaterialTheme\.colorScheme\.surfaceContainerHigh\.copy\(alpha = 1f\)\)/);
});

test("plan action row keeps drag, edit and delete but no move arrows", () => {
  const planRow = trainingPlanUiFile.split("private fun PlanDayExerciseRow(")[1].split("private class PlannedExerciseDraft")[0];
  assert.match(planRow, /DragHandle\(/);
  assert.match(planRow, /Text\("编辑计划动作"\)/);
  assert.match(planRow, /Text\("删除计划动作"\)/);
  assert.doesNotMatch(planRow, /contentDescription = "(?:上移|下移)"/);
});

test("mode switch calculates the selected background inside the same padded track", () => {
  assert.match(gymAppSource, /Box\(Modifier\.fillMaxWidth\(\)\.padding\(4\.dp\)\)/);
  assert.match(gymAppSource, /val segmentWidth = maxWidth \/ 2/);
  assert.match(gymAppSource, /\.offset\(x = selectedX\)[\s\S]*\.width\(segmentWidth\)/);
  assert.match(gymAppSource, /\.height\(56\.dp\)/);
  assert.match(gymAppSource, /\.fillMaxHeight\(\)/);
});

test("history action selection opens a searchable full-screen history-style page", () => {
  assert.match(gymAppSource, /HistoryActionPickerPage/);
  assert.match(gymAppSource, /搜索动作或肌群/);
  assert.match(gymAppSource, /DialogProperties\(usePlatformDefaultWidth = false\)/);
  assert.match(gymAppSource, /actionMatchesQuery\(it\.name, searchQuery, it\.muscles\)/);
});

test("plan completion and manual association use the ViewModel persistence path", () => {
  assert.match(viewModelSource, /fun completePlannedExercise\(date: String, plannedExerciseId: String\)/);
  assert.match(viewModelSource, /fun associateExerciseWithPlan\(date: String, exerciseId: String, plannedExerciseId: String\)/);
  assert.match(viewModelSource, /exerciseRecordForPlan\(planned, UUID\.randomUUID\(\)\.toString\(\)\)/);
  assert.match(viewModelSource, /plannedExerciseId = updated\.plannedExerciseId \?: it\.plannedExerciseId/);
});

test("completed plan actions can be cancelled and become pending again", () => {
  assert.match(gymAppSource, /取消完成/);
  assert.match(gymAppSource, /onCancelComplete/);
  assert.match(viewModelSource, /fun cancelPlannedExercise\(date: String, plannedExerciseId: String\)/);
  assert.match(viewModelSource, /filterNot \{ it\.plannedExerciseId == plannedExerciseId \}/);
});

test("completed plan actions collapse into a separate expandable group below pending actions", () => {
  assert.match(gymAppSource, /val pendingExercises = day\?\.exercises\?\.filterNot \{ it\.id in completed \}/);
  assert.match(gymAppSource, /val completedExercises = day\?\.exercises\?\.filter \{ it\.id in completed \}/);
  assert.match(gymAppSource, /已完成动作/);
  assert.match(gymAppSource, /AnimatedVisibility\(\s*visible = completedExpanded/);
  assert.match(gymAppSource, /completedExercises\.forEach/);
});

test("new workout and plan action drafts default to the remembered unit", () => {
  assert.match(gymAppSource, /private class ExerciseDraft[\s\S]*initial\?\.unit \?\: defaultUnit/);
  assert.match(gymAppSource, /private class PlannedExerciseDraft[\s\S]*initial\?\.unit \?\: defaultUnit/);
  assert.match(workoutPrefsSource, /DEFAULT_WORKOUT_UNIT = "kg"/);
});

test("workout and training plan editors expose default unit choices without 磅", () => {
  assert.match(trainingPlanUiFile, /PlannedExerciseEditorDialog[\s\S]*draft\.unit = ""/);
  assert.match(trainingPlanUiFile, /PlannedExerciseEditorDialog[\s\S]*draft\.unit = "kg"/);
  assert.match(trainingPlanUiFile, /PlannedExerciseEditorDialog[\s\S]*draft\.unit = "lbs"/);
  assert.doesNotMatch(trainingPlanUiFile, /GymUnitFilterChip\("磅"/);

  assert.match(workoutEntryDialogsFile, /GymUnitFilterChip\("无单位"[\s\S]*draft\.unit = ""/);
  assert.match(workoutEntryDialogsFile, /GymUnitFilterChip\("kg"[\s\S]*draft\.unit = "kg"/);
  assert.match(workoutEntryDialogsFile, /GymUnitFilterChip\("lbs"[\s\S]*draft\.unit = "lbs"/);
  assert.doesNotMatch(workoutEntryDialogsFile, /GymUnitFilterChip\("磅"/);
});

test("LAN sync includes plan data and keeps date imports session-scoped", () => {
  assert.match(backupCodecSource, /trainingPlan = data\.trainingPlan/);
  assert.match(serverSource, /importHandler\(bundle, mode, req\.overwriteDuplicates\)/);
  assert.match(viewModelSource, /mode is ImportMode\.ALL && trainingPlan != null/);
});

test("plan mode supports adjust-before-complete, sync to plan, extra records, rest day, swap and clear", () => {
  assert.match(planSource, /fun unplannedExercisesForDay\(/);
  assert.match(planSource, /fun syncPlannedExerciseFromRecord\(/);
  assert.match(planSource, /fun swapPlanDays\(/);
  assert.match(planSource, /fun clearPlanDay\(/);

  assert.match(viewModelSource, /fun completePlannedExerciseWithRecord\(/);
  assert.match(viewModelSource, /fun swapTrainingPlanDays\(/);
  assert.match(viewModelSource, /fun clearTrainingPlanDay\(/);
  assert.match(viewModelSource, /syncToPlan: Boolean = false/);

  assert.match(workoutEntryDialogsFile, /completingPlannedExercise: PlannedExercise\? = null/);
  assert.match(workoutEntryDialogsFile, /同步更新到周计划/);
  assert.match(homeDayUiFile, /今天是休息日/);
  assert.match(homeDayUiFile, /按保留的计划临时开练/);
  assert.match(homeDayUiFile, /计划外记录/);
  assert.match(homeDayUiFile, /onCompletePlanWithEdit/);

  assert.match(trainingPlanUiFile, /planDayIndex\(LocalDate\.now\(\)\)/);
  assert.match(trainingPlanUiFile, /互换到…/);
  assert.match(trainingPlanUiFile, /清空当天/);
  assert.match(trainingPlanUiFile, /private fun SwapPlanDayDialog\(/);
});

test("plan mode supports per-date override, overlay quick bar, day themes, last record, and fatigue reference", () => {
  assert.match(planSource, /val dayOverrides: Map<String, Int> = emptyMap\(\)/);
  assert.match(planSource, /val title: String = ""/);
  assert.match(planSource, /fun effectivePlanDay\(/);
  assert.match(planSource, /fun setPlanDayOverride\(/);
  assert.match(planSource, /fun setPlanDayTitle\(/);
  assert.match(planSource, /fun latestExerciseBeforeDate\(/);
  assert.match(planSource, /fun plannedExerciseFatigueMuscles\(/);

  assert.match(viewModelSource, /fun setPlanDayOverride\(/);
  assert.match(viewModelSource, /fun setPlanDayTitle\(/);
  assert.match(homeDayUiFile, /private fun PlanDayOverrideDialog\(/);
  assert.match(homeDayUiFile, /切换计划日/);
  assert.match(homeDayUiFile, /上次：/);
  assert.match(homeDayUiFile, /疲劳提醒：/);

  assert.match(workoutEntryDialogsFile, /showPlannedQuickBar: Boolean = false/);
  assert.match(workoutEntryDialogsFile, /今日待完成计划/);
  assert.match(workoutRecordActivitySource, /showPlannedQuickBar = model\.workoutMode == WorkoutMode\.PLAN/);

  assert.match(trainingPlanUiFile, /private fun PlanDayTitleDialog\(/);
  assert.match(trainingPlanUiFile, /设置主题/);
});

test("completing last planned exercise in plan mode exits or prompts to exit training mode", () => {
  assert.match(planSource, /fun isCompletingLastPlannedExercise\(/);
  assert.match(workoutPrefsSource, /DEFAULT_CONFIRM_EXIT_TRAINING_ON_PLAN_COMPLETE = true/);
  assert.match(workoutPrefsSource, /fun getConfirmExitTrainingOnPlanComplete\(\): Boolean/);
  assert.match(viewModelSource, /val confirmExitTrainingOnPlanComplete: Boolean/);
  assert.match(viewModelSource, /fun setConfirmExitTrainingOnPlanComplete\(confirm: Boolean\)/);
  assert.match(workoutEntryDialogsFile, /internal fun ExitTrainingConfirmDialog\(/);
  assert.match(workoutEntryDialogsFile, /onLastPlanCompleted/);
  assert.match(gymAppFile, /ExitTrainingConfirmDialog\(/);
  assert.match(gymAppFile, /handleLastPlanCompleted\(\)/);
  assert.match(workoutRecordActivitySource, /ExitTrainingConfirmDialog\(/);
  assert.match(workoutRecordActivitySource, /onLastPlanCompleted = \{/);
  assert.match(gymAppSource, /计划完成后退出前询问/);
});

test("release metadata and README are bumped for the current release", () => {
  assert.match(buildSource, /versionCode = 96/);
  assert.match(buildSource, /versionName = "1\.6\.9"/);
  assert.match(readmeSource, /GymStatistics 1\.6\.9\.apk/);
});
