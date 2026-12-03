package com.example.ui.screens

import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.ui.res.stringResource
import com.example.R
import java.util.Calendar
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.util.BackgroundAccess
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.groups.GroupTaskEntry
import com.example.data.local.Course
import com.example.data.local.TaskItem
import com.example.data.local.TaskStatus
import com.example.data.local.TaskWithCourse
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppDatabase
import com.example.data.local.isMyTasksCourse
import com.example.util.GetStartedLogic
import com.example.util.GetStartedPrefs
import com.example.util.GetStartedStep
import com.example.util.drive.DrivePrefs
import com.example.util.timer.TimerController
import com.example.util.timer.TimerLogic
import com.example.ui.theme.rememberCourseColor
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeadlinesTab(
    tasks: List<TaskWithCourse>,
    courses: List<Course>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    statusFilter: TaskStatus?,
    onStatusFilterSelect: (TaskStatus?) -> Unit,
    sourceFilter: TaskSourceFilter?,
    onSourceFilterSelect: (TaskSourceFilter?) -> Unit,
    courseFilter: Long?,
    onCourseFilterSelect: (Long?) -> Unit,
    sortOption: TaskSortOption,
    onSortOptionSelect: (TaskSortOption) -> Unit,
    pendingCount: Int,
    completedCount: Int,
    modifier: Modifier = Modifier,
    dueTodayCount: Int = 0,
    onStatusCycle: (TaskItem) -> Unit,
    onSetStatus: (TaskItem, TaskStatus) -> Unit = { _, _ -> },
    onEditTask: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onUndoDeleteTask: (TaskItem) -> Unit = {},
    onAddTaskClick: () -> Unit,
    highlightedClassInfo: List<HighlightedClassInfo> = emptyList(),
    onHighlightedClassTaskClick: ((TaskWithCourse) -> Unit)? = null,
    // Tasks that come from groups, keyed by the (negative) id they have in [tasks].
    groupEntries: Map<Long, GroupTaskEntry> = emptyMap(),
    isLoading: Boolean = false,
    snackbarHostState: SnackbarHostState? = null,
    onChecklistToggle: ((TaskItem, Int) -> Unit)? = null,
    onGetStartedStepClick: ((GetStartedStep) -> Unit)? = null,
    onOpenBackupSettings: (() -> Unit)? = null,
    isAppEmpty: Boolean? = null,
    driveBackupViewModel: DriveBackupViewModel = viewModel()
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var isCalendarView by rememberSaveable { mutableStateOf(false) }
    var isBatchMode by rememberSaveable { mutableStateOf(false) }
    var showBatchDeleteConfirmDialog by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val uiResources = androidx.compose.ui.platform.LocalResources.current
    val db = remember { AppDatabase.getDatabase(context) }
    val activeNotes by remember(db) { db.noteDao().observeNotes() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeTasks by remember(db) { db.taskDao().getAllTasksWithCourse() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeCourses by remember(db) { db.courseDao().getAllCourses() }.collectAsStateWithLifecycle(initialValue = emptyList())

    var restoreOfferDismissed by rememberSaveable {
        mutableStateOf(DrivePrefs(context).restoreOfferDismissed)
    }

    // These scans walk every task, so they only run again when the lists change, not on every
    // redraw (selecting a task, switching to the calendar and so on).
    val derivedAppEmpty = remember(activeCourses, activeTasks, activeNotes) {
        activeCourses.none { !it.isDeleted && !it.isMyTasksCourse() } &&
            activeTasks.none { !it.task.isDeleted } &&
            activeNotes.none { !it.note.isDeleted }
    }
    val computedAppEmpty = isAppEmpty ?: derivedAppEmpty

    val showRestoreOffer = computedAppEmpty && !restoreOfferDismissed

    // "Get started" checklist. Steps tick from the person's own data and stay ticked once done.
    val getStartedPrefs = remember { GetStartedPrefs(context) }
    var getStartedDismissed by rememberSaveable { mutableStateOf(getStartedPrefs.dismissed) }
    var getStartedDone by remember { mutableStateOf(getStartedPrefs.doneSteps) }
    val activeSlots by remember(db) { db.lectureSlotDao().getAllSlotsWithCourse() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val timerState by TimerController.get(context).state.collectAsStateWithLifecycle()
    // Phone settings are read again every time the person comes back from the system screens.
    val lifecycleOwner = LocalLifecycleOwner.current
    var settingsRefresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) settingsRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val hasCourse = remember(activeCourses) { activeCourses.any { !it.isDeleted && !it.isMyTasksCourse() } }
    val hasDeadline = remember(activeTasks) {
        activeTasks.any { !it.task.isDeleted && it.course?.isMyTasksCourse() != true }
    }
    val hasReminder = remember(activeTasks) {
        activeTasks.any {
            !it.task.isDeleted && it.course?.isMyTasksCourse() != true && it.task.reminderOptions.isNotEmpty()
        }
    }
    val getStartedDetected = GetStartedLogic.detect(
        hasCourse = hasCourse,
        hasDeadline = hasDeadline,
        hasReminder = hasReminder,
        hasClass = activeSlots.isNotEmpty(),
        timerTried = !TimerLogic.isIdle(timerState),
        notificationsOn = remember(settingsRefresh) {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        },
        batteryOptimizationOff = remember(settingsRefresh) {
            BackgroundAccess.isIgnoringBatteryOptimizations(context)
        },
        driveConnected = remember(settingsRefresh) {
            com.example.util.drive.DrivePrefs(context).isConnected
        }
    )
    // Only the app steps are saved as ticked. Phone-setting steps follow the phone's current state.
    val getStartedSaveable = getStartedDetected.filterNot { it.isSystem }.toSet()
    LaunchedEffect(getStartedSaveable) {
        if (!getStartedDone.containsAll(getStartedSaveable)) {
            getStartedDone = getStartedPrefs.markDone(getStartedSaveable)
        }
    }
    val getStartedShown = getStartedDone.filterNot { it.isSystem }.toSet() +
        getStartedDetected.filter { it.isSystem }
    val showGetStarted = !getStartedDismissed && !GetStartedLogic.isFinished(getStartedShown)

    // Reminder that the backup is old. Needs somewhere to send the person, so it is off when
    // the screen has no way to open the backup settings.
    var backupReminder by remember { mutableStateOf<com.example.util.BackupReminder.Reminder?>(null) }
    LaunchedEffect(onOpenBackupSettings != null) {
        if (onOpenBackupSettings != null) {
            backupReminder = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    com.example.util.BackupReminder.check(context)
                } catch (e: Exception) {
                    android.util.Log.w("UniTask", "Could not check the backup reminder", e)
                    null
                }
            }
        }
    }
    val selectedTaskIds = rememberSaveable(
        saver = listSaver(
            save = { it.toList() },
            restore = { mutableStateListOf<Long>().apply { addAll(it) } }
        )
    ) { mutableStateListOf<Long>() }

    BackHandler(enabled = searchQuery.isNotEmpty()) {
        onSearchChange("")
    }

    val pendingCountStr by remember(pendingCount) { derivedStateOf { pendingCount.toString() } }
    val completedCountStr by remember(completedCount) { derivedStateOf { completedCount.toString() } }
    val dueTodayCountStr by remember(dueTodayCount) { derivedStateOf { dueTodayCount.toString() } }
    // Counts for the status chips. They are the same totals as the stats card, so they stay
    // the same whichever chip is selected.
    val allTasksLabel = stringResource(R.string.deadlines_chip_all, pendingCount + completedCount)
    val pendingChipLabel = stringResource(R.string.deadlines_chip_pending, pendingCount)
    val doneChipLabel = stringResource(R.string.deadlines_chip_done, completedCount)
    // Re-sorted when the minute changes, so a task moves to Overdue (or Today) on its own.
    val now by rememberMinuteClock()
    val sections by remember(tasks) { derivedStateOf { groupDeadlines(tasks, now) } }
    // Which sections are folded away. Every section starts open, as the list always showed them.
    // The choice is remembered, even after closing the app.
    val sectionCollapse = rememberSectionCollapse("deadlines")
    val showsSections = sortOption == TaskSortOption.DUE_DATE_ASC && searchQuery.isBlank()
    // The tasks on screen. "All" selects only these, so a bulk action never reaches a task that is
    // folded away.
    val visibleTasks = remember(tasks, sections, showsSections, sectionCollapse.keys) {
        if (!showsSections) {
            tasks
        } else {
            sections.overdue.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.OVERDUE)) +
                sections.today.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.TODAY)) +
                sections.tomorrow.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.TOMORROW)) +
                sections.later.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.LATER)) +
                sections.turnedOff.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.TURNED_OFF)) +
                sections.done.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.DONE))
        }
    }
    val allVisibleSelected = visibleTasks.isNotEmpty() && visibleTasks.all { it.task.id in selectedTaskIds }
    // Folding a section also drops its tasks from the selection, because they are no longer visible.
    val toggleSection: (String, List<TaskWithCourse>) -> Unit = { key, sectionTasks ->
        if (!sectionCollapse.isCollapsed(key)) {
            selectedTaskIds.removeAll(sectionTasks.map { it.task.id })
        }
        sectionCollapse.toggle(key)
    }
    // Swipe right on a card = mark done (or not done), with an Undo bar like the My tasks tab.
    val coroutineScope = rememberCoroutineScope()
    var swipeSnackbarJob by remember { mutableStateOf<Job?>(null) }
    val handleSwipeToggleDone: (TaskItem) -> Unit = { task ->
        val wasDone = task.status == TaskStatus.COMPLETED
        val newStatus = if (wasDone) TaskStatus.PENDING else TaskStatus.COMPLETED
        val oldStatus = if (wasDone) TaskStatus.COMPLETED else TaskStatus.PENDING
        swipeSnackbarJob?.cancel()
        onSetStatus(task, newStatus)
        val host = snackbarHostState
        if (host != null) {
            swipeSnackbarJob = coroutineScope.launch {
                try {
                    val result = withTimeoutOrNull(5000L) {
                        host.showSnackbar(
                            message = if (wasDone) "\"${task.title}\" marked as not done" else "\"${task.title}\" marked as done",
                            actionLabel = uiResources.getString(R.string.common_undo),
                            duration = SnackbarDuration.Indefinite
                        )
                    }
                    if (result == SnackbarResult.ActionPerformed) {
                        onSetStatus(task, oldStatus)
                    }
                } finally {
                    host.currentSnackbarData?.dismiss()
                }
            }
        }
    }
    // Deleting from a card's menu has no confirm dialog: the task moves to Recently deleted
    // and an Undo bar shows for 5 seconds, like the swipe-to-done bar above.
    val handleCardDelete: (TaskItem) -> Unit = { task ->
        swipeSnackbarJob?.cancel()
        onDeleteTask(task)
        val host = snackbarHostState
        if (host != null) {
            swipeSnackbarJob = coroutineScope.launch {
                try {
                    val result = withTimeoutOrNull(5000L) {
                        host.showSnackbar(
                            message = uiResources.getString(R.string.msg_task_moved_to_recently_deleted),
                            actionLabel = uiResources.getString(R.string.common_undo),
                            duration = SnackbarDuration.Indefinite
                        )
                    }
                    if (result == SnackbarResult.ActionPerformed) {
                        onUndoDeleteTask(task)
                    }
                } finally {
                    host.currentSnackbarData?.dismiss()
                }
            }
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("deadlines_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val reminderToShow = backupReminder
        if (reminderToShow != null && onOpenBackupSettings != null) {
            item(key = "backup_reminder_card") {
                BackupReminderCard(
                    reminder = reminderToShow,
                    onBackUp = {
                        // The card goes away for now and comes back on the next app start if
                        // the backup is still old.
                        backupReminder = null
                        onOpenBackupSettings()
                    },
                    onLater = {
                        com.example.util.BackupReminder.snooze(context)
                        backupReminder = null
                    }
                )
            }
        }

        if (showGetStarted) {
            item(key = "get_started_card") {
                val cardContext = LocalContext.current
                val noAppMessage = stringResource(R.string.toast_no_app_can_open_this)
                var showHelpGuide by rememberSaveable { mutableStateOf(false) }
                GetStartedCard(
                    done = getStartedShown,
                    onStepClick = onGetStartedStepClick,
                    onDismiss = {
                        getStartedDismissed = true
                        getStartedPrefs.dismissed = true
                    },
                    onOpenGuide = { showHelpGuide = true },
                    onOpenWebsite = {
                        try {
                            cardContext.startActivity(Intent(Intent.ACTION_VIEW, SITE_URL.toUri()))
                        } catch (_: Exception) {
                            Toast.makeText(cardContext, noAppMessage, Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                if (showHelpGuide) FeatureGuideDialog(onDismiss = { showHelpGuide = false })
            }
        }

        // Highlighted classes for the active day. We intentionally show the full daily schedule
        // instead of a single next class and hide classes that started more than 20 minutes ago.
        if (highlightedClassInfo.isNotEmpty()) {
            item(key = "highlighted_classes_header") {
                Text(
                    text = stringResource(R.string.deadlines_class_schedule),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            item(key = "highlighted_classes_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(
                        items = highlightedClassInfo,
                        key = { it.slotWithCourse.slot.id }
                    ) { classInfo ->
                        CurrentNextClassCard(
                            classInfo = classInfo,
                            onTaskClick = { taskWithCourse ->
                                onHighlightedClassTaskClick?.invoke(taskWithCourse) ?: onEditTask(taskWithCourse.task)
                            },
                            modifier = Modifier.fillParentMaxWidth(0.9f)
                        )
                    }
                }
            }
        }

        // Quick Stats Summary Card
        item(key = "summary_stats_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("summary_stats_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatItem(
                        count = pendingCountStr,
                        label = stringResource(R.string.deadlines_pending_tasks),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 1.dp, height = 36.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    StatItem(
                        count = completedCountStr,
                        label = stringResource(R.string.common_done),
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 1.dp, height = 36.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    StatItem(
                        count = dueTodayCountStr,
                        label = stringResource(R.string.deadlines_due_today),
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Shown only while a search is active. The search box is gone from this tab, but
        // opening a group task from global search still filters the list by its title, so the
        // filter has to be visible and easy to clear.
        if (searchQuery.isNotEmpty()) {
            item(key = "active_search_banner") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.deadlines_showing, searchQuery),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onSearchChange("") },
                            modifier = Modifier.testTag("task_search_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.deadlines_clear_search),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Status Filter Chips
        item(key = "status_filter_row") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item(key = "status_filter_all") {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { onStatusFilterSelect(null) },
                        label = { Text(allTasksLabel) },
                        modifier = Modifier.testTag("filter_status_all")
                    )
                }
                item(key = "status_filter_pending") {
                    FilterChip(
                        selected = statusFilter == TaskStatus.PENDING,
                        onClick = { onStatusFilterSelect(TaskStatus.PENDING) },
                        label = { Text(pendingChipLabel) },
                        modifier = Modifier.testTag("filter_status_pending")
                    )
                }
                item(key = "status_filter_completed") {
                    FilterChip(
                        selected = statusFilter == TaskStatus.COMPLETED,
                        onClick = { onStatusFilterSelect(TaskStatus.COMPLETED) },
                        label = { Text(doneChipLabel) },
                        modifier = Modifier.testTag("filter_status_completed")
                    )
                }
                item(key = "source_filter_group") {
                    FilterChip(
                        selected = sourceFilter == TaskSourceFilter.GROUP,
                        onClick = { onSourceFilterSelect(TaskSourceFilter.GROUP) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Groups,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(stringResource(R.string.deadlines_group)) },
                        modifier = Modifier.testTag("filter_source_group")
                    )
                }
                item(key = "source_filter_personal") {
                    FilterChip(
                        selected = sourceFilter == TaskSourceFilter.PERSONAL,
                        onClick = { onSourceFilterSelect(TaskSourceFilter.PERSONAL) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(stringResource(R.string.deadlines_personal)) },
                        modifier = Modifier.testTag("filter_source_personal")
                    )
                }
            }
        }

        // Course Filter Chips (if more than 1 course)
        if (courses.size > 1) {
            item(key = "course_filter_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item(key = "course_filter_all_item") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (courseFilter == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (courseFilter == null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onCourseFilterSelect(null) }
                                .testTag("filter_course_all")
                        ) {
                            Text(
                                text = stringResource(R.string.deadlines_all_courses),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    items(courses, key = { it.id }) { course ->
                        val isSelected = courseFilter == course.id
                        val courseColor = rememberCourseColor(course.colorHex)

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) courseColor else courseColor.copy(alpha = 0.12f),
                            contentColor = if (isSelected) Color.White else courseColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onCourseFilterSelect(course.id) }
                                .testTag("filter_course_${course.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) Color.White else courseColor)
                                )
                                Text(
                                    text = course.code,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Tasks Header
        item(key = "tasks_header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(if (isCalendarView) R.string.deadlines_deadlines_calendar else R.string.deadlines_upcoming_deadlines),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        // One line, so the title never wraps next to the icons.
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        IconButton(
                            onClick = { isCalendarView = !isCalendarView },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (isCalendarView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.CalendarMonth,
                                contentDescription = stringResource(if (isCalendarView) R.string.deadlines_switch_to_list_view else R.string.deadlines_switch_to_calendar_view),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (!isCalendarView) {
                            Box {
                                IconButton(
                                    onClick = { sortMenuExpanded = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("sort_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Sort,
                                        contentDescription = stringResource(R.string.deadlines_sort_tasks_currently, stringResource(sortOption.labelRes)),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    TaskSortOption.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(option.labelRes),
                                                    fontWeight = if (option == sortOption) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (option == sortOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                onSortOptionSelect(option)
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (!isCalendarView) {
                            IconButton(
                                onClick = {
                                    isBatchMode = !isBatchMode
                                    if (!isBatchMode) selectedTaskIds.clear()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Checklist,
                                    contentDescription = stringResource(R.string.deadlines_batch_select),
                                    tint = if (isBatchMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Batch Mode Action Bar
                if (isBatchMode && !isCalendarView) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.deadlines_selected, selectedTaskIds.size),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        if (allVisibleSelected) {
                                            selectedTaskIds.clear()
                                        } else {
                                            selectedTaskIds.clear()
                                            selectedTaskIds.addAll(visibleTasks.map { it.task.id })
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        stringResource(if (allVisibleSelected) R.string.deadlines_deselect else R.string.deadlines_all),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }

                                TextButton(
                                    onClick = {
                                        tasks.filter { it.task.id in selectedTaskIds }.forEach {
                                            onSetStatus(it.task, TaskStatus.COMPLETED)
                                        }
                                        selectedTaskIds.clear()
                                        isBatchMode = false
                                    },
                                    enabled = selectedTaskIds.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(stringResource(R.string.common_done), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }

                                TextButton(
                                    onClick = {
                                        showBatchDeleteConfirmDialog = true
                                    },
                                    enabled = selectedTaskIds.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.common_delete),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        selectedTaskIds.clear()
                                        isBatchMode = false
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.deadlines_close_batch_mode), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isCalendarView) {
            item(key = "calendar_view_container") {
                DeadlinesCalendarView(
                    tasks = tasks,
                    onStatusCycle = onStatusCycle,
                    onEditTask = onEditTask,
                    onDeleteTask = handleCardDelete,
                    groupEntries = groupEntries,
                    onSwipeToggleDone = handleSwipeToggleDone,
                    onChecklistToggle = onChecklistToggle
                )
            }
        } else if (tasks.isEmpty() && isLoading) {
            // Still reading the database: show nothing instead of the empty message.
        } else if (tasks.isEmpty()) {
            if (showRestoreOffer) {
                item(key = "drive_restore_offer_card") {
                    DriveRestoreOfferCard(
                        onDismiss = { restoreOfferDismissed = true },
                        viewModel = driveBackupViewModel
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
            item(key = "empty_tasks_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .testTag("empty_tasks_card"),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Assignment,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = stringResource(if (searchQuery.isNotEmpty() || statusFilter != null || courseFilter != null || sourceFilter != null) R.string.deadlines_no_assignments_match_your_filters else R.string.deadlines_add_your_first_assignment),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = stringResource(if (searchQuery.isNotEmpty() || statusFilter != null || courseFilter != null || sourceFilter != null) R.string.deadlines_try_resetting_search_or_filters else R.string.deadlines_stay_on_top_of_your),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = onAddTaskClick,
                            modifier = Modifier.testTag("empty_state_add_task_button")
                        ) {
                            val isFiltered = searchQuery.isNotEmpty() || statusFilter != null || courseFilter != null || sourceFilter != null
                            Text(stringResource(if (isFiltered) R.string.deadlines_add_assignment else R.string.deadlines_add_your_first_assignment_2))
                        }
                    }
                }
            }
        } else if (sortOption == TaskSortOption.DUE_DATE_ASC && searchQuery.isBlank()) {
            if (sections.overdue.isNotEmpty()) {
                item(key = "section_header_overdue") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.deadlines_overdue),
                        count = sections.overdue.size,
                        isOverdue = true,
                        isCollapsed = sectionCollapse.isCollapsed(TaskSectionKey.OVERDUE),
                        onToggle = { toggleSection(TaskSectionKey.OVERDUE, sections.overdue) }
                    )
                }
                items(sections.overdue.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.OVERDUE)), key = { it.task.id }, contentType = { "task" }) { taskWithCourse ->
                    SelectableTaskCard(
                        taskWithCourse = taskWithCourse,
                        isBatchMode = isBatchMode,
                        isSelected = taskWithCourse.task.id in selectedTaskIds,
                        onToggleSelect = {
                            if (taskWithCourse.task.id in selectedTaskIds) selectedTaskIds.remove(taskWithCourse.task.id)
                            else selectedTaskIds.add(taskWithCourse.task.id)
                        },
                        onStatusCycle = onStatusCycle,
                        onEditTask = onEditTask,
                        onDeleteTask = handleCardDelete,
                        onSwipeToggleDone = handleSwipeToggleDone,
                        modifier = Modifier.animateItem(),
                        groupEntry = groupEntries[taskWithCourse.task.id],
                        onChecklistToggle = onChecklistToggle
                    )
                }
            }

            if (sections.today.isNotEmpty()) {
                item(key = "section_header_today") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.deadlines_due_today_2),
                        count = sections.today.size,
                        isCollapsed = sectionCollapse.isCollapsed(TaskSectionKey.TODAY),
                        onToggle = { toggleSection(TaskSectionKey.TODAY, sections.today) }
                    )
                }
                items(sections.today.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.TODAY)), key = { it.task.id }, contentType = { "task" }) { taskWithCourse ->
                    SelectableTaskCard(
                        taskWithCourse = taskWithCourse,
                        isBatchMode = isBatchMode,
                        isSelected = taskWithCourse.task.id in selectedTaskIds,
                        onToggleSelect = {
                            if (taskWithCourse.task.id in selectedTaskIds) selectedTaskIds.remove(taskWithCourse.task.id)
                            else selectedTaskIds.add(taskWithCourse.task.id)
                        },
                        onStatusCycle = onStatusCycle,
                        onEditTask = onEditTask,
                        onDeleteTask = handleCardDelete,
                        onSwipeToggleDone = handleSwipeToggleDone,
                        modifier = Modifier.animateItem(),
                        groupEntry = groupEntries[taskWithCourse.task.id],
                        onChecklistToggle = onChecklistToggle
                    )
                }
            }

            if (sections.tomorrow.isNotEmpty()) {
                item(key = "section_header_tomorrow") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.deadlines_due_tomorrow),
                        count = sections.tomorrow.size,
                        isCollapsed = sectionCollapse.isCollapsed(TaskSectionKey.TOMORROW),
                        onToggle = { toggleSection(TaskSectionKey.TOMORROW, sections.tomorrow) }
                    )
                }
                items(sections.tomorrow.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.TOMORROW)), key = { it.task.id }, contentType = { "task" }) { taskWithCourse ->
                    SelectableTaskCard(
                        taskWithCourse = taskWithCourse,
                        isBatchMode = isBatchMode,
                        isSelected = taskWithCourse.task.id in selectedTaskIds,
                        onToggleSelect = {
                            if (taskWithCourse.task.id in selectedTaskIds) selectedTaskIds.remove(taskWithCourse.task.id)
                            else selectedTaskIds.add(taskWithCourse.task.id)
                        },
                        onStatusCycle = onStatusCycle,
                        onEditTask = onEditTask,
                        onDeleteTask = handleCardDelete,
                        onSwipeToggleDone = handleSwipeToggleDone,
                        modifier = Modifier.animateItem(),
                        groupEntry = groupEntries[taskWithCourse.task.id],
                        onChecklistToggle = onChecklistToggle
                    )
                }
            }

            if (sections.later.isNotEmpty()) {
                item(key = "section_header_later") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.deadlines_upcoming),
                        count = sections.later.size,
                        isCollapsed = sectionCollapse.isCollapsed(TaskSectionKey.LATER),
                        onToggle = { toggleSection(TaskSectionKey.LATER, sections.later) }
                    )
                }
                items(sections.later.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.LATER)), key = { it.task.id }, contentType = { "task" }) { taskWithCourse ->
                    SelectableTaskCard(
                        taskWithCourse = taskWithCourse,
                        isBatchMode = isBatchMode,
                        isSelected = taskWithCourse.task.id in selectedTaskIds,
                        onToggleSelect = {
                            if (taskWithCourse.task.id in selectedTaskIds) selectedTaskIds.remove(taskWithCourse.task.id)
                            else selectedTaskIds.add(taskWithCourse.task.id)
                        },
                        onStatusCycle = onStatusCycle,
                        onEditTask = onEditTask,
                        onDeleteTask = handleCardDelete,
                        onSwipeToggleDone = handleSwipeToggleDone,
                        modifier = Modifier.animateItem(),
                        groupEntry = groupEntries[taskWithCourse.task.id],
                        onChecklistToggle = onChecklistToggle
                    )
                }
            }

            if (sections.turnedOff.isNotEmpty()) {
                item(key = "section_header_turned_off") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.deadlines_turned_off),
                        count = sections.turnedOff.size,
                        isCollapsed = sectionCollapse.isCollapsed(TaskSectionKey.TURNED_OFF),
                        onToggle = { toggleSection(TaskSectionKey.TURNED_OFF, sections.turnedOff) }
                    )
                }
                items(sections.turnedOff.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.TURNED_OFF)), key = { it.task.id }, contentType = { "task" }) { taskWithCourse ->
                    SelectableTaskCard(
                        taskWithCourse = taskWithCourse,
                        isBatchMode = isBatchMode,
                        isSelected = taskWithCourse.task.id in selectedTaskIds,
                        onToggleSelect = {
                            if (taskWithCourse.task.id in selectedTaskIds) selectedTaskIds.remove(taskWithCourse.task.id)
                            else selectedTaskIds.add(taskWithCourse.task.id)
                        },
                        onStatusCycle = onStatusCycle,
                        onEditTask = onEditTask,
                        onDeleteTask = handleCardDelete,
                        onSwipeToggleDone = handleSwipeToggleDone,
                        modifier = Modifier.animateItem(),
                        groupEntry = groupEntries[taskWithCourse.task.id],
                        onChecklistToggle = onChecklistToggle
                    )
                }
            }

            if (sections.done.isNotEmpty()) {
                item(key = "section_header_done") {
                    CollapsibleSectionHeader(
                        title = stringResource(R.string.deadlines_completed),
                        count = sections.done.size,
                        isCollapsed = sectionCollapse.isCollapsed(TaskSectionKey.DONE),
                        onToggle = { toggleSection(TaskSectionKey.DONE, sections.done) }
                    )
                }
                items(sections.done.shownUnless(sectionCollapse.isCollapsed(TaskSectionKey.DONE)), key = { it.task.id }, contentType = { "task" }) { taskWithCourse ->
                    SelectableTaskCard(
                        taskWithCourse = taskWithCourse,
                        isBatchMode = isBatchMode,
                        isSelected = taskWithCourse.task.id in selectedTaskIds,
                        onToggleSelect = {
                            if (taskWithCourse.task.id in selectedTaskIds) selectedTaskIds.remove(taskWithCourse.task.id)
                            else selectedTaskIds.add(taskWithCourse.task.id)
                        },
                        onStatusCycle = onStatusCycle,
                        onEditTask = onEditTask,
                        onDeleteTask = handleCardDelete,
                        onSwipeToggleDone = handleSwipeToggleDone,
                        modifier = Modifier.animateItem(),
                        groupEntry = groupEntries[taskWithCourse.task.id],
                        onChecklistToggle = onChecklistToggle
                    )
                }
            }
        } else {
            items(tasks, key = { it.task.id }, contentType = { "task" }) { taskWithCourse ->
                SelectableTaskCard(
                    taskWithCourse = taskWithCourse,
                    isBatchMode = isBatchMode,
                    isSelected = taskWithCourse.task.id in selectedTaskIds,
                    onToggleSelect = {
                        if (taskWithCourse.task.id in selectedTaskIds) selectedTaskIds.remove(taskWithCourse.task.id)
                        else selectedTaskIds.add(taskWithCourse.task.id)
                    },
                    onStatusCycle = onStatusCycle,
                    onEditTask = onEditTask,
                    onDeleteTask = handleCardDelete,
                    onSwipeToggleDone = handleSwipeToggleDone,
                    modifier = Modifier.animateItem(),
                    groupEntry = groupEntries[taskWithCourse.task.id],
                    onChecklistToggle = onChecklistToggle
                )
            }
        }
    }

    if (showBatchDeleteConfirmDialog) {
        val count = selectedTaskIds.size
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirmDialog = false },
            title = {
                Text(
                    androidx.compose.ui.platform.LocalContext.current.resources
                        .getQuantityString(R.plurals.batch_delete_selected_tasks, count, count)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        tasks.filter { it.task.id in selectedTaskIds }.forEach {
                            onDeleteTask(it.task)
                        }
                        selectedTaskIds.clear()
                        isBatchMode = false
                        showBatchDeleteConfirmDialog = false
                    }
                ) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirmDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun StatItem(
    count: String,
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = count,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
