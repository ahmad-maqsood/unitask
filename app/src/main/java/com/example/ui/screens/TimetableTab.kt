package com.example.ui.screens

import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.util.runLogged
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import java.util.Locale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha
import com.example.Repositories
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import com.example.reminder.ClassReminderScheduler
import com.example.util.WeekParity
import com.example.util.WeekType
import com.example.util.buildTimetableIcs
import com.example.util.cleanClassroom
import com.example.util.findConflicts
import com.example.util.weekTypeOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ringsAlarm
import com.example.data.local.Course
import com.example.data.local.LectureSlot
import com.example.data.local.LectureSlotWithCourse
import com.example.data.local.TaskWithCourse
import java.util.Calendar
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import com.example.ui.theme.rememberCourseColor
@Composable
fun TimetableTab(
    allSlots: List<LectureSlotWithCourse>,
    allTasks: List<TaskWithCourse>,
    courses: List<Course>,
    onAddSlotClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectedDayChange: (Int) -> Unit = {},
    onEditSlot: (LectureSlot) -> Unit,
    onDeleteSlot: (LectureSlot) -> Unit,
    onTaskClick: (TaskWithCourse) -> Unit,
    onRescheduleAllReminders: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Current system day of week (1 = Mon ... 7 = Sun)
    fun currentDayOfWeek(): Int {
        val cal = Calendar.getInstance()
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
    }

    var todayDayOfWeek by remember { mutableIntStateOf(currentDayOfWeek()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            val updated = currentDayOfWeek()
            if (updated != todayDayOfWeek) {
                todayDayOfWeek = updated
            }
        }
    }

    var selectedDay by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(todayDayOfWeek) }
    val currentParity = remember { WeekParity.currentWeekType(context) }
    val defaultWeekFilter = when (currentParity) {
        WeekType.A -> "Week A"
        WeekType.B -> "Week B"
        else -> "All"
    }
    var selectedWeekFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(defaultWeekFilter) }

    val hasAlternatingSlots = remember(allSlots) {
        allSlots.any { weekTypeOf(it.slot) != WeekType.ALL }
    }
    var isCardDismissed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var currentAnchor by remember { mutableStateOf(WeekParity.getWeekAAnchor(context)) }
    val conflictFallbackLabel = stringResource(R.string.label_class)
    val conflicts = remember(allSlots, conflictFallbackLabel) { findConflicts(allSlots, conflictFallbackLabel) }

    // Tell the rest of the app which day is showing, so "Add class" starts on that day.
    androidx.compose.runtime.LaunchedEffect(selectedDay) { onSelectedDayChange(selectedDay) }

    // Slots for a day and the chosen week, sorted chronologically
    fun slotsOn(day: Int): List<LectureSlotWithCourse> =
        allSlots.filter { it.slot.dayOfWeek == day }
            .filter { slotWithCourse ->
                val type = weekTypeOf(slotWithCourse.slot)
                when (selectedWeekFilter) {
                    "Week A" -> type == WeekType.ALL || type == WeekType.A
                    "Week B" -> type == WeekType.ALL || type == WeekType.B
                    else -> true
                }
            }
            .sortedWith(compareBy({ it.slot.startHour }, { it.slot.startMinute }))

    val dayLabel = DaysOfWeekLabels.find { it.first == selectedDay }?.second?.let {
        if (selectedDay == todayDayOfWeek) stringResource(R.string.timetable_day_today, it) else it
    } ?: stringResource(R.string.timetable_day_fallback)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (hasAlternatingSlots && currentAnchor == null && !isCardDismissed) {
            item(key = "week_parity_prompt_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.timetable_which_week_is_this_week),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { isCardDismissed = true },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.common_dismiss),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.timetable_set_your_schedule_parity_so),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    WeekParity.setThisWeekType(context, WeekType.A)
                                    currentAnchor = WeekParity.getWeekAAnchor(context)
                                    selectedWeekFilter = "Week A"
                                    onRescheduleAllReminders()
                                    scope.launch(Dispatchers.IO) {
                                        runLogged("Class reminder reschedule") {
                                            ClassReminderScheduler(context).rescheduleAll(com.example.data.local.AppDatabase.getDatabase(context))
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.timetable_week_a))
                            }
                            Button(
                                onClick = {
                                    WeekParity.setThisWeekType(context, WeekType.B)
                                    currentAnchor = WeekParity.getWeekAAnchor(context)
                                    selectedWeekFilter = "Week B"
                                    onRescheduleAllReminders()
                                    scope.launch(Dispatchers.IO) {
                                        runLogged("Class reminder reschedule") {
                                            ClassReminderScheduler(context).rescheduleAll(com.example.data.local.AppDatabase.getDatabase(context))
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.timetable_week_b))
                            }
                        }
                    }
                }
            }
        }

        // Day of Week Selector Bar
        item(key = "day_selector_bar") {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.timetable_weekly_lecture_schedule),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(DaysOfWeekLabels, key = { it.first }) { (dayInt, label) ->
                        val isSelected = selectedDay == dayInt
                        val isToday = dayInt == todayDayOfWeek

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                isToday -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = when {
                                isSelected -> MaterialTheme.colorScheme.onPrimary
                                isToday -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedDay = dayInt }
                                .testTag("timetable_day_tab_$dayInt")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium
                                )
                                if (isToday) {
                                    Text(
                                        text = stringResource(R.string.my_tasks_today),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.85f
                                    )
                                }
                            }
                        }
                    }
                }

                // Bi-weekly schedule filter (All, Week A, Week B)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("All", "Week A", "Week B").forEach { w ->
                        FilterChip(
                            selected = selectedWeekFilter == w,
                            onClick = { selectedWeekFilter = w },
                            label = { ShrinkToFitText(text = when (w) { "All" -> stringResource(R.string.timetable_all_weeks); "Week A" -> stringResource(R.string.timetable_week_a); else -> stringResource(R.string.timetable_week_b) }, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // The slots (or the empty card) for the chosen day sit in one item, so that changing day
        // can slide them sideways in the direction of the change, like the main tabs do.
        item(key = "day_content") {
            val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            AnimatedContent(
                targetState = selectedDay,
                transitionSpec = {
                    // 1 means the new day arrives from the right, -1 from the left.
                    val direction = if ((targetState >= initialState) != isRtl) 1 else -1
                    (slideInHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                        initialOffsetX = { direction * it / 6 }
                    ) + fadeIn(animationSpec = tween(durationMillis = 200, delayMillis = 60))) togetherWith
                        (slideOutHorizontally(
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                            targetOffsetX = { -direction * it / 6 }
                        ) + fadeOut(animationSpec = tween(durationMillis = 100)))
                },
                label = "timetable_day"
            ) { day ->
                // Worked out from `day`, not from the selected day, so the day that is sliding
                // out keeps showing its own classes.
                val slotsForDay = slotsOn(day)
                if (slotsForDay.isEmpty()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .testTag("empty_timetable_card"),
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
                                modifier = Modifier.size(60.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            val emptyDayLabel = DaysOfWeekLabels.find { it.first == day }?.second ?: stringResource(R.string.timetable_this_day)
                            // First time: nothing on any day yet. Otherwise this one day is just free.
                            val noClassesAtAll = allSlots.isEmpty()
                            Text(
                                text = if (noClassesAtAll) stringResource(R.string.timetable_add_first_class) else stringResource(R.string.timetable_no_classes_for_day, emptyDayLabel),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = if (noClassesAtAll) {
                                    stringResource(R.string.timetable_empty_no_classes)
                                } else {
                                    stringResource(R.string.timetable_empty_free_day)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Button(
                                onClick = onAddSlotClick,
                                modifier = Modifier.testTag("timetable_empty_add_button")
                            ) {
                                Text(if (allSlots.isEmpty()) "+ Add Your First Class" else "+ Add Class for $emptyDayLabel")
                            }
                        }
                    }
                } else {
                    // animateContentSize keeps the list smooth when a class is added or removed
                    // while the day stays the same.
                    Column(
                        modifier = Modifier.fillMaxWidth().animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        slotsForDay.forEachIndexed { index, slotWithCourse ->
                            TimetableSlotCard(
                                slotWithCourse = slotWithCourse,
                                allTasks = allTasks,
                                onEditClick = { onEditSlot(slotWithCourse.slot) },
                                onDeleteClick = { onDeleteSlot(slotWithCourse.slot) },
                                onTaskClick = onTaskClick,
                                conflictsWith = conflicts[slotWithCourse.slot.id].orEmpty()
                            )

                            if (index < slotsForDay.lastIndex) {
                                val nextSlot = slotsForDay[index + 1].slot
                                val currentEnd = slotWithCourse.slot.endHour * 60 + slotWithCourse.slot.endMinute
                                val nextStart = nextSlot.startHour * 60 + nextSlot.startMinute
                                val gap = nextStart - currentEnd
                                if (gap >= 15) {
                                    TimetableBreakIndicator(gapMinutes = gap)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Calendar export sits at the end of the list, away from the day and week filters, so it
        // is clear that it adds the whole timetable and not just the day shown above.
        if (allSlots.isNotEmpty()) item(key = "export_timetable_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { exportTimetableToIcs(context, allSlots) }
                    .testTag("timetable_export_ics_button"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.timetable_add_full_timetable_to_calendar),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.timetable_exports_every_class_from_all),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableBreakIndicator(gapMinutes: Int) {
    val durationText = if (gapMinutes >= 60) {
        val h = gapMinutes / 60
        val m = gapMinutes % 60
        if (m > 0) "${h}h ${m}m free" else "${h}h free"
    } else {
        "${gapMinutes}m free"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = "☕", style = MaterialTheme.typography.labelSmall)
                Text(
                    text = stringResource(R.string.timetable_until_next_class, durationText),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

private fun exportTimetableToIcs(context: Context, slots: List<LectureSlotWithCourse>) {
    if (slots.isEmpty()) {
        com.example.ui.AppMessages.show(context.getString(R.string.msg_no_classes_to_export))
        return
    }

    val anchorMillis = WeekParity.getWeekAAnchor(context)
    val hasAlternating = slots.any { weekTypeOf(it.slot) != WeekType.ALL }
    if (hasAlternating && anchorMillis == null) {
        com.example.ui.AppMessages.show(
            context.getString(R.string.timetable_anchor_not_set),
            long = true
        )
    }

    val icsContent = buildTimetableIcs(slots, anchorMillis, defaultTitle = context.getString(R.string.label_lecture))

    val exportsDir = java.io.File(context.cacheDir, "exports")
    if (!exportsDir.exists()) {
        exportsDir.mkdirs()
    }
    val file = java.io.File(exportsDir, "unitask_timetable.ics")
    val uri = try {
        file.writeText(icsContent, Charsets.UTF_8)
        androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    } catch (_: Exception) {
        null
    }

    if (uri != null) {
        // Primary action: Intent.ACTION_VIEW with setDataAndType(uri, "text/calendar")
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "text/calendar")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(viewIntent)
            return
        } catch (_: ActivityNotFoundException) {
            // Fallback: ACTION_SEND chooser with type "text/calendar"
            try {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/calendar"
                    clipData = ClipData.newRawUri("", uri)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.timetable_export_chooser_title)))
                return
            } catch (_: Exception) {
                // Fall through to last fallback
            }
        }
    }

    // Last fallback: plain-text share with a message explaining that no calendar app could open the file.
    com.example.ui.AppMessages.show(context.getString(R.string.msg_no_calendar_app_could_open_file), long = true)
    try {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, icsContent)
        }
        context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.timetable_export_chooser_title)))
    } catch (_: Exception) {
        // Nothing more we can do
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimetableSlotCard(
    slotWithCourse: LectureSlotWithCourse,
    allTasks: List<TaskWithCourse>,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onTaskClick: (TaskWithCourse) -> Unit,
    modifier: Modifier = Modifier,
    conflictsWith: List<String> = emptyList()
) {
    val context = LocalContext.current
    val slot = slotWithCourse.slot
    val course = slotWithCourse.course
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isExpanded by remember { mutableStateOf(false) }
    // Turned off: the class stays in the timetable but has no reminders (saved in the database).
    val isSlotEnabled = slot.isEnabled
    val slotScope = rememberCoroutineScope()
    // The next date this weekly class takes place, and whether it is cancelled on this phone.
    val cancelledKeys by com.example.reminder.CancelledClassStore.keysFlow(context).collectAsStateWithLifecycle()
    val nextOccurrence = remember(slot, cancelledKeys) {
        com.example.reminder.CancelledClassStore.nextOccurrenceMillis(context, slot)
    }
    val nextCancelled = nextOccurrence != null &&
        com.example.reminder.CancelledClassStore.keyOf(slot.id, nextOccurrence) in cancelledKeys
    val nextDateText = nextOccurrence?.let {
        android.text.format.DateUtils.formatDateTime(
            context, it,
            android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY or android.text.format.DateUtils.FORMAT_SHOW_DATE or
                android.text.format.DateUtils.FORMAT_ABBREV_ALL
        )
    }

    val courseColor = rememberCourseColor(course?.colorHex)

    val pendingCourseTasks = remember(allTasks, slot.courseId) {
        allTasks.filter { it.task.courseId == slot.courseId && it.task.status != com.example.data.local.TaskStatus.COMPLETED }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isSlotEnabled) 1f else 0.6f)
            .testTag("timetable_slot_${slot.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
               Row(
            modifier = Modifier
                .fillMaxWidth()
                // Left colour bar, as tall as the card whatever it contains.
                .drawBehind {
                    drawRect(color = courseColor, size = Size(6.dp.toPx(), size.height))
                }
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 20.dp, top = 14.dp, end = 14.dp, bottom = 14.dp)
            ) {
                // Time Range and Dropdown Menu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f, fill = false),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = courseColor.copy(alpha = 0.15f),
                            contentColor = courseColor
                        ) {
                            Text(
                                text = course?.code ?: stringResource(R.string.label_class),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }

                        if (!isSlotEnabled) {
                            TurnedOffChip(modifier = Modifier.testTag("timetable_slot_off_chip_${slot.id}"))
                        }

                        if (isSlotEnabled && nextCancelled && nextDateText != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.testTag("timetable_slot_cancelled_chip_${slot.id}")
                            ) {
                                Text(
                                    text = stringResource(R.string.timetable_class_cancelled_on, nextDateText),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(
                                text = com.example.util.TimeFormatter.formatTimeRange(
                                    slot.startHour, slot.startMinute,
                                    slot.endHour, slot.endMinute
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (conflictsWith.isNotEmpty()) {
                            val conflictText = if (conflictsWith.size <= 2) {
stringResource(R.string.timetable_overlaps_format, conflictsWith.joinToString(", "))
                            } else {
                                stringResource(R.string.timetable_overlaps_more_format, conflictsWith.take(2).joinToString(", "), conflictsWith.size - 2)
                            }
                            val conflictDescription = stringResource(R.string.timetable_conflict_description_format, conflictsWith.joinToString(", "))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.semantics { contentDescription = conflictDescription }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = conflictDescription,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = conflictText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("timetable_slot_menu_${slot.id}")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.timetable_slot_actions))
                        }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            TurnOnOffMenuItem(
                                isEnabled = isSlotEnabled,
                                turnOffLabel = stringResource(R.string.timetable_turn_off_class),
                                turnOnLabel = stringResource(R.string.timetable_turn_on_class),
                                onClick = {
                                    showMenu = false
                                    slotScope.launch {
                                        Repositories.app(context).setLectureSlotEnabled(slot.id, !isSlotEnabled)
                                    }
                                },
                                modifier = Modifier.testTag("timetable_slot_toggle_enabled_${slot.id}")
                            )
                            if (isSlotEnabled && nextOccurrence != null && nextDateText != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (nextCancelled) R.string.timetable_restore_class_on else R.string.timetable_cancel_class_on,
                                                nextDateText
                                            )
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        slotScope.launch {
                                            Repositories.app(context).setClassCancelledOn(slot.id, nextOccurrence, !nextCancelled)
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.Default.EventBusy, contentDescription = null) },
                                    modifier = Modifier.testTag("timetable_slot_cancel_date_${slot.id}")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.timetable_edit_class_slot)) },
                                onClick = {
                                    showMenu = false
                                    onEditClick()
                                },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.timetable_delete_slot), color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showMenu = false
                                    showDeleteConfirm = true
                                },
                                modifier = Modifier.testTag("timetable_slot_delete_item_${slot.id}"),
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            )
                        }
                        if (showDeleteConfirm) {
                            ConfirmDeleteDialog(
                                title = stringResource(R.string.course_detail_delete_class),
                                message = stringResource(R.string.timetable_will_be_moved_to_recently, course?.code ?: "This class"),
                                onConfirm = onDeleteClick,
                                onDismiss = { showDeleteConfirm = false }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Course Name
                Text(
                    text = course?.name ?: stringResource(R.string.label_lecture),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Classroom and Instructor
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val classroom = slot.classroom.ifBlank { course?.location ?: "" }
                    if (classroom.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = classroom,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val instructor = slot.instructor.ifBlank { course?.instructor ?: "" }
                    if (instructor.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = instructor,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Expandable Section: Pending Assignments
                if (pendingCourseTasks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { isExpanded = !isExpanded }
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Assignment, contentDescription = null, tint = courseColor, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = stringResource(R.string.timetable_pending_assignment, pendingCourseTasks.size, if (pendingCourseTasks.size > 1) "s" else ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(
                                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            AnimatedVisibility(visible = isExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    pendingCourseTasks.forEach { t ->
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onTaskClick(t) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = t.task.title,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 8.dp)
                                                )
                                                if (t.task.ringsAlarm) AlarmBadge()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }


    }
}

        }
    }

