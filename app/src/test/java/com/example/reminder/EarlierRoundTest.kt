package com.example.reminder

import com.example.data.local.RepeatRule
import com.example.data.local.TaskItem
import com.example.data.local.TaskStatus
import com.example.data.local.computeDeadlineMillis
import com.example.data.local.deadlineMillis
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * "Mark as Done" on a notification must only finish the round of a repeating task that the
 * notification was made for. Example: a daily 9 PM task is left alone, and the next morning the
 * person taps Done on yesterday's notification. Today's copy must stay open.
 */
class EarlierRoundTest {

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.DECEMBER, day, hour, minute, 0)
        }.timeInMillis

    private fun task(
        rule: RepeatRule,
        deadline: Long,
        status: TaskStatus = TaskStatus.PENDING
    ): TaskItem {
        val cal = Calendar.getInstance().apply { timeInMillis = deadline }
        return TaskItem(
            courseId = 1L,
            title = "Study",
            dueDateEpochMillis = deadline,
            dueTimeHour = cal.get(Calendar.HOUR_OF_DAY),
            dueTimeMinute = cal.get(Calendar.MINUTE),
            status = status,
            repeatRule = rule.name
        )
    }

    @Test
    fun deadlineHelperMatchesTheTask() {
        // The notification stores the same value the comparison reads back from the task.
        val t = task(RepeatRule.DAILY, at(10, 21))
        assertTrue(t.deadlineMillis == computeDeadlineMillis(t.dueDateEpochMillis, 21, 0))
    }

    @Test
    fun yesterdaysNotificationDoesNotFinishTodaysDailyCopy() {
        val yesterday9pm = at(10, 21)
        // After midnight the task moved on to today's 9 PM copy.
        val todaysCopy = task(RepeatRule.DAILY, at(11, 21))
        val nineAmToday = at(11, 9)
        assertTrue(TaskReminderReceiver.isEarlierRound(todaysCopy, yesterday9pm, nineAmToday))
    }

    @Test
    fun todaysNotificationFinishesTodaysCopy() {
        val todaysCopy = task(RepeatRule.DAILY, at(11, 21))
        assertFalse(TaskReminderReceiver.isEarlierRound(todaysCopy, at(11, 21), at(11, 21, 5)))
    }

    @Test
    fun anEarlierReminderOfTheSameDayStillWorks() {
        // "1 hour before" at 8 PM for the 9 PM deadline of the same day.
        val todaysCopy = task(RepeatRule.DAILY, at(11, 21))
        assertFalse(TaskReminderReceiver.isEarlierRound(todaysCopy, at(11, 21), at(11, 20, 1)))
    }

    @Test
    fun aDailyCopyThatHasNotRolledOverYetIsStillTreatedAsEarlier() {
        // The midnight rollover has not run (phone was off), so the task still has yesterday's deadline.
        val notRolledYet = task(RepeatRule.DAILY, at(10, 21))
        assertTrue(TaskReminderReceiver.isEarlierRound(notRolledYet, at(10, 21), at(11, 9)))
    }

    @Test
    fun weekdayTasksFollowTheSameRule() {
        val notRolledYet = task(RepeatRule.WEEKDAYS, at(10, 21))
        assertTrue(TaskReminderReceiver.isEarlierRound(notRolledYet, at(10, 21), at(11, 9)))
    }

    @Test
    fun anOverdueWeeklyTaskCanStillBeMarkedDone() {
        // A weekly task stays visible and Overdue until a whole cycle has passed, so the person can
        // finish it a few days late from the notification.
        val overdueWeekly = task(RepeatRule.WEEKLY, at(7, 21))
        assertFalse(TaskReminderReceiver.isEarlierRound(overdueWeekly, at(7, 21), at(10, 9)))
    }

    @Test
    fun aWeeklyTaskThatMovedOnIsEarlier() {
        val nextWeek = task(RepeatRule.WEEKLY, at(14, 21))
        assertTrue(TaskReminderReceiver.isEarlierRound(nextWeek, at(7, 21), at(10, 9)))
    }

    @Test
    fun aTaskThatDoesNotRepeatIsNeverEarlier() {
        val once = task(RepeatRule.NONE, at(10, 21))
        assertFalse(TaskReminderReceiver.isEarlierRound(once, at(10, 21), at(11, 9)))
        // Even if the person moved its date to later.
        val moved = task(RepeatRule.NONE, at(15, 21))
        assertFalse(TaskReminderReceiver.isEarlierRound(moved, at(10, 21), at(11, 9)))
    }

    @Test
    fun notificationsWithoutADeadlineKeepTheOldBehaviour() {
        // Notifications made by older app versions have no deadline (0).
        val todaysCopy = task(RepeatRule.DAILY, at(11, 21))
        assertFalse(TaskReminderReceiver.isEarlierRound(todaysCopy, 0L, at(11, 9)))
    }
}
