package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.util.parseChecklist
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.util.DateFormats
import com.example.data.local.RepeatRule
import com.example.data.local.isMyTasksCourse
import com.example.data.local.repeat
import com.example.data.groups.GroupTaskEntry
import com.example.util.AttachmentManager
import com.example.data.local.TaskItem
import com.example.data.local.ringsAlarm
import com.example.data.local.TaskStatus
import com.example.data.local.TaskWithCourse
import com.example.ui.theme.StatusDoneBgDark
import com.example.ui.theme.StatusDoneBgLight
import com.example.ui.theme.StatusDoneFgDark
import com.example.ui.theme.StatusDoneFgLight
import com.example.ui.theme.isDarkTheme
import androidx.compose.material.icons.filled.Snooze
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.reminder.SnoozeStore
import java.util.Calendar
import com.example.data.local.deadlineMillis
import java.util.Date
import java.util.Locale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.defaultMinSize
import com.example.ui.theme.rememberCourseColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskCard(
    taskWithCourse: TaskWithCourse,
    onStatusCycle: (TaskItem) -> Unit,
    onEditClick: (TaskItem) -> Unit,
    onDeleteClick: (TaskItem) -> Unit,
    modifier: Modifier = Modifier,
    // Set for tasks that come from a group: shows who added it and limits the menu.
    groupEntry: GroupTaskEntry? = null,
    onChecklistToggle: ((TaskItem, Int) -> Unit)? = null
) {
    val task = taskWithCourse.task
    val course = taskWithCourse.course
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    var showMenu by remember { mutableStateOf(false) }

    val courseColor = rememberCourseColor(course?.colorHex)

    val isMyTask = course?.isMyTasksCourse() == true
    val leftStripColor = courseColor

    val isCompleted = task.status == TaskStatus.COMPLETED
    // Turned off: kept in the list, but no reminders, no alarm and never shown as overdue.
    val isEnabled = task.isEnabled
    val toggleEnabled = rememberTaskEnabledToggle(groupEntry)

    // Calculate relative due text
    val dueText = remember(task.dueDateEpochMillis, task.dueTimeHour, task.dueTimeMinute) {
        formatDueDate(context, task.dueDateEpochMillis, task.dueTimeHour, task.dueTimeMinute)
    }

    val isOverdue = remember(task.dueDateEpochMillis, task.dueTimeHour, task.dueTimeMinute, task.status, isEnabled) {
        isEnabled && task.status != TaskStatus.COMPLETED && task.deadlineMillis < System.currentTimeMillis()
    }
    // In-app snooze (see SnoozeStore): one extra reminder at a time the user picks.
    var showSnooze by remember { mutableStateOf(false) }
    val snoozes by SnoozeStore.untilByTask(context).collectAsStateWithLifecycle()
    val snoozedUntil = snoozes[task.id]?.takeIf { it > System.currentTimeMillis() && !isCompleted && isEnabled }
    if (showSnooze) {
        SnoozeDialog(
            taskWithCourse = taskWithCourse,
            groupEntry = groupEntry,
            currentUntil = snoozedUntil,
            onDismiss = { showSnooze = false }
        )
    }
    val cardColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (isCompleted) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = androidx.compose.animation.core.tween(250),
        label = "task_card_color"
    )
    // Finishing a task settles the card: it sinks flat, and the title fades to its muted colour
    // while the line goes through it.
    val cardElevation by animateDpAsState(
        targetValue = if (isCompleted) 0.dp else 2.dp,
        animationSpec = tween(250),
        label = "task_card_elevation"
    )
    val titleColor by animateColorAsState(
        targetValue = if (isCompleted) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(250),
        label = "task_title_color"
    )
    Card(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isEnabled) 1f else 0.6f)
            .testTag("task_item_${task.id}")
            .clickable { onEditClick(task) },
        shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = cardElevation)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Left colour strip, as tall as the card whatever it contains.
                .drawBehind {
                    drawRect(color = leftStripColor, size = Size(6.dp.toPx(), size.height))
                }
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 20.dp, top = 10.dp, end = 14.dp, bottom = 12.dp)
            ) {
                // The course badge and the title are each written once. The top row shows the course badge
                // (or the title, for My tasks) beside the menu button, so no empty row is left above the title.
                val showCourseBadge = !isMyTask
                val titleContent: @Composable () -> Unit = {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = if (isCompleted) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val courseBadgeContent: @Composable () -> Unit = {
                    val badgeText = remember(course, groupEntry) {
                        if (course == null) {
                            "General"
                        } else if (groupEntry != null) {
                            val hasSpecificCourse = !course.code.equals(groupEntry.groupName, ignoreCase = true)
                            if (hasSpecificCourse) {
                                if (course.name.isNotBlank() && !course.name.equals(course.code, ignoreCase = true)) {
                                    "${groupEntry.groupName} • ${course.code} • ${course.name}"
                                } else {
                                    "${groupEntry.groupName} • ${course.code}"
                                }
                            } else {
                                groupEntry.groupName
                            }
                        } else {
                            if (course.name.isNotBlank() && !course.name.equals(course.code, ignoreCase = true)) {
                                "${course.code} • ${course.name}"
                            } else {
                                course.code
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = courseColor.copy(alpha = 0.15f),
                        contentColor = courseColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (groupEntry != null) {
                                Icon(
                                    imageVector = Icons.Default.Groups,
                                    contentDescription = stringResource(R.string.current_next_class_card_group_task),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        if (showCourseBadge) courseBadgeContent() else titleContent()
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("task_menu_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.group_task_row_task_options),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            if (!isCompleted && isEnabled) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (snoozedUntil != null) R.string.task_card_change_snooze else R.string.snooze_snooze_reminder)) },
                                    onClick = {
                                        showMenu = false
                                        showSnooze = true
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Snooze, contentDescription = null)
                                    }
                                )
                            }
                            TurnOnOffMenuItem(
                                isEnabled = isEnabled,
                                turnOffLabel = stringResource(R.string.task_card_turn_off),
                                turnOnLabel = stringResource(R.string.task_card_turn_on),
                                onClick = {
                                    showMenu = false
                                    toggleEnabled(task)
                                },
                                modifier = Modifier.testTag("task_toggle_enabled_menu_item")
                            )
                            if (groupEntry != null) {
                                // Group tasks are edited or deleted inside the group.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.task_card_open_group)) },
                                    onClick = {
                                        showMenu = false
                                        onEditClick(task)
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Groups, contentDescription = null)
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.group_task_row_edit_task)) },
                                    onClick = {
                                        showMenu = false
                                        onEditClick(task)
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Edit, contentDescription = null)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.group_task_row_delete_task_2), color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showMenu = false
                                        // No confirm dialog: callers show an Undo bar instead.
                                        onDeleteClick(task)
                                    },
                                    modifier = Modifier.testTag("task_delete_menu_item"),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                if (showCourseBadge) {
                    Spacer(modifier = Modifier.height(2.dp))
                    titleContent()
                }

                if (groupEntry != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.group_task_row_added_by, groupEntry.task.createdByName.ifBlank { "a member" }),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Optional description snippet & Subtasks
                if (task.description.isNotBlank()) {
                    val checklistItems = remember(task.description) { parseChecklist(task.description) }
                    val isInteractiveChecklist = onChecklistToggle != null && groupEntry == null && checklistItems.isNotEmpty()
                    var isChecklistExpanded by rememberSaveable(task.id) { mutableStateOf(false) }

                    val lines = remember(task.description) { task.description.lines() }
                    val doneCount = remember(checklistItems) { checklistItems.count { it.checked } }

                    Spacer(modifier = Modifier.height(3.dp))
                    if (checklistItems.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        ) {
                            val chipModifier = if (isInteractiveChecklist) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { isChecklistExpanded = !isChecklistExpanded }
                            } else {
                                Modifier
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (doneCount == checklistItems.size) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = chipModifier
                            ) {
                                Text(
                                    text = stringResource(R.string.task_card_subtasks, doneCount, checklistItems.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (doneCount == checklistItems.size) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            val cleanText = remember(lines) {
                                lines.filterNot { it.trimStart().startsWith("- [ ]") || it.trimStart().startsWith("- [x]", ignoreCase = true) }.joinToString(" ").trim()
                            }
                            if (cleanText.isNotBlank()) {
                                Text(
                                    text = cleanText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }

                        if (isInteractiveChecklist && isChecklistExpanded) {
                            val visibleItems = checklistItems.take(6)
                            val overflowCount = checklistItems.size - visibleItems.size
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                visibleItems.forEach { item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 40.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                haptics.tick()
                                                onChecklistToggle(task, item.lineIndex)
                                            }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = item.checked,
                                            onCheckedChange = {
                                                haptics.tick()
                                                onChecklistToggle(task, item.lineIndex)
                                            },
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = item.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                                            color = animateColorAsState(
                                                targetValue = if (item.checked) {
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                animationSpec = tween(200),
                                                label = "checklist_text_color"
                                            ).value,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
                                }
                                if (overflowCount > 0) {
                                    Text(
                                        text = stringResource(R.string.task_card_more_open_edit, overflowCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { onEditClick(task) }
                                            .padding(start = 8.dp, top = 2.dp, bottom = 2.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = task.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Render Offline Attachment Chips
                if (taskWithCourse.attachments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        taskWithCourse.attachments.forEach { att ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        AttachmentManager.openAttachment(context, att.relativePath, att.mimeType)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AttachFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = att.fileName,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 140.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Repeat and reminders on one line with the due info. It wraps instead of squeezing
                // the top row. Attachments already show as file chips above, so no count here.
                // The alarm only rings at a reminder time, so the chip needs a reminder and an open task.
                val showAlarmChip = isEnabled && task.ringsAlarm && !isCompleted && task.reminderOptions.isNotEmpty()
                if (!isEnabled || task.repeat != RepeatRule.NONE || task.reminderOptions.isNotEmpty() || showAlarmChip) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!isEnabled) {
                            TurnedOffChip(modifier = Modifier.testTag("task_off_chip_${task.id}"))
                        }

                        if (showAlarmChip) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Alarm,
                                        contentDescription = stringResource(R.string.group_task_row_rings_like_an_alarm),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.group_task_row_alarm),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        if (task.repeat != RepeatRule.NONE) {
                            val repeatShortLabel = when (task.repeat) {
                                RepeatRule.DAILY -> stringResource(R.string.repeat_short_daily)
                                RepeatRule.WEEKDAYS -> stringResource(R.string.repeat_short_weekdays)
                                RepeatRule.WEEKLY -> stringResource(R.string.repeat_short_weekly)
                                RepeatRule.BIWEEKLY -> stringResource(R.string.repeat_short_biweekly)
                                RepeatRule.MONTHLY -> stringResource(R.string.repeat_short_monthly)
                                RepeatRule.YEARLY -> stringResource(R.string.repeat_short_yearly)
                                RepeatRule.NONE -> ""
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Repeat,
                                        contentDescription = stringResource(R.string.task_card_repeats, repeatShortLabel),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = repeatShortLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        if (task.reminderOptions.isNotEmpty() && isEnabled) {
                            Row(
                                modifier = Modifier.defaultMinSize(minHeight = 22.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                val reminderNames = task.reminderOptions.map { stringResource(it.labelRes) }.joinToString()
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = stringResource(R.string.task_card_reminders, reminderNames),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${task.reminderOptions.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }

                // Shown while an in-app snooze is waiting. Tap it to change the time.
                if (snoozedUntil != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { showSnooze = true },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Snooze,
                            contentDescription = stringResource(R.string.task_card_snoozed),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.task_card_snoozed_until, formatSnoozeTime(LocalContext.current, snoozedUntil)),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                // Bottom row: Due date/time & Status toggle pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Due time text
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = stringResource(R.string.group_task_row_due_time),
                            tint = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isOverdue) stringResource(R.string.task_due_overdue_format, dueText) else dueText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (isOverdue) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            // Two lines so the full due date stays readable beside the status chip.
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Status toggle button
                    StatusToggleChip(
                        status = task.status,
                        onClick = { onStatusCycle(task) },
                        testTag = "task_status_toggle_${task.id}"
                    )
                }
            }
        }
    }
}

/** "Off" label shown on tasks that are turned off (and on group tasks the person turned off). */
@Composable
fun TurnedOffChip(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsOff,
                contentDescription = stringResource(R.string.task_card_turned_off_description),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = stringResource(R.string.task_card_turned_off),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/** A small alarm icon for compact task rows. Shown only for tasks that ring an alarm. */
@Composable
fun AlarmBadge() {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Icon(
            imageVector = Icons.Default.Alarm,
            contentDescription = stringResource(R.string.group_task_row_rings_like_an_alarm),
            modifier = Modifier
                .padding(horizontal = 5.dp, vertical = 2.dp)
                .size(14.dp)
        )
    }
}

@Composable
fun StatusToggleChip(
    status: TaskStatus,
    onClick: () -> Unit,
    testTag: String
) {
    val dark = isDarkTheme()
    val isDone = status == TaskStatus.COMPLETED
    val (bgColor, textColor, icon, label) = when (status) {
        TaskStatus.PENDING -> Quadruple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Default.RadioButtonUnchecked,
            stringResource(R.string.task_status_pending)
        )
        TaskStatus.COMPLETED -> Quadruple(
            if (dark) StatusDoneBgDark else StatusDoneBgLight,
            if (dark) StatusDoneFgDark else StatusDoneFgLight,
            Icons.Default.CheckCircle,
            stringResource(R.string.task_status_done)
        )
    }

    val actionDescription = if (isDone) stringResource(R.string.deadline_task_cards_mark_not_done) else stringResource(R.string.deadline_task_cards_mark_done)
    val haptics = rememberAppHaptics()
    // The colours glide between states, and the icon and label pop in when the state changes.
    val animatedBg by animateColorAsState(bgColor, tween(220), label = "status_chip_bg")
    val animatedText by animateColorAsState(textColor, tween(220), label = "status_chip_text")

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = animatedBg,
        contentColor = animatedText,
        modifier = Modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                onClickLabel = actionDescription,
                onClick = {
                    haptics.tick()
                    onClick()
                }
            )
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnimatedContent(
                targetState = isDone,
                transitionSpec = {
                    (fadeIn(tween(160, delayMillis = 40)) +
                        scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), initialScale = 0.6f)) togetherWith
                        fadeOut(tween(90))
                },
                label = "status_chip_content"
            ) { done ->
                // Taken from `done`, so the state that is fading out keeps its own icon and label.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = actionDescription,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (done) stringResource(R.string.task_status_done) else stringResource(R.string.task_status_pending),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

internal fun formatDueDate(context: android.content.Context, epochMillis: Long, hour: Int, minute: Int): String {
    val calendarDue = Calendar.getInstance().apply {
        timeInMillis = epochMillis
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
    }

    val now = Calendar.getInstance()
    val isToday = now.get(Calendar.YEAR) == calendarDue.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == calendarDue.get(Calendar.DAY_OF_YEAR)

    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
    val isTomorrow = tomorrow.get(Calendar.YEAR) == calendarDue.get(Calendar.YEAR) &&
            tomorrow.get(Calendar.DAY_OF_YEAR) == calendarDue.get(Calendar.DAY_OF_YEAR)

    val formattedTime = DateFormats.clock(calendarDue.timeInMillis)

    return when {
        isToday -> context.getString(R.string.snooze_time_today, formattedTime)
        isTomorrow -> context.getString(R.string.snooze_time_tomorrow, formattedTime)
        else -> context.getString(R.string.snooze_time_date, DateFormats.monthDay(calendarDue.timeInMillis), formattedTime)
    }
}
