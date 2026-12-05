package com.example.ui

import com.example.ui.screens.opensInMainScreen
import com.example.util.BarItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarItemsTest {

    @Test
    fun morePagesOpenInsideTheMainScreenWhenTheyAreInTheBar() {
        assertTrue(BarItem.NOTES.opensInMainScreen)
        assertTrue(BarItem.TIMER.opensInMainScreen)
        assertTrue(BarItem.PROGRESS.opensInMainScreen)
        assertTrue(BarItem.RECENTLY_DELETED.opensInMainScreen)
    }

    @Test
    fun helpAndSettingsKeepOpeningAsADialogAndASheet() {
        assertFalse(BarItem.HELP.opensInMainScreen)
        assertFalse(BarItem.SETTINGS.opensInMainScreen)
    }

    @Test
    fun mainTabsAreNotPagesOfTheirOwn() {
        val mainTabs = BarItem.entries.filter { it.isMainTab }
        assertEquals(5, mainTabs.size)
        assertTrue(mainTabs.none { it.opensInMainScreen })
    }
}
