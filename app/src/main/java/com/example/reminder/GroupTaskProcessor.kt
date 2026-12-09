package com.example.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.example.MainActivity
import com.example.R
import com.example.data.groups.GroupSnapshot
import com.example.data.groups.GroupTask
import com.example.data.groups.isForUser
import com.example.data.local.computeDeadlineMillis
import com.example.data.groups.GroupsState
import com.example.ui.theme.AccentColors
import com.example.util.NotificationSound

/** A pending group task as saved for the daily summary. */
data class SummaryTask(
    val deadlineMillis: Long,
    val groupName: String,
    val label: String,
    val title: String
)
/**
 * Turns the latest state of the user's groups into phone behaviour:
 *  1. deadline alarms for every group task that is not done ([GroupReminderScheduler]);
 *  2. a "new task" notification for tasks other members added since the last run.
 *
 * It is called from two places that share the same SharedPreferences, so a task is announced
 * only once: the app-level listener (instant while the app is running) and PeriodicSyncWorker
 * (periodic, works when the app is closed).
 */
class GroupTaskProcessor(context: Context) {

    private val appContext = context.applicationContext
    private val scheduler = GroupReminderScheduler(appContext)
    private val seenPrefs = appContext.getSharedPreferences("group_seen_tasks", Context.MODE_PRIVATE)
    private val stateStore = appContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
    private val summaryStore = appContext.getSharedPreferences(SUMMARY_PREFS, Context.MODE_PRIVATE)
    companion object {
        const val CHANNEL_ID = "unitask_group_updates_v2"
        private const val BASELINE = "__baseline__"
        private const val MAX_INDIVIDUAL_NOTICES = 3
        private const val STATE_PREFS = "group_task_state"
        private const val SUMMARY_PREFS = "group_summary_tasks"
        private const val SEP = "\u001F"
        const val GROUP_KEY_UPDATES = "com.example.GROUP_TASKS"
        private const val SUMMARY_ID = 9902

        // One lock for every instance: the app-level listener and the background worker can
        // run at the same moment, and must not both announce the same task.
        private val LOCK = Any()

        /**
         * Call right before THIS user edits a group task, so their own phone does not announce
         * their own change back to them.
         */
        fun rememberOwnEdit(
            context: Context,
            groupId: String,
            taskId: String,
            deadlineMillis: Long,
            title: String
        ) {
            synchronized(LOCK) {
                val prefs = context.applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                val set = prefs.getStringSet(groupId, null) ?: return
                val updated = HashSet(set.filterNot { it.startsWith(taskId + SEP) })
                updated.add("$taskId$SEP$deadlineMillis$SEP$title")
                prefs.edit { putStringSet(groupId, updated) }
            }
        }

        /** Call right before THIS user deletes a group task, or when their edit failed. */
        fun forgetOwnTask(context: Context, groupId: String, taskId: String) {
            synchronized(LOCK) {
                val prefs = context.applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                val set = prefs.getStringSet(groupId, null) ?: return
                val updated = HashSet(set.filterNot { it.startsWith(taskId + SEP) })
                prefs.edit { putStringSet(groupId, updated) }
            }
        }

        /** Pending group tasks saved by [process], for the daily summary. */
        fun pendingSummaryTasks(context: Context): List<SummaryTask> {
            val prefs = context.applicationContext.getSharedPreferences(SUMMARY_PREFS, Context.MODE_PRIVATE)
            val result = ArrayList<SummaryTask>()
            for (value in prefs.all.values) {
                val entries = value as? Set<*> ?: continue
                for (entry in entries) {
                    val parts = (entry as? String)?.split(SEP, limit = 4) ?: continue
                    if (parts.size != 4) continue
                    val deadline = parts[0].toLongOrNull() ?: continue
                    result.add(SummaryTask(deadline, parts[1], parts[2], parts[3]))
                }
            }
            return result
        }
    }

    fun process(myUid: String, state: GroupsState, isFromCache: Boolean = false) = synchronized(LOCK) {
        // When processing cache, only cancel alarms if groupIds is not empty (never treat offline empty as all deleted)
        if (state.groupIds.isNotEmpty() || !isFromCache) {
            scheduler.cancelGroupsNotIn(state.groupIds)
            for (key in seenPrefs.all.keys.toList()) {
                if (key !in state.groupIds) seenPrefs.edit { remove(key) }
            }
            for (key in stateStore.all.keys.toList()) {
                if (key !in state.groupIds) stateStore.edit { remove(key) }
            }
            for (key in summaryStore.all.keys.toList()) {
                if (key !in state.groupIds) summaryStore.edit { remove(key) }
            }
            GroupTaskOffStore.retainGroups(appContext, state.groupIds)
        }
        for (raw in state.loaded) {
            // New tasks now get their real id on the phone, so "local-" ids no longer occur for tasks.
            // This stays as a safety net for any leftover temporary id: never set alarms for those.
            val snapshot = raw.copy(
                tasks = raw.tasks.filterNot { it.id.startsWith("local-") },
                allTasks = raw.allTasks.filterNot { it.id.startsWith("local-") }
            )
            // Forget "turned off" for tasks a member deleted. Only with fresh data that has tasks in it:
            // an empty or cached answer must never look like "everything was deleted".
            if (!isFromCache && snapshot.allTasks.isNotEmpty()) {
                GroupTaskOffStore.retainTasks(appContext, snapshot.groupId, snapshot.allTasks.map { it.id }.toSet())
            }
            scheduler.sync(snapshot.groupId, snapshot.groupName, snapshot.tasks, snapshot.done)
            storeSummary(snapshot)

            if (isFromCache) {
                // Initialize seen and state store silently as baseline without notifications
                val currentIds = snapshot.allTasks.map { it.id }
                val seen = seenPrefs.getStringSet(snapshot.groupId, null)
                if (seen == null) {
                    seenPrefs.edit {
                        putStringSet(snapshot.groupId, HashSet(currentIds).apply { add(BASELINE) })
                    }
                }
                val stored = stateStore.getStringSet(snapshot.groupId, null)
                if (stored == null && snapshot.tasks.isNotEmpty()) {
                    stateStore.edit {
                        putStringSet(snapshot.groupId, snapshot.tasks.map { encodeTask(it) }.toHashSet())
                    }
                }
            } else {
                announceNewTasks(myUid, snapshot)
                announceChangedTasks(snapshot)
            }
        }
    }

    /** Signed out: no alarms and no memory of seen tasks. */
    fun clearAll() = synchronized(LOCK) {
        scheduler.cancelGroupsNotIn(emptySet())
        GroupTaskOffStore.clearAll(appContext)
        seenPrefs.edit { clear() }
        stateStore.edit { clear() }
        summaryStore.edit { clear() }
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        // Remove the update notifications that are still showing too, not only their group header,
        // so nothing from the signed-out account is left in the notification shade.
        try {
            manager?.activeNotifications?.forEach {
                if (it.notification.group == GROUP_KEY_UPDATES) manager.cancel(it.id)
            }
        } catch (_: Exception) {
            // If we cannot list them, at least remove the group header below.
        }
        manager?.cancel(SUMMARY_ID)
    }
    /**
     * Remembers the pending group tasks that show on this user's Deadlines tab (tagged to them and
     * not marked done), so the daily summary can list them even when the app is closed.
     */
    private fun storeSummary(snapshot: GroupSnapshot) {
        val turnedOff = GroupTaskOffStore.keys(appContext)
        val pending = snapshot.tasks
            .filter { it.id !in snapshot.done && GroupTaskOffStore.keyOf(snapshot.groupId, it.id) !in turnedOff }
            .map { t ->
                listOf(
                    computeDeadlineMillis(t.dueDateEpochMillis, t.dueTimeHour, t.dueTimeMinute).toString(),
                    snapshot.groupName,
                    t.courseLabel.orEmpty().trim(),
                    t.title
                ).joinToString(SEP)
            }
            .toHashSet()
        summaryStore.edit { putStringSet(snapshot.groupId, pending) }
    }
    private fun announceNewTasks(myUid: String, snapshot: GroupSnapshot) {
        val currentIds = snapshot.allTasks.map { it.id }
        val seen = seenPrefs.getStringSet(snapshot.groupId, null)

        if (seen == null) {
            // First time we see this group on this phone (just joined, or fresh install):
            // remember what is already there without announcing it.
            seenPrefs.edit {
                putStringSet(snapshot.groupId, HashSet(currentIds).apply { add(BASELINE) })
            }
            return
        }

        val fresh = snapshot.allTasks.filter {
            it.id !in seen && it.createdBy != myUid && it.isForUser(myUid)
        }
        // Keep only ids that still exist, so the set cannot grow forever.
        val updated = HashSet<String>().apply {
            add(BASELINE)
            addAll(currentIds)
        }
        seenPrefs.edit { putStringSet(snapshot.groupId, updated) }

        if (fresh.isEmpty()) return
        ensureChannel()

        if (fresh.size > MAX_INDIVIDUAL_NOTICES) {
            postNotification(
                id = ("summary|" + snapshot.groupId).hashCode(),
                title = appContext.getString(R.string.group_task_new_tasks_title, snapshot.groupName),
                text = appContext.resources.getQuantityString(R.plurals.group_task_tasks_added_text, fresh.size, fresh.size),
                groupId = snapshot.groupId
            )
            return
        }
        for (task in fresh) {
            val who = task.createdByName.ifBlank { appContext.getString(R.string.group_task_member_fallback) }
            // Date and time: a new task is often due days away, and a time alone does not say which day.
            val due = appContext.getString(
                R.string.group_task_due,
                com.example.util.DateFormats.shortDateAtClock(
                    appContext,
                    computeDeadlineMillis(task.dueDateEpochMillis, task.dueTimeHour, task.dueTimeMinute)
                )
            )
            val course = task.courseLabel?.trim()?.takeIf { it.isNotBlank() }
            val body = if (course != null) {
                appContext.getString(R.string.group_task_new_body_with_course, course, due, task.title, who)
            } else {
                appContext.getString(R.string.group_task_new_body, due, task.title, who)
            }
            postNotification(
                id = ("new|" + snapshot.groupId + "|" + task.id).hashCode(),
                title = appContext.getString(R.string.group_task_new_task_title, snapshot.groupName),
                text = body,
                groupId = snapshot.groupId
            )
        }
    }
    private fun encodeTask(t: GroupTask): String =
        "${t.id}$SEP${computeDeadlineMillis(t.dueDateEpochMillis, t.dueTimeHour, t.dueTimeMinute)}$SEP${t.title}"

    private fun formatDue(millis: Long): String = com.example.util.DateFormats.dayFirstDateClock(millis)

    /** "Deadline moved" and "Task deleted" notices, by comparing with what this phone saw last time. */
    private fun announceChangedTasks(snapshot: GroupSnapshot) {
        // An empty answer can mean "no access" or "not loaded": never read it as "all deleted".
        if (snapshot.allTasks.isEmpty()) return

        val mine = snapshot.tasks
        val stored = stateStore.getStringSet(snapshot.groupId, null)
        stateStore.edit {
            putStringSet(snapshot.groupId, mine.map { encodeTask(it) }.toHashSet())
        }
        // First time this group is seen on this phone: remember it, announce nothing.
        if (stored == null) return

        val old = HashMap<String, Pair<Long, String>>()
        for (entry in stored) {
            val p = entry.split(SEP, limit = 3)
            if (p.size != 3) continue
            val deadline = p[1].toLongOrNull() ?: continue
            old[p[0]] = deadline to p[2]
        }

        val notices = ArrayList<Triple<String, String, String>>() // task id, title, text
        for (task in mine) {
            val before = old[task.id] ?: continue
            val now = computeDeadlineMillis(task.dueDateEpochMillis, task.dueTimeHour, task.dueTimeMinute)
            if (now != before.first && task.id !in snapshot.done) {
                notices.add(
                    Triple(
                        task.id,
                        appContext.getString(R.string.group_task_deadline_moved_title, snapshot.groupName),
                        appContext.getString(R.string.group_task_deadline_moved_text, task.title, formatDue(now))
                    )
                )
            }
        }
        // Gone from the group entirely. A task only re-assigned away from you is still in allTasks.
        val allIds = snapshot.allTasks.map { it.id }.toSet()
        for ((id, v) in old) {
            if (id !in allIds) {
                notices.add(
                    Triple(
                        id,
                        appContext.getString(R.string.group_task_deleted_title, snapshot.groupName),
                        appContext.getString(R.string.group_task_deleted_text, v.second)
                    )
                )
            }
        }

        if (notices.isEmpty()) return
        ensureChannel()
        if (notices.size > MAX_INDIVIDUAL_NOTICES) {
            postNotification(
                id = ("changed|" + snapshot.groupId).hashCode(),
                title = appContext.resources.getQuantityString(
                    R.plurals.group_task_tasks_changed_title,
                    notices.size,
                    notices.size,
                    snapshot.groupName
                ),
                text = appContext.getString(R.string.group_task_changed_text),
                groupId = snapshot.groupId
            )
            return
        }
        for ((id, title, text) in notices) {
            postNotification(
                id = ("change|" + snapshot.groupId + "|" + id).hashCode(),
                title = title,
                text = text,
                groupId = snapshot.groupId
            )
        }
    }
    private fun postNotification(id: Int, title: String, text: String, groupId: String? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val openApp = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!groupId.isNullOrBlank()) {
                putExtra("open_group_id", groupId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            id,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, NotificationSound.channelId(appContext, CHANNEL_ID))
            .setSmallIcon(R.drawable.ic_stat_unitask)
            .setColor(AccentColors.notificationColor(appContext))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(GROUP_KEY_UPDATES)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .apply {
                val customSound = NotificationSound.uri(appContext)
                if (customSound != null) setSound(customSound) else setDefaults(NotificationCompat.DEFAULT_SOUND)
            }
            .build()

        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(id, notification)

        com.example.util.NotificationHistory.add(
            appContext,
            kind = "Group update",
            title = title,
            body = text,
            target = if (groupId.isNullOrBlank()) "tab:DEADLINES" else "group:$groupId",
            key = "n|$id"
        )

        val summary = NotificationCompat.Builder(appContext, NotificationSound.channelId(appContext, CHANNEL_ID))
            .setSmallIcon(R.drawable.ic_stat_unitask)
            .setColor(AccentColors.notificationColor(appContext))
            .setStyle(NotificationCompat.InboxStyle().setSummaryText(appContext.getString(R.string.notification_summary_group_updates)))
            .setGroup(GROUP_KEY_UPDATES)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        manager?.notify(SUMMARY_ID, summary)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NotificationSound.channelId(appContext, CHANNEL_ID),
                appContext.getString(R.string.group_task_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = appContext.getString(R.string.group_task_channel_description)
                NotificationSound.uri(appContext)?.let { setSound(it, NotificationSound.audioAttributes()) }

            }
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.deleteNotificationChannel("unitask_group_updates")
            manager?.let { NotificationSound.deleteOtherChannels(appContext, it, CHANNEL_ID) }
            manager?.createNotificationChannel(channel)
        }
    }
}
