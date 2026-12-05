package com.example.ui.screens

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.util.BarItem

/** The main tab this bar item shows, or null for a More item (Timer, Settings and so on). */
internal fun BarItem.mainTab(): MainTab? = when (this) {
    BarItem.DEADLINES -> MainTab.DEADLINES
    BarItem.TIMETABLE -> MainTab.TIMETABLE
    BarItem.COURSES -> MainTab.COURSES
    BarItem.GROUPS -> MainTab.GROUPS
    BarItem.MYTASKS -> MainTab.MYTASKS
    else -> null
}

/**
 * True for the More items that are whole pages (Notes, Timer, Progress, Recently deleted). From the More
 * menu they open full screen, but once one sits in the bottom bar it is shown inside the main screen like
 * a tab, with the bar still in view. Help is a dialog and Settings is a sheet, so those open the same way
 * wherever they are.
 */
internal val BarItem.opensInMainScreen: Boolean
    get() = this == BarItem.NOTES ||
        this == BarItem.TIMER ||
        this == BarItem.PROGRESS ||
        this == BarItem.RECENTLY_DELETED

@get:StringRes
internal val BarItem.labelRes: Int
    get() = when (this) {
        BarItem.DEADLINES -> R.string.main_deadlines
        BarItem.TIMETABLE -> R.string.main_timetable
        BarItem.COURSES -> R.string.main_courses
        BarItem.GROUPS -> R.string.main_groups
        BarItem.MYTASKS -> R.string.main_my_tasks
        BarItem.NOTES -> R.string.tools_notes
        BarItem.TIMER -> R.string.tools_timer
        BarItem.PROGRESS -> R.string.tools_progress
        BarItem.RECENTLY_DELETED -> R.string.tools_recently_deleted
        BarItem.HELP -> R.string.tools_help
        BarItem.SETTINGS -> R.string.tools_settings
    }

internal val BarItem.icon: ImageVector
    get() = when (this) {
        BarItem.DEADLINES -> Icons.Default.Flag
        BarItem.TIMETABLE -> Icons.Default.Schedule
        BarItem.COURSES -> Icons.Default.School
        BarItem.GROUPS -> Icons.Default.Groups
        BarItem.MYTASKS -> Icons.Default.TaskAlt
        BarItem.NOTES -> Icons.Default.EditNote
        BarItem.TIMER -> Icons.Default.Timer
        BarItem.PROGRESS -> Icons.Default.BarChart
        BarItem.RECENTLY_DELETED -> Icons.Default.DeleteSweep
        BarItem.HELP -> Icons.AutoMirrored.Filled.HelpOutline
        BarItem.SETTINGS -> Icons.Default.Settings
    }

/** The test tag of the item in the bar. The main tabs keep the tags they always had. */
internal val BarItem.barTestTag: String
    get() = if (isMainTab) "tab_$key" else "bar_$key"

/** The tag of this item's tile in the More sheet, or null for a main tab (those have no tile). */
internal val BarItem.toolsTileTag: String?
    get() = when (this) {
        BarItem.NOTES -> "tools_tile_notes"
        BarItem.TIMER -> "tools_tile_timer"
        BarItem.PROGRESS -> "tools_tile_progress"
        BarItem.RECENTLY_DELETED -> "tools_tile_recently_deleted"
        BarItem.HELP -> "tools_tile_help"
        BarItem.SETTINGS -> "tools_tile_settings"
        else -> null
    }
