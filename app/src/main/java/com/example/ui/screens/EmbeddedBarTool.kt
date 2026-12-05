package com.example.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.example.util.BarItem

/**
 * A More item (Notes, Timer, Progress, Recently deleted) that sits in the bottom bar, shown inside the main
 * screen in place of the tabs, like a tab. The main screen hides its own top bar while this is on screen,
 * because each page has its own.
 *
 * It stops above the bottom bar by [bottomPadding] and marks those insets as used, so the page does not
 * add the navigation bar or keyboard space a second time.
 *
 * @param onLeave Back from the page: returns to the first tab in the bar.
 * @param onImmersiveChange The page tells when it needs the whole screen (a note open in the editor,
 * the timer in full screen), so the main screen can hide the bottom bar meanwhile.
 */
@Composable
internal fun EmbeddedBarTool(
    item: BarItem,
    bottomPadding: Dp,
    onLeave: () -> Unit,
    onImmersiveChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = bottomPadding)
            .consumeWindowInsets(PaddingValues(bottom = bottomPadding)),
        color = MaterialTheme.colorScheme.background
    ) {
        when (item) {
            BarItem.NOTES -> NotesHost(onClose = onLeave, embedded = true, onImmersiveChange = onImmersiveChange)
            BarItem.TIMER -> TimerScreen(onClose = onLeave, embedded = true, onFullscreenChange = onImmersiveChange)
            BarItem.PROGRESS -> ProgressScreen(onClose = onLeave, embedded = true)
            BarItem.RECENTLY_DELETED -> RecentlyDeletedScreen(onClose = onLeave, embedded = true)
            else -> Unit
        }
    }
}
