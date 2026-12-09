package com.example.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.util.HighPriorityAlarm
import com.example.util.timer.PomodoroLogic
import com.example.util.timer.PomodoroPhase
import com.example.util.timer.TimerController
import com.example.util.timer.TimerLogic

/**
 * Delivers and cancels the notification shown when a countdown timer ends.
 */
object CountdownNotifier {

    const val CHANNEL_ID = "unitask_countdown_finished_v1"
    private const val OLD_CHANNEL_ID = "unitask_timer_v1"
    private const val NOTIFICATION_ID = 9920
    private const val REQUEST_CODE_SILENCE = 9924
    private const val REQUEST_CODE_STOP = 9925
    const val EXTRA_TOTAL_MILLIS = "extra_countdown_total_millis"
    const val EXTRA_POMODORO_PHASE = "extra_countdown_pomodoro_phase"
    const val CHANNEL_ID_SILENT = "unitask_countdown_finished_silent_v1"
    /** Pomodoro rounds when the user chose "vibrate only": no sound, one short burst of vibration. */
    const val CHANNEL_ID_VIBRATE = "unitask_countdown_finished_vibrate_v1"

    private fun ensureVibrateChannel(context: Context, nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID_VIBRATE) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID_VIBRATE,
                context.getString(R.string.countdown_vibrate_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.countdown_vibrate_channel_description)
                enableVibration(true)
                vibrationPattern = HighPriorityAlarm.VIBRATION_PATTERN
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun ensureChannel(context: Context, nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.countdown_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.countdown_channel_description)
                enableVibration(true)
                vibrationPattern = HighPriorityAlarm.VIBRATION_PATTERN
                setSound(HighPriorityAlarm.soundUri(), audioAttributes)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
            nm.deleteNotificationChannel(OLD_CHANNEL_ID)
        }
    }

    private fun ensureSilentChannel(context: Context, nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID_SILENT) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID_SILENT,
                context.getString(R.string.countdown_silent_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.countdown_silent_channel_description)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun scheduleSilenceAlarm(context: Context, totalMillis: Long, phase: PomodoroPhase?) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val silenceIntent = Intent(context, TimerActionReceiver::class.java).apply {
            action = TimerActionReceiver.ACTION_SILENCE_COUNTDOWN
            putExtra(EXTRA_TOTAL_MILLIS, totalMillis)
            if (phase != null) putExtra(EXTRA_POMODORO_PHASE, phase.name)
        }
        val silencePending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_SILENCE,
            silenceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = System.currentTimeMillis() + HighPriorityAlarm.RING_MILLIS
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, silencePending)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, silencePending)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, silencePending)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, triggerAt, silencePending)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, silencePending)
        }
    }

    private fun cancelSilenceAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val silenceIntent = Intent(context, TimerActionReceiver::class.java).apply {
            action = TimerActionReceiver.ACTION_SILENCE_COUNTDOWN
        }
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_SILENCE,
            silenceIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            am.cancel(pending)
            pending.cancel()
        }
    }

    /** [phase] is set when the countdown was a Pomodoro focus or break, so the text can say so. */
    fun notifyFinished(
        context: Context,
        totalMillis: Long,
        ring: Boolean = true,
        phase: PomodoroPhase? = null
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // Pomodoro only: the user can choose to vibrate instead of ringing when a round ends.
        // The "ring" flag is false for a late alert, which is always silent whatever the choice.
        val pomodoroAlerts = if (phase != null) TimerController.get(context).pomodoroAlertSettings() else null
        val vibrateOnly = ring && pomodoroAlerts != null && !pomodoroAlerts.ringLikeAlarm
        val autoStarting = phase != null && TimerController.get(context).autoStartAtMillis.value != null

        val channelId = when {
            !ring -> {
                cancelSilenceAlarm(context)
                ensureSilentChannel(context, nm)
                CHANNEL_ID_SILENT
            }
            vibrateOnly -> {
                cancelSilenceAlarm(context)
                ensureVibrateChannel(context, nm)
                CHANNEL_ID_VIBRATE
            }
            else -> {
                ensureChannel(context, nm)
                CHANNEL_ID
            }
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TIMER, true)
        }
        val openPending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, TimerActionReceiver::class.java).apply {
            action = TimerActionReceiver.ACTION_STOP_COUNTDOWN
        }
        val stopPending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val n = maxOf(1L, totalMillis / 60_000L)
        val title = context.getString(
            when {
                phase == null -> R.string.countdown_finished_title_countdown
                phase.isBreak -> R.string.countdown_finished_title_break
                else -> R.string.countdown_finished_title_focus
            }
        )
        val seconds = PomodoroLogic.AUTO_START_DELAY_MILLIS / 1000L
        val text = when {
            phase == null -> context.getString(R.string.countdown_finished_text_countdown, n)
            phase.isBreak && autoStarting -> context.getString(R.string.countdown_finished_text_break_auto, n, seconds)
            phase.isBreak -> context.getString(R.string.countdown_finished_text_break, n)
            autoStarting -> context.getString(R.string.countdown_finished_text_focus_auto, n, seconds)
            else -> context.getString(R.string.countdown_finished_text_focus, n)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_unitask)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .setDeleteIntent(stopPending)
            .addAction(R.drawable.ic_timer_stop, context.getString(R.string.countdown_stop_button), stopPending)

        if (vibrateOnly) {
            builder.setPriority(NotificationCompat.PRIORITY_HIGH)
                .setSound(null)
                .setVibrate(HighPriorityAlarm.VIBRATION_PATTERN)
        } else if (ring) {
            builder.setPriority(NotificationCompat.PRIORITY_HIGH)
                .setSound(HighPriorityAlarm.soundUri(), AudioManager.STREAM_ALARM)
                .setVibrate(HighPriorityAlarm.VIBRATION_PATTERN)
        } else {
            builder.setPriority(NotificationCompat.PRIORITY_LOW)
                .setSound(null)
                .setVibrate(null)
                .setOnlyAlertOnce(true)
        }

        val notification = builder.build()
        // Vibrate only buzzes once; only the ringing alarm repeats until it is silenced.
        if (ring && !vibrateOnly) {
            notification.flags = notification.flags or Notification.FLAG_INSISTENT
            scheduleSilenceAlarm(context, totalMillis, phase)
        }

        nm.notify(NOTIFICATION_ID, notification)
    }

    /** Marks a due countdown as finished and posts the alert. Rings only if the alarm is not late. */
    fun finishIfDue(context: Context, controller: TimerController, toleranceMillis: Long = 0L): Boolean {
        val before = controller.state.value
        val ring = !TimerLogic.isAlarmLate(before, controller.now())
        if (!controller.markFinishedIfDue(toleranceMillis)) return false
        notifyFinished(context, before.countdownTotalMillis, ring, before.pomodoroPhase)
        return true
    }

    fun cancelFinished(context: Context) {
        cancelSilenceAlarm(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIFICATION_ID)
    }

    fun isFinishedNotificationShowing(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        return nm.activeNotifications.any { it.id == NOTIFICATION_ID }
    }
}
