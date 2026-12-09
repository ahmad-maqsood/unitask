package com.example.reminder

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.edit
import androidx.core.net.toUri
import com.example.data.local.AppDatabase
import com.example.data.local.LectureSlot
import com.example.data.local.isArchived
import java.util.Calendar

/**
 * "Class started" alarms. There is one alarm per timetable slot and it is always set for the NEXT
 * start of that slot. When it fires, [ClassStartReceiver] shows the notification and sets the alarm
 * for the following week, so the series never runs out.
 *
 * Call [rescheduleAll] after anything that can change the timetable (slot or course edited,
 * deleted, restored, synced, phone restarted). It is safe to call as often as you like.
 */
class ClassReminderScheduler(context: Context) {

    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS = "unitask_settings"
        private const val KEY_ENABLED = "class_start_notifications_enabled"
        private const val KEY_SCHEDULED_IDS = "class_start_scheduled_slot_ids"
        const val ACTION_CLASS_START = "com.example.ACTION_CLASS_START"
        const val ACTION_CLASS_SOON = "com.example.ACTION_CLASS_SOON"

        /** How many minutes before a class the early alert comes. Change 10 to any number you like. */
        const val LEAD_MINUTES = 10
        const val LEAD_MILLIS = LEAD_MINUTES * 60_000L
        private val LOCK = Any()

        /** The class start (as a time) that the "10 minutes before" alarm of this slot is set for. */
        private fun armedSoonKey(slotId: Long) = "class_soon_armed_$slotId"

        /** The class start (as a time) that the "class started" alarm of this slot is set for. */
        private fun armedStartKey(slotId: Long) = "class_start_armed_$slotId"

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

        fun setEnabled(context: Context, value: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit {
                    putBoolean(KEY_ENABLED, value)
                }
        }

        fun notificationIdFor(slotId: Long): Int = ("class|" + slotId).hashCode()

        fun soonNotificationIdFor(slotId: Long): Int = ("class_soon|" + slotId).hashCode()

        private fun requestCodeFor(slotId: Long): Int = ("class_alarm|" + slotId).hashCode()

        private fun soonRequestCodeFor(slotId: Long): Int = ("class_soon_alarm|" + slotId).hashCode()

        /** The next time after [afterMillis] that this weekly slot starts (1 = Monday ... 7 = Sunday). */
        fun nextStartMillis(context: Context?, slot: LectureSlot, afterMillis: Long): Long {
            val wantedDay = calendarDayOf(slot)
            val cal = Calendar.getInstance().apply {
                timeInMillis = afterMillis
                set(Calendar.HOUR_OF_DAY, slot.startHour)
                set(Calendar.MINUTE, slot.startMinute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val daysAhead = (wantedDay - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7
            cal.add(Calendar.DAY_OF_YEAR, daysAhead)
            if (cal.timeInMillis <= afterMillis) cal.add(Calendar.DAY_OF_YEAR, 7)

            for (i in 0 until 3) {
                if (context == null || com.example.util.isSlotActive(context, slot, cal.timeInMillis)) {
                    return cal.timeInMillis
                }
                cal.add(Calendar.DAY_OF_YEAR, 7)
            }
            return cal.timeInMillis
        }

        fun nextStartMillis(slot: LectureSlot, afterMillis: Long): Long =
            nextStartMillis(null, slot, afterMillis)

        /** The slot's day as a [Calendar] day of the week (the slot counts 1 = Monday ... 7 = Sunday). */
        private fun calendarDayOf(slot: LectureSlot): Int =
            if (slot.dayOfWeek == 7) Calendar.SUNDAY else slot.dayOfWeek + 1

        /** When the class that started at [startMillis] ends. Without a start time, today's class is used. */
        fun classEndMillis(slot: LectureSlot, startMillis: Long): Long {
            val base = if (startMillis > 0L) startMillis else System.currentTimeMillis()
            return Calendar.getInstance().apply {
                timeInMillis = base
                set(Calendar.HOUR_OF_DAY, slot.endHour)
                set(Calendar.MINUTE, slot.endMinute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                val startTotal = slot.startHour * 60 + slot.startMinute
                val endTotal = slot.endHour * 60 + slot.endMinute
                if (endTotal <= startTotal) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }.timeInMillis
        }
    }

    /** Makes the alarms match the current timetable (or removes them all when the setting is off). */
    suspend fun rescheduleAll(database: AppDatabase) {
        val activeCourseIds = database.courseDao().getAllCoursesList().filter { !it.isArchived }.map { it.id }.toSet()
        val wanted = database.lectureSlotDao().getAllSlotsSync()
            .filter { !it.isDeleted && it.deletedAt <= 0L && it.isEnabled && it.courseId in activeCourseIds }
        val enabled = isEnabled(appContext)

        synchronized(LOCK) {
            val previous = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet())
                .orEmpty()
                .mapNotNull { it.toLongOrNull() }
                .toSet()
            val keep: Set<Long> = if (enabled) wanted.map { it.id }.toSet() else emptySet()

            for (id in previous) {
                if (id !in keep) cancelSlot(id)
            }
            if (enabled) {
                // keepDue: an alarm that is due but has not rung yet (a late alarm in battery saver)
                // must not be replaced by next week's, or that day's alert is lost.
                for (slot in wanted) scheduleSlot(slot, keepDue = true)
            }
            prefs.edit {
                putStringSet(KEY_SCHEDULED_IDS, keep.map { it.toString() }.toSet())
            }
        }
    }

    /**
     * Sets both alarms (10 minutes before, and at the start) for the next time [slot] happens.
     * [keepDue] is for re-setting alarms that are already there (guard, app open, boot): it keeps an
     * alarm that is due but has not rung yet. [ClassStartReceiver] leaves it off to move on to next week.
     */
    fun scheduleSlot(
        slot: LectureSlot,
        afterMillis: Long = System.currentTimeMillis(),
        keepDue: Boolean = false
    ) {
        if (slot.isDeleted || slot.deletedAt > 0L) return
        scheduleSoonAlarm(slot, afterMillis, keepDue)
        scheduleStartAlarm(slot, afterMillis, keepDue)
    }

    /** Sets only the "class started" alarm. */
    fun scheduleStartAlarm(
        slot: LectureSlot,
        afterMillis: Long = System.currentTimeMillis(),
        keepDue: Boolean = false
    ) {
        if (slot.isDeleted || slot.deletedAt > 0L) return
        val due = if (keepDue) {
            dueOccurrence(slot, armedStartKey(slot.id), afterMillis, leadMillis = 0L) {
                classEndMillis(slot, it)
            }
        } else {
            null
        }
        val trigger = due ?: nextStartMillis(appContext, slot, afterMillis)
        prefs.edit { putLong(armedStartKey(slot.id), trigger) }
        setAlarm(trigger, requestCodeFor(slot.id), intentFor(slot.id, trigger))
    }

    /** Sets only the "class starts in 10 minutes" alarm. */
    fun scheduleSoonAlarm(
        slot: LectureSlot,
        afterMillis: Long = System.currentTimeMillis(),
        keepDue: Boolean = false
    ) {
        if (slot.isDeleted || slot.deletedAt > 0L) return
        val due = if (keepDue) {
            // Still worth showing until the class itself starts.
            dueOccurrence(slot, armedSoonKey(slot.id), afterMillis, leadMillis = LEAD_MILLIS) { it }
        } else {
            null
        }
        val classStart = due ?: nextStartMillis(appContext, slot, afterMillis + LEAD_MILLIS)
        prefs.edit { putLong(armedSoonKey(slot.id), classStart) }
        setAlarm(
            classStart - LEAD_MILLIS,
            soonRequestCodeFor(slot.id),
            soonIntentFor(slot.id, classStart)
        )
    }

    /**
     * Called by [ClassStartReceiver] as soon as an alarm rings, so the alarm is no longer counted
     * as "set but not rung yet". [startMillis] is the class start the alarm was set for.
     */
    fun markFired(slotId: Long, startMillis: Long, isEarlyAlert: Boolean) {
        val key = if (isEarlyAlert) armedSoonKey(slotId) else armedStartKey(slotId)
        if (prefs.getLong(key, 0L) == startMillis) prefs.edit { remove(key) }
    }

    /**
     * The class start of an alarm that was set but has not rung yet, when it is already due and still
     * worth showing. Re-setting that alarm to next week's class would drop it. Returns null when
     * there is nothing to keep, so the normal "next time" calculation is used.
     * [leadMillis] is how long before the class start the alarm rings; [endOfUse] is when it is too late to show.
     */
    private fun dueOccurrence(
        slot: LectureSlot,
        key: String,
        now: Long,
        leadMillis: Long,
        endOfUse: (Long) -> Long
    ): Long? {
        val armed = prefs.getLong(key, 0L)
        if (armed <= 0L) return null
        if (now < armed - leadMillis) return null // not due yet: the normal calculation gives the same time
        if (now >= endOfUse(armed)) return null // too late to be useful
        if (!matchesSlot(slot, armed)) return null // the timetable was edited since the alarm was set
        return armed
    }

    /** True when [startMillis] is still a real start of [slot] (same weekday and time, class still running that week). */
    private fun matchesSlot(slot: LectureSlot, startMillis: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = startMillis }
        return cal.get(Calendar.DAY_OF_WEEK) == calendarDayOf(slot) &&
            cal.get(Calendar.HOUR_OF_DAY) == slot.startHour &&
            cal.get(Calendar.MINUTE) == slot.startMinute &&
            com.example.util.isSlotActive(appContext, slot, startMillis)
    }

    private fun setAlarm(trigger: Long, requestCode: Int, intent: Intent) {
        val am = alarmManager ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
                }
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
            }
        } catch (_: SecurityException) {
            // Plain set() is held back while the phone is idle, so use the idle-safe version.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
        }
    }

    /** Cancels alarms and notifications for all scheduled slots. */
    fun cancelAll() {
        synchronized(LOCK) {
            val previous = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet())
                .orEmpty()
                .mapNotNull { it.toLongOrNull() }
            for (id in previous) {
                cancelSlot(id)
            }
            prefs.edit { remove(KEY_SCHEDULED_IDS) }
        }
    }

    /** Removes both alarms of one slot and any notification they already posted. */
    fun cancelSlot(slotId: Long) {
        cancelAlarm(requestCodeFor(slotId), intentFor(slotId, 0L))
        cancelAlarm(soonRequestCodeFor(slotId), soonIntentFor(slotId, 0L))
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        prefs.edit {
            remove(armedSoonKey(slotId))
            remove(armedStartKey(slotId))
        }
        manager?.cancel(notificationIdFor(slotId))
        manager?.cancel(soonNotificationIdFor(slotId))
        // Android leaves an empty group summary behind, so remove it when no class alert is left.
        ClassStartReceiver.removeSummaryIfEmpty(
            appContext,
            notificationIdFor(slotId),
            soonNotificationIdFor(slotId)
        )
    }

    private fun cancelAlarm(requestCode: Int, intent: Intent) {
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager?.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    /** Alarms are matched on action, data and request code; the extras may differ between calls. */
    private fun intentFor(slotId: Long, startMillis: Long): Intent =
        Intent(appContext, ClassStartReceiver::class.java).apply {
            action = ACTION_CLASS_START
            data = "unitask://class-start/$slotId".toUri()
            putExtra(ClassStartReceiver.EXTRA_SLOT_ID, slotId)
            putExtra(ClassStartReceiver.EXTRA_START_MILLIS, startMillis)
        }

    /** Same idea for the "10 minutes before" alarm. [startMillis] is when the class itself starts. */
    private fun soonIntentFor(slotId: Long, startMillis: Long): Intent =
        Intent(appContext, ClassStartReceiver::class.java).apply {
            action = ACTION_CLASS_SOON
            data = "unitask://class-soon/$slotId".toUri()
            putExtra(ClassStartReceiver.EXTRA_SLOT_ID, slotId)
            putExtra(ClassStartReceiver.EXTRA_START_MILLIS, startMillis)
        }
}