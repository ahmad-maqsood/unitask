package com.example.util

import com.example.util.BarItem.COURSES
import com.example.util.BarItem.DEADLINES
import com.example.util.BarItem.GROUPS
import com.example.util.BarItem.HELP
import com.example.util.BarItem.MYTASKS
import com.example.util.BarItem.NOTES
import com.example.util.BarItem.PROGRESS
import com.example.util.BarItem.RECENTLY_DELETED
import com.example.util.BarItem.SETTINGS
import com.example.util.BarItem.TIMER
import com.example.util.BarItem.TIMETABLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarLayoutTest {

    @Test
    fun nothingSavedGivesTheOriginalBar() {
        assertEquals(listOf(DEADLINES, TIMETABLE, COURSES, GROUPS, MYTASKS), BottomBarLayout.parse(null))
        assertEquals(BottomBarLayout.DEFAULT, BottomBarLayout.parse(""))
        assertEquals(BottomBarLayout.DEFAULT, BottomBarLayout.parse("   "))
    }

    @Test
    fun aSavedLayoutRoundTrips() {
        val layout = listOf(TIMER, COURSES, DEADLINES, SETTINGS)
        assertEquals(layout, BottomBarLayout.parse(BottomBarLayout.serialize(layout)))
        assertEquals("timer,courses,deadlines,settings", BottomBarLayout.serialize(layout))
    }

    @Test
    fun unknownKeysAndRepeatsAreDroppedAndTheBarIsCapped() {
        assertEquals(listOf(GROUPS, TIMER), BottomBarLayout.parse("groups,nope,timer,groups"))
        val parsed = BottomBarLayout.parse("deadlines,timetable,courses,groups,mytasks,notes,timer")
        assertEquals(BottomBarLayout.MAX_ITEMS, parsed.size)
    }

    @Test
    fun aSavedBarWithNoMainTabFallsBackToTheOriginal() {
        assertEquals(BottomBarLayout.DEFAULT, BottomBarLayout.parse("timer,settings"))
        assertEquals(BottomBarLayout.DEFAULT, BottomBarLayout.parse("unknown"))
    }

    @Test
    fun movingStopsAtTheEnds() {
        val bar = listOf(DEADLINES, TIMETABLE, COURSES)
        assertEquals(listOf(TIMETABLE, DEADLINES, COURSES), BottomBarLayout.move(bar, DEADLINES, +1))
        assertEquals(listOf(DEADLINES, COURSES, TIMETABLE), BottomBarLayout.move(bar, COURSES, -1))
        assertEquals(bar, BottomBarLayout.move(bar, DEADLINES, -1))
        assertEquals(bar, BottomBarLayout.move(bar, COURSES, +1))
        assertEquals(bar, BottomBarLayout.move(bar, TIMER, +1))
    }

    @Test
    fun theLastMainTabCannotBeRemovedButMoreItemsCan() {
        val bar = listOf(TIMER, COURSES, SETTINGS)
        assertFalse(BottomBarLayout.canRemove(bar, COURSES))
        assertEquals(bar, BottomBarLayout.remove(bar, COURSES))
        assertTrue(BottomBarLayout.canRemove(bar, TIMER))
        assertEquals(listOf(COURSES, SETTINGS), BottomBarLayout.remove(bar, TIMER))
        // With two main tabs either can go.
        assertTrue(BottomBarLayout.canRemove(listOf(DEADLINES, GROUPS), DEADLINES))
        // An item that is not in the bar cannot be removed.
        assertFalse(BottomBarLayout.canRemove(bar, NOTES))
    }

    @Test
    fun addingNeedsRoomAndNoRepeats() {
        val room = listOf(DEADLINES, TIMETABLE)
        assertEquals(listOf(DEADLINES, TIMETABLE, TIMER), BottomBarLayout.add(room, TIMER))
        assertEquals(room, BottomBarLayout.add(room, DEADLINES))
        val full = BottomBarLayout.DEFAULT
        assertFalse(BottomBarLayout.canAdd(full))
        assertEquals(full, BottomBarLayout.add(full, TIMER))
        assertTrue(BottomBarLayout.canAdd(room))
    }

    @Test
    fun availableListsWhatIsNotInTheBar() {
        val bar = listOf(DEADLINES, TIMER)
        val available = BottomBarLayout.available(bar)
        assertEquals(BarItem.entries.size - 2, available.size)
        assertFalse(DEADLINES in available || TIMER in available)
        assertEquals(listOf(TIMETABLE, COURSES, GROUPS, MYTASKS), available.take(4))
        assertTrue(listOf(NOTES, PROGRESS, RECENTLY_DELETED, HELP, SETTINGS).all { it in available })
    }

    @Test
    fun homeIsTheFirstMainTab() {
        assertEquals(COURSES, BottomBarLayout.homeTab(listOf(TIMER, COURSES, DEADLINES)))
        assertEquals(DEADLINES, BottomBarLayout.homeTab(BottomBarLayout.DEFAULT))
        // Not reachable through parse, but never crash.
        assertEquals(DEADLINES, BottomBarLayout.homeTab(listOf(TIMER)))
    }

    @Test
    fun everyKeyIsUniqueSoSavedLayoutsStayReadable() {
        assertEquals(BarItem.entries.size, BarItem.entries.map { it.key }.toSet().size)
    }
}
