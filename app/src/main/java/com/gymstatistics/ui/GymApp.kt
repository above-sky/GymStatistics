package com.gymstatistics.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RestaurantMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymstatistics.GymViewModel
import com.gymstatistics.WorkoutOverlay
import com.gymstatistics.data.ExerciseRecord
import com.gymstatistics.data.WorkoutMode
import com.gymstatistics.data.isCompletingLastPlannedExercise
import kotlinx.coroutines.launch
import java.time.LocalDate

internal const val MIN_SWIPE_DISTANCE = 100f
internal const val MIN_FLING_VELOCITY = 1000f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GymApp(viewModel: GymViewModel) {
    val workoutData = viewModel.workoutData
    val loaded = viewModel.loaded
    val message = viewModel.message
    val workoutMode = viewModel.workoutMode
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var navigation by rememberSaveable(stateSaver = AppNavigationStateSaver) {
        mutableStateOf(AppNavigationState())
    }
    var bodyEntryDate by rememberSaveable(stateSaver = LocalDateSaver) {
        mutableStateOf(LocalDate.now())
    }
    var bodyEntryKey by rememberSaveable { mutableStateOf(0) }
    val screen = navigation.screen
    var weekNavigation by rememberSaveable(stateSaver = WeekNavigationSaver) {
        mutableStateOf(WeekNavigation(LocalDate.now()))
    }
    val selectedDate = weekNavigation.selectedDate
    val currentSelectedDate by rememberUpdatedState(selectedDate)
    var showCalendar by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var editingExerciseId by remember { mutableStateOf<String?>(null) }
    var prefillExercise by remember { mutableStateOf<ExerciseRecord?>(null) }
    var completingPlannedExercise by remember { mutableStateOf<com.gymstatistics.data.PlannedExercise?>(null) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var showExitTrainingConfirm by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragDirection by remember { mutableStateOf(0) }
    var lastDragDirection by remember { mutableStateOf(0) }
    var isSettling by remember { mutableStateOf(false) }
    val settleOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) {
            WorkoutOverlay.start(context)
        } else {
            Toast.makeText(context, "授予悬浮窗权限后才能开始训练", Toast.LENGTH_SHORT).show()
        }
    }
    val openRecord = {
        editingExerciseId = null
        prefillExercise = null
        completingPlannedExercise = null
        showAdd = true
    }
    fun handleLastPlanCompleted() {
        if (workoutMode != WorkoutMode.PLAN || !WorkoutOverlay.isTraining) return
        if (viewModel.confirmExitTrainingOnPlanComplete) {
            showExitTrainingConfirm = true
        } else {
            WorkoutOverlay.stop(context)
            viewModel.showMessage("已完成当天全部计划，已退出训练模式")
        }
    }
    fun completePlanOnDate(targetDate: LocalDate, plannedId: String) {
        val targetDateKey = targetDate.toString()
        val daySession = workoutData.sessions.firstOrNull { it.date == targetDateKey }
        val isLast = isCompletingLastPlannedExercise(workoutData.trainingPlan, daySession, targetDate, plannedId)
        viewModel.completePlannedExercise(targetDateKey, plannedId)
        if (isLast) handleLastPlanCompleted()
    }
    SideEffect { WorkoutOverlay.recordDate = selectedDate }

    GymDesignTheme {
        Scaffold(
            bottomBar = {
                if (navigation.showBottomNavigation) {
                    MainBottomNavigation(
                        selectedTab = navigation.selectedTab,
                        isTraining = WorkoutOverlay.isTraining,
                        onSelect = { navigation = navigation.selectTab(it) },
                        onToggleTraining = {
                            if (WorkoutOverlay.isTraining) {
                                WorkoutOverlay.stop(context)
                            } else if (Settings.canDrawOverlays(context)) {
                                WorkoutOverlay.start(context)
                            } else {
                                val permissionIntent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                                try {
                                    overlayPermission.launch(permissionIntent)
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, "请在系统设置中允许悬浮窗权限", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { navigationPadding ->
            AnimatedContent(
                targetState = screen,
                modifier = Modifier.padding(navigationPadding).consumeWindowInsets(navigationPadding),
                transitionSpec = {
                    // forward: new screen slides in from the right; backward: from the left (like a back navigation)
                    if (targetState.ordinal >= initialState.ordinal) {
                        (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it } + fadeOut())
                    } else {
                        (slideInHorizontally { -it } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut())
                    }
                },
                label = "screen",
            ) { scr ->
                when (scr) {
                    Screen.MAIN -> {
                        val dateKey = selectedDate.toString()
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = {
                                        Text(
                                            "GymStatistics",
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    actions = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { navigation = navigation.open(Screen.NUTRITION) }) {
                                                Icon(Icons.Rounded.RestaurantMenu, contentDescription = "营养库")
                                            }
                                            IconButton(
                                                onClick = { navigation = navigation.open(Screen.FOOD) },
                                                modifier = Modifier.semantics { contentDescription = "AI食物分析相机" },
                                            ) {
                                                Icon(
                                                    Icons.Rounded.PhotoCamera,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                            IconButton(onClick = { navigation = navigation.open(Screen.SETTINGS) }) {
                                                Icon(Icons.Filled.Settings, contentDescription = "设置")
                                            }
                                        }
                                    },
                                )
                            },
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                        ) { padding ->
                            Column(
                                modifier = Modifier
                                    .padding(padding)
                                    .fillMaxSize()
                            ) {
                                DatePickerHeader(
                                    selectedDate = selectedDate,
                                    visibleWeekStart = weekNavigation.visibleWeekStart,
                                    onOpenCalendar = { showCalendar = true },
                                )
                                val trainedDates = remember(workoutData.sessions) { trainedDateKeys(workoutData.sessions) }
                                WeekDayBar(
                                    selectedDate = selectedDate,
                                    visibleWeekStart = weekNavigation.visibleWeekStart,
                                    revision = weekNavigation.revision,
                                    trainedDates = trainedDates,
                                    onSelect = { weekNavigation = weekNavigation.select(it) },
                                    onPage = { revision, direction ->
                                        weekNavigation = weekNavigation.pageIfRevision(revision, direction)
                                    },
                                )
                                BodyDaySummary(workoutData.bodyData, selectedDate, loaded) {
                                    bodyEntryDate = selectedDate
                                    bodyEntryKey++
                                    navigation = navigation.open(Screen.BODY_EDITOR)
                                }
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .weight(1f)
                                        .pointerInput(Unit) {
                                            val velocityTracker = VelocityTracker()
                                            detectHorizontalDragGestures(
                                                onDragStart = {
                                                    dragOffset = 0f
                                                    dragDirection = 0
                                                    lastDragDirection = 0
                                                    velocityTracker.resetTracking()
                                                },
                                                onDragEnd = {
                                                    val direction = dragDirection
                                                    val signedDistance = -dragOffset * direction
                                                    val signedVelocity = -velocityTracker.calculateVelocity().x * direction
                                                    val isMovingBack = direction == 0 ||
                                                        lastDragDirection == direction ||
                                                        signedVelocity < -MIN_FLING_VELOCITY
                                                    val commit = !isMovingBack &&
                                                        (signedDistance >= MIN_SWIPE_DISTANCE || signedVelocity >= MIN_FLING_VELOCITY)
                                                    val target = if (commit) -direction * size.width.toFloat() else 0f
                                                    velocityTracker.resetTracking()
                                                    scope.launch {
                                                        isSettling = true
                                                        settleOffset.snapTo(dragOffset)
                                                        settleOffset.animateTo(target, tween(220))
                                                        if (commit) weekNavigation = weekNavigation.select(currentSelectedDate.plusDays(direction.toLong()))
                                                        dragOffset = 0f
                                                        dragDirection = 0
                                                        settleOffset.snapTo(0f)
                                                        isSettling = false
                                                    }
                                                },
                                                onDragCancel = {
                                                    velocityTracker.resetTracking()
                                                    scope.launch {
                                                        isSettling = true
                                                        settleOffset.snapTo(dragOffset)
                                                        settleOffset.animateTo(0f, tween(220))
                                                        dragOffset = 0f
                                                        dragDirection = 0
                                                        settleOffset.snapTo(0f)
                                                        isSettling = false
                                                    }
                                                },
                                            ) { change, amount ->
                                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                if (dragDirection == 0 && amount != 0f) {
                                                    dragDirection = if (amount < 0f) 1 else -1
                                                }
                                                if (amount != 0f) lastDragDirection = if (amount < 0f) -1 else 1
                                                dragOffset = (dragOffset + amount).coerceIn(-size.width.toFloat(), size.width.toFloat())
                                            }
                                        },
                                ) {
                                    val pageWidth = with(LocalDensity.current) { maxWidth.toPx() }
                                    val contentOffset = if (isSettling) settleOffset.value else dragOffset
                                    Box(Modifier.fillMaxSize()) {
                                        if (dragDirection != 0) {
                                            DayModeContent(
                                                mode = workoutMode,
                                                onModeChange = viewModel::setWorkoutMode,
                                                date = selectedDate.plusDays(dragDirection.toLong()),
                                                sessions = workoutData.sessions,
                                                plan = workoutData.trainingPlan,
                                                suppressedFatigue = workoutData.suppressedFatigue,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer { translationX = contentOffset + pageWidth * dragDirection },
                                                onEdit = { ex -> editingExerciseId = ex.id; prefillExercise = ex; completingPlannedExercise = null; showAdd = true },
                                                onDelete = { confirmDeleteId = it },
                                                onOpenAction = { name -> navigation = navigation.selectHistoryAction(name) },
                                                onReorderManual = { id, direction -> viewModel.reorderExercises(selectedDate.plusDays(dragDirection.toLong()).toString(), id, direction) },
                                                onCompletePlan = { id -> completePlanOnDate(selectedDate.plusDays(dragDirection.toLong()), id) },
                                                onCompletePlanWithEdit = { planned -> editingExerciseId = null; prefillExercise = null; completingPlannedExercise = planned; showAdd = true },
                                                onCancelComplete = { id -> viewModel.cancelPlannedExercise(selectedDate.plusDays(dragDirection.toLong()).toString(), id) },
                                                onSetPlanDayOverride = viewModel::setPlanDayOverride,
                                                onOpenPlan = { navigation = navigation.selectTab(MainTab.PLAN) },
                                            )
                                        }
                                        DayModeContent(
                                            mode = workoutMode,
                                            onModeChange = viewModel::setWorkoutMode,
                                            date = selectedDate,
                                            sessions = workoutData.sessions,
                                            plan = workoutData.trainingPlan,
                                            suppressedFatigue = workoutData.suppressedFatigue,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer { translationX = contentOffset },
                                            onEdit = { ex -> editingExerciseId = ex.id; prefillExercise = ex; completingPlannedExercise = null; showAdd = true },
                                            onDelete = { confirmDeleteId = it },
                                            onOpenAction = { name -> navigation = navigation.selectHistoryAction(name) },
                                            onReorderManual = { id, direction -> viewModel.reorderExercises(dateKey, id, direction) },
                                            onCompletePlan = { id -> completePlanOnDate(selectedDate, id) },
                                            onCompletePlanWithEdit = { planned -> editingExerciseId = null; prefillExercise = null; completingPlannedExercise = planned; showAdd = true },
                                            onCancelComplete = { id -> viewModel.cancelPlannedExercise(dateKey, id) },
                                            onSetPlanDayOverride = viewModel::setPlanDayOverride,
                                            onOpenPlan = { navigation = navigation.selectTab(MainTab.PLAN) },
                                        )
                                    }
                                }
                                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                                    FilledTonalButton(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        onClick = openRecord,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("记录动作", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        if (showCalendar) {
                            MonthCalendarDialog(
                                initial = selectedDate,
                                onDismiss = { showCalendar = false },
                                onSelect = { weekNavigation = weekNavigation.select(it); showCalendar = false },
                            )
                        }
                        if (showAdd) {
                            WorkoutEntryDialog(
                                viewModel = viewModel,
                                defaultDate = selectedDate,
                                initial = prefillExercise,
                                editingExerciseId = editingExerciseId,
                                completingPlannedExercise = completingPlannedExercise,
                                onLastPlanCompleted = {
                                    showAdd = false
                                    editingExerciseId = null
                                    prefillExercise = null
                                    completingPlannedExercise = null
                                    handleLastPlanCompleted()
                                },
                                onDismiss = { showAdd = false; editingExerciseId = null; prefillExercise = null; completingPlannedExercise = null },
                            )
                        }
                        if (showExitTrainingConfirm) {
                            ExitTrainingConfirmDialog(
                                onConfirmExit = {
                                    showExitTrainingConfirm = false
                                    WorkoutOverlay.stop(context)
                                    viewModel.showMessage("已退出训练模式")
                                },
                                onContinueTraining = { showExitTrainingConfirm = false },
                            )
                        }
                        if (confirmDeleteId != null) {
                            AlertDialog(
                                onDismissRequest = { confirmDeleteId = null },
                                title = { Text("删除动作") },
                                text = { Text("确定删除这条动作记录吗?") },
                                confirmButton = { TextButton(onClick = { viewModel.deleteExercise(dateKey, confirmDeleteId!!); confirmDeleteId = null }) { Text("删除") } },
                                dismissButton = { TextButton(onClick = { confirmDeleteId = null }) { Text("取消") } },
                            )
                        }
                    }

                    Screen.STATS -> StatisticsScreen(
                        data = workoutData,
                        requestedAction = navigation.historyAction,
                        onOpenDate = { date ->
                            weekNavigation = weekNavigation.select(date)
                            viewModel.setWorkoutMode(WorkoutMode.MANUAL)
                            navigation = navigation.selectTab(MainTab.HOME)
                        },
                        onBack = { navigation = navigation.back() },
                        onOpenBody = { navigation = navigation.open(Screen.BODY) },
                    )

                    Screen.HISTORY -> HistoryScreen(
                        data = workoutData,
                        selectedName = navigation.historyAction,
                        onSelectedNameChange = { navigation = navigation.selectHistoryAction(it) },
                        onOpenStatistics = { name -> navigation = navigation.selectHistoryAction(name).open(Screen.STATS) },
                        onSetFatigueSuppressed = { name, sup -> viewModel.setFatigueSuppressed(name, sup) },
                        onEditMuscles = { name, muscles -> viewModel.updateMusclesForAction(name, muscles) },
                        onRenameOrMergeAction = viewModel::renameOrMergeAction,
                        onBack = { navigation = navigation.back() },
                        onPickFill = { name, record ->
                            prefillExercise = ExerciseRecord(name = name, data = record.data, unit = record.unit, count = record.count, sets = record.sets, muscles = record.muscles)
                            editingExerciseId = null
                            navigation = navigation.selectTab(MainTab.HOME)
                            showAdd = true
                        },
                    )

                    Screen.PLAN -> TrainingPlanPage(viewModel = viewModel, onBack = { navigation = navigation.back() })

                    Screen.SETTINGS -> SettingsPage(
                        viewModel = viewModel,
                        snackbarHostState = snackbarHostState,
                        selectedWorkoutMode = workoutMode,
                        onWorkoutModeChange = viewModel::setWorkoutMode,
                        onBack = { navigation = navigation.back() },
                        onSync = { navigation = navigation.open(Screen.SYNC) },
                    )

                    Screen.SYNC -> SyncPage(viewModel = viewModel, onBack = { navigation = navigation.back() })

                    Screen.FOOD -> FoodAnalysisScreen(viewModel = viewModel, onBack = { navigation = navigation.back() })
                    Screen.NUTRITION -> NutritionLibraryScreen(onBack = { navigation = navigation.back() })
                    Screen.BODY, Screen.BODY_EDITOR -> {
                        if (loaded) {
                            if (scr == Screen.BODY) BodyMeasurementsScreen(
                                model = viewModel,
                                onEdit = { date ->
                                    bodyEntryDate = date
                                    bodyEntryKey++
                                    navigation = navigation.open(Screen.BODY_EDITOR)
                                },
                                onBack = { navigation = navigation.back() },
                            ) else key(bodyEntryKey) {
                                BodyMeasurementEditorScreen(
                                    model = viewModel,
                                    initialDate = bodyEntryDate,
                                    onBack = { navigation = navigation.back() },
                                    onSaved = { navigation = navigation.back() },
                                )
                            }
                        } else {
                            BackHandler { navigation = navigation.back() }
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("正在读取身体数据…")
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
}

@Composable
private fun MainBottomNavigation(
    selectedTab: MainTab,
    isTraining: Boolean,
    onSelect: (MainTab) -> Unit,
    onToggleTraining: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box {
        NavigationBar(
            modifier = Modifier.padding(top = 12.dp),
            containerColor = colors.surface,
            tonalElevation = 0.dp,
        ) {
            MainTab.entries.forEach { tab ->
                if (tab == MainTab.STATS) Spacer(Modifier.weight(1f))
                NavigationBarItem(
                    colors = NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent, selectedIconColor = colors.primary, selectedTextColor = colors.primary),
                    selected = selectedTab == tab,
                    onClick = { onSelect(tab) },
                    icon = {
                        Icon(
                            imageVector = when (tab) {
                                MainTab.HOME -> Icons.Rounded.Home
                                MainTab.PLAN -> Icons.Rounded.CalendarMonth
                                MainTab.STATS -> Icons.Rounded.BarChart
                                MainTab.LIBRARY -> Icons.Rounded.FitnessCenter
                            },
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                    alwaysShowLabel = true,
                )
            }
        }
        Column(
            modifier = Modifier.align(Alignment.TopCenter)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                    onClick = onToggleTraining,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                color = if (isTraining) colors.primaryContainer else colors.primary,
                contentColor = if (isTraining) colors.onPrimaryContainer else colors.onPrimary,
                shadowElevation = 6.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (isTraining) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null)
                }
            }
            Text(if (isTraining) "结束" else "开始", style = MaterialTheme.typography.labelSmall, color = colors.primary)
        }
    }
}
