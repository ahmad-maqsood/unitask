package com.example.util

import android.content.Context
import androidx.work.WorkManager
import com.example.data.groups.GroupCacheRepository
import com.example.Repositories
import com.example.data.groups.GroupRepository
import com.example.reminder.GroupReminderScheduler
import com.example.reminder.GroupTaskProcessor

/**
 * Returns true only when both user ids are non-blank and different.
 * This indicates that a different account has signed in and group state
 * (group caches and group alarms) should be reset. Personal data on the
 * phone is untouched.
 */
fun shouldResetGroupState(previousUid: String?, newUid: String?): Boolean {
    return !previousUid.isNullOrBlank() && !newUid.isNullOrBlank() && previousUid != newUid
}

/**
 * Resets group-only caches, pending done ticks, and group reminders
 * when switching to a different user account. Personal data (courses, tasks, slots,
 * notes, reminders) is preserved on the phone.
 */
suspend fun resetGroupStateOnAccountSwitch(context: Context) {
    runCatching { GroupReminderScheduler(context).cancelGroupsNotIn(emptySet()) }
    runCatching { GroupRepository.clearCache(context) }
    runCatching { GroupCacheRepository(context).clearCache() }
    runCatching { GroupTaskProcessor(context).clearAll() }
    runCatching { Repositories.group(context).clearPendingDone() }
}

/**
 * Removes everything that belongs to the signed-in account's groups: group reminders, the group
 * notifications that are showing, the group caches and the done ticks waiting to be sent. Shared by
 * sign-out and account deletion so they cannot drift apart. Personal data stays on the phone.
 */
private suspend fun clearGroupData(context: Context) {
    runCatching { GroupReminderScheduler(context).cancelGroupsNotIn(emptySet()) }
    runCatching { GroupTaskProcessor(context).clearAll() }
    runCatching { GroupRepository.clearCache(context) }
    runCatching { GroupCacheRepository(context).clearCache() }
    runCatching { Repositories.group(context).clearPendingDone() }
}

/**
 * Clears the group data of the account that just signed out. The background sync stays scheduled,
 * so signing in again picks up where it left off. Personal data stays on the phone.
 */
suspend fun clearGroupDataForSignOut(context: Context) {
    clearGroupData(context)
}

/**
 * Clears group caches, reminders, background sync, and auth storage when an online
 * account is deleted. Personal data and local note images remain safe on the phone.
 */
suspend fun clearGroupDataForDeletedAccount(context: Context) {
    clearGroupData(context)
    runCatching { AuthStorage.clear(context) }
    runCatching { WorkManager.getInstance(context).cancelUniqueWork("unitask_periodic_sync") }
}
