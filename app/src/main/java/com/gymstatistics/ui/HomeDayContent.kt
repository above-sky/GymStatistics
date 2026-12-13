package com.gymstatistics.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.gymstatistics.data.ExerciseRecord
import com.gymstatistics.data.PlannedExercise
import com.gymstatistics.data.SessionRecord
import com.gymstatistics.data.TrainingPlan
import com.gymstatistics.data.TrainingPlanDay
import com.gymstatistics.data.WorkoutMode
import com.gymstatistics.data.buildActions
import com.gymstatistics.data.completedPlanExerciseIds
import com.gymstatistics.data.displayOrderForManualMode
import com.gymstatistics.data.effectivePlanDay
import com.gymstatistics.data.effectivePlanWeekday
import com.gymstatistics.data.latestExerciseBeforeDate
import com.gymstatistics.data.matchesPlannedExerciseValues
import com.gymstatistics.data.planDayIndex
import com.gymstatistics.data.planDayMuscleSummary
import com.gymstatistics.data.plannedExerciseFatigueMuscles
import com.gymstatistics.data.unplannedExercisesForDay
import java.time.LocalDate

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun WorkoutDayContent(
    date: LocalDate,
    sessions: List<SessionRecord>,
    modifier: Modifier = Modifier,
    onEdit: (ExerciseRecord) -> Unit,
    onDelete: (String) -> Unit,
    onOpenAction: (String) -> Unit,
    onReorder: (String, Int) -> Unit,
) {
    val session = sessions.firstOrNull { it.date == date.toString() }
    val dayExercises = displayOrderForManualMode(session?.exercises.orEmpty())
    val listState = rememberLazyListState()
    var activeDraggedId by remember(date) { mutableStateOf<String?>(null) }
    val fallbackRowHeightPx = with(LocalDensity.current) { 72.dp.toPx() }
    if (dayExercises.isEmpty()) {
        GymEmptyState(
            icon = Icons.Rounded.FitnessCenter,
            title = "这一天没有训练记录",
            subtitle = "点击下方“记录动作”记下今天的训练",
            modifier = modifier,
        )
    } else {
        Column(modifier = modifier) {
            session?.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(note, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.outline, fontSize = 13.sp)
            }
            val duplicateKeys = dayExercises
                .groupingBy { it.id.ifEmpty { it.name } }
                .eachCount()
                .filterValues { it > 1 }
                .keys
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                itemsIndexed(dayExercises, key = { index, exercise ->
                    val base = exercise.id.ifEmpty { exercise.name }
                    if (base in duplicateKeys) "$base#$index" else base
                }) { _, ex ->
                    ActionItemCard(
                        exercise = ex,
                        modifier = if (ex.id == activeDraggedId) Modifier else Modifier.animateItem(),
                        onEdit = { onEdit(ex) },
                        onDelete = { onDelete(ex.id) },
                        onOpenAction = { onOpenAction(ex.name) },
                        onMove = if (ex.plannedExerciseId == null) {
                            { direction ->
                                val currentIndex = dayExercises.indexOfFirst { it.id == ex.id }
                                val targetIndex = currentIndex + direction
                                val manualCount = dayExercises.count { it.plannedExerciseId == null }
                                if (currentIndex < 0 || targetIndex !in 0 until manualCount) {
                                    0f
                                } else {
                                    val movedDistance = listState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.index == targetIndex }?.size?.toFloat()
                                        ?: fallbackRowHeightPx
                                    onReorder(ex.id, direction)
                                    movedDistance
                                }
                            }
                        } else {
                            null
                        },
                        onDraggingChanged = { dragging ->
                            activeDraggedId = if (dragging) ex.id else null
                        },
                    )
                }
            }
        }
    }
}

internal fun trainedDateKeys(sessions: List<SessionRecord>): Set<String> =
    sessions.asSequence()
        .filter { session -> session.date.isNotBlank() && session.exercises.any { it.name.isNotBlank() } }
        .map { it.date }
        .toSet()

internal fun formatDayTrainingSubtitle(exercises: List<ExerciseRecord>): String {
    if (exercises.isEmpty()) return "0 个动作"
    val totalSets = exercises.sumOf { (it.sets ?: 1).coerceAtLeast(0) }
    return "${exercises.size} 个动作 · $totalSets 组"
}

internal fun planProgressFraction(total: Int, completed: Int): Float =
    if (total <= 0) 0f else (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)

@Composable
internal fun DayModeContent(
    mode: WorkoutMode,
    onModeChange: (WorkoutMode) -> Unit,
    date: LocalDate,
    sessions: List<SessionRecord>,
    plan: TrainingPlan?,
    modifier: Modifier = Modifier,
    suppressedFatigue: Set<String> = emptySet(),
    onEdit: (ExerciseRecord) -> Unit,
    onDelete: (String) -> Unit,
    onOpenAction: (String) -> Unit,
    onReorderManual: (String, Int) -> Unit,
    onCompletePlan: (String) -> Unit,
    onCompletePlanWithEdit: (PlannedExercise) -> Unit = {},
    onCancelComplete: (String) -> Unit,
    onSetPlanDayOverride: (String, Int?) -> Unit = { _, _ -> },
    onOpenPlan: () -> Unit = {},
) {
    Column(modifier) {
        val exercises = sessions.firstOrNull { it.date == date.toString() }?.exercises.orEmpty()
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("当天训练", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(formatDayTrainingSubtitle(exercises), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { onModeChange(if (mode == WorkoutMode.MANUAL) WorkoutMode.PLAN else WorkoutMode.MANUAL) }) {
                Text(if (mode == WorkoutMode.MANUAL) "手动模式" else "计划模式", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (mode == WorkoutMode.MANUAL) {
            WorkoutDayContent(
                date = date,
                sessions = sessions,
                modifier = Modifier.fillMaxWidth().weight(1f),
                onEdit = onEdit,
                onDelete = onDelete,
                onOpenAction = onOpenAction,
                onReorder = onReorderManual,
            )
        } else {
            PlannedDayContent(
                date = date,
                sessions = sessions,
                plan = plan,
                suppressedFatigue = suppressedFatigue,
                modifier = Modifier.fillMaxWidth().weight(1f),
                onComplete = onCompletePlan,
                onCompleteWithEdit = onCompletePlanWithEdit,
                onCancelComplete = onCancelComplete,
                onEdit = onEdit,
                onDelete = onDelete,
                onOpenAction = onOpenAction,
                onSetPlanDayOverride = { target -> onSetPlanDayOverride(date.toString(), target) },
                onOpenPlan = onOpenPlan,
            )
        }
    }
}

@Composable
private fun PlannedDayContent(
    date: LocalDate,
    sessions: List<SessionRecord>,
    plan: TrainingPlan?,
    suppressedFatigue: Set<String>,
    modifier: Modifier = Modifier,
    onComplete: (String) -> Unit,
    onCompleteWithEdit: (PlannedExercise) -> Unit,
    onCancelComplete: (String) -> Unit,
    onEdit: (ExerciseRecord) -> Unit,
    onDelete: (String) -> Unit,
    onOpenAction: (String) -> Unit,
    onSetPlanDayOverride: (Int?) -> Unit,
    onOpenPlan: () -> Unit = {},
) {
    val dateKey = date.toString()
    val daySession = sessions.firstOrNull { it.date == dateKey }
    val defaultWeekday = planDayIndex(date)
    val effectiveWeekday = effectivePlanWeekday(plan, date)
    val isOverridden = effectiveWeekday != defaultWeekday
    val day = effectivePlanDay(plan, date)
    val completed = completedPlanExerciseIds(daySession)
    val linkedRecordsByPlanId = daySession?.exercises
        ?.mapNotNull { record -> record.plannedExerciseId?.let { it to record } }
        ?.toMap()
        .orEmpty()
    val pendingExercises = day?.exercises?.filterNot { it.id in completed }.orEmpty()
    val completedExercises = day?.exercises?.filter { it.id in completed }.orEmpty()
    val extraExercises = unplannedExercisesForDay(daySession, day)
    val allActions = remember(sessions) { buildActions(sessions) }
    val hasOtherConfiguredDays = remember(plan, effectiveWeekday) {
        plan?.days?.any { it.weekday != effectiveWeekday && it.exercises.isNotEmpty() } == true
    }
    var completedExpanded by remember(date) { mutableStateOf(false) }
    var overrideRestDay by remember(date, effectiveWeekday) { mutableStateOf(false) }
    var showOverrideDialog by remember(date) { mutableStateOf(false) }

    if (day == null || (day.exercises.isEmpty() && !day.restDay)) {
        if (extraExercises.isEmpty()) {
            Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                GymEmptyState(
                    icon = Icons.Rounded.CalendarMonth,
                    title = "这一天还没有训练计划",
                    subtitle = "在训练计划页安排好每周动作后，即可按计划一键打卡",
                    actionLabel = "去编辑训练计划",
                    onAction = onOpenPlan,
                    modifier = Modifier.weight(1f),
                )
                if (hasOtherConfiguredDays) {
                    TextButton(
                        onClick = { showOverrideDialog = true },
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        Text("套用其他天计划")
                    }
                }
            }
        } else {
            LazyColumn(modifier = modifier) {
                item(key = "no-plan-banner") {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = gymCardColors(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Text("这一天还没有训练计划", fontWeight = FontWeight.SemiBold)
                            Text(
                                "以下是当天已记录的计划外动作",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                if (hasOtherConfiguredDays) {
                                    TextButton(onClick = { showOverrideDialog = true }) { Text("套用其他天计划") }
                                }
                                TextButton(onClick = onOpenPlan) { Text("去编辑训练计划") }
                            }
                        }
                    }
                }
                item(key = "extra-header") {
                    ExtraExercisesHeader(extraExercises.size)
                }
                itemsIndexed(extraExercises, key = { index, ex -> "extra-${ex.id}#$index" }) { _, ex ->
                    ActionItemCard(
                        exercise = ex,
                        onEdit = { onEdit(ex) },
                        onDelete = { onDelete(ex.id) },
                        onOpenAction = { onOpenAction(ex.name) },
                    )
                }
            }
        }
        if (showOverrideDialog && plan != null) {
            PlanDayOverrideDialog(
                defaultWeekday = defaultWeekday,
                currentWeekday = effectiveWeekday,
                days = plan.days,
                onDismiss = { showOverrideDialog = false },
                onSelect = { target ->
                    onSetPlanDayOverride(target)
                    showOverrideDialog = false
                },
            )
        }
        return
    }

    val restDayActive = day.restDay && !overrideRestDay && completedExercises.isEmpty()
    val themePart = day.title.takeIf { it.isNotBlank() }?.let { "，$it" }.orEmpty()
    Column(modifier = modifier) {
        val totalPlanned = day.exercises.size
        val completedCount = completedExercises.size
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                when {
                    isOverridden && restDayActive -> "临时套用${planWeekdayLabel(day.weekday)}$themePart（休息日）"
                    isOverridden -> "临时套用${planWeekdayLabel(day.weekday)}$themePart"
                    restDayActive -> "${planWeekdayLabel(day.weekday)}$themePart（休息日）"
                    day.restDay -> "${planWeekdayLabel(day.weekday)}$themePart（休息日 / 临时开练）"
                    else -> "${planWeekdayLabel(day.weekday)}$themePart（计划动作）"
                },
                color = if (isOverridden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            if (plan != null) {
                TextButton(onClick = { showOverrideDialog = true }) {
                    Text(if (isOverridden) "切换 / 恢复" else "切换计划日", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (!restDayActive && totalPlanned > 0) {
                Text(
                    "已完成 $completedCount / $totalPlanned",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (!restDayActive && totalPlanned > 0) {
            val progress by animateFloatAsState(
                targetValue = planProgressFraction(totalPlanned, completedCount),
                animationSpec = tween(260),
                label = "plan-progress",
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                strokeCap = StrokeCap.Round,
            )
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            if (restDayActive) {
                item(key = "rest-day-card") {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = gymCardColors(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Icon(
                                    Icons.Rounded.SelfImprovement,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(14.dp).size(28.dp),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "今天是休息日",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "充分恢复有助于肌肉生长与状态提升，也可以点击下方按钮记录额外训练",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (day.exercises.isNotEmpty()) {
                                Spacer(Modifier.height(14.dp))
                                OutlinedButton(
                                    onClick = { overrideRestDay = true },
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text("按保留的计划临时开练（${day.exercises.size} 个动作）")
                                }
                            }
                            if (hasOtherConfiguredDays) {
                                TextButton(onClick = { showOverrideDialog = true }) {
                                    Text("套用其他天计划")
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(pendingExercises, key = { index, exercise -> "pending-${exercise.id}#$index" }) { _, exercise ->
                    val lastRecord = remember(sessions, exercise.name, dateKey) {
                        latestExerciseBeforeDate(sessions, exercise.name, dateKey)
                    }
                    val fatigueMuscles = remember(allActions, exercise, suppressedFatigue, date) {
                        plannedExerciseFatigueMuscles(exercise, allActions, suppressedFatigue, date)
                    }
                    PlannedExerciseCard(
                        exercise = exercise,
                        completed = false,
                        lastRecord = lastRecord,
                        fatigueMuscles = fatigueMuscles,
                        onComplete = { onComplete(exercise.id) },
                        onCompleteWithEdit = { onCompleteWithEdit(exercise) },
                        onOpenAction = { onOpenAction(exercise.name) },
                        onCancelComplete = { onCancelComplete(exercise.id) },
                    )
                }
                if (completedExercises.isNotEmpty()) {
                    item(key = "completed-plan-group") {
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = gymCardColors(),
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { completedExpanded = !completedExpanded }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("已完成动作", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${completedExercises.size} 个动作已收起",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.outline,
                                        )
                                    }
                                    Icon(
                                        if (completedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                        contentDescription = if (completedExpanded) "收起已完成动作" else "展开已完成动作",
                                    )
                                }
                                AnimatedVisibility(
                                    visible = completedExpanded,
                                    enter = expandVertically(),
                                    exit = shrinkVertically(),
                                ) {
                                    Column {
                                        completedExercises.forEach { exercise ->
                                            val linked = linkedRecordsByPlanId[exercise.id]
                                            PlannedExerciseCard(
                                                exercise = exercise,
                                                completed = true,
                                                actualRecord = linked,
                                                onComplete = { onComplete(exercise.id) },
                                                onEditActual = { linked?.let(onEdit) },
                                                onOpenAction = { onOpenAction(linked?.name ?: exercise.name) },
                                                onCancelComplete = { onCancelComplete(exercise.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (extraExercises.isNotEmpty()) {
                item(key = "extra-exercises-header") {
                    ExtraExercisesHeader(extraExercises.size)
                }
                itemsIndexed(extraExercises, key = { index, ex -> "extra-${ex.id}#$index" }) { _, ex ->
                    ActionItemCard(
                        exercise = ex,
                        onEdit = { onEdit(ex) },
                        onDelete = { onDelete(ex.id) },
                        onOpenAction = { onOpenAction(ex.name) },
                    )
                }
            }
        }
    }

    if (showOverrideDialog && plan != null) {
        PlanDayOverrideDialog(
            defaultWeekday = defaultWeekday,
            currentWeekday = effectiveWeekday,
            days = plan.days,
            onDismiss = { showOverrideDialog = false },
            onSelect = { target ->
                onSetPlanDayOverride(target)
                showOverrideDialog = false
            },
        )
    }
}

@Composable
private fun PlanDayOverrideDialog(
    defaultWeekday: Int,
    currentWeekday: Int,
    days: List<TrainingPlanDay>,
    onDismiss: () -> Unit,
    onSelect: (Int?) -> Unit,
) {
    var selected by remember(currentWeekday) { mutableStateOf(currentWeekday) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切换当天使用的计划") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "仅临时套用于当前选中日期，不会改动你的每周计划模板。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                (1..7).forEach { weekday ->
                    val targetDay = days.firstOrNull { it.weekday == weekday } ?: TrainingPlanDay(weekday)
                    val isDefault = weekday == defaultWeekday
                    val themeOrMuscles = targetDay.title.ifBlank { planDayMuscleSummary(targetDay, maxCount = 2) }
                    val statusText = when {
                        targetDay.restDay -> "休息日"
                        targetDay.exercises.isEmpty() -> "0 个动作"
                        themeOrMuscles.isNotBlank() -> "${targetDay.exercises.size} 个动作，${themeOrMuscles}"
                        else -> "${targetDay.exercises.size} 个动作"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = weekday }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == weekday, onClick = { selected = weekday })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (isDefault) "${planWeekdayLabel(weekday)}（当天默认）" else planWeekdayLabel(weekday),
                                fontWeight = FontWeight.Medium,
                            )
                            Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(if (selected == defaultWeekday) null else selected) }) {
                Text("确认切换")
            }
        },
        dismissButton = {
            Row {
                if (currentWeekday != defaultWeekday) {
                    TextButton(onClick = { onSelect(null) }) { Text("恢复默认") }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@Composable
private fun ExtraExercisesHeader(count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "计划外记录（$count）",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlannedExerciseCard(
    exercise: PlannedExercise,
    completed: Boolean,
    actualRecord: ExerciseRecord? = null,
    lastRecord: ExerciseRecord? = null,
    fatigueMuscles: List<String> = emptyList(),
    onComplete: () -> Unit,
    onCompleteWithEdit: () -> Unit = {},
    onEditActual: () -> Unit = {},
    onOpenAction: () -> Unit = {},
    onCancelComplete: () -> Unit,
) {
    var showMenu by remember(exercise.id, completed) { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clickable(enabled = !completed || actualRecord != null) {
                if (completed) onEditActual() else onCompleteWithEdit()
            },
        shape = RoundedCornerShape(16.dp),
        colors = gymCardColors(),
    ) {
        if (completed) {
            val actualSummary = actualRecord?.let { exerciseLine(it) }.orEmpty().ifBlank { exerciseLine(exercise) }
            val adjusted = actualRecord != null && !matchesPlannedExerciseValues(exercise, actualRecord)
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            actualRecord?.name ?: exercise.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium,
                        )
                        if (adjusted) {
                            Text(
                                "已微调",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                    if (actualSummary.isNotBlank()) {
                        Text(
                            actualSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text("已完成", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                TextButton(onClick = onCancelComplete) { Text("取消完成") }
            }
        } else {
            val lastSummary = lastRecord?.let { exerciseLine(it) }.orEmpty()
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(exercise.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        exerciseLine(exercise),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (lastSummary.isNotBlank()) {
                        Text(
                            "上次：$lastSummary",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (fatigueMuscles.isNotEmpty()) {
                        Text(
                            "疲劳提醒：${fatigueMuscles.joinToString("、")}近 3 天内已训练",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    exercise.note.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Text(
                        "点击卡片可微调数值后记录",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Button(onClick = onComplete) { Text("完成并记录") }
                Box {
                    IconButton(onClick = { showMenu = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "计划动作操作")
                    }
                    DropdownMenu(showMenu, { showMenu = false }) {
                        DropdownMenuItem(text = { Text("微调后记录") }, onClick = { showMenu = false; onCompleteWithEdit() })
                        DropdownMenuItem(text = { Text("在动作库中查看") }, onClick = { showMenu = false; onOpenAction() })
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkoutModeSwitch(
    selected: WorkoutMode,
    onSelected: (WorkoutMode) -> Unit,
    horizontalPadding: Dp = 16.dp,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(Modifier.fillMaxWidth().padding(4.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val segmentWidth = maxWidth / 2
                val selectedX by animateDpAsState(
                    targetValue = if (selected == WorkoutMode.MANUAL) 0.dp else segmentWidth,
                    animationSpec = tween(220),
                    label = "workout-mode-slider",
                )
                Box(
                    modifier = Modifier
                        .offset(x = selectedX)
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    TextButton(onClick = { onSelected(WorkoutMode.MANUAL) }, modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Text("手动模式", color = if (selected == WorkoutMode.MANUAL) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { onSelected(WorkoutMode.PLAN) }, modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Text("计划模式", color = if (selected == WorkoutMode.PLAN) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Modifier.reorderHandle(
    onMove: (Int) -> Float,
    onDragOffsetChanged: (Float) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
): Modifier {
    val thresholdPx = with(LocalDensity.current) { 32.dp.toPx() }
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnDragOffsetChanged by rememberUpdatedState(onDragOffsetChanged)
    val currentOnDraggingChanged by rememberUpdatedState(onDraggingChanged)
    return pointerInput(Unit) {
        var accumulated = 0f
        var dragOffset = 0f
        detectDragGesturesAfterLongPress(
            onDragStart = {
                accumulated = 0f
                dragOffset = 0f
                currentOnDragOffsetChanged(0f)
                currentOnDraggingChanged(true)
            },
            onDragEnd = {
                currentOnDraggingChanged(false)
                accumulated = 0f
            },
            onDragCancel = {
                currentOnDraggingChanged(false)
                accumulated = 0f
            },
            onDrag = { change, amount ->
                change.consume()
                dragOffset += amount.y
                accumulated += amount.y
                currentOnDragOffsetChanged(dragOffset)
                if (accumulated >= thresholdPx) {
                    val movedDistance = currentOnMove(1)
                    dragOffset -= movedDistance
                    currentOnDragOffsetChanged(dragOffset)
                    accumulated -= thresholdPx
                } else if (accumulated <= -thresholdPx) {
                    val movedDistance = currentOnMove(-1)
                    dragOffset += movedDistance
                    currentOnDragOffsetChanged(dragOffset)
                    accumulated += thresholdPx
                }
            },
        )
    }
}

@Composable
internal fun DragHandle(
    onMove: (Int) -> Float,
    onDragOffsetChanged: (Float) -> Unit = {},
    onDraggingChanged: (Boolean) -> Unit = {},
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .reorderHandle(onMove, onDragOffsetChanged, onDraggingChanged)
            .semantics { contentDescription = "拖动排序" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun ActionItemCard(
    exercise: ExerciseRecord,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenAction: () -> Unit,
    onMove: ((Int) -> Float)? = null,
    onDraggingChanged: (Boolean) -> Unit = {},
) {
    var showActions by remember { mutableStateOf(false) }
    var isDragging by remember(exercise.id) { mutableStateOf(false) }
    var dragOffset by remember(exercise.id) { mutableFloatStateOf(0f) }
    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.04f else 1f,
        animationSpec = tween(140),
        label = "action-drag-scale",
    )
    val elevation by animateFloatAsState(
        targetValue = if (isDragging) 12f else 0f,
        animationSpec = tween(140),
        label = "action-drag-elevation",
    )
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 2.dp)
            .clickable(onClick = onEdit)
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = if (isDragging) dragOffset else 0f
                shadowElevation = elevation
            },
        shape = RoundedCornerShape(if (isDragging) 16.dp else 12.dp),
        colors = if (isDragging) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f))
        } else {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        },
    ) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Icon(Icons.Rounded.FitnessCenter, null, Modifier.padding(9.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(exercise.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    if (exercise.plannedExerciseId != null) {
                        Text(
                            "计划",
                            modifier = Modifier.padding(start = 8.dp),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                        )
                    }
                }
                val summary = exerciseLine(exercise)
                if (summary.isNotBlank()) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (exercise.muscles.isNotEmpty()) {
                    Text(
                        exercise.muscles.joinToString("、") { it.name },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                exercise.note.takeIf { it.isNotBlank() }?.let { note ->
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
            Box {
                IconButton(onClick = { showActions = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.MoreVert, "动作操作")
                }
                DropdownMenu(showActions, { showActions = false }) {
                    DropdownMenuItem(text = { Text("编辑") }, onClick = { showActions = false; onEdit() })
                    DropdownMenuItem(text = { Text("在动作库中查看") }, onClick = { showActions = false; onOpenAction() })
                    DropdownMenuItem(text = { Text("删除") }, onClick = { showActions = false; onDelete() })
                }
            }
            onMove?.let {
                DragHandle(
                    onMove = it,
                    onDragOffsetChanged = { dragOffset = it },
                    onDraggingChanged = {
                        isDragging = it
                        onDraggingChanged(it)
                    },
                )
            }
        }
    }
}
