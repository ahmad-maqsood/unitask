package com.example.ui

import com.example.R
import com.example.ui.screens.MainTab
import com.example.ui.screens.buildMainTabTiles
import com.example.ui.screens.buildToolsList
import com.example.ui.screens.opensInMainScreen
import com.example.ui.screens.toolsTileTag
import com.example.util.BarItem
import com.example.util.BottomBarLayout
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

    @Test
    fun noMainTabTilesWhileEveryMainTabIsInTheBar() {
        assertTrue(buildMainTabTiles(BottomBarLayout.DEFAULT) {}.isEmpty())
    }

    @Test
    fun aMainTabTakenOutOfTheBarGetsATileInMore() {
        val bar = listOf(BarItem.DEADLINES, BarItem.TIMETABLE, BarItem.MYTASKS, BarItem.TIMER)
        val tiles = buildMainTabTiles(bar) {}
        assertEquals(listOf("tools_tile_courses", "tools_tile_groups"), tiles.map { it.testTag })
        assertEquals(listOf(R.string.main_courses, R.string.main_groups), tiles.map { it.labelRes })
        assertEquals(
            listOf(R.string.tools_courses_description, R.string.tools_groups_description),
            tiles.map { it.descriptionRes }
        )
    }

    @Test
    fun eachMainTabTileOpensItsOwnTab() {
        val opened = mutableListOf<MainTab>()
        val tiles = buildMainTabTiles(listOf(BarItem.DEADLINES, BarItem.NOTES)) { opened += it }
        tiles.forEach { it.onClick() }
        assertEquals(
            listOf(MainTab.TIMETABLE, MainTab.COURSES, MainTab.GROUPS, MainTab.MYTASKS),
            opened
        )
    }

    @Test
    fun everyBarItemHasItsOwnTileTag() {
        val tags = BarItem.entries.map { it.toolsTileTag }
        assertEquals(BarItem.entries.size, tags.toSet().size)
    }

    @Test
    fun theMoreMenuTilesUseTheSameTagsAsTheBarItems() {
        // The More menu hides a tile when its item is in the bar by comparing these tags.
        val barTags = BarItem.entries.map { it.toolsTileTag }.toSet()
        val moreTags = buildToolsList({}, {}, {}, {}).map { it.testTag }
        assertTrue(moreTags.all { it in barTags })
    }
}
