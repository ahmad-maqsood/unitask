package com.example.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.Course
import com.example.data.local.LectureSlot
import com.example.ui.theme.AccentColors
import com.example.util.NotificationSound
import com.example.util.TimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Fires when a class starts and shows "Class in progress". The notification counts down to the end
 * of the class and removes itself when the class is over. It also sets the alarm for next week.
 */
class ClassStartReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ClassStartReceiver"
        const val CHANNEL_ID = "unitask_class_start_v1"
        const val EXTRA_SLOT_ID = "extra_class_slot_id"
        const val EXTRA_START_MILLIS = "extra_class_start_millis"
        const val GROUP_KEY_CLASSES = "com.example.CLASS_ALERTS"
        private const val SUMMARY_ID = 9904

        /** The summary may outlive its last class notification by this much, so it never goes first. */
        private const val SUMMARY_GRACE_MS = 1_000L

        /**
         * Android does not remove a group summary when its last class notification times out or is
         * cancelled, so an empty "Class alerts" bar would stay behind until swiped away by hand.
         * Call this right after cancelling a class notification: it removes the summary when no
         * class notification is left. [removedIds] are the ones just cancelled (ignored even if they
         * still show as active).
         */
        fun removeSummaryIfEmpty(context: Context, vararg removedIds: Int) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            try {
                val anyClassLeft = nm.activeNotifications.any {
                    it.id != SUMMARY_ID &&
                        it.id !in removedIds &&
                        it.notification.group == GROUP_KEY_CLASSES
                }
                if (!anyClassLeft) nm.cancel(SUMMARY_ID)
            } catch (_: Exception) {
                // If we cannot check, leave the summary alone.
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != ClassReminderScheduler.ACTION_CLASS_START &&
            action != ClassReminderScheduler.ACTION_CLASS_SOON
        ) return
        val slotId = intent.getLongExtra(EXTRA_SLOT_ID, -1L)
        if (slotId <= 0L) return
        val startMillis = intent.getLongExtra(EXTRA_START_MILLIS, 0L)

        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                 handle(
                    appContext,
                    slotId,
                    startMillis,
                    action == ClassReminderScheduler.ACTION_CLASS_SOON
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not handle class start: ${e.message}")
            } finally {
                // goAsync() can return null outside a real broadcast, such as in unit tests.
                pending?.finish()
            }
        }
    }

    private suspend fun handle(context: Context, slotId: Long, startMillis: Long, isEarlyAlert: Boolean) {
        val database = AppDatabase.getDatabase(context)
        val scheduler = ClassReminderScheduler(context)

        val slot = database.lectureSlotDao().getSlotById(slotId)
        if (slot == null || slot.isDeleted || slot.deletedAt > 0L) {
            // The class was deleted after this alarm was set.
            scheduler.cancelSlot(slotId)
            return
        }
        val course = database.courseDao().getCourseByIdSync(slot.courseId)
        if (course == null || course.isDeleted) {
            // The course was deleted after this alarm was set.
            scheduler.cancelSlot(slotId)
            return
        }
        if (!ClassReminderScheduler.isEnabled(context)) return

        val now = System.currentTimeMillis()

        if (isEarlyAlert) {
            // Set next week's early alarm first, so a problem below can never end the series.
            scheduler.scheduleSoonAlarm(slot, maxOf(now, startMillis) + 1_000L)
            // For the early alert, startMillis is the moment the class starts.
            if (startMillis <= 0L || now >= startMillis) return // too late, the class has started
            if (!com.example.util.isSlotActive(context, slot, startMillis)) return
            postSoonNotification(context, slot, course, startMillis, now)
            return
        }

        // Set next week's alarm first, so a problem below can never end the series.
        scheduler.scheduleStartAlarm(slot, maxOf(now, startMillis) + 1_000L)

        val endMillis = classEndMillis(slot, startMillis)
        if (now >= endMillis) return // the phone was off or asleep and the class is already over
        val occurrenceMillis = if (startMillis > 0L) startMillis else now
        if (!com.example.util.isSlotActive(context, slot, occurrenceMillis)) return

        postNotification(context, slot, course, endMillis, now)
    }

    private fun classEndMillis(slot: LectureSlot, startMillis: Long): Long {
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

    private fun postNotification(
        context: Context,
        slot: LectureSlot,
        course: Course,
        endMillis: Long,
        now: Long
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Class reminder skipped: notification permission is off")
            return
        }

        ensureChannel(context)

        val notificationId = ClassReminderScheduler.notificationIdFor(slot.id)
        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val room = slot.classroom.ifBlank { course.location }
        val teacher = slot.instructor.ifBlank { course.instructor }
        val timeRange = TimeFormatter.formatTimeRange(
            slot.startHour, slot.startMinute, slot.endHour, slot.endMinute
        )
        val details = buildList {
            add(timeRange)
            if (room.isNotBlank()) add(context.getString(R.string.class_start_room, room))
            if (teacher.isNotBlank()) add(teacher)
        }.joinToString(" \u2022 ")

        val notification = NotificationCompat.Builder(context, NotificationSound.channelId(context, CHANNEL_ID))
            .setSmallIcon(R.drawable.ic_stat_unitask)
            .setColor(AccentColors.notificationColor(context))
            .setContentTitle(context.getString(R.string.class_start_in_progress_title, course.code))
            .setContentText("$timeRange • ${course.name}")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${course.name}\n$details"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setGroup(GROUP_KEY_CLASSES)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            // Shows a countdown to the end of the class and removes itself when the class is over.
            .setWhen(endMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(endMillis - now)
            .apply {
                val customSound = NotificationSound.uri(context)
                if (customSound != null) setSound(customSound) else setDefaults(NotificationCompat.DEFAULT_SOUND)
            }
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(notificationId, notification)

        postSummary(context, manager, endMillis)

        // The class has started, so the "starts soon" notification is no longer needed.
        manager?.cancel(ClassReminderScheduler.soonNotificationIdFor(slot.id))
    }

    /** "Class in 10 min" alert, shown shortly before the class starts. */
    private fun postSoonNotification(
        context: Context,
        slot: LectureSlot,
        course: Course,
        startMillis: Long,
        now: Long
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Class reminder skipped: notification permission is off")
            return
        }

        ensureChannel(context)

        val notificationId = ClassReminderScheduler.soonNotificationIdFor(slot.id)
        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val room = slot.classroom.ifBlank { course.location }
        val teacher = slot.instructor.ifBlank { course.instructor }
        val timeRange = TimeFormatter.formatTimeRange(
            slot.startHour, slot.startMinute, slot.endHour, slot.endMinute
        )
        val details = buildList {
            add(timeRange)
            if (room.isNotBlank()) add(context.getString(R.string.class_start_room, room))
            if (teacher.isNotBlank()) add(teacher)
        }.joinToString(" • ")

        // Normally 10; smaller if the phone delivered the alarm a little late.
        val minutesLeft = ((startMillis - now + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

        val notification = NotificationCompat.Builder(context, NotificationSound.channelId(context, CHANNEL_ID))
            .setSmallIcon(R.drawable.ic_stat_unitask)
            .setColor(AccentColors.notificationColor(context))
            .setContentTitle(context.getString(R.string.class_start_in_minutes_title, minutesLeft, course.code))
            .setContentText("$timeRange • ${course.name}")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${course.name}\n$details"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setGroup(GROUP_KEY_CLASSES)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            // Counts down to the start of the class and removes itself when the class begins.
            .setWhen(startMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(startMillis - now)
            .apply {
                val customSound = NotificationSound.uri(context)
                if (customSound != null) setSound(customSound) else setDefaults(NotificationCompat.DEFAULT_SOUND)
            }
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(notificationId, notification)

        // Class start alerts are not saved in the notification bell on purpose.

        postSummary(context, manager, startMillis)
    }

    /**
     * Posts the "Class alerts" group summary. A timed-out notification does not clean up its group
     * summary, so the summary gets a timeout of its own: it expires just after the last class
     * notification in the group does. [childExpiresAt] is when the notification just posted expires.
     */
    private fun postSummary(context: Context, manager: NotificationManager?, childExpiresAt: Long) {
        var lastExpiry = childExpiresAt
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                // Another class notification may still be showing and outlast this one.
                manager?.activeNotifications?.forEach {
                    if (it.id != SUMMARY_ID && it.notification.group == GROUP_KEY_CLASSES) {
                        val timeout = it.notification.timeoutAfter
                        if (timeout > 0L) lastExpiry = maxOf(lastExpiry, it.postTime + timeout)
                    }
                }
            } catch (_: Exception) {
                // If we cannot check, expire with the notification just posted.
            }
        }
        val summaryTimeout = (lastExpiry - System.currentTimeMillis() + SUMMARY_GRACE_MS)
            .coerceAtLeast(SUMMARY_GRACE_MS)

        val summary = NotificationCompat.Builder(context, NotificationSound.channelId(context, CHANNEL_ID))
            .setSmallIcon(R.drawable.ic_stat_unitask)
            .setColor(AccentColors.notificationColor(context))
            .setStyle(NotificationCompat.InboxStyle().setSummaryText(context.getString(R.string.notification_summary_class_alerts)))
            .setGroup(GROUP_KEY_CLASSES)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(summaryTimeout)
            .build()
        manager?.notify(SUMMARY_ID, summary)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val targetId = NotificationSound.channelId(context, CHANNEL_ID)
        NotificationSound.deleteOtherChannels(context, manager, CHANNEL_ID)
        if (manager.getNotificationChannel(targetId) == null) {
            val channel = NotificationChannel(
                targetId,
                context.getString(R.string.class_start_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.class_start_channel_description)
                enableVibration(true)
                NotificationSound.uri(context)?.let { setSound(it, NotificationSound.audioAttributes()) }
            }
            manager.createNotificationChannel(channel)
        }
    }
}
