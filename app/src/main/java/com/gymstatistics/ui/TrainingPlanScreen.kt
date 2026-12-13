package com.gymstatistics.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.gymstatistics.GymViewModel
import com.gymstatistics.data.PlannedExercise
import com.gymstatistics.data.SessionRecord
import com.gymstatistics.data.TrainingPlan
import com.gymstatistics.data.TrainingPlanDay
import com.gymstatistics.data.buildActions
import com.gymstatistics.data.latestExerciseForName
import com.gymstatistics.data.planDayIndex
import com.gymstatistics.data.planDayMuscleSummary
import java.time.LocalDate
import java.util.UUID

internal fun planWeekdayLabel(weekday: Int): String =
    listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日").getOrElse(weekday) { "星期$weekday" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrainingPlanPage(viewModel: GymViewModel, onBack: () -> Unit) {
    val workoutData = viewModel.workoutData
    val plan = workoutData.trainingPlan ?: TrainingPlan()
    val todayWeekday = remember { planDayIndex(LocalDate.now()) }
    var editing by remember { mutableStateOf<Pair<Int, PlannedExercise?>?>(null) }
    var historyPickerDay by remember { mutableStateOf<Int?>(null) }
    var copyingFromDay by remember { mutableStateOf<Int?>(null) }
    var swappingFromDay by remember { mutableStateOf<Int?>(null) }
    var editingTitleDay by remember { mutableStateOf<TrainingPlanDay?>(null) }
    var confirmClearDay by remember { mutableStateOf<TrainingPlanDay?>(null) }
    var expandedWeekday by rememberSaveable { mutableStateOf(todayWeekday) }
    var editingExisting by remember { mutableStateOf(false) }

    BackHandler { onBack() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("训练计划", fontWeight = FontWeight.Bold) },
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize().padding(horizontal = 20.dp)) {
            item {
                Text(
                    "每周循环，周一至周日；在首页计划模式中逐项完成并记录。",
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = 13.sp,
                )
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("一周安排", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${plan.days.count { !it.restDay && it.exercises.isNotEmpty() }} 个训练日",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items((1..7).toList(), key = { it }) { weekday ->
                val day = plan.days.firstOrNull { it.weekday == weekday } ?: TrainingPlanDay(weekday)
                PlanDayEditor(
                    day = day,
                    isToday = weekday == todayWeekday,
                    expanded = expandedWeekday == weekday,
                    onToggle = { expandedWeekday = if (expandedWeekday == weekday) 0 else weekday },
                    onRestDayChange = { viewModel.setPlanRestDay(weekday, it) },
                    onEditTitle = { editingTitleDay = day },
                    onAdd = { editingExisting = false; editing = weekday to null },
                    onAddFromHistory = { historyPickerDay = weekday },
                    onEdit = { editingExisting = true; editing = weekday to it },
                    onDelete = { viewModel.deletePlannedExercise(weekday, it) },
                    onMove = { id, direction -> viewModel.reorderPlannedExercises(weekday, id, direction) },
                    onOpenCopyDialog = { copyingFromDay = weekday },
                    onOpenSwapDialog = { swappingFromDay = weekday },
                    onRequestClearDay = { confirmClearDay = day },
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    editing?.let { (weekday, initial) ->
        PlannedExerciseEditorDialog(
            initial = initial,
            defaultUnit = viewModel.lastWorkoutUnit,
            isEditing = editingExisting,
            onDismiss = { editing = null },
            onConfirm = { exercise ->
                if (!editingExisting) viewModel.addPlannedExercise(weekday, exercise)
                else viewModel.updatePlannedExercise(weekday, exercise)
                editing = null
            },
        )
    }

    historyPickerDay?.let { weekday ->
        HistoryActionPickerPage(
            sessions = workoutData.sessions,
            onDismiss = { historyPickerDay = null },
            onPick = { exercise ->
                editingExisting = false
                editing = weekday to exercise
                historyPickerDay = null
            },
        )
    }

    copyingFromDay?.let { sourceWeekday ->
        CopyPlanDayDialog(
            sourceWeekday = sourceWeekday,
            days = plan.days,
            onDismiss = { copyingFromDay = null },
            onConfirm = { targets ->
                viewModel.copyTrainingPlanDayToWeekdays(sourceWeekday, targets)
                copyingFromDay = null
            },
        )
    }

    swappingFromDay?.let { sourceWeekday ->
        SwapPlanDayDialog(
            sourceWeekday = sourceWeekday,
            days = plan.days,
            onDismiss = { swappingFromDay = null },
            onConfirm = { targetWeekday ->
                viewModel.swapTrainingPlanDays(sourceWeekday, targetWeekday)
                swappingFromDay = null
            },
        )
    }

    editingTitleDay?.let { targetDay ->
        PlanDayTitleDialog(
            day = targetDay,
            onDismiss = { editingTitleDay = null },
            onConfirm = { title ->
                viewModel.setPlanDayTitle(targetDay.weekday, title)
                editingTitleDay = null
            },
        )
    }

    confirmClearDay?.let { dayToClear ->
        AlertDialog(
            onDismissRequest = { confirmClearDay = null },
            title = { Text("清空${planWeekdayLabel(dayToClear.weekday)}计划") },
            text = { Text("确定清空${planWeekdayLabel(dayToClear.weekday)}的全部 ${dayToClear.exercises.size} 个计划动作吗？已记录的历史训练不会受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearTrainingPlanDay(dayToClear.weekday)
                        confirmClearDay = null
                    },
                ) {
                    Text("确认清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDay = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PlanDayEditor(
    day: TrainingPlanDay,
    isToday: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRestDayChange: (Boolean) -> Unit,
    onEditTitle: () -> Unit,
    onAdd: () -> Unit,
    onAddFromHistory: () -> Unit,
    onEdit: (PlannedExercise) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onOpenCopyDialog: () -> Unit,
    onOpenSwapDialog: () -> Unit,
    onRequestClearDay: () -> Unit,
) {
    val muscleSummary = remember(day.exercises) { planDayMuscleSummary(day) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = if (expanded) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Text(weekdayLabels[day.weekday - 1], fontWeight = FontWeight.SemiBold) }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(planWeekdayLabel(day.weekday), fontWeight = FontWeight.SemiBold)
                    if (isToday) {
                        Text(
                            "今天",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (day.title.isNotBlank()) {
                        Text(
                            day.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val baseSubtitle = if (day.restDay) "休息日" else "${day.exercises.size} 个动作，${day.exercises.sumOf { (it.sets ?: 1).toLong() }} 组"
                val subtitle = if (!day.restDay && day.title.isBlank() && muscleSummary.isNotBlank()) {
                    "$baseSubtitle，$muscleSummary"
                } else {
                    baseSubtitle
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (expanded) "收起当天计划" else "展开当天计划")
        }
        AnimatedVisibility(expanded, enter = expandVertically(), exit = shrinkVertically()) {
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (day.title.isNotBlank()) "训练主题：${day.title}" else "训练主题：未设置",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = onEditTitle) {
                        Text(if (day.title.isNotBlank()) "修改主题" else "设置主题")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (day.restDay) "动作保留，休息日不执行" else "按下方顺序安排训练",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("休息日", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                    Switch(checked = day.restDay, onCheckedChange = onRestDayChange)
                }
                day.exercises.forEachIndexed { index, exercise ->
                    key(exercise.id) {
                        PlanDayExerciseRow(
                            exercise = exercise,
                            index = index,
                            lastIndex = day.exercises.lastIndex,
                            onMove = onMove,
                            onEdit = onEdit,
                            onDelete = onDelete,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onAdd,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) { Text("添加动作", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(
                        onClick = onAddFromHistory,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) { Text("从历史动作选择", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (day.exercises.isNotEmpty()) {
                        TextButton(onClick = onRequestClearDay) {
                            Text("清空当天", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onOpenSwapDialog) {
                        Text("互换到…")
                    }
                    TextButton(onClick = onOpenCopyDialog) {
                        Text("复制到其他天…")
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun CopyPlanDayDialog(
    sourceWeekday: Int,
    days: List<TrainingPlanDay>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Int>) -> Unit,
) {
    val candidates = remember(sourceWeekday) { (1..7).filter { it != sourceWeekday } }
    var selected by remember(sourceWeekday) { mutableStateOf<Set<Int>>(emptySet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("复制${planWeekdayLabel(sourceWeekday)}计划到") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "可多选目标星期；目标天原有的计划动作将被替换为当前天内容。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                candidates.forEach { target ->
                    val targetDay = days.firstOrNull { it.weekday == target } ?: TrainingPlanDay(target)
                    val checked = target in selected
                    val statusText = when {
                        targetDay.restDay -> "休息日（将被覆盖）"
                        targetDay.exercises.isEmpty() -> "0 个动作"
                        else -> "已有 ${targetDay.exercises.size} 个动作（将被覆盖）"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = if (checked) selected - target else selected + target
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selected = if (isChecked) selected + target else selected - target
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(planWeekdayLabel(target), fontWeight = FontWeight.Medium)
                            Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = { onConfirm(selected) }) {
                Text("确认复制")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun SwapPlanDayDialog(
    sourceWeekday: Int,
    days: List<TrainingPlanDay>,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val candidates = remember(sourceWeekday) { (1..7).filter { it != sourceWeekday } }
    var selectedTarget by remember(sourceWeekday) { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("将${planWeekdayLabel(sourceWeekday)}计划互换到") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "选择目标星期后，两天的动作列表和休息日状态将双向互换，不会丢失原有安排。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                candidates.forEach { target ->
                    val targetDay = days.firstOrNull { it.weekday == target } ?: TrainingPlanDay(target)
                    val selected = selectedTarget == target
                    val statusText = when {
                        targetDay.restDay -> "休息日"
                        targetDay.exercises.isEmpty() -> "0 个动作"
                        else -> "${targetDay.exercises.size} 个动作"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTarget = target }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { selectedTarget = target },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(planWeekdayLabel(target), fontWeight = FontWeight.Medium)
                            Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedTarget != null,
                onClick = { selectedTarget?.let(onConfirm) },
            ) {
                Text("确认互换")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun PlanDayTitleDialog(
    day: TrainingPlanDay,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var titleInput by remember(day.weekday, day.title) { mutableStateOf(day.title) }
    val fieldColors = gymInputFieldColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置${planWeekdayLabel(day.weekday)}训练主题") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "例如：胸肩三头、背部二头、腿部日；留空时将自动摘要当天主要训练肌群。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    colors = fieldColors,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("训练主题(可选)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(titleInput) }) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (day.title.isNotBlank()) {
                    TextButton(onClick = { onConfirm("") }) { Text("清除") }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

@Composable
private fun PlanDayExerciseRow(
    exercise: PlannedExercise,
    index: Int,
    lastIndex: Int,
    onMove: (String, Int) -> Unit,
    onEdit: (PlannedExercise) -> Unit,
    onDelete: (String) -> Unit,
) {
    var showMenu by remember(exercise.id) { mutableStateOf(false) }
    var isDragging by remember(exercise.id) { mutableStateOf(false) }
    var dragOffset by remember(exercise.id) { mutableFloatStateOf(0f) }
    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.04f else 1f,
        animationSpec = tween(140),
        label = "plan-drag-scale",
    )
    val elevation by animateFloatAsState(
        targetValue = if (isDragging) 10f else 0f,
        animationSpec = tween(140),
        label = "plan-drag-elevation",
    )
    val dragBackground = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f) else Color.Transparent
    val defaultRowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }
    var rowHeightPx by remember { mutableFloatStateOf(defaultRowHeightPx) }
    val placementOffset = remember(exercise.id) { Animatable(0f) }
    var previousIndex by remember(exercise.id) { mutableStateOf(index) }
    LaunchedEffect(index) {
        val previousPosition = previousIndex
        previousIndex = index
        if (previousPosition != index && !isDragging) {
            placementOffset.snapTo((previousPosition - index) * rowHeightPx)
            placementOffset.animateTo(0f, animationSpec = tween(180))
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .onSizeChanged { rowHeightPx = it.height.toFloat() }
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = if (isDragging) dragOffset else placementOffset.value
                shadowElevation = elevation
                shape = RoundedCornerShape(16.dp)
                clip = isDragging
            }
            .background(dragBackground),
    ) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Icon(Icons.Rounded.FitnessCenter, null, Modifier.padding(10.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp).clickable { onEdit(exercise) }) {
            Text(exercise.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(exerciseLine(exercise), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, "计划动作操作") }
            DropdownMenu(showMenu, { showMenu = false }) {
                DropdownMenuItem(text = { Text("编辑计划动作") }, onClick = { showMenu = false; onEdit(exercise) })
                DropdownMenuItem(text = { Text("删除计划动作") }, onClick = { showMenu = false; onDelete(exercise.id) })
            }
        }
        DragHandle(
            onMove = { direction ->
                if (index + direction !in 0..lastIndex) 0f else { onMove(exercise.id, direction); rowHeightPx }
            },
            onDragOffsetChanged = { dragOffset = it },
            onDraggingChanged = { isDragging = it },
        )
    }
}

private class PlannedExerciseDraft(initial: PlannedExercise? = null, defaultUnit: String = "kg") {
    var name by mutableStateOf(initial?.name ?: "")
    var data by mutableStateOf(initial?.data?.let { fmtNum(it) } ?: "")
    var unit by mutableStateOf(initial?.unit ?: defaultUnit)
    var count by mutableStateOf(initial?.count?.toString() ?: "")
    var sets by mutableStateOf(initial?.sets?.toString() ?: "")
    var note by mutableStateOf(initial?.note ?: "")
    var muscles by mutableStateOf(initial?.muscles ?: emptyList())
    val id: String = initial?.id ?: UUID.randomUUID().toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlannedExerciseEditorDialog(
    initial: PlannedExercise?,
    defaultUnit: String,
    isEditing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (PlannedExercise) -> Unit,
) {
    var showMuscles by remember { mutableStateOf(false) }
    val draft = remember(initial?.id, defaultUnit) { PlannedExerciseDraft(initial, defaultUnit) }
    val fieldColors = gymInputFieldColors()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (isEditing) "编辑计划动作" else "添加计划动作", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onDismiss) { Text("取消") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                TextField(value = draft.name, onValueChange = { draft.name = it }, colors = fieldColors, shape = RoundedCornerShape(14.dp), label = { Text("动作名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextField(value = draft.data, onValueChange = { draft.data = it }, colors = fieldColors, shape = RoundedCornerShape(14.dp), label = { Text("数据") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    TextField(value = draft.unit, onValueChange = { draft.unit = it }, colors = fieldColors, shape = RoundedCornerShape(14.dp), label = { Text("单位") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                val currentUnit = draft.unit.trim()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                ) {
                    GymUnitFilterChip("无单位", currentUnit.isEmpty()) { draft.unit = "" }
                    GymUnitFilterChip("kg", currentUnit.equals("kg", ignoreCase = true)) { draft.unit = "kg" }
                    GymUnitFilterChip("lbs", currentUnit.equals("lbs", ignoreCase = true)) { draft.unit = "lbs" }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextField(value = draft.count, onValueChange = { draft.count = it }, colors = fieldColors, shape = RoundedCornerShape(14.dp), label = { Text("个数(每组)") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    TextField(value = draft.sets, onValueChange = { draft.sets = it }, colors = fieldColors, shape = RoundedCornerShape(14.dp), label = { Text("组数") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Spacer(Modifier.height(10.dp))
                TextField(value = draft.note, onValueChange = { draft.note = it }, colors = fieldColors, shape = RoundedCornerShape(14.dp), label = { Text("备注") }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { showMuscles = true }, modifier = Modifier.fillMaxWidth()) { Text("选择锻炼肌群") }
                if (draft.muscles.isNotEmpty()) Text("已选择肌肉：${draft.muscles.joinToString("、") { it.name }}", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
            }
            Button(
                onClick = {
                    onConfirm(PlannedExercise(draft.id, draft.name.trim(), draft.data.toDoubleOrNull(), draft.unit.trim(), draft.count.toIntOrNull(), draft.sets.toIntOrNull(), draft.note.trim(), draft.muscles))
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("保存") }
        }
    }
    if (showMuscles) {
        MusclePickerDemo(draft.muscles, { draft.muscles = it }, { showMuscles = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryActionPickerPage(
    sessions: List<SessionRecord>,
    onDismiss: () -> Unit,
    onPick: (PlannedExercise) -> Unit,
) {
    val actions = buildActions(sessions)
    var searchQuery by remember { mutableStateOf("") }
    val filteredActions = actions.filter { actionMatchesQuery(it.name, searchQuery, it.muscles) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("选择历史动作", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                )
            },
        ) { padding ->
            if (actions.isEmpty()) {
                Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无已添加的动作", color = MaterialTheme.colorScheme.outline, fontSize = 14.sp)
                }
            } else {
                LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
                    item {
                        GymSearchField(searchQuery, { searchQuery = it }, "搜索动作或肌群")
                    }
                    if (filteredActions.isEmpty()) {
                        item {
                            Text(
                                "没有匹配的动作",
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                color = MaterialTheme.colorScheme.outline,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        items(filteredActions, key = { it.name }) { action ->
                            ActionRow(
                                a = action,
                                fatigueInfo = null,
                                onClick = {
                                    val latest = latestExerciseForName(sessions, action.name)
                                    onPick(
                                        PlannedExercise(
                                            name = action.name,
                                            data = latest?.data,
                                            unit = latest?.unit ?: "",
                                            count = latest?.count,
                                            sets = latest?.sets,
                                            muscles = latest?.muscles ?: action.muscles,
                                        )
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
