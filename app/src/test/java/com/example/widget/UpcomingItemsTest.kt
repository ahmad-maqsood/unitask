package com.example.widget

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

class UpcomingItemsTest {

    private fun day(offset: Int, hour: Int = 9): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 10, hour, 0, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, offset)
    }.timeInMillis

    private val startOfTomorrow = day(1, hour = 0)

    private fun ids(items: List<Pair<String, Long>>) =
        upcomingItems(items, startOfTomorrow) { it.second }.map { it.first }

    @Test
    fun leavesOutTodayAndOlderAndSortsTheRestSoonestFirst() {
        val items = listOf(
            "later" to day(5),
            "today" to day(0),
            "overdue" to day(-3),
            "tomorrow" to day(1),
        )
        assertEquals(listOf("tomorrow", "later"), ids(items))
    }

    @Test
    fun windowCoversSevenDaysAfterTodayAndNoMore() {
        val items = listOf(
            "last day" to day(7, hour = 23),
            "too far" to day(8, hour = 0),
        )
        assertEquals(listOf("last day"), ids(items))
    }

    @Test
    fun firstMomentOfTomorrowCountsAndNothingGivesNothing() {
        assertEquals(listOf("midnight"), ids(listOf("midnight" to startOfTomorrow)))
        assertEquals(emptyList<String>(), ids(emptyList()))
    }
}
