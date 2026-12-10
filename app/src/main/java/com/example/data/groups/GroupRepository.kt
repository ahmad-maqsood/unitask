package com.example.data.groups

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.core.content.edit
import com.example.R
import com.example.data.local.computeDeadlineMillis
import com.example.reminder.GroupTaskProcessor
import com.example.util.SupabaseProvider
import com.example.util.awaitSavedSession
import com.example.util.currentSupabaseUid
import com.example.util.runLogged
import com.example.util.AppVisibility
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.util.Date

private const val TAG = "GroupRepository"

class GroupRepository(private val context: Context) {

    /**
     * Runs work that has to go on after the screen that started it is gone, such as sending a
     * tick or a new task to the server. It is one shared scope: a failure in one job does not
     * cancel the others, and anything a job did not catch itself is written to the log instead
     * of crashing the app.
     */
    private val backgroundScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            Log.e(TAG, "Background group work failed: ${e.message}", e)
        }
    )

    private fun effectiveUid(): String? =
        currentSupabaseUid() ?: com.example.util.AuthStorage.getLastUid(context)

    /** Last known group details and member lists, so a group opens without internet. */
    private val offlineCache by lazy { GroupOfflineCache(context) }

    /**
     * What is saved on the phone for one group (tasks, done marks, courses), or null if nothing is saved.
     * Group tasks, courses and done marks are saved by [GroupCacheRepository] after every successful read.
     */
    private suspend fun savedSnapshot(groupId: String): GroupSnapshot? {
        val uid = effectiveUid() ?: return null
        return GroupCacheRepository(context).getGroupsState(uid)?.loaded?.firstOrNull { it.groupId == groupId }
    }

    /**
     * True while the phone has a working internet connection. Changes the moment the connection is
     * lost or comes back, so screens can say "You're offline" and show saved data.
     */
    fun observeIsOnline(): Flow<Boolean> = callbackFlow<Boolean> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            trySend(true)
            close()
            return@callbackFlow
        }
        fun hasInternet(caps: NetworkCapabilities?): Boolean =
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) {
                trySend(hasInternet(caps))
            }

            override fun onLost(network: android.net.Network) {
                trySend(false)
            }
        }
        trySend(isGoodConnection())
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (e: Exception) {
            Log.w(TAG, "Could not watch the connection: ${e.message}")
        }
        awaitClose {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }.distinctUntilChanged()

    companion object {
        /**
         * Limits, also enforced by the database (supabase/group_limits.sql). Keep the numbers in step:
         * the app uses them for a quick check and for the message, the database has the final say.
         */
        const val MAX_GROUPS_PER_OWNER = 8
        const val MAX_TASKS_PER_GROUP = 200

        /**
         * Short codes carried in the failure message of create, join and edit group.
         * The view model turns each one into text in the app language (GroupsViewModel.groupErrorText).
         */
        const val ERROR_GROUP_LIMIT = "group_limit_reached"
        const val ERROR_NOT_SIGNED_IN = "not_signed_in"
        const val ERROR_SERVER_UNREACHABLE = "server_unreachable"
        const val ERROR_GROUP_NAME_BLANK = "group_name_blank"
        const val ERROR_USERNAME_LENGTH = "username_length"
        const val ERROR_USERNAME_TAKEN = "username_taken"
        const val ERROR_USERNAME_MAYBE_TAKEN = "username_maybe_taken"
        const val ERROR_JOIN_FIELDS_REQUIRED = "join_fields_required"
        const val ERROR_WRONG_JOIN_CODE = "wrong_join_code"
        const val ERROR_ALREADY_MEMBER = "already_a_member"
        const val ERROR_NO_SUCH_GROUP = "no_such_group"

        private const val JOIN_CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val TIMEOUT_MILLIS = 15000L
        private const val POLL_MILLIS = 30_000L
        private const val FAST_POLL_MILLIS = 15_000L
        /** Fires when THIS phone changes group data, so open screens re-read at once. */
        val localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
        /** Tasks added on this phone that the server has not confirmed yet. */
        private val pendingTasks = MutableStateFlow<List<GroupTask>>(emptyList())

        /** Saves of just-added tasks that are still running (temporary "local-" id to its save job). */
        private val pendingInserts = PendingSaves()

        /** Done ticks changed on this phone that the server has not confirmed yet (task id to Pair(wanted isDone, timestamp)). */
        private val pendingDone = MutableStateFlow<Map<String, Pair<Boolean, Long>>>(emptyMap())
        private const val PENDING_DONE_MAX_AGE_MILLIS = 10_000L

        private const val PENDING_MAX_AGE_MILLIS = 60_000L
        private val json = Json { ignoreUnknownKeys = true }

        fun generateJoinCode(): String {
            val random = SecureRandom()
            val sb = java.lang.StringBuilder(8)
            for (i in 0 until 8) {
                sb.append(JOIN_CODE_CHARS[random.nextInt(JOIN_CODE_CHARS.length)])
            }
            return sb.toString()
        }

        fun clearCache(context: Context) {
            try {
                context.getSharedPreferences("group_cache", Context.MODE_PRIVATE).edit { clear() }
                context.getSharedPreferences("group_pending_done", Context.MODE_PRIVATE).edit { clear() }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear group_cache: ${e.message}")
            }
        }
    }

    private fun isGoodConnection(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun isUnmeteredConnection(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Safety net: re-read while screen is watching and app is foreground. Never poll in background.
     * Also fires the moment the app comes back to the foreground, so group tasks that changed while the
     * app was away show up at once instead of after the next tick.
     */
    private fun pollTicker(): Flow<Unit> = merge(
        flow {
            while (true) {
                val interval = if (isUnmeteredConnection()) FAST_POLL_MILLIS else POLL_MILLIS
                delay(interval)
                if (AppVisibility.isForeground && isGoodConnection()) {
                    emit(Unit)
                }
            }
        },
        AppVisibility.comesToForeground.filter { isGoodConnection() }
    )

    /** Server tasks plus tasks added on this phone that the server has not shown yet. */
    private fun withPendingTasks(groupId: String, server: List<GroupTask>, pending: List<GroupTask>): List<GroupTask> =
        mergePendingTasks(groupId, server, pending, System.currentTimeMillis(), PENDING_MAX_AGE_MILLIS)

    /**
     * Observes the signed-in user's group memberships using Supabase.
     */
    @OptIn(FlowPreview::class)
    fun observeMyGroupMemberships(uid: String): Flow<List<GroupMembership>> = callbackFlow {
        val myUid = currentSupabaseUid() ?: uid.takeIf { it.isNotBlank() } ?: com.example.util.AuthStorage.getLastUid(context)
        if (myUid == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val cached = cachedMemberships(myUid)
        if (cached.isNotEmpty()) {
            trySend(cached)
        }

        suspend fun queryAndEmit() {
            try {
                val rows = SupabaseProvider.client.postgrest["group_members"]
                    .select(Columns.raw("group_id, role, joined_at, groups(username, name)")) {
                        filter {
                            eq("user_id", myUid)
                        }
                    }.decodeList<GroupMembershipRow>()
                val list = rows.map { row ->
                    val gName = row.groups?.name?.ifBlank { row.groups.username.orEmpty() } ?: row.groups?.username.orEmpty()
                    GroupMembership(
                        groupId = row.groupId,
                        username = row.groups?.username.orEmpty(),
                        name = gName.ifBlank { "Group" },
                        role = row.role ?: "member",
                        joinedAt = parseSupabaseTimestamp(row.joinedAt)
                    )
                }
                trySend(list)
                try {
                    val cachedList = list.map { m ->
                        CachedMembership(
                            groupId = m.groupId,
                            username = m.username,
                            name = m.name,
                            role = m.role,
                            joinedAtEpochMillis = m.joinedAt?.toDate()?.time
                        )
                    }
                    val payload = CachedMembershipsPayload(uid = myUid, memberships = cachedList)
                    val jsonStr = json.encodeToString(CachedMembershipsPayload.serializer(), payload)
                    context.getSharedPreferences("group_cache", Context.MODE_PRIVATE)
                        .edit { putString("memberships", jsonStr) }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to cache memberships: ${e.message}")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "observeMyGroupMemberships select failed: ${e.message}")
                val fallback = cachedMemberships(myUid)
                if (fallback.isNotEmpty()) {
                    trySend(fallback)
                }
            }
        }

        launch { queryAndEmit() }

        val channelName = "my-memberships-$myUid-${System.nanoTime()}"
        val channel = SupabaseProvider.client.channel(channelName)

        val changeFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "group_members"
            filter("user_id", FilterOperator.EQ, myUid)
        }

        val job = launch {
            launch {
                runLogged("Realtime subscribe") { channel.subscribe() }
                // Anything that changed while connecting was missed: read once more.
                queryAndEmit()
            }
            try {
                merge(changeFlow.map { }, localChanges, pollTicker())
                    .debounce(100L)
                    .collect { queryAndEmit() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Refresh loop stopped: ${e.message}")
            }
        }

        awaitClose {
            job.cancel()
            backgroundScope.launch {
                runLogged("Cleaning up channel $channelName") {
                    channel.unsubscribe()
                    SupabaseProvider.client.realtime.removeChannel(channel)
                }
            }
        }
    }

    /**
     * Reads cached memberships from SharedPreferences for [uid] immediately.
     */
    fun cachedMemberships(uid: String): List<GroupMembership> {
        if (uid.isBlank()) return emptyList()
        return try {
            val prefs = context.getSharedPreferences("group_cache", Context.MODE_PRIVATE)
            val jsonStr = prefs.getString("memberships", null) ?: return emptyList()
            val payload = json.decodeFromString(CachedMembershipsPayload.serializer(), jsonStr)
            if (payload.uid != uid) return emptyList()
            payload.memberships.map { c ->
                GroupMembership(
                    groupId = c.groupId,
                    username = c.username,
                    name = c.name,
                    role = c.role,
                    joinedAt = c.joinedAtEpochMillis?.let { Timestamp(Date(it)) }
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read cached memberships: ${e.message}")
            emptyList()
        }
    }

    fun clearCachedMemberships() {
        clearCache(context)
    }

    /**
     * Observes a specific group's main metadata document using Supabase.
     */
    @OptIn(FlowPreview::class)
    fun observeGroup(groupId: String): Flow<GroupDetail?> = callbackFlow {
        if (groupId.isBlank() || effectiveUid() == null) {
            trySend(null)
            close()
            return@callbackFlow
        }

        // Show the last known details at once, so the screen is not empty while offline.
        effectiveUid()?.let { uid -> offlineCache.detail(uid, groupId) }?.let { trySend(it) }

        suspend fun queryAndEmit() {
            try {
                val rows = SupabaseProvider.client.postgrest["groups"]
                    .select {
                        filter {
                            eq("id", groupId)
                        }
                    }.decodeList<GroupDetailRow>()
                val group = rows.firstOrNull()?.let { row ->
                    GroupDetail(
                        id = row.id,
                        username = row.username.orEmpty(),
                        name = row.name.orEmpty(),
                        ownerId = row.ownerId.orEmpty(),
                        joinCode = row.joinCode.orEmpty()
                    )
                }
                trySend(group)
                if (group != null) {
                    effectiveUid()?.let { uid -> offlineCache.saveDetail(uid, group) }
                } else {
                    offlineCache.forget(groupId)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "observeGroup select failed for $groupId: ${e.message}")
            }
        }

        launch { queryAndEmit() }

        val channelName = "group-$groupId-${System.nanoTime()}"
        val channel = SupabaseProvider.client.channel(channelName)

        val changeFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "groups"
            filter("id", FilterOperator.EQ, groupId)
        }

        val job = launch {
            launch {
                runLogged("Realtime subscribe") { channel.subscribe() }
                // Anything that changed while connecting was missed: read once more.
                queryAndEmit()
            }
            try {
                merge(changeFlow.map { }, localChanges, pollTicker())
                    .debounce(100L)
                    .collect { queryAndEmit() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Refresh loop stopped: ${e.message}")
            }
        }

        awaitClose {
            job.cancel()
            backgroundScope.launch {
                runLogged("Cleaning up channel $channelName") {
                    channel.unsubscribe()
                    SupabaseProvider.client.realtime.removeChannel(channel)
                }
            }
        }
    }

    /**
     * Observes the list of members for a group using Supabase.
     */
    @OptIn(FlowPreview::class)
    fun observeGroupMembers(groupId: String): Flow<List<GroupMember>> = callbackFlow {
        if (groupId.isBlank() || effectiveUid() == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        // Show the last known member list at once, so the screen is not empty while offline.
        effectiveUid()?.let { uid -> offlineCache.members(uid, groupId) }?.let { trySend(it) }

        suspend fun queryAndEmit() {
            try {
                val rows = SupabaseProvider.client.postgrest["group_members"]
                    .select {
                        filter {
                            eq("group_id", groupId)
                        }
                    }.decodeList<GroupMemberRow>()
                val members = rows.map { row ->
                    GroupMember(
                        uid = row.userId,
                        displayName = row.displayName?.ifBlank { "Student" } ?: "Student",
                        role = row.role ?: "member",
                        joinedAt = parseSupabaseTimestamp(row.joinedAt)
                    )
                }
                trySend(members)
                effectiveUid()?.let { uid -> offlineCache.saveMembers(uid, groupId, members) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "observeGroupMembers select failed for $groupId: ${e.message}")
            }
        }

        launch { queryAndEmit() }

        val channelName = "members-$groupId-${System.nanoTime()}"
        val channel = SupabaseProvider.client.channel(channelName)

        val changeFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "group_members"
            filter("group_id", FilterOperator.EQ, groupId)
        }

        val job = launch {
            launch {
                runLogged("Realtime subscribe") { channel.subscribe() }
                // Anything that changed while connecting was missed: read once more.
                queryAndEmit()
            }
            try {
                merge(changeFlow.map { }, localChanges, pollTicker())
                    .debounce(100L)
                    .collect { queryAndEmit() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Refresh loop stopped: ${e.message}")
            }
        }

        awaitClose {
            job.cancel()
            backgroundScope.launch {
                runLogged("Cleaning up channel $channelName") {
                    channel.unsubscribe()
                    SupabaseProvider.client.realtime.removeChannel(channel)
                }
            }
        }
    }

    /**
     * Observes tasks for a group using Supabase.
     */
    fun observeGroupTasks(groupId: String): Flow<List<GroupTask>> =
        combine(
            observeGroupTasksFromServer(groupId)
                // Saved copy first, so the list is not empty while offline. The server list replaces it.
                .onStart { savedSnapshot(groupId)?.let { emit(it.allTasks) } }
                .distinctUntilChanged(),
            pendingTasks
        ) { server, pending ->
            withPendingTasks(groupId, server, pending)
        }

    private fun observeGroupTasksFromServer(groupId: String): Flow<List<GroupTask>> =
        serverTaskFlow(groupId, "tasks", "observeGroupTasks") { effectiveUid() != null }

    /**
     * One shared reader for a group's tasks: reads once, retries a failed read after 2, 4 and 6 seconds,
     * then re-reads on every realtime change, local change, poll tick and return to the app.
     * [canStart] says whether a signed-in user is known; if not, an empty list is sent and the flow ends.
     * [channelPrefix] and [label] only name the realtime channel and the log lines.
     */
    @OptIn(FlowPreview::class)
    private fun serverTaskFlow(
        groupId: String,
        channelPrefix: String,
        label: String,
        canStart: () -> Boolean
    ): Flow<List<GroupTask>> = callbackFlow {
        if (groupId.isBlank() || !canStart()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        // Read from the realtime event and from retries at the same time, so the counter must be thread safe.
        val failedReads = java.util.concurrent.atomic.AtomicInteger(0)
        suspend fun queryAndEmit() {
            try {
                val rows = SupabaseProvider.client.postgrest["group_tasks"]
                    .select {
                        filter {
                            eq("group_id", groupId)
                        }
                    }.decodeList<GroupTaskRow>()
                trySend(rows.map { it.toGroupTask() })
                failedReads.set(0)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "$label select failed for $groupId: ${e.message}")
                // A failed read used to wait for the next 15 to 30 second tick. Try again soon instead.
                val failures = failedReads.incrementAndGet()
                if (failures <= 3) {
                    val waitMillis = 2_000L * failures
                    launch {
                        delay(waitMillis)
                        queryAndEmit()
                    }
                }
            }
        }

        launch { queryAndEmit() }

        val channelName = "$channelPrefix-$groupId-${System.nanoTime()}"
        val channel = SupabaseProvider.client.channel(channelName)

        val changeFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "group_tasks"
        }

        val job = launch {
            launch {
                // Try a few times: one failed attempt must not leave this screen on polling only.
                var attempt = 0
                while (attempt < 4) {
                    try {
                        channel.subscribe()
                        break
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        attempt++
                        Log.w(TAG, "Realtime subscribe failed (attempt $attempt): ${e.message}")
                        // No point waiting after the last attempt.
                        if (attempt < 4) delay(2_000L * attempt)
                    }
                }
                // Anything that changed while connecting was missed: read once more.
                queryAndEmit()
            }
            try {
                merge(changeFlow.map { }, localChanges, pollTicker())
                    .debounce(100L)
                    .collect { queryAndEmit() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Refresh loop stopped: ${e.message}")
            }
        }

        awaitClose {
            job.cancel()
            backgroundScope.launch {
                runLogged("Cleaning up channel $channelName") {
                    channel.unsubscribe()
                    SupabaseProvider.client.realtime.removeChannel(channel)
                }
            }
        }
    }

    /**
     * Observes courses for a group using Supabase.
     */
    @OptIn(FlowPreview::class)
    fun observeGroupCourses(groupId: String): Flow<List<GroupCourse>> = callbackFlow<List<GroupCourse>> {
        if (groupId.isBlank() || effectiveUid() == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        suspend fun queryAndEmit() {
            try {
                val rows = SupabaseProvider.client.postgrest["group_courses"]
                    .select {
                        filter {
                            eq("group_id", groupId)
                        }
                    }.decodeList<GroupCourseRow>()
                val sorted = rows.map { it.toGroupCourse() }.sortedBy { it.code.lowercase() }
                trySend(sorted)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "observeGroupCourses select failed for $groupId: ${e.message}")
            }
        }

        launch { queryAndEmit() }

        val channelName = "courses-$groupId-${System.nanoTime()}"
        val channel = SupabaseProvider.client.channel(channelName)

        val changeFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "group_courses"
        }

        val job = launch {
            launch {
                runLogged("Realtime subscribe") { channel.subscribe() }
                // Anything that changed while connecting was missed: read once more.
                queryAndEmit()
            }
            try {
                merge(changeFlow.map { }, localChanges, pollTicker())
                    .debounce(100L)
                    .collect { queryAndEmit() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Refresh loop stopped: ${e.message}")
            }
        }

        awaitClose {
            job.cancel()
            backgroundScope.launch {
                runLogged("Cleaning up channel $channelName") {
                    channel.unsubscribe()
                    SupabaseProvider.client.realtime.removeChannel(channel)
                }
            }
        }
    }.onStart {
        // Saved copy first, so the list is not empty while offline. The server list replaces it.
        savedSnapshot(groupId)?.let { emit(it.courses.sortedBy { course -> course.code.lowercase() }) }
    }

    private fun <T : Any> Flow<T>.startWithNull(): Flow<T?> = flow {
        emit(null)
        collect { emit(it) }
    }

    /**
     * Like [observeGroupTasks], for app-level tracking using Supabase.
     */
    private fun observeGroupTasksForApp(uid: String, groupId: String): Flow<List<GroupTask>> =
        combine(observeGroupTasksForAppFromServer(uid, groupId).distinctUntilChanged(), pendingTasks) { server, pending ->
            withPendingTasks(groupId, server, pending)
        }

    private fun observeGroupTasksForAppFromServer(uid: String, groupId: String): Flow<List<GroupTask>> =
        serverTaskFlow(groupId, "app-tasks", "observeGroupTasksForApp") {
            (currentSupabaseUid() ?: uid.takeIf { it.isNotBlank() } ?: com.example.util.AuthStorage.getLastUid(context)) != null
        }

    private fun observeGroupSnapshot(uid: String, m: GroupMembership): Flow<GroupSnapshot?> {
        val myUid = currentSupabaseUid() ?: uid
        return combine(
            observeGroupTasksForApp(myUid, m.groupId).startWithNull(),
            observeGroupDoneTasks(myUid, m.groupId).startWithNull(),
            observeGroupCourses(m.groupId).startWithNull()
        ) { tasks, done, courses ->
            if (tasks == null || done == null) null
            else GroupSnapshot(
                groupId = m.groupId,
                groupName = m.name.ifBlank { m.username }.ifBlank { "Group" },
                tasks = tasks.filter { it.isForUser(myUid) },
                allTasks = tasks,
                done = done,
                courses = courses.orEmpty()
            )
        }
    }

    /**
     * Live view of every group the user is in: tasks and personal done marks, all groups at once.
     * Runs independently of which screen is open.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeGroupsState(uid: String): Flow<GroupsState> {
        val myUid = currentSupabaseUid() ?: uid
        return observeMyGroupMemberships(myUid).distinctUntilChanged().flatMapLatest { memberships ->
            val ids = memberships.map { it.groupId }.toSet()
            if (memberships.isEmpty()) {
                flowOf(GroupsState(ids, emptyList()))
            } else {
                combine(memberships.map { observeGroupSnapshot(myUid, it) }) { all ->
                    GroupsState(ids, all.filterNotNull())
                }
            }
        }
    }

    suspend fun getGroupTasksOnce(groupId: String): Result<List<GroupTask>> {
        if (groupId.isBlank()) {
            return Result.success(emptyList())
        }
        return try {
            val rows = SupabaseProvider.client.postgrest["group_tasks"]
                .select {
                    filter {
                        eq("group_id", groupId)
                    }
                }.decodeList<GroupTaskRow>()
            Result.success(rows.map { it.toGroupTask() })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "getGroupTasksOnce failed for $groupId: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun getDoneTaskIdsOnce(uid: String, groupId: String): Set<String> {
        val myUid = currentSupabaseUid() ?: return emptySet()
        if (groupId.isBlank()) return emptySet()
        return try {
            val rows = SupabaseProvider.client.postgrest["group_done"]
                .select(Columns.raw("task_id")) {
                    filter {
                        eq("user_id", myUid)
                        eq("group_id", groupId)
                    }
                }.decodeList<GroupDoneRow>()
            rows.map { it.taskId }.toSet()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "getDoneTaskIdsOnce failed for $groupId: ${e.message}")
            emptySet()
        }
    }

    /**
     * One-shot version of [observeGroupsState] for the background worker. Returns null when the
     * group list itself could not be read, so the caller leaves existing alarms alone. A group
     * whose data cannot be read for any reason other than "not allowed" is left out of
     * [GroupsState.loaded], so its alarms are kept too.
     */
    suspend fun fetchGroupsStateOnce(uid: String): GroupsState? {
        runLogged("Waiting for sign-in to initialize") { SupabaseProvider.client.auth.awaitInitialization() }
        val myUid = currentSupabaseUid() ?: return null
        return try {
            withTimeout(TIMEOUT_MILLIS * 2) {
                val memberships = try {
                    SupabaseProvider.client.postgrest["group_members"]
                        .select(Columns.raw("group_id, role, joined_at, groups(username, name)")) {
                            filter {
                                eq("user_id", myUid)
                            }
                        }.decodeList<GroupMembershipRow>()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "fetchGroupsStateOnce memberships select failed: ${e.message}")
                    return@withTimeout null
                }

                val ids = HashSet<String>()
                val loaded = ArrayList<GroupSnapshot>()
                for (m in memberships) {
                    val gid = m.groupId
                    ids.add(gid)
                    val name = (m.groups?.name ?: m.groups?.username ?: "").ifBlank { "Group" }
                    val tasksResult = getGroupTasksOnce(gid)
                    val failure = tasksResult.exceptionOrNull()
                    if (failure == null) {
                        val allTasks = tasksResult.getOrThrow()
                        loaded.add(
                            GroupSnapshot(
                                groupId = gid,
                                groupName = name,
                                tasks = allTasks.filter { it.isForUser(myUid) },
                                done = getDoneTaskIdsOnce(myUid, gid),
                                allTasks = allTasks
                            )
                        )
                    }
                }
                GroupsState(ids, loaded)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Log.w(TAG, "fetchGroupsStateOnce timed out")
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "fetchGroupsStateOnce failed: ${e.message}")
            null
        }
    }

    /**
     * Observes personal done marks for tasks in this group using Supabase.
     */
    fun observeGroupDoneTasks(uid: String, groupId: String): Flow<Set<String>> =
        combine(
            observeGroupDoneTasksFromServer(uid, groupId)
                .onStart { savedSnapshot(groupId)?.let { emit(it.done) } },
            pendingDone
        ) { server, pending ->
            val now = System.currentTimeMillis()
            val active = pending.filter { (_, pair) -> now - pair.second < PENDING_DONE_MAX_AGE_MILLIS }
            var result = server
            for ((taskId, pair) in active) {
                val wantDone = pair.first
                result = if (wantDone) result + taskId else result - taskId
            }
            result
        }.distinctUntilChanged()

    @OptIn(FlowPreview::class)
    private fun observeGroupDoneTasksFromServer(uid: String, groupId: String): Flow<Set<String>> = callbackFlow {
        val myUid = currentSupabaseUid()
        if (groupId.isBlank() || myUid == null) {
            trySend(emptySet())
            close()
            return@callbackFlow
        }

        var retried = false
        suspend fun queryAndEmit() {
            try {
                val rows = SupabaseProvider.client.postgrest["group_done"]
                    .select(Columns.raw("task_id")) {
                        filter {
                            eq("user_id", myUid)
                            eq("group_id", groupId)
                        }
                    }.decodeList<GroupDoneRow>()
                val serverSet = rows.map { it.taskId }.toSet()
                trySend(serverSet)
                val now = System.currentTimeMillis()
                pendingDone.update { p -> p.filter { (_, pair) -> now - pair.second < PENDING_DONE_MAX_AGE_MILLIS } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "observeGroupDoneTasks select failed for $groupId: ${e.message}")
                if (!retried) {
                    retried = true
                    launch {
                        delay(3000L)
                        queryAndEmit()
                    }
                }
            }
        }

        launch { queryAndEmit() }

        val channelName = "done-$groupId-$myUid-${System.nanoTime()}"
        val channel = SupabaseProvider.client.channel(channelName)

        val changeFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "group_done"
        }

        val job = launch {
            launch {
                runLogged("Realtime subscribe") { channel.subscribe() }
                // Anything that changed while connecting was missed: read once more.
                queryAndEmit()
            }
            try {
                merge(changeFlow.map { }, localChanges, pollTicker())
                    .debounce(100L)
                    .collect { queryAndEmit() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Refresh loop stopped: ${e.message}")
            }
        }

        awaitClose {
            job.cancel()
            backgroundScope.launch {
                runLogged("Cleaning up channel $channelName") {
                    channel.unsubscribe()
                    SupabaseProvider.client.realtime.removeChannel(channel)
                }
            }
        }
    }

    // Done ticks the server has not accepted yet (made with no internet). Key: "userId|groupId|taskId".
    private fun pendingDonePrefs() = context.getSharedPreferences("group_pending_done", Context.MODE_PRIVATE)

    /** Sends one done tick or untick to Supabase. True when the server accepted it. */
    private suspend fun pushDone(myUid: String, groupId: String, taskId: String, isDone: Boolean): Boolean {
        return try {
            // When the app was started from nothing (for example by "Mark as Done" on a notification
            // that waited for hours), the saved sign-in is not read yet. Without it the server sees
            // no user and refuses the tick, so wait for it first. Returns at once when already read.
            awaitSavedSession()
            if (isDone) {
                SupabaseProvider.client.postgrest["group_done"].upsert(
                    GroupDoneRow(userId = myUid, groupId = groupId, taskId = taskId)
                ) {
                    onConflict = "user_id,task_id"
                }
            } else {
                SupabaseProvider.client.postgrest["group_done"].delete {
                    filter {
                        eq("user_id", myUid)
                        eq("task_id", taskId)
                    }
                }
            }
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "pushDone failed (will retry when online): ${e.message}")
            false
        }
    }

    /** Forgets a pending tick, but only if nobody changed it again in the meantime. */
    private fun clearPendingIfUnchanged(key: String, wanted: Boolean) {
        val prefs = pendingDonePrefs()
        if (prefs.contains(key) && prefs.getBoolean(key, !wanted) == wanted) {
            prefs.edit { remove(key) }
        }
    }

    /** Sends the done ticks that could not be sent earlier. Call it when the internet is back. */
    suspend fun flushPendingDone() {
        val prefs = pendingDonePrefs()
        for ((key, value) in prefs.all.toMap()) {
            val wanted = value as? Boolean ?: continue
            val parts = key.split("|")
            if (parts.size != 3) continue
            if (pushDone(parts[0], parts[1], parts[2], wanted)) {
                clearPendingIfUnchanged(key, wanted)
            }
        }
        localChanges.tryEmit(Unit)
    }

    /** Signed out: unsent ticks of that account are dropped. */
    fun clearPendingDone() {
        pendingDonePrefs().edit { clear() }
    }

    /**
     * Set personal task done status. The tick shows at once (it is saved on the phone first), then
     * it is sent to Supabase. With no internet it is kept and sent later by [flushPendingDone].
     */
    fun setTaskDone(uid: String, groupId: String, taskId: String, isDone: Boolean) {
        val myUid = currentSupabaseUid() ?: uid.takeIf { it.isNotBlank() } ?: com.example.util.AuthStorage.getLastUid(context)
        if (myUid.isNullOrBlank() || groupId.isBlank() || taskId.isBlank()) return
        // Tick (or untick) on screen at once; the server catches up a moment later.
        pendingDone.update { it + (taskId to (isDone to System.currentTimeMillis())) }

        val pendingKey = "$myUid|$groupId|$taskId"
        pendingDonePrefs().edit { putBoolean(pendingKey, isDone) }

        backgroundScope.launch {
            // 1) Save on the phone first, so the tick shows and survives a restart, also offline.
            try {
                GroupCacheRepository(context).updateDone(myUid, groupId, taskId, isDone)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update done in local cache: ${e.message}")
            }
            // 2) Send to the server. A task still being saved is not there yet, so wait for it first.
            //    If sending fails, the tick stays in the pending list.
            pendingInserts.awaitSave(taskId)
            if (pushDone(myUid, groupId, taskId, isDone)) {
                clearPendingIfUnchanged(pendingKey, isDone)
                localChanges.tryEmit(Unit)
            }
        }
    }
    /**
     * Creates a new group via Supabase.
     * Returns Result containing Pair(groupId, joinCode) on success.
     */
    suspend fun createGroup(
        name: String,
        username: String,
        uid: String,
        rawDisplayName: String
    ): Result<Pair<String, String>> {
        val cleanName = name.trim().take(60)
        val cleanUsername = username.trim().lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
        val displayName = rawDisplayName.trim().take(60).ifEmpty { "Student" }

        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException(ERROR_GROUP_NAME_BLANK))
        }
        if (cleanUsername.length !in 3..30) {
            return Result.failure(IllegalArgumentException(ERROR_USERNAME_LENGTH))
        }

        val currentUid = currentSupabaseUid()
            ?: return Result.failure(Exception(ERROR_NOT_SIGNED_IN))

        return try {
            withTimeout(TIMEOUT_MILLIS) {
                val params = buildJsonObject {
                    put("p_username", cleanUsername)
                    put("p_name", cleanName)
                    put("p_display_name", displayName)
                }
                val res = SupabaseProvider.client.postgrest.rpc("create_group", params)
                val pair = try {
                    val rows = res.decodeList<CreateGroupResult>()
                    val first = rows.firstOrNull() ?: throw IllegalStateException("Empty result from create_group")
                    Pair(first.groupId, first.joinCode)
                } catch (e: Exception) {
                    val single = res.decodeSingle<CreateGroupResult>()
                    Pair(single.groupId, single.joinCode)
                }
                Result.success(pair)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(Exception(ERROR_SERVER_UNREACHABLE))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            // The database refuses a 9th owned group; the view model turns this code into a readable message.
            if (msg.contains("group_limit_reached", ignoreCase = true)) {
                return Result.failure(Exception(ERROR_GROUP_LIMIT))
            }
            val friendly = if (msg.contains("username_taken", ignoreCase = true) || msg.contains("taken", ignoreCase = true)) {
                ERROR_USERNAME_TAKEN
            } else {
                ERROR_USERNAME_MAYBE_TAKEN
            }
            Result.failure(Exception(friendly))
        }
    }

    /**
     * Joins an existing group using username and join code via Supabase.
     * Returns Result with groupId on success.
     */
    suspend fun joinGroup(
        username: String,
        joinCode: String,
        uid: String,
        rawDisplayName: String
    ): Result<String> {
        val cleanUsername = username.trim().lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
        val cleanCode = joinCode.trim().uppercase()
        val displayName = rawDisplayName.trim().take(60).ifEmpty { "Student" }

        if (cleanUsername.isBlank() || cleanCode.isBlank()) {
            return Result.failure(IllegalArgumentException(ERROR_JOIN_FIELDS_REQUIRED))
        }

        val currentUid = currentSupabaseUid()
            ?: return Result.failure(Exception(ERROR_NOT_SIGNED_IN))

        return try {
            withTimeout(TIMEOUT_MILLIS) {
                val params = buildJsonObject {
                    put("p_username", cleanUsername)
                    put("p_join_code", cleanCode)
                    put("p_display_name", displayName)
                }
                val res = SupabaseProvider.client.postgrest.rpc("join_group", params)
                val groupId = try {
                    res.decodeAs<String>()
                } catch (_: Exception) {
                    res.data.trim().trim('"')
                }
                Result.success(groupId)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(Exception(ERROR_SERVER_UNREACHABLE))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            val friendly = if (msg.contains("invalid_group_or_code", ignoreCase = true) ||
                msg.contains("wrong join code", ignoreCase = true)
            ) {
                ERROR_WRONG_JOIN_CODE
            } else if (msg.contains("already in this group", ignoreCase = true) ||
                msg.contains("already_a_member", ignoreCase = true)
            ) {
                ERROR_ALREADY_MEMBER
            } else if (msg.contains("No group with that username", ignoreCase = true)) {
                ERROR_NO_SUCH_GROUP
            } else {
                ERROR_WRONG_JOIN_CODE
            }
            Result.failure(Exception(friendly))
        }
    }

    /**
     * Check if a membership is stale. With Supabase there is no separate bookmark list,
     * so this returns false.
     */
    suspend fun checkAndCleanStaleMembership(uid: String, groupId: String): Boolean {
        return false
    }

    /**
     * Leave a group (for regular members).
     */
    suspend fun leaveGroup(groupId: String, uid: String): Result<Unit> {
        val myUid = currentSupabaseUid() ?: return Result.failure(Exception("Not signed in"))
        if (groupId.isBlank()) return Result.failure(IllegalArgumentException("Invalid groupId"))
        return try {
            withTimeout(TIMEOUT_MILLIS) {
                SupabaseProvider.client.postgrest["group_members"].delete {
                    filter {
                        eq("group_id", groupId)
                        eq("user_id", myUid)
                    }
                }
            }
            localChanges.tryEmit(Unit)
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Delete a group (owner only) from Supabase.
     */
    suspend fun deleteGroup(groupId: String, username: String, uid: String): Result<Unit> {
        if (groupId.isBlank()) return Result.failure(IllegalArgumentException("Invalid groupId"))
        val currentUid = currentSupabaseUid() ?: return Result.failure(Exception("Not signed in"))
        return try {
            withTimeout(TIMEOUT_MILLIS) {
                SupabaseProvider.client.postgrest["groups"].delete {
                    filter {
                        eq("id", groupId)
                    }
                }
            }
            localChanges.tryEmit(Unit)
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Edit group name and username (owner only).
     */
    suspend fun updateGroupProfile(groupId: String, name: String, username: String): Result<Unit> {
        val cleanName = name.trim().take(60)
        val cleanUsername = username.trim().lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException(ERROR_GROUP_NAME_BLANK))
        if (cleanUsername.length !in 3..30) return Result.failure(IllegalArgumentException(ERROR_USERNAME_LENGTH))
        val currentUid = currentSupabaseUid() ?: return Result.failure(Exception(ERROR_NOT_SIGNED_IN))

        return try {
            withTimeout(TIMEOUT_MILLIS) {
                try {
                    val params = buildJsonObject {
                        put("p_group_id", groupId)
                        put("p_name", cleanName)
                        put("p_username", cleanUsername)
                    }
                    SupabaseProvider.client.postgrest.rpc("update_group_profile", params)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (rpcEx: Exception) {
                    val msg = rpcEx.message.orEmpty()
                    if (msg.contains("username_taken", ignoreCase = true) || msg.contains("duplicate key", ignoreCase = true)) {
                        throw Exception(ERROR_USERNAME_TAKEN)
                    }
                    SupabaseProvider.client.postgrest["groups"].update(
                        UpdateGroupProfilePayload(name = cleanName, username = cleanUsername)
                    ) {
                        filter {
                            eq("id", groupId)
                            eq("owner_id", currentUid)
                        }
                    }
                }
            }
            localChanges.tryEmit(Unit)
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(Exception(e.message ?: "Failed to update group"))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            val friendly = if (msg.contains("username_taken", ignoreCase = true) || msg.contains("23505")) {
                ERROR_USERNAME_TAKEN
            } else {
                e.message ?: "Failed to update group"
            }
            Result.failure(Exception(friendly))
        }
    }

    /**
     * Regenerates a new 8-character join code (owner only).
     */
    suspend fun regenerateGroupCode(groupId: String): Result<String> {
        val currentUid = currentSupabaseUid() ?: return Result.failure(Exception("Not signed in"))
        return try {
            val newCode = withTimeout(TIMEOUT_MILLIS) {
                try {
                    val params = buildJsonObject { put("p_group_id", groupId) }
                    val res = SupabaseProvider.client.postgrest.rpc("regenerate_group_code", params)
                    res.decodeAs<String>()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (rpcEx: Exception) {
                    val code = generateJoinCode()
                    SupabaseProvider.client.postgrest["groups"].update(
                        UpdateGroupCodePayload(joinCode = code)
                    ) {
                        filter {
                            eq("id", groupId)
                            eq("owner_id", currentUid)
                        }
                    }
                    code
                }
            }
            localChanges.tryEmit(Unit)
            Result.success(newCode)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Create group task in Supabase (non-blocking).
     */
    fun createTask(
        groupId: String,
        title: String,
        description: String?,
        courseLabel: String?,
        dueDateEpochMillis: Long,
        dueTimeHour: Int,
        dueTimeMinute: Int,
        priority: String,
        reminderOptions: String,
        assignedTo: List<String>,
        uid: String,
        rawDisplayName: String,
        onFailure: (Exception) -> Unit
    ) {
        val myUid = currentSupabaseUid()
        if (myUid == null) {
            onFailure(Exception("Not signed in"))
            return
        }

        val cleanTitle = title.trim().take(200)
        val cleanDesc = description?.trim()?.take(2000)?.ifBlank { null }
        val cleanCourse = courseLabel?.trim()?.take(60)?.ifBlank { null }
        val cleanName = rawDisplayName.trim().take(60).ifEmpty { "Student" }
        val cleanAssigned = assignedTo.distinct().take(200)
        val cleanReminders = reminderOptions.trim().ifBlank { null }

        // The id is made here, not by the server, so the task has its real id from the first moment.
        val newTaskId = java.util.UUID.randomUUID().toString()
        val payload = CreateGroupTaskPayload(
            id = newTaskId,
            groupId = groupId,
            title = cleanTitle,
            description = cleanDesc,
            courseLabel = cleanCourse,
            dueDateEpochMillis = dueDateEpochMillis,
            dueTimeHour = dueTimeHour,
            dueTimeMinute = dueTimeMinute,
            priority = priority,
            reminderOptions = cleanReminders,
            assignedTo = cleanAssigned,
            createdBy = myUid,
            createdByName = cleanName
        )

        // Show the task on screen at once; the server confirms it a moment later.
        val localTask = GroupTask(
            id = newTaskId,
            groupId = groupId,
            title = cleanTitle,
            description = cleanDesc,
            courseLabel = cleanCourse,
            dueDateEpochMillis = dueDateEpochMillis,
            dueTimeHour = dueTimeHour,
            dueTimeMinute = dueTimeMinute,
            priority = priority,
            createdBy = myUid,
            createdByName = cleanName,
            createdAt = Timestamp(Date()),
            updatedAt = Timestamp(Date()),
            reminderOptions = cleanReminders,
            assignedTo = cleanAssigned
        )
        pendingTasks.update { list ->
            list.filter { System.currentTimeMillis() - (it.createdAt?.toDate()?.time ?: 0L) < PENDING_MAX_AGE_MILLIS } + localTask
        }

        val insertJob = backgroundScope.launch {
            try {
                SupabaseProvider.client.postgrest["group_tasks"].insert(payload)
                localChanges.tryEmit(Unit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "createTask failed: ${e.message}", e)
                pendingTasks.update { list -> list.filter { it.id != localTask.id } }
                onFailure(e)
            }
        }
        // Remember the save, so a delete tapped before it finishes can wait for it.
        pendingInserts.track(localTask.id, insertJob)
    }

    /**
     * Edit group task in Supabase (non-blocking).
     */
    fun updateTask(
        groupId: String,
        taskId: String,
        title: String,
        description: String?,
        courseLabel: String?,
        dueDateEpochMillis: Long,
        dueTimeHour: Int,
        dueTimeMinute: Int,
        priority: String,
        reminderOptions: String,
        assignedTo: List<String>,
        onFailure: (Exception) -> Unit
    ) {
        val myUid = currentSupabaseUid()
        if (myUid == null) {
            onFailure(Exception("Not signed in"))
            return
        }

        val cleanTitle = title.trim().take(200)
        val cleanDesc = description?.trim()?.take(2000)?.ifBlank { null }
        val cleanCourse = courseLabel?.trim()?.take(60)?.ifBlank { null }
        val cleanAssigned = assignedTo.distinct().take(200)
        val cleanReminders = reminderOptions.trim().ifBlank { null }

        // So this phone does not announce the user's own edit back to them.
        GroupTaskProcessor.rememberOwnEdit(
            context,
            groupId,
            taskId,
            computeDeadlineMillis(dueDateEpochMillis, dueTimeHour, dueTimeMinute),
            cleanTitle
        )

        val payload = UpdateGroupTaskPayload(
            title = cleanTitle,
            description = cleanDesc,
            courseLabel = cleanCourse,
            dueDateEpochMillis = dueDateEpochMillis,
            dueTimeHour = dueTimeHour,
            dueTimeMinute = dueTimeMinute,
            priority = priority,
            reminderOptions = cleanReminders,
            assignedTo = cleanAssigned
        )

        backgroundScope.launch {
            try {
                // A task that is still being saved is not on the server yet: wait for it first.
                pendingInserts.awaitSave(taskId)
                SupabaseProvider.client.postgrest["group_tasks"].update(payload) {
                    filter {
                        eq("id", taskId)
                        eq("group_id", groupId)
                    }
                }
                localChanges.tryEmit(Unit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "updateTask failed: ${e.message}", e)
                GroupTaskProcessor.forgetOwnTask(context, groupId, taskId)
                onFailure(e)
            }
        }
    }

    /**
     * Delete a task from Supabase (non-blocking).
     */
    fun deleteTask(groupId: String, taskId: String, onFailure: (Exception) -> Unit) {
        GroupTaskProcessor.forgetOwnTask(context, groupId, taskId)
        val myUid = currentSupabaseUid()
        if (myUid == null) {
            onFailure(Exception("Not signed in"))
            return
        }
        // Take it off the screen at once, even if its save has not finished.
        pendingTasks.update { list -> list.filter { it.id != taskId } }
        backgroundScope.launch {
            try {
                // If the task is still being saved, wait for that to finish first. Otherwise this
                // delete finds nothing on the server and the task shows up again once the save
                // lands, so it had to be deleted twice.
                pendingInserts.awaitSave(taskId)
                SupabaseProvider.client.postgrest["group_tasks"].delete {
                    filter {
                        eq("id", taskId)
                        eq("group_id", groupId)
                    }
                }
                localChanges.tryEmit(Unit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "deleteTask failed: ${e.message}", e)
                onFailure(e)
            }
        }
    }
    
    /**
     * Change a member's role between "member" and "admin" in Supabase.
     */
    suspend fun setMemberRole(groupId: String, memberUid: String, newRole: String): Result<Unit> {
        if (newRole != "admin" && newRole != "member") {
            return Result.failure(IllegalArgumentException("Invalid role"))
        }
        if (groupId.isBlank() || memberUid.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid groupId or memberUid"))
        }
        return try {
            withTimeout(TIMEOUT_MILLIS) {
                SupabaseProvider.client.postgrest["group_members"].update(
                    UpdateRolePayload(role = newRole)
                ) {
                    filter {
                        eq("group_id", groupId)
                        eq("user_id", memberUid)
                    }
                }
            }
            localChanges.tryEmit(Unit)
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Transfer group ownership to another member.
     */
    suspend fun transferOwnership(groupId: String, newOwnerUid: String): Result<Unit> {
        val currentUid = currentSupabaseUid() ?: return Result.failure(Exception("Not signed in"))
        if (groupId.isBlank() || newOwnerUid.isBlank() || newOwnerUid == currentUid) {
            return Result.failure(IllegalArgumentException("Invalid parameters for ownership transfer"))
        }

        return try {
            withTimeout(TIMEOUT_MILLIS) {
                    val params = buildJsonObject {
                        put("p_group_id", groupId)
                        put("p_new_owner_id", newOwnerUid)
                    }
                    SupabaseProvider.client.postgrest.rpc("transfer_group_ownership", params)
            }
            localChanges.tryEmit(Unit)
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Remove a member from the group in Supabase.
     */
    suspend fun removeMember(groupId: String, memberUid: String): Result<Unit> {
        if (groupId.isBlank() || memberUid.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid groupId or memberUid"))
        }
        return try {
            withTimeout(TIMEOUT_MILLIS) {
                SupabaseProvider.client.postgrest["group_members"].delete {
                    filter {
                        eq("group_id", groupId)
                        eq("user_id", memberUid)
                    }
                }
            }
            localChanges.tryEmit(Unit)
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Create a group course in Supabase (non-blocking).
     */
    fun createGroupCourse(
        groupId: String,
        code: String,
        name: String,
        instructor: String,
        colorHex: String,
        uid: String,
        onFailure: (Exception) -> Unit = {}
    ) {
        val myUid = currentSupabaseUid()
        if (myUid == null) {
            onFailure(Exception("Not signed in"))
            return
        }
        val payload = CreateGroupCoursePayload(
            groupId = groupId,
            code = code.trim().take(30).uppercase(),
            name = name.trim().take(100),
            instructor = instructor.trim().take(60),
            colorHex = colorHex.ifBlank { "#4F46E5" },
            createdBy = myUid
        )
        backgroundScope.launch {
            try {
                SupabaseProvider.client.postgrest["group_courses"].insert(payload)
                localChanges.tryEmit(Unit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Create group course failed: ${e.message}", e)
                val msg = e.message.orEmpty().lowercase()
                val isDuplicate = msg.contains("duplicate key") || msg.contains("23505") || msg.contains("unique")
                val err = if (isDuplicate) Exception("This group already has a course with that code.") else e
                onFailure(err)
            }
        }
    }

    /**
     * Update a group course in Supabase (non-blocking).
     */
    fun updateGroupCourse(
        groupId: String,
        courseId: String,
        code: String,
        name: String,
        instructor: String,
        colorHex: String,
        onFailure: (Exception) -> Unit = {}
    ) {
        val myUid = currentSupabaseUid()
        if (myUid == null) {
            onFailure(Exception("Not signed in"))
            return
        }
        val payload = UpdateGroupCoursePayload(
            code = code.trim().take(30).uppercase(),
            name = name.trim().take(100),
            instructor = instructor.trim().take(60),
            colorHex = colorHex.ifBlank { "#4F46E5" }
        )
        backgroundScope.launch {
            try {
                SupabaseProvider.client.postgrest["group_courses"].update(payload) {
                    filter {
                        eq("id", courseId)
                        eq("group_id", groupId)
                    }
                }
                localChanges.tryEmit(Unit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Update group course failed: ${e.message}", e)
                val msg = e.message.orEmpty().lowercase()
                val isDuplicate = msg.contains("duplicate key") || msg.contains("23505") || msg.contains("unique")
                val err = if (isDuplicate) Exception("This group already has a course with that code.") else e
                onFailure(err)
            }
        }
    }

    /**
     * Delete a group course in Supabase (non-blocking).
     */
    fun deleteGroupCourse(
        groupId: String,
        courseId: String,
        onFailure: (Exception) -> Unit = {}
    ) {
        val myUid = currentSupabaseUid()
        if (myUid == null) {
            onFailure(Exception("Not signed in"))
            return
        }
        backgroundScope.launch {
            try {
                SupabaseProvider.client.postgrest["group_courses"].delete {
                    filter {
                        eq("id", courseId)
                        eq("group_id", groupId)
                    }
                }
                localChanges.tryEmit(Unit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Delete group course failed: ${e.message}", e)
                onFailure(e)
            }
        }
    }
}
