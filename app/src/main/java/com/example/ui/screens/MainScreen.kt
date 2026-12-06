package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune


import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppDatabase
import com.example.data.local.TaskItem
import com.example.data.local.TaskStatus
import com.example.data.local.isMyTasksCourse
import com.example.ui.theme.StatusDoneFgDark
import com.example.ui.theme.StatusDoneFgLight
import com.example.ui.theme.isDarkTheme
import com.example.util.BackgroundAccess
import com.example.util.BarItem
import com.example.util.BottomBarLayout
import com.example.util.BottomBarPrefs
import com.example.util.GetStartedPrefs
import com.example.util.GetStartedStep
import com.example.util.drive.DriveMigrationPrompt
import com.example.util.drive.DrivePrefs
import com.example.util.timer.TimerController
import com.example.util.timer.TimerLogic
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.scaleOut
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
/** Builds the list of tiles shown in the More sheet. Search has its own top bar icon. */
fun buildToolsList(
    onOpenNotes: () -> Unit,
    onOpenTimer: () -> Unit,
    onOpenRecentlyDeleted: () -> Unit,
    onOpenSettings: () -> Unit,
    updateAvailable: Boolean = false,
    onOpenHelp: () -> Unit = {},
    onOpenProgress: () -> Unit = {}
): List<ToolEntry> = listOf(
    ToolEntry(
        labelRes = R.string.tools_notes,
        descriptionRes = R.string.tools_notes_description,
        icon = Icons.Default.EditNote,
        testTag = "tools_tile_notes",
        onClick = onOpenNotes
    ),
    ToolEntry(
        labelRes = R.string.tools_timer,
        descriptionRes = R.string.tools_timer_description,
        icon = Icons.Default.Timer,
        testTag = "tools_tile_timer",
        onClick = onOpenTimer
    ),
    ToolEntry(
        labelRes = R.string.tools_progress,
        descriptionRes = R.string.tools_progress_description,
        icon = Icons.Default.BarChart,
        testTag = "tools_tile_progress",
        onClick = onOpenProgress
    ),
    ToolEntry(
        labelRes = R.string.tools_recently_deleted,
        descriptionRes = R.string.tools_recently_deleted_description,
        icon = Icons.Default.DeleteSweep,
        testTag = "tools_tile_recently_deleted",
        onClick = onOpenRecentlyDeleted
    ),
    ToolEntry(
        labelRes = R.string.tools_help,
        descriptionRes = R.string.tools_help_description,
        icon = Icons.AutoMirrored.Filled.HelpOutline,
        testTag = "tools_tile_help",
        onClick = onOpenHelp
    ),
    ToolEntry(
        labelRes = R.string.tools_settings,
        descriptionRes = R.string.tools_settings_description,
        icon = Icons.Default.Settings,
        testTag = "tools_tile_settings",
        showBadge = updateAvailable,
        onClick = onOpenSettings
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiResources = androidx.compose.ui.platform.LocalResources.current
    val resources = LocalResources.current
    val activity = context as? Activity

    // Request notification permission for Android 13+
    var showNotificationBanner by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            } else false
        )
    }

    var showBackgroundSetupDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    com.example.ui.RegisterMessageHost(snackbarHostState)
    val scope = rememberCoroutineScope()

    val upToDateText = stringResource(R.string.refresh_up_to_date)
    val syncingText = stringResource(R.string.refresh_syncing)
    LaunchedEffect(viewModel) {
        viewModel.refreshMessage.collectLatest { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val job = launch {
                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            }
            if (message == upToDateText || message == syncingText) {
                delay(2000L)
                job.cancel()
                snackbarHostState.currentSnackbarData?.dismiss()
            }
        }
    }

    val checkAndShowBackgroundSetup: () -> Unit = {
        if (!BackgroundAccess.isBackgroundSetupPrompted(context)) {
            BackgroundAccess.setBackgroundSetupPrompted(context, true)
            if (!BackgroundAccess.isIgnoringBatteryOptimizations(context)) {
                showBackgroundSetupDialog = true
            }
        }
    }

    // True once Android's notification dialog was answered in this session. The battery
    // dialog never follows it in the same session, so a new user sees one request at a time.
    var askedNotificationThisSession by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        showNotificationBanner = !isGranted
        askedNotificationThisSession = true
    }

    // No permission dialog at launch. A new person is first asked for notifications when they save
    // their first task with a reminder (see onReminderSaved below), and the notification banner stays
    // available as a gentle fallback. The battery dialog comes on a later visit, once
    // a reminder has been saved and notifications were already dealt with.
    LaunchedEffect(Unit) {
        val settings = context.getSharedPreferences("unitask_settings", android.content.Context.MODE_PRIVATE)
        val notificationsHandled = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED ||
            settings.getBoolean("notification_permission_prompted", false)
        if (settings.getBoolean("first_reminder_saved", false) && notificationsHandled) {
            checkAndShowBackgroundSetup()
        }
    }

    // Called after a task is saved with at least one reminder: the moment reminders matter to the person.
    val onReminderSaved: () -> Unit = {
        val settings = context.getSharedPreferences("unitask_settings", android.content.Context.MODE_PRIVATE)
        settings.edit { putBoolean("first_reminder_saved", true) }
        val needsNotificationAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            !settings.getBoolean("notification_permission_prompted", false)
        if (needsNotificationAsk) {
            settings.edit { putBoolean("notification_permission_prompted", true) }
            scope.launch {
                snackbarHostState.showSnackbar(
                    message = uiResources.getString(R.string.msg_reminder_saved_allow_notifications),
                    duration = SnackbarDuration.Long
                )
            }
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!askedNotificationThisSession) {
            checkAndShowBackgroundSetup()
        }
    }
        // Android 12+ can refuse exact alarms. Without them, reminders can arrive minutes late.
    val alarmManager = remember {
        context.getSystemService(android.content.Context.ALARM_SERVICE) as? android.app.AlarmManager
    }
    var needsExactAlarmAccess by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        // Immediate re-read of memberships and open group on resume
        com.example.data.groups.GroupRepository.localChanges.tryEmit(Unit)
        val blocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            alarmManager?.canScheduleExactAlarms() == false
        if (needsExactAlarmAccess && !blocked) {
            // The user just allowed it: set every reminder again as an exact alarm.
            viewModel.rescheduleAllReminders()
        }
        needsExactAlarmAccess = blocked
        onPauseOrDispose { }
    }

    // Only the tab the app starts on is corrected: a link or notification may open a hidden tab on purpose.
    // Done before the tab is first read, so a hidden Deadlines tab never flashes on screen at launch.
    remember(viewModel) {
        val savedLayout = BottomBarPrefs(context).layout
        if (viewModel.currentTab.value == MainTab.DEADLINES && BarItem.DEADLINES !in savedLayout) {
            BottomBarLayout.homeTab(savedLayout).mainTab()?.let { viewModel.setTab(it) }
        }
        true
    }

    // ViewModel states
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val allCourses by viewModel.allCourses.collectAsStateWithLifecycle()
    val coursesWithCounts by viewModel.coursesWithCounts.collectAsStateWithLifecycle()
    val archivedSemesters by viewModel.archivedSemesters.collectAsStateWithLifecycle()
    val activeCoursesForArchive by viewModel.activeCoursesForArchive.collectAsStateWithLifecycle()
    val filteredTasks by viewModel.filteredTasks.collectAsStateWithLifecycle()
    val allTasksWithCourse by viewModel.allTasksWithCourse.collectAsStateWithLifecycle()
    val allLectureSlots by viewModel.allLectureSlots.collectAsStateWithLifecycle()
    val highlightedClassInfo by viewModel.highlightedClassInfo.collectAsStateWithLifecycle()
    val groupEntryByItemId by viewModel.groupEntryByItemId.collectAsStateWithLifecycle()
    val groupToOpen by viewModel.groupToOpen.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val statusFilter by viewModel.statusFilter.collectAsStateWithLifecycle()
    val sourceFilter by viewModel.sourceFilter.collectAsStateWithLifecycle()
    val courseFilter by viewModel.courseFilter.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val pendingCount by viewModel.pendingCount.collectAsStateWithLifecycle()
    val overdueCount by viewModel.overdueCount.collectAsStateWithLifecycle()
    val myTasksOverdueCount by viewModel.myTasksOverdueCount.collectAsStateWithLifecycle()
    val completedCount by viewModel.completedCount.collectAsStateWithLifecycle()
    val dueTodayCount by viewModel.dueTodayCount.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
     val tasksLoaded by viewModel.tasksLoaded.collectAsStateWithLifecycle()
    val isAddEditTaskDialogOpen by viewModel.isAddEditTaskDialogOpen.collectAsStateWithLifecycle()
    val taskToEdit by viewModel.taskToEdit.collectAsStateWithLifecycle()
    val taskAttachmentsToEdit by viewModel.taskAttachmentsToEdit.collectAsStateWithLifecycle()
    val preselectedCourseId by viewModel.preselectedCourseId.collectAsStateWithLifecycle()

    val isAddEditCourseDialogOpen by viewModel.isAddEditCourseDialogOpen.collectAsStateWithLifecycle()
    val courseToEdit by viewModel.courseToEdit.collectAsStateWithLifecycle()
    val courseSaveError by viewModel.courseSaveError.collectAsStateWithLifecycle()
    val courseArchivedConflict by viewModel.courseArchivedConflict.collectAsStateWithLifecycle()


    val isAddEditSlotDialogOpen by viewModel.isAddEditSlotDialogOpen.collectAsStateWithLifecycle()
    val slotToEdit by viewModel.slotToEdit.collectAsStateWithLifecycle()
    val preselectedCourseIdForSlot by viewModel.preselectedCourseIdForSlot.collectAsStateWithLifecycle()
    val preselectedDayForSlot by viewModel.preselectedDayForSlot.collectAsStateWithLifecycle()

    val selectedCourseDetailId by viewModel.selectedCourseDetailId.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val announcements = rememberAnnouncements(currentUser?.uid)
    AnnouncementHost(announcements)
    UpdatePrompt()
    val isCloudBackupSheetOpen by viewModel.isCloudBackupSheetOpen.collectAsStateWithLifecycle()
    val pendingGroupInvite by viewModel.pendingGroupInvite.collectAsStateWithLifecycle()
    val openBellRequest by viewModel.openBellRequest.collectAsStateWithLifecycle()
    val openTimerRequest by viewModel.openTimerRequest.collectAsStateWithLifecycle()
    val myTasks by viewModel.myTasks.collectAsStateWithLifecycle()
    val isMyTaskDialogOpen by viewModel.isMyTaskDialogOpen.collectAsStateWithLifecycle()
    val myTaskToEdit by viewModel.myTaskToEdit.collectAsStateWithLifecycle()

    val pullRefreshState = rememberPullToRefreshState()
    val tabStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val markdownViewerState by viewModel.markdownViewerState.collectAsStateWithLifecycle()
    val crashReport by viewModel.crashReport.collectAsStateWithLifecycle()
    var openedNoteIdFromViewer by rememberSaveable { mutableStateOf<Long?>(null) }
    // A new number every time the editor opens from the viewer, so each open gets a fresh editor ViewModel
    var viewerEditorSession by rememberSaveable { mutableIntStateOf(0) }
    var showNotes by rememberSaveable { mutableStateOf(false) }
    var showTools by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showTimer by rememberSaveable { mutableStateOf(false) }
    var showRecentlyDeleted by rememberSaveable { mutableStateOf(false) }
    var showProgress by rememberSaveable { mutableStateOf(false) }
    var showArchiveCoursesSheet by rememberSaveable { mutableStateOf(false) }
    var showArchivedSemesters by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    // The bottom bar is whatever the person arranged in More > Bottom bar (the original five tabs until then).
    val barPrefs = remember { BottomBarPrefs(context) }
    var barLayout by remember { mutableStateOf(barPrefs.layout) }
    var showCustomizeBar by rememberSaveable { mutableStateOf(false) }
    // A More item (Notes, Timer, Progress, Recently deleted) that sits in the bar opens here, inside the main
    // screen like a tab, instead of over it. This is the saved key of that item.
    var barToolKey by rememberSaveable { mutableStateOf<String?>(null) }
    val activeBarTool = BarItem.entries.firstOrNull { it.key == barToolKey && it.opensInMainScreen && it in barLayout }
    // True while that page needs the whole screen (a note open in the editor, the timer in full screen).
    var barToolImmersive by remember { mutableStateOf(false) }
    // The last tab that was shown from the bottom bar: it stays underneath a full-screen tab from More.
    var lastBarTab by rememberSaveable { mutableStateOf(MainTab.DEADLINES) }
    val openTimer: () -> Unit = {
        if (BarItem.TIMER in barLayout) {
            // A full-screen tab would cover the Timer page in the bar, so it is closed first.
            if (barLayout.none { it.mainTab() == viewModel.currentTab.value }) viewModel.setTab(lastBarTab)
            barToolKey = BarItem.TIMER.key
        } else {
            showTimer = true
        }
    }
    // The timer notification asks for the Timer screen through the ViewModel. Other full-screen
    // panels are closed first, because some are drawn above the Timer and would hide it.
    LaunchedEffect(openTimerRequest) {
        if (openTimerRequest) {
            showTools = false
            showNotes = false
            showRecentlyDeleted = false
            showProgress = false
            showArchivedSemesters = false
            showArchiveCoursesSheet = false
            showSearch = false
            openTimer()
            viewModel.onTimerOpened()
        }
    }
    var settingsOpenRequest by remember { mutableStateOf<SettingsOpenRequest?>(null) }
    var updateAvailable by remember { mutableStateOf(false) }

    val db = remember { AppDatabase.getDatabase(context) }
    val activeNotes by remember(db) { db.noteDao().observeNotes() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var hasShownMigrationDialogThisSession by rememberSaveable { mutableStateOf(false) }
    val drivePrefs = remember { DrivePrefs(context) }
    val usedCloudSync = drivePrefs.legacyCloudSyncUser == true
    val hasMigrationData = allCourses.any { !it.isDeleted && !it.isMyTasksCourse() } ||
        allTasksWithCourse.any { !it.task.isDeleted } ||
        activeNotes.any { !it.note.isDeleted }
    val shouldShowDriveMigration = !hasShownMigrationDialogThisSession && DriveMigrationPrompt.shouldPrompt(
        hasData = hasMigrationData,
        usedCloudSync = usedCloudSync,
        driveConnected = drivePrefs.isConnected,
        promptCount = drivePrefs.migrationPromptCount,
        nextPromptAt = drivePrefs.migrationNextPromptAt,
        now = System.currentTimeMillis()
    )

    // Observe timer state to show an active indicator dot on the More button.
    // The state flow only changes on start, pause, resume, reset, and finish,
    // so the top bar does NOT recompose every second. No ticking value is observed here.
    val timerState by TimerController.get(context).state.collectAsStateWithLifecycle()
    val timerActive = !TimerLogic.isIdle(timerState)
    // The Get started "Try the timer" step is saved here, because Deadlines may not be on screen
    // when the timer is started or when it finishes.
    LaunchedEffect(timerActive) {
        if (timerActive) GetStartedPrefs(context).markDone(setOf(GetStartedStep.TIMER))
    }

    val allTools = buildToolsList(
        onOpenNotes = { showNotes = true },
        onOpenTimer = { showTimer = true },
        onOpenRecentlyDeleted = { showRecentlyDeleted = true },
        onOpenSettings = { settingsOpenRequest = SettingsOpenRequest(null) },
        updateAvailable = updateAvailable,
        onOpenHelp = { showHelp = true },
        onOpenProgress = { showProgress = true }
    )
    // A More item that was brought into the bottom bar leaves the More menu; Bottom bar settings always stay.
    val barToolTags = barLayout.map { it.toolsTileTag }
    // A main tab that was taken out of the bar lives in More: its tile opens it full screen.
    val movedTabTiles = buildMainTabTiles(barLayout) { tab -> viewModel.setTab(tab) }
    val tools = movedTabTiles + allTools.filterNot { it.testTag in barToolTags } + ToolEntry(
        labelRes = R.string.tools_customize_bar,
        descriptionRes = R.string.tools_customize_bar_description,
        icon = Icons.Default.Tune,
        testTag = "tools_tile_customize_bar",
        onClick = { showCustomizeBar = true }
    )
    // Back returns to the first tab in the bar, which is Deadlines unless the person moved or hid it.
    val homeTab = BottomBarLayout.homeTab(barLayout).mainTab() ?: MainTab.DEADLINES
    // Leaving a page that sits in the bar works like Back from any other tab: it returns to the first tab.
    val leaveBarTool: () -> Unit = {
        barToolKey = null
        viewModel.setTab(homeTab)
    }
    // A main tab that is not in the bar is shown full screen over the main screen, however it was opened
    // (More, search, a notification). Tabs in the bar are shown inside the main screen.
    val fullScreenTab = currentTab.takeIf { tab -> barLayout.none { it.mainTab() == tab } }
    val barTabShown = when {
        fullScreenTab == null -> currentTab
        barLayout.any { it.mainTab() == lastBarTab } -> lastBarTab
        else -> homeTab
    }
    androidx.compose.runtime.SideEffect { lastBarTab = barTabShown }
    // Kept so the full-screen page can finish its closing animation.
    var lastFullScreenTab by remember { mutableStateOf(MainTab.COURSES) }
    if (fullScreenTab != null) lastFullScreenTab = fullScreenTab

    var lastBackPressTime by remember { mutableLongStateOf(0L) }

    // Back closes search and archived semesters first, then returns to Deadlines, and only then asks to exit.
    BackHandler {
        when {
            showArchivedSemesters -> showArchivedSemesters = false
            showSearch -> showSearch = false
            activeBarTool != null -> leaveBarTool()
            currentTab != homeTab -> viewModel.setTab(homeTab)
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressTime < 2000L) {
                    (context as? ComponentActivity)?.finish() ?: activity?.finish()
                } else {
                    lastBackPressTime = now
                    Toast.makeText(context, resources.getString(R.string.toast_press_back_again_to_exit), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

        // The course detail screen is drawn over the tabs further down. Remember the last course
    // so it can finish its slide-out animation after it is closed or deleted.
    val detailCourse = remember(coursesWithCounts, selectedCourseDetailId) {
        coursesWithCounts.find { it.course.id == selectedCourseDetailId }
    }
    val lastDetailCourse = remember { mutableStateOf<com.example.data.local.CourseWithTaskCount?>(null) }
    if (detailCourse != null) lastDetailCourse.value = detailCourse
    // One tab's page, used inside the main screen and by the full-screen tabs opened from More.
    val tabContent: @Composable (MainTab) -> Unit = { tab ->
        // Each tab keeps its own scroll position while you look at another one.
        tabStateHolder.SaveableStateProvider(tab.name) {
            when (tab) {
                MainTab.DEADLINES -> {
                    DeadlinesTab(
                        tasks = filteredTasks,
                        courses = allCourses,
                        searchQuery = searchQuery,
                        onSearchChange = { viewModel.onSearchQueryChange(it) },
                        statusFilter = statusFilter,
                        onStatusFilterSelect = { viewModel.onStatusFilterSelect(it) },
                        sourceFilter = sourceFilter,
                        onSourceFilterSelect = { viewModel.onSourceFilterSelect(it) },
                        courseFilter = courseFilter,
                        onCourseFilterSelect = { viewModel.onCourseFilterSelect(it) },
                        sortOption = sortOption,
                        onSortOptionSelect = { viewModel.onSortOptionSelect(it) },
                        pendingCount = pendingCount,
                        completedCount = completedCount,
                        dueTodayCount = dueTodayCount,
                        onStatusCycle = { viewModel.cycleTaskStatus(it) },
                        onSetStatus = { task, status -> viewModel.setTaskStatus(task, status) },
                        onEditTask = { viewModel.openEditTaskDialog(it) },
                        onDeleteTask = { viewModel.deleteTask(it) },
                        onUndoDeleteTask = { viewModel.undoDeleteTask(it) },
                        onAddTaskClick = { viewModel.openAddTaskDialog() },
                        highlightedClassInfo = highlightedClassInfo,
                        onHighlightedClassTaskClick = { viewModel.openEditTaskDialog(it.task) },
                        groupEntries = groupEntryByItemId,
                        isLoading = !tasksLoaded,
                        snackbarHostState = snackbarHostState,
                        onChecklistToggle = { t, i -> viewModel.toggleChecklistItem(t, i) },
                        onOpenBackupSettings = { settingsOpenRequest = SettingsOpenRequest(SettingsPage.Backup) },
                        onGetStartedStepClick = { step ->
                            when (step) {
                                GetStartedStep.COURSE -> {
                                    viewModel.setTab(MainTab.COURSES)
                                    viewModel.openAddCourseDialog()
                                }
                                GetStartedStep.DEADLINE, GetStartedStep.REMINDER -> viewModel.openAddTaskDialog()
                                GetStartedStep.CLASS -> {
                                    viewModel.setTab(MainTab.TIMETABLE)
                                    if (allCourses.any { !it.isDeleted && !it.isMyTasksCourse() }) {
                                        viewModel.openAddSlotDialog()
                                    } else {
                                        viewModel.openAddCourseDialog()
                                    }
                                }
                                GetStartedStep.TIMER -> openTimer()
                                GetStartedStep.BACKUP ->
                                    settingsOpenRequest = SettingsOpenRequest(SettingsPage.Backup)
                                GetStartedStep.NOTIFICATIONS -> {
                                    val settings = context.getSharedPreferences("unitask_settings", android.content.Context.MODE_PRIVATE)
                                    val canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                                        PackageManager.PERMISSION_GRANTED &&
                                        (activity?.let {
                                            androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                                                it, Manifest.permission.POST_NOTIFICATIONS
                                            )
                                        } == true || !settings.getBoolean("notification_permission_prompted", false))
                                    if (canAsk) {
                                        settings.edit { putBoolean("notification_permission_prompted", true) }
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        // Android will not show its dialog again, or the permission is already
                                        // granted but notifications are switched off: open the app's settings.
                                        try {
                                            context.startActivity(
                                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } catch (e: Exception) { Log.w("UniTask", "Could not open the notification settings", e) }
                                    }
                                }
                                GetStartedStep.BATTERY -> BackgroundAccess.requestIgnoreBatteryOptimizations(context)
                            }
                        }
                    )
                }

                MainTab.TIMETABLE -> {
                    TimetableTab(
                        allSlots = allLectureSlots,
                        allTasks = allTasksWithCourse,
                        courses = allCourses,
                        onAddSlotClick = { viewModel.openAddSlotDialog() },
                        onSelectedDayChange = { viewModel.setTimetableSelectedDay(it) },
                        onEditSlot = { viewModel.openEditSlotDialog(it) },
                        onDeleteSlot = { slot ->
                            viewModel.deleteLectureSlot(slot)
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val result = snackbarHostState.showSnackbar(
                                    message = uiResources.getString(R.string.msg_class_moved_to_recently_deleted),
                                    actionLabel = uiResources.getString(R.string.common_undo),
                                    duration = SnackbarDuration.Short
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    viewModel.undoDeleteLectureSlot(slot)
                                }
                            }
                        },
                        onTaskClick = { viewModel.openEditTaskDialog(it.task) },
                        onRescheduleAllReminders = { viewModel.rescheduleAllReminders() }
                    )
                }

                MainTab.COURSES -> {
                    CoursesTab(
                        coursesWithCounts = coursesWithCounts,
                        onCourseClick = { courseId -> viewModel.openCourseDetail(courseId) },
                        onEditCourse = { viewModel.openEditCourseDialog(it) },
                        onDeleteCourse = { viewModel.deleteCourse(it) },
                        onAddCourseClick = { viewModel.openAddCourseDialog() },
                        archivedSemestersCount = archivedSemesters.size,
                        onArchiveCoursesClick = { showArchiveCoursesSheet = true },
                        onArchivedSemestersClick = { showArchivedSemesters = true }
                    )
                }

                MainTab.GROUPS -> {
                    GroupsTab(
                        onOpenCloudSheet = { viewModel.openCloudBackupSheet() },
                        groupToOpen = groupToOpen,
                        onGroupOpened = { viewModel.onGroupOpened() },
                        pendingInvite = pendingGroupInvite,
                        onInviteConsumed = { viewModel.onGroupInviteConsumed() }
                    )
                }

                MainTab.MYTASKS -> {
                    MyTasksTab(
                        tasks = myTasks,
                        onStatusCycle = { viewModel.cycleTaskStatus(it) },
                        onUndoTick = { viewModel.restoreTaskSnapshot(it) },
                        onEditTask = { viewModel.openMyTaskDialog(it) },
                        onDeleteTask = { viewModel.deleteTask(it) },
                        onUndoDeleteTask = { viewModel.undoDeleteTask(it) },
                        onQuickAdd = { title ->
                            val cal = java.util.Calendar.getInstance()
                            viewModel.saveMyTask(
                                title = title,
                                description = "",
                                dueDateEpochMillis = com.example.data.local.startOfLocalDay(cal.timeInMillis),
                                hour = 12,
                                minute = 0,
                                priority = com.example.data.local.Priority.MEDIUM,
                                reminders = setOf(com.example.data.local.ReminderOption.AT_DEADLINE),
                                repeat = com.example.data.local.RepeatRule.NONE,
                                existing = null
                            )
                        },
                        onAddTaskClick = { viewModel.openMyTaskDialog(null) },
                        snackbarHostState = snackbarHostState,
                        onChecklistToggle = { t, i -> viewModel.toggleChecklistItem(t, i) }
                    )
                }
            }
        }
    }

    // The top bar of the tabs page. It is part of that page, so it moves with it when a page from More
    // that sits in the bar (which has its own top bar) takes its place.
    val mainTopBar: @Composable () -> Unit = {
        TopAppBar(
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_stat_unitask),
                                contentDescription = stringResource(R.string.main_unitask_logo),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            },
            actions = {
                IconButton(
                    onClick = { showSearch = true },
                    modifier = Modifier.testTag("top_bar_search_button")
                ) {
                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.common_search))
                }
                AnnouncementBell(
                    announcements,
                    openRequest = openBellRequest,
                    onOpenRequestHandled = { viewModel.onBellOpened() }
                ) { target ->
                    when {
                        target.startsWith("group:") -> viewModel.openGroup(target.removePrefix("group:"))
                        // Old notification history entries from the removed group chat.
                        target.startsWith("chat:") -> viewModel.openGroup(target.removePrefix("chat:"))
                        target == "tab:DEADLINES" -> viewModel.setTab(MainTab.DEADLINES)
                        target == "tab:TIMETABLE" -> viewModel.setTab(MainTab.TIMETABLE)
                        target == "tab:MYTASKS" -> viewModel.setTab(MainTab.MYTASKS)
                    }
                }
                ToolsButton(
                    timerActive = timerActive,
                    updateAvailable = updateAvailable,
                    onClick = { showTools = true }
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )
    }

    // One plain button per tab that adds what the tab lists (Groups has its own buttons).
    val addButton: @Composable (MainTab) -> Unit = { fabTab ->
        // A class needs a course and the class dialog cannot create one, so with no
        // real courses yet the Timetable button starts with the course instead.
        val hasRealCourses = allCourses.any { !it.isDeleted && !it.isMyTasksCourse() }
        val fabDescription = when (fabTab) {
            MainTab.DEADLINES -> stringResource(R.string.fab_add_assignment)
            MainTab.TIMETABLE ->
                if (hasRealCourses) stringResource(R.string.fab_add_class_slot)
                else stringResource(R.string.fab_add_course)
            MainTab.COURSES -> stringResource(R.string.fab_add_course)
            else -> stringResource(R.string.fab_add_task)
        }
        FloatingActionButton(
            onClick = {
                when (fabTab) {
                    MainTab.DEADLINES -> viewModel.openAddTaskDialog()
                    MainTab.TIMETABLE ->
                        if (hasRealCourses) viewModel.openAddSlotDialog() else viewModel.openAddCourseDialog()
                    MainTab.COURSES -> viewModel.openAddCourseDialog()
                    else -> viewModel.openMyTaskDialog(null)
                }
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
            modifier = Modifier.testTag("main_fab_button")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = fabDescription
            )
        }
    }

    // Holds the Settings sheet. It has no button here, and stays composed on every page, so Settings
    // can be opened from the bar or from a full-screen tab too.
    SettingsButton(
        currentUser = currentUser,
        onOpenCloudSheet = { viewModel.openCloudBackupSheet() },
        onRescheduleAllReminders = { viewModel.rescheduleAllReminders() },
        openRequest = settingsOpenRequest,
        onOpenRequestHandled = { settingsOpenRequest = null },
        showButton = false,
        onUpdateAvailableChanged = { updateAvailable = it }
    )

    Box(modifier = Modifier.fillMaxSize()) {
    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        snackbarHost = { if (fullScreenTab == null) SnackbarHost(snackbarHostState) },
        bottomBar = {
                // Hidden only while a page in the bar needs the whole screen (note editor, full screen timer).
                if (!(activeBarTool != null && barToolImmersive)) NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    windowInsets = NavigationBarDefaults.windowInsets
                ) {
                    barLayout.forEach { barItem ->
                        // The key keeps each item's own animation with it when the order changes.
                        androidx.compose.runtime.key(barItem) {
                            val barTab = barItem.mainTab()
                            val barLabel = stringResource(barItem.labelRes)
                            MainNavBarItem(
                                selected = if (barTab != null) {
                                    activeBarTool == null && barTabShown == barTab
                                } else {
                                    activeBarTool == barItem
                                },
                                onClick = {
                                    if (barTab != null) {
                                        barToolKey = null
                                        viewModel.setTab(barTab)
                                    } else if (barItem.opensInMainScreen) {
                                        // A page in the bar opens inside the main screen, like a tab.
                                        barToolKey = barItem.key
                                    } else {
                                        when (barItem) {
                                            BarItem.HELP -> showHelp = true
                                            BarItem.SETTINGS -> settingsOpenRequest = SettingsOpenRequest(null)
                                            else -> Unit
                                        }
                                    }
                                },
                                label = barLabel,
                                icon = barItem.icon,
                                // Only overdue work is flagged, because that is what needs attention.
                                // A glowing dot is enough; the numbers are on the tab itself.
                                showDot = when (barItem) {
                                    BarItem.DEADLINES -> overdueCount > 0
                                    BarItem.MYTASKS -> myTasksOverdueCount > 0
                                    BarItem.TIMER -> timerActive
                                    BarItem.SETTINGS -> updateAvailable
                                    else -> false
                                },
                                dotDescription = when (barItem) {
                                    BarItem.TIMER -> stringResource(R.string.bottom_bar_timer_active, barLabel)
                                    BarItem.SETTINGS -> stringResource(R.string.bottom_bar_update_available, barLabel)
                                    else -> null
                                },
                                testTag = barItem.barTestTag
                            )
                        }
                    }
                }
        },
        floatingActionButton = {
            // The add button scales and fades in and out, and keeps the last tab's action while it leaves.
            var fabTab by remember { mutableStateOf(MainTab.DEADLINES) }
            if (barTabShown != MainTab.GROUPS) fabTab = barTabShown
            AnimatedVisibility(
                visible = barTabShown != MainTab.GROUPS && activeBarTool == null,
                enter = scaleIn(animationSpec = tween(200, easing = LinearOutSlowInEasing), initialScale = 0.6f) +
                    fadeIn(animationSpec = tween(160)),
                exit = scaleOut(animationSpec = tween(140, easing = FastOutLinearInEasing), targetScale = 0.6f) +
                    fadeOut(animationSpec = tween(120))
            ) {
                addButton(fabTab)
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        fun barPosition(tab: MainTab): Int = barLayout.indexOfFirst { it.mainTab() == tab }
            .let { if (it >= 0) it else tab.ordinal + BottomBarLayout.MAX_ITEMS }
        // The tabs page (null) and the pages from More that sit in the bar change like one tab to another.
        AnimatedContent(
            targetState = activeBarTool,
            transitionSpec = {
                mainTabTransition(isRtl) { page ->
                    if (page == null) barPosition(barTabShown) else barLayout.indexOf(page)
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "main_pages"
        ) { tool ->
            if (tool != null) {
                EmbeddedBarTool(
                    item = tool,
                    bottomPadding = innerPadding.calculateBottomPadding(),
                    onLeave = leaveBarTool,
                    onImmersiveChange = { barToolImmersive = it }
                )
            } else Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                mainTopBar()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                            end = innerPadding.calculateEndPadding(LocalLayoutDirection.current)
                        )
                ) {
                    if (showNotificationBanner) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                .testTag("notification_permission_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.main_enable_deadline_reminders),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(R.string.main_tap_here_to_receive_deadline),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                IconButton(
                                    onClick = { showNotificationBanner = false },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.common_dismiss),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (needsExactAlarmAccess) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        try {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                    "package:${context.packageName}".toUri()
                                                )
                                            )
                                        } catch (_: Exception) {
                                            Toast.makeText(context, resources.getString(R.string.toast_no_app_can_open_this_2), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                                .testTag("exact_alarm_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.main_allow_exact_reminders),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(R.string.main_tap_to_open_the_setting),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }



                    PullToRefreshBox(
                        modifier = Modifier.fillMaxSize(),
                        isRefreshing = isRefreshing,
                        onRefresh = { viewModel.refreshData() },
                        state = pullRefreshState
                    ) {
                        AnimatedContent(
                            targetState = barTabShown,
                            transitionSpec = {
                                // Slide towards where the tab sits in the bar, however the person ordered it.
                                mainTabTransition(isRtl) { barPosition(it) }
                            },
                            label = "main_tabs"
                        ) { tab ->
                            tabContent(tab)
                        }
                    }
                }
            }
        }
    }
    // A main tab opened from More: full screen, with its own top bar and a way back.
    ScreenOverlay(visible = fullScreenTab != null, onPredictiveBack = { viewModel.setTab(barTabShown) }) {
        val shownTab = lastFullScreenTab
        val barItem = BarItem.entries.first { it.mainTab() == shownTab }
        Scaffold(
            modifier = Modifier.fillMaxSize().testTag("full_screen_tab"),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(barItem.labelRes)) },
                    navigationIcon = {
                        IconButton(
                            onClick = { viewModel.setTab(barTabShown) },
                            modifier = Modifier.testTag("full_screen_tab_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            snackbarHost = { if (fullScreenTab != null) SnackbarHost(snackbarHostState) },
            floatingActionButton = { if (shownTab != MainTab.GROUPS) addButton(shownTab) }
        ) { padding ->
            PullToRefreshBox(
                modifier = Modifier.fillMaxSize().padding(padding),
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.refreshData() },
                state = rememberPullToRefreshState()
            ) {
                tabContent(shownTab)
            }
        }
    }
        // Course detail slides in over the tabs, so the tabs underneath keep their scroll position.
    AnimatedVisibility(
        visible = detailCourse != null,
        enter = slideInHorizontally(animationSpec = tween(220), initialOffsetX = { it / 5 }) +
            fadeIn(animationSpec = tween(220)),
        exit = slideOutHorizontally(animationSpec = tween(180), targetOffsetX = { it / 5 }) +
            fadeOut(animationSpec = tween(180))
    ) {
        lastDetailCourse.value?.let { detail ->
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                CourseDetailSheet(
                    courseWithCount = detail,
                    tasks = allTasksWithCourse.filter { it.task.courseId == detail.course.id },
                    slots = allLectureSlots.filter { it.slot.courseId == detail.course.id },
                    onBack = { viewModel.closeCourseDetail() },
                    onEditCourse = { viewModel.openEditCourseDialog(it) },
                    onDeleteCourse = { viewModel.deleteCourse(it) },
                    onAddTask = { courseId -> viewModel.openAddTaskDialog(courseId) },
                    onAddSlot = { courseId -> viewModel.openAddSlotDialog(courseId) },
                    onEditSlot = { viewModel.openEditSlotDialog(it) },
                    onDeleteSlot = { viewModel.deleteLectureSlot(it) },
                    onUndoDeleteSlot = { viewModel.undoDeleteLectureSlot(it) },
                    onStatusCycle = { viewModel.cycleTaskStatus(it) },
                    onEditTask = { viewModel.openEditTaskDialog(it) },
                    onDeleteTask = { viewModel.deleteTask(it) },
                    onUndoDeleteTask = { viewModel.undoDeleteTask(it) },
                    onChecklistToggle = { t, i -> viewModel.toggleChecklistItem(t, i) }
                )
            }
        }
    }
    }
    if (showBackgroundSetupDialog) {
        BackgroundSetupDialog(
            onDismiss = { showBackgroundSetupDialog = false }
        )
    }

    if (shouldShowDriveMigration &&
        announcements.popup.isEmpty() &&
        !showBackgroundSetupDialog &&
        !isCloudBackupSheetOpen &&
        !isAddEditTaskDialogOpen &&
        !isAddEditCourseDialogOpen &&
        !isAddEditSlotDialogOpen &&
        !isMyTaskDialogOpen &&
        !showNotes &&
        !showTools &&
        !showTimer &&
        !showRecentlyDeleted &&
        !showProgress &&
        !showArchivedSemesters &&
        !showSearch
    ) {
        DriveMigrationDialog(
            onDismiss = { hasShownMigrationDialogThisSession = true }
        )
    }

    if (isAddEditTaskDialogOpen) {
        AddEditTaskDialog(
            courses = allCourses,
            taskToEdit = taskToEdit,
            existingAttachments = taskAttachmentsToEdit,
            initialCourseId = preselectedCourseId,
            onDismiss = { viewModel.closeTaskDialog() },
            onDeleteExistingAttachment = { viewModel.deleteTaskAttachment(it) },
            onSave = { title, desc, courseId, dueDate, hour, min, priority, status, reminder, newAtt ->
                viewModel.saveTask(title, desc, courseId, dueDate, hour, min, priority, status, reminder, newAtt)
                if (reminder.isNotEmpty()) onReminderSaved()
            },
            onNeedCreateCourse = {
                viewModel.closeTaskDialog()
                viewModel.openAddCourseDialog()
            }
        )
    }

    if (isAddEditCourseDialogOpen) {
        AddEditCourseDialog(
            courseToEdit = courseToEdit,
            onDismiss = { viewModel.closeCourseDialog() },
            onSave = { name, code, instructor, color, location ->
                viewModel.saveCourse(name, code, instructor, color, location)
            },
            duplicateError = courseSaveError,
            onClearDuplicateError = { viewModel.clearCourseSaveError() },
            archivedConflict = courseArchivedConflict,
            onCheckArchivedCode = { code ->
                viewModel.findArchivedCourseByCode(code)?.archivedSemester
            },
            onRestoreSemester = { semesterName ->
                viewModel.restoreSemester(semesterName) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            message = uiResources.getString(R.string.msg_restored_semester, semesterName),
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                viewModel.closeCourseDialog()
            }
        )
    }

    if (isAddEditSlotDialogOpen) {
        AddEditLectureSlotDialog(
            courses = allCourses,
            slotToEdit = slotToEdit,
            existingSlots = allLectureSlots,
            preselectedCourseId = preselectedCourseIdForSlot,
            preselectedDay = preselectedDayForSlot,
            onDismiss = { viewModel.closeSlotDialog() },
            onSave = { courseId, dayOfWeek, startHour, startMinute, endHour, endMinute, classroom, instructor ->
                viewModel.saveLectureSlot(courseId, dayOfWeek, startHour, startMinute, endHour, endMinute, classroom, instructor)
            }
        )
    }

    if (isCloudBackupSheetOpen) {
        CloudBackupSheet(
            currentUser = currentUser,
            onDismiss = { viewModel.closeCloudBackupSheet() },
            onAuthChanged = { viewModel.refreshAuth() }
        )
    }

    if (isMyTaskDialogOpen) {
        MyTaskDialog(
            taskToEdit = myTaskToEdit,
            onDismiss = { viewModel.closeMyTaskDialog() },
            onSave = { title, desc, dueEpoch, hour, min, priority, reminders, repeat, autoDelete ->
                viewModel.saveMyTask(title, desc, dueEpoch, hour, min, priority, reminders, repeat, myTaskToEdit, autoDelete)
                if (reminders.isNotEmpty()) onReminderSaved()
            }
        )
    }

    if (showTools) {
        ToolsSheet(
            tools = tools,
            onDismiss = { showTools = false }
        )
    }

    if (showHelp) {
        FeatureGuideDialog(onDismiss = { showHelp = false })
    }

    if (showCustomizeBar) {
        CustomizeBottomBarDialog(
            layout = barLayout,
            onChange = { newLayout ->
                barLayout = newLayout
                barPrefs.layout = newLayout
                // A page that was taken out of the bar no longer opens inside the main screen.
                if (BarItem.entries.none { it.key == barToolKey && it in newLayout }) barToolKey = null
                // Hiding the tab that is open moves to the first tab still in the bar.
                val tabsLeft = newLayout.mapNotNull { it.mainTab() }
                if (tabsLeft.isNotEmpty() && currentTab !in tabsLeft) viewModel.setTab(tabsLeft.first())
            },
            onDismiss = { showCustomizeBar = false }
        )
    }

    ScreenOverlay(visible = showNotes) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            NotesHost(onClose = { showNotes = false })
        }
    }

    ScreenOverlay(visible = showTimer) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            TimerScreen(onClose = { showTimer = false })
        }
    }

    ScreenOverlay(visible = showProgress, onPredictiveBack = { showProgress = false }) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            ProgressScreen(onClose = { showProgress = false })
        }
    }

    ScreenOverlay(visible = showRecentlyDeleted, onPredictiveBack = { showRecentlyDeleted = false }) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            RecentlyDeletedScreen(onClose = { showRecentlyDeleted = false })
        }
    }

    ScreenOverlay(visible = showArchivedSemesters, onPredictiveBack = { showArchivedSemesters = false }) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            ArchivedSemestersScreen(
                semesters = archivedSemesters,
                onRestoreSemester = { semesterName ->
                    viewModel.restoreSemester(semesterName) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                message = uiResources.getString(R.string.msg_restored_semester, semesterName),
                                duration = SnackbarDuration.Short
                            )
                        }
                    }
                },
                onDeleteSemesterForever = { semesterName ->
                    viewModel.deleteSemesterForever(semesterName) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                message = uiResources.getString(R.string.msg_deleted_semester, semesterName),
                                duration = SnackbarDuration.Short
                            )
                        }
                    }
                },
                onClose = { showArchivedSemesters = false }
            )
        }
    }

    ScreenOverlay(visible = showSearch) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            SearchScreen(
                onClose = { showSearch = false },
                onNavigateToPersonalTask = { taskWithCourse, isMyTask ->
                    showSearch = false
                    if (isMyTask) {
                        viewModel.setTab(MainTab.MYTASKS)
                        viewModel.openMyTaskDialog(taskWithCourse.task)
                    } else {
                        viewModel.setTab(MainTab.DEADLINES)
                        viewModel.openEditTaskDialog(taskWithCourse.task)
                    }
                },
                onNavigateToGroupTask = { taskTitle ->
                    showSearch = false
                    viewModel.setTab(MainTab.DEADLINES)
                    viewModel.onSearchQueryChange(taskTitle)
                },
                onNavigateToCourse = { courseId ->
                    showSearch = false
                    viewModel.setTab(MainTab.COURSES)
                    viewModel.openCourseDetail(courseId)
                },
                onRestoreSemester = { semesterName ->
                    viewModel.restoreSemester(semesterName) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                message = uiResources.getString(R.string.msg_restored_semester, semesterName),
                                duration = SnackbarDuration.Short
                            )
                        }
                    }
                },
                onNavigateToSettings = { page, opensAccount ->
                    showSearch = false
                    if (opensAccount) {
                        viewModel.openCloudBackupSheet()
                    } else {
                        settingsOpenRequest = SettingsOpenRequest(page)
                    }
                },
                groupTasks = groupEntryByItemId.values.map { it.toTaskWithCourse() }
            )
        }
    }

    if (showArchiveCoursesSheet) {
        ArchiveCoursesSheet(
            courses = activeCoursesForArchive,
            existingSemesterNames = archivedSemesters.map { it.name },
            onConfirmArchive = { courseIds, semesterName ->
                showArchiveCoursesSheet = false
                viewModel.archiveCourses(courseIds, semesterName) {
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val courseLabel = context.resources.getQuantityString(R.plurals.counts_courses, courseIds.size, courseIds.size)
                        val result = snackbarHostState.showSnackbar(
                            message = uiResources.getString(R.string.msg_archived_courses_to_semester, courseLabel, semesterName),
                            actionLabel = uiResources.getString(R.string.common_undo),
                            duration = SnackbarDuration.Short
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.undoArchive(courseIds)
                        }
                    }
                }
            },
            onDismiss = { showArchiveCoursesSheet = false }
        )
    }

    markdownViewerState?.let { mState ->
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MarkdownFileViewer(
                state = mState,
                onClose = { viewModel.closeMarkdownViewer() },
                onSaveToNotes = { displayName, content ->
                    viewModel.saveMarkdownToNotes(displayName, content)
                },
                onOpenSavedNote = { noteId ->
                    viewModel.closeMarkdownViewer()
                    viewerEditorSession = NoteEditorSessions.next()
                    openedNoteIdFromViewer = noteId
                }
            )
        }
    }

    openedNoteIdFromViewer?.let { targetId ->
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            NoteEditorScreen(
                noteId = targetId,
                viewModelSession = viewerEditorSession,
                onClose = { openedNoteIdFromViewer = null },
                onDeleted = { openedNoteIdFromViewer = null }
            )
        }
    }

    // Last, so it sits on top of everything else
    crashReport?.let { report ->
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            CrashReportScreen(
                report = report,
                onDismiss = { viewModel.dismissCrashReport() }
            )
        }
    }
    }
}

/**
 * One item of the main navigation bar at the bottom.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.MainNavBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    icon: ImageVector,
    testTag: String,
    // An optional number badge.
    count: Int = 0,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primary,
    badgeContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    // A glowing dot with no number, for tabs that only need to say "look here" (overdue tasks).
    showDot: Boolean = false,
    // What TalkBack says about the dot; overdue tasks unless the item says otherwise.
    dotDescription: String? = null
) {
    // The icon gives a small springy pop when its tab is picked, on top of the indicator
    // animation the bar already has.
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.14f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "nav_icon_scale"
    )
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
        colors = NavigationBarItemDefaults.colors(
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        icon = {
            if (showDot) {
                Box(modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale }) {
                    Icon(
                        imageVector = icon,
                        contentDescription = dotDescription ?: stringResource(R.string.main_overdue_tasks, label),
                        modifier = Modifier.size(24.dp)
                    )
                    OverdueGlowDot(
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-3).dp)
                    )
                }
            } else {
                BadgedBox(
                    modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                    badge = {
                        if (count > 0) {
                            Badge(
                                containerColor = badgeContainerColor,
                                contentColor = badgeContentColor
                            ) {
                                Text(if (count > 99) "99+" else "$count")
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        },
        label = {
            ShrinkToFitText(
                text = label,
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                minFontSize = 9.sp
            )
        }
    )
}
