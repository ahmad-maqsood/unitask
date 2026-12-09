package com.example.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.LectureSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * Setting the class alarms again (reminder guard, app open, boot) must keep an alarm that is due but
 * has not rung yet, and must not bring back one that has rung or is too late to be useful.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClassAlarmKeepDueTest {

    private lateinit var context: Context
    private lateinit var scheduler: ClassReminderScheduler

    private val week = 7L * 24 * 60 * 60 * 1000
    private val minute = 60_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("unitask_settings", Context.MODE_PRIVATE).edit().clear().commit()
        scheduler = ClassReminderScheduler(context)
    }

    /** A one-hour class that starts [startsInMinutes] from now (negative: started that long ago). */
    private fun slotStartingIn(startsInMinutes: Int): LectureSlot {
        val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, startsInMinutes) }
        val appDay = if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) 7 else cal.get(Calendar.DAY_OF_WEEK) - 1
        val startHour = cal.get(Calendar.HOUR_OF_DAY)
        return LectureSlot(
            id = 7L,
            courseId = 1L,
            dayOfWeek = appDay,
            startHour = startHour,
            startMinute = cal.get(Calendar.MINUTE),
            endHour = (startHour + 1) % 24,
            endMinute = cal.get(Calendar.MINUTE)
        )
    }

    private fun prefs() = context.getSharedPreferences("unitask_settings", Context.MODE_PRIVATE)

    private fun armedSoon(slot: LectureSlot) = prefs().getLong("class_soon_armed_${slot.id}", 0L)

    private fun armedStart(slot: LectureSlot) = prefs().getLong("class_start_armed_${slot.id}", 0L)

    /** Class start (this week) that a "10 min before" alarm for [slot] was set for, an hour ahead of time. */
    private fun armSoonEarly(slot: LectureSlot): Long {
        val classStart = ClassReminderScheduler.nextStartMillis(slot, System.currentTimeMillis() - 60 * minute)
        scheduler.scheduleSoonAlarm(slot, afterMillis = classStart - 60 * minute)
        assertEquals(classStart, armedSoon(slot))
        return classStart
    }

    @Test
    fun `late 10 minute alarm is kept when the alarms are set again`() {
        val slot = slotStartingIn(5) // the alarm was due 5 minutes ago and has not rung
        val classStart = armSoonEarly(slot)

        scheduler.scheduleSoonAlarm(slot, keepDue = true)

        assertEquals(classStart, armedSoon(slot))
    }

    @Test
    fun `without keepDue the late alarm moves to next week`() {
        val slot = slotStartingIn(5)
        val classStart = armSoonEarly(slot)

        scheduler.scheduleSoonAlarm(slot, keepDue = false)

        assertEquals(classStart + week, armedSoon(slot))
    }

    @Test
    fun `an alarm that already rang is not brought back`() {
        val slot = slotStartingIn(5)
        val classStart = armSoonEarly(slot)

        scheduler.markFired(slot.id, classStart, isEarlyAlert = true)
        assertEquals(0L, armedSoon(slot))
        scheduler.scheduleSoonAlarm(slot, keepDue = true)

        assertEquals(classStart + week, armedSoon(slot))
    }

    @Test
    fun `markFired for another class start leaves the note alone`() {
        val slot = slotStartingIn(5)
        val classStart = armSoonEarly(slot)

        scheduler.markFired(slot.id, classStart + week, isEarlyAlert = true)

        assertEquals(classStart, armedSoon(slot))
    }

    @Test
    fun `10 minute alarm is dropped once the class has started`() {
        val slot = slotStartingIn(-5) // the class began 5 minutes ago: the early alert is useless now
        val classStart = armSoonEarly(slot)

        scheduler.scheduleSoonAlarm(slot, keepDue = true)

        assertEquals(classStart + week, armedSoon(slot))
    }

    @Test
    fun `late start alarm is kept while the class is still running`() {
        val slot = slotStartingIn(-5)
        val classStart = ClassReminderScheduler.nextStartMillis(slot, System.currentTimeMillis() - 60 * minute)
        scheduler.scheduleStartAlarm(slot, afterMillis = classStart - 60 * minute)
        assertEquals(classStart, armedStart(slot))

        scheduler.scheduleStartAlarm(slot, keepDue = true)

        assertEquals(classStart, armedStart(slot))
    }

    @Test
    fun `start alarm is dropped after the class has ended`() {
        val slot = slotStartingIn(-90) // a one-hour class that began 90 minutes ago
        val classStart = ClassReminderScheduler.nextStartMillis(slot, System.currentTimeMillis() - 3 * 60 * minute)
        scheduler.scheduleStartAlarm(slot, afterMillis = classStart - 60 * minute)
        assertEquals(classStart, armedStart(slot))

        scheduler.scheduleStartAlarm(slot, keepDue = true)

        assertEquals(classStart + week, armedStart(slot))
    }

    @Test
    fun `an alarm that is not due yet is set as normal`() {
        val slot = slotStartingIn(60)
        scheduler.scheduleSoonAlarm(slot, keepDue = true)
        val first = armedSoon(slot)

        scheduler.scheduleSoonAlarm(slot, keepDue = true)

        assertTrue(first > 0L)
        assertEquals(first, armedSoon(slot))
    }

    @Test
    fun `cancelling a class forgets its notes`() {
        val slot = slotStartingIn(5)
        armSoonEarly(slot)
        scheduler.scheduleStartAlarm(slot)
        assertTrue(armedStart(slot) > 0L)

        scheduler.cancelSlot(slot.id)

        assertFalse(armedSoon(slot) > 0L)
        assertFalse(armedStart(slot) > 0L)
    }
}
