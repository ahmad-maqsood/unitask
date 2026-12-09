package com.example.ui.screens

import android.app.Application
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.groups.GroupCourse
import com.example.data.groups.GroupDetail
import com.example.data.groups.GroupMember
import com.example.data.groups.GroupMembership
import com.example.data.groups.GroupRepository
import com.example.Repositories
import com.example.data.groups.GroupTask
import com.example.reminder.GroupReminderScheduler
import com.example.util.AppUser
import com.example.util.AuthStorage
import com.example.util.SupabaseProvider
import com.example.util.currentAppUser
import com.example.util.NotSignedInReason
import com.example.util.SessionUserUpdate
import com.example.util.userWhenNotSignedIn
import com.example.util.toAppUser
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class GroupsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = Repositories.group(application)
    private val _currentUser = MutableStateFlow<AppUser?>(
        currentAppUser() ?: AuthStorage.getLastUid(application)?.let { AppUser(uid = it, email = null, displayName = null) }
    )
    val currentUser: StateFlow<AppUser?> = _currentUser.asStateFlow()

    val sessionReady: StateFlow<Boolean> = SupabaseProvider.client.auth.sessionStatus
        .map { it !is SessionStatus.Initializing }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _selectedGroupId = MutableStateFlow<String?>(null)
    val selectedGroupId: StateFlow<String?> = _selectedGroupId.asStateFlow()

    private val _isCreateDialogOpen = MutableStateFlow(false)
    val isCreateDialogOpen: StateFlow<Boolean> = _isCreateDialogOpen.asStateFlow()

    private val _isJoinDialogOpen = MutableStateFlow(false)
    val isJoinDialogOpen: StateFlow<Boolean> = _isJoinDialogOpen.asStateFlow()
    private val _prefilledJoinInvite = MutableStateFlow<Pair<String, String>?>(null)
    val prefilledJoinInvite: StateFlow<Pair<String, String>?> = _prefilledJoinInvite.asStateFlow()

    private val _isAddEditTaskDialogOpen = MutableStateFlow(false)
    val isAddEditTaskDialogOpen: StateFlow<Boolean> = _isAddEditTaskDialogOpen.asStateFlow()

    private val _taskToEdit = MutableStateFlow<GroupTask?>(null)
    val taskToEdit: StateFlow<GroupTask?> = _taskToEdit.asStateFlow()

    private val _isAddEditCourseDialogOpen = MutableStateFlow(false)
    val isAddEditCourseDialogOpen: StateFlow<Boolean> = _isAddEditCourseDialogOpen.asStateFlow()

    private val _courseToEdit = MutableStateFlow<GroupCourse?>(null)
    val courseToEdit: StateFlow<GroupCourse?> = _courseToEdit.asStateFlow()

    private val _courseSaveError = MutableStateFlow<String?>(null)
    val courseSaveError: StateFlow<String?> = _courseSaveError.asStateFlow()

    fun clearCourseSaveError() {
        _courseSaveError.value = null
    }

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    /** False while the phone has no working internet. Groups then show the last saved data. */
    val isOnline: StateFlow<Boolean> = repository.observeIsOnline()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val offlineMessage: String get() = str(R.string.group_vm_offline_try_again)

    /**
     * Group changes (add, edit, delete, roles, join codes) must reach the server, so they cannot run offline.
     * Returns true when it is fine to go on. Otherwise it tells the person why nothing happened.
     */
    private fun requireOnline(): Boolean {
        if (isOnline.value) return true
        _snackbarMessage.tryEmit(offlineMessage)
        return false
    }

    /**
     * The text for a failure from create, join or edit group. The repository sends short codes
     * (GroupRepository.ERROR_*); anything else, such as a raw server message, is shown as it came.
     */
    private fun groupErrorText(error: Throwable, @StringRes fallback: Int): String = when (error.message) {
        GroupRepository.ERROR_GROUP_LIMIT -> str(R.string.groups_error_group_limit, GroupRepository.MAX_GROUPS_PER_OWNER)
        GroupRepository.ERROR_NOT_SIGNED_IN -> str(R.string.group_error_not_signed_in)
        GroupRepository.ERROR_SERVER_UNREACHABLE -> str(R.string.group_error_server_unreachable)
        GroupRepository.ERROR_GROUP_NAME_BLANK -> str(R.string.group_error_name_blank)
        GroupRepository.ERROR_USERNAME_LENGTH -> str(R.string.group_error_username_length)
        GroupRepository.ERROR_USERNAME_TAKEN -> str(R.string.group_error_username_taken)
        GroupRepository.ERROR_USERNAME_MAYBE_TAKEN -> str(R.string.group_error_username_maybe_taken)
        GroupRepository.ERROR_JOIN_FIELDS_REQUIRED -> str(R.string.group_error_join_fields_required)
        GroupRepository.ERROR_WRONG_JOIN_CODE -> str(R.string.group_error_wrong_join_code)
        GroupRepository.ERROR_ALREADY_MEMBER -> str(R.string.group_error_already_member)
        GroupRepository.ERROR_NO_SUCH_GROUP -> str(R.string.group_error_no_such_group)
        else -> error.message ?: str(fallback)
    }

    /** Text from strings.xml, so every message can be translated. */
    private fun str(@StringRes id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    /**
     * A short, readable message for a failed group action, such as "Could not create the task.
     * Check your internet connection and try again." The technical reason (server codes,
     * exception text) goes to the log, so the screen never shows it.
     */
    private fun failureText(@StringRes action: Int, e: Throwable): String {
        Log.w(TAG, "${str(action)} (${e::class.java.simpleName}): ${e.message}", e)
        val reason = e.message.orEmpty()
        val hint = when {
            e is IOException || e is TimeoutCancellationException ||
                reason.contains("Unable to resolve host", ignoreCase = true) ||
                reason.contains("timeout", ignoreCase = true) -> R.string.groups_error_hint_network
            reason.contains("permission", ignoreCase = true) ||
                reason.contains("row-level security", ignoreCase = true) ||
                reason.contains("42501") -> R.string.groups_error_hint_permission
            else -> R.string.groups_error_hint_try_again
        }
        return str(R.string.groups_error_format, str(action), str(hint))
    }

    private val _isActionLoading = MutableStateFlow(false)
    val isActionLoading: StateFlow<Boolean> = _isActionLoading.asStateFlow()

    init {
        viewModelScope.launch {
            SupabaseProvider.client.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> {
                        val user = status.session.user
                        if (user != null) {
                            AuthStorage.setLastUid(application, user.id)
                            _currentUser.value = user.toAppUser()
                        }
                    }
                    is SessionStatus.NotAuthenticated,
                    is SessionStatus.RefreshFailure,
                    is SessionStatus.Initializing -> {
                        val reason = when (status) {
                            is SessionStatus.NotAuthenticated -> NotSignedInReason.SIGNED_OUT
                            is SessionStatus.Initializing -> NotSignedInReason.LOADING
                            else -> NotSignedInReason.OFFLINE
                        }
                        // One shared rule decides between a real sign-out and a short glitch.
                        val update = userWhenNotSignedIn(
                            reason = reason,
                            savedUid = AuthStorage.getLastUid(application),
                            shownUser = _currentUser.value,
                            liveUser = currentAppUser()
                        )
                        when (update) {
                            is SessionUserUpdate.SignedIn -> _currentUser.value = update.user
                            SessionUserUpdate.SignedOut -> {
                                _currentUser.value = null
                                repository.clearCachedMemberships()
                            }
                            SessionUserUpdate.Keep -> Unit
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val myMemberships: StateFlow<List<GroupMembership>> = _currentUser.flatMapLatest { user ->
        val uid = user?.uid ?: AuthStorage.getLastUid(application)
        if (uid != null) {
            repository.observeMyGroupMemberships(uid)
                .onStart { emit(repository.cachedMemberships(uid)) }
        } else {
            flowOf(emptyList())
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        (currentAppUser()?.uid ?: AuthStorage.getLastUid(application))?.let { repository.cachedMemberships(it) } ?: emptyList()
    )

    
    private val reminderScheduler = GroupReminderScheduler(application)

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedGroupDetail: StateFlow<GroupDetail?> = _selectedGroupId.flatMapLatest { groupId ->
        if (!groupId.isNullOrBlank()) {
            repository.observeGroup(groupId)
        } else {
            flowOf(null)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedGroupMembers: StateFlow<List<GroupMember>> = _selectedGroupId.flatMapLatest { groupId ->
        if (!groupId.isNullOrBlank()) {
            repository.observeGroupMembers(groupId)
        } else {
            flowOf(emptyList())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val allGroupTasks: Flow<List<GroupTask>> = _selectedGroupId.flatMapLatest { groupId ->
        if (!groupId.isNullOrBlank()) {
            repository.observeGroupTasks(groupId)
        } else {
            flowOf(emptyList())
        }
    }

    /** Tasks that were just deleted and can still be brought back with Undo. They are hidden from the list. */
    private val hiddenTaskIds = MutableStateFlow<Set<String>>(emptySet())

    val selectedGroupTasks: StateFlow<List<GroupTask>> = combine(allGroupTasks, hiddenTaskIds) { tasks, hidden ->
        if (hidden.isEmpty()) tasks else tasks.filter { it.id !in hidden }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedGroupCourses: StateFlow<List<GroupCourse>> = _selectedGroupId.flatMapLatest { groupId ->
        if (!groupId.isNullOrBlank()) {
            repository.observeGroupCourses(groupId)
        } else {
            flowOf(emptyList())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * The ids of the tasks this person has ticked in the open group, or null until they have been read
     * (the saved copy comes first). One value carries both facts, so the screen never sees "loaded" and
     * the ticks out of step. Opening another group starts again from null.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val myDoneTaskIds: StateFlow<Set<String>?> = kotlinx.coroutines.flow.combine(
        _currentUser,
        _selectedGroupId
    ) { user, groupId ->
        Pair(user?.uid, groupId)
    }.flatMapLatest { (uid, groupId) ->
        if (!uid.isNullOrBlank() && !groupId.isNullOrBlank()) {
            repository.observeGroupDoneTasks(uid, groupId)
                .map<Set<String>, Set<String>?> { it }
                .onStart { emit(null) }
        } else {
            flowOf(emptySet())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    
    // Deadline alarms and "new task" notices for all groups are handled app-wide by
    // MainViewModel (see GroupTaskProcessor). Here we only cancel alarms right after you
    // delete a task or leave/delete a group, so nothing fires in the gap before the next update.

    fun selectGroup(groupId: String) {
        _selectedGroupId.value = groupId
        // Verify if stale in background
        val user = _currentUser.value
        if (user != null) {
            viewModelScope.launch {
                val wasStale = repository.checkAndCleanStaleMembership(user.uid, groupId)
                if (wasStale && _selectedGroupId.value == groupId) {
                    _selectedGroupId.value = null
                    _snackbarMessage.emit(str(R.string.group_vm_group_unavailable))
                }
            }
        }
    }

    fun clearSelectedGroup() {
        _selectedGroupId.value = null
    }

    /** Called when the app notices you are not a member of the open group any more (kicked or left elsewhere). */
    fun onRemovedFromGroup(groupId: String) {
        reminderScheduler.cancelGroup(groupId)
        if (_selectedGroupId.value == groupId) {
            _selectedGroupId.value = null
        }
        viewModelScope.launch {
            _snackbarMessage.emit(str(R.string.group_vm_removed_from_group))
        }
    }
    fun openCreateDialog() {
        _isCreateDialogOpen.value = true
    }

    fun closeCreateDialog() {
        _isCreateDialogOpen.value = false
    }

    fun openJoinDialog(username: String = "", joinCode: String = "") {
        _prefilledJoinInvite.value = if (username.isNotBlank() && joinCode.isNotBlank()) username to joinCode else null
        _isJoinDialogOpen.value = true
    }

    fun closeJoinDialog() {
        _isJoinDialogOpen.value = false
        _prefilledJoinInvite.value = null
    }

    fun openAddTaskDialog() {
        _taskToEdit.value = null
        _isAddEditTaskDialogOpen.value = true
    }

    fun openEditTaskDialog(task: GroupTask) {
        _taskToEdit.value = task
        _isAddEditTaskDialogOpen.value = true
    }

    fun closeAddEditTaskDialog() {
        _isAddEditTaskDialogOpen.value = false
        _taskToEdit.value = null
    }

    fun openAddCourseDialog() {
        _courseSaveError.value = null
        _courseToEdit.value = null
        _isAddEditCourseDialogOpen.value = true
    }

    fun openEditCourseDialog(course: GroupCourse) {
        _courseSaveError.value = null
        _courseToEdit.value = course
        _isAddEditCourseDialogOpen.value = true
    }

    fun closeAddEditCourseDialog() {
        _courseSaveError.value = null
        _isAddEditCourseDialogOpen.value = false
        _courseToEdit.value = null
    }

    fun saveCourse(code: String, name: String, instructor: String, colorHex: String) {
        if (!requireOnline()) return
        val groupId = _selectedGroupId.value ?: return
        val user = _currentUser.value ?: return
        val existingCourse = _courseToEdit.value

        val currentCourses = selectedGroupCourses.value
        val otherCourses = if (existingCourse != null) {
            currentCourses.filter { it.id != existingCourse.id }
        } else {
            currentCourses
        }

        val targetKey = normalizeCourseKey(code)
        val duplicateByCode = otherCourses.firstOrNull { normalizeCourseKey(it.code) == targetKey }
        if (duplicateByCode != null) {
            _courseSaveError.value = str(R.string.group_course_duplicate_code_format, duplicateByCode.code, duplicateByCode.name)
            return
        }

        val targetTrimmedName = name.trim()
        val duplicateByName = otherCourses.firstOrNull { it.name.trim().equals(targetTrimmedName, ignoreCase = true) }
        if (duplicateByName != null) {
            _courseSaveError.value = str(R.string.group_vm_duplicate_course_name, duplicateByName.name)
            return
        }

        _courseSaveError.value = null
        closeAddEditCourseDialog()

        if (existingCourse == null) {
            repository.createGroupCourse(
                groupId = groupId,
                code = code,
                name = name,
                instructor = instructor,
                colorHex = colorHex,
                uid = user.uid,
                onFailure = { e ->
                    viewModelScope.launch {
                        val msg = if (e.message?.contains("This group already has a course with that code.") == true) {
                            str(R.string.groups_error_course_code_exists)
                        } else {
                            failureText(R.string.groups_error_create_course, e)
                        }
                        _snackbarMessage.emit(msg)
                    }
                }
            )
        } else {
            repository.updateGroupCourse(
                groupId = groupId,
                courseId = existingCourse.id,
                code = code,
                name = name,
                instructor = instructor,
                colorHex = colorHex,
                onFailure = { e ->
                    viewModelScope.launch {
                        val msg = if (e.message?.contains("This group already has a course with that code.") == true) {
                            str(R.string.groups_error_course_code_exists)
                        } else {
                            failureText(R.string.groups_error_update_course, e)
                        }
                        _snackbarMessage.emit(msg)
                    }
                }
            )
        }
    }

    fun deleteCourse(course: GroupCourse) {
        if (!requireOnline()) return
        repository.deleteGroupCourse(course.groupId, course.id) { e ->
            viewModelScope.launch {
                _snackbarMessage.emit(failureText(R.string.groups_error_delete_course, e))
            }
        }
    }

    fun createGroup(name: String, username: String, onComplete: (Boolean, String?) -> Unit) {
        if (!isOnline.value) { onComplete(false, offlineMessage); return }
        val user = _currentUser.value
        if (user == null) {
            onComplete(false, str(R.string.group_vm_sign_in_to_create))
            return
        }
        // Quick check so the person is told at once. The database enforces the same limit.
        if (myMemberships.value.count { it.role == "owner" } >= GroupRepository.MAX_GROUPS_PER_OWNER) {
            onComplete(false, str(R.string.groups_error_group_limit, GroupRepository.MAX_GROUPS_PER_OWNER))
            return
        }

        viewModelScope.launch {
            _isActionLoading.value = true
            val result = repository.createGroup(
                name = name,
                username = username,
                uid = user.uid,
                rawDisplayName = user.displayName ?: "Student"
            )
            _isActionLoading.value = false
            result.onSuccess { (newGroupId, joinCode) ->
                _isCreateDialogOpen.value = false
                selectGroup(newGroupId)
                onComplete(true, joinCode)
            }.onFailure { error ->
                onComplete(false, groupErrorText(error, R.string.groups_error_create_group_failed))
            }
        }
    }

    fun joinGroup(username: String, joinCode: String, onComplete: (Boolean, String?) -> Unit) {
        if (!isOnline.value) { onComplete(false, offlineMessage); return }
        val user = _currentUser.value
        if (user == null) {
            onComplete(false, str(R.string.group_vm_sign_in_to_join))
            return
        }

        viewModelScope.launch {
            _isActionLoading.value = true
            val result = repository.joinGroup(
                username = username,
                joinCode = joinCode,
                uid = user.uid,
                rawDisplayName = user.displayName ?: "Student"
            )
            _isActionLoading.value = false
            result.onSuccess { groupId ->
                _isJoinDialogOpen.value = false
                selectGroup(groupId)
                onComplete(true, null)
            }.onFailure { error ->
                onComplete(false, groupErrorText(error, R.string.groups_error_join_group_failed))
            }
        }
    }

    fun toggleTaskDone(task: GroupTask) {
        val user = _currentUser.value ?: return
        val currentDone = myDoneTaskIds.value.orEmpty().contains(task.id)
        repository.setTaskDone(user.uid, task.groupId, task.id, !currentDone)
    }

    fun saveTask(
        title: String,
        description: String?,
        courseLabel: String?,
        dueDateEpochMillis: Long,
        dueTimeHour: Int,
        dueTimeMinute: Int,
        priority: String,
        reminderOptions: String,
        assignedTo: List<String>
    ) {
        if (!requireOnline()) return
        val groupId = _selectedGroupId.value ?: return
        val user = _currentUser.value ?: return
        val existingTask = _taskToEdit.value

        closeAddEditTaskDialog()

        if (existingTask == null) {
            // Quick check so the task does not appear and then vanish. The database enforces the same limit.
            if (selectedGroupTasks.value.size >= GroupRepository.MAX_TASKS_PER_GROUP) {
                viewModelScope.launch {
                    _snackbarMessage.emit(str(R.string.groups_error_task_limit, GroupRepository.MAX_TASKS_PER_GROUP))
                }
                return
            }
            repository.createTask(
                groupId = groupId,
                title = title,
                description = description,
                courseLabel = courseLabel,
                dueDateEpochMillis = dueDateEpochMillis,
                dueTimeHour = dueTimeHour,
                dueTimeMinute = dueTimeMinute,
                priority = priority,
                reminderOptions = reminderOptions,
                assignedTo = assignedTo,
                uid = user.uid,
                rawDisplayName = user.displayName ?: "Student",
                onFailure = { e ->
                    viewModelScope.launch {
                        val msg = if (e.message?.contains("task_limit_reached") == true) {
                            str(R.string.groups_error_task_limit, GroupRepository.MAX_TASKS_PER_GROUP)
                        } else {
                            failureText(R.string.groups_error_create_task, e)
                        }
                        _snackbarMessage.emit(msg)
                    }
                }
            )
        } else {
            repository.updateTask(
                groupId = groupId,
                taskId = existingTask.id,
                title = title,
                description = description,
                courseLabel = courseLabel,
                dueDateEpochMillis = dueDateEpochMillis,
                dueTimeHour = dueTimeHour,
                dueTimeMinute = dueTimeMinute,
                priority = priority,
                reminderOptions = reminderOptions,
                assignedTo = assignedTo,
                onFailure = { e ->
                    viewModelScope.launch {
                        _snackbarMessage.emit(failureText(R.string.groups_error_update_task, e))
                    }
                }
            )
        }
    }

    /** A deleted task waiting out its Undo time: the task and the timer that will really delete it. */
    private class PendingDelete(val task: GroupTask, val timer: Job)

    private val pendingDeletes = HashMap<String, PendingDelete>()

    /**
     * Deletes a task, with a few seconds to change your mind. The task disappears from the list at once,
     * but it is only deleted on the server when [UNDO_WINDOW_MILLIS] has passed. Undo just shows it again.
     * (Creating the task again instead would give it a new id, lose everyone's done marks and tell the
     * whole group about a "new" task.)
     */
    fun deleteTask(task: GroupTask) {
        if (!requireOnline()) return
        if (pendingDeletes.containsKey(task.id)) return
        hiddenTaskIds.update { it + task.id }
        val timer = viewModelScope.launch {
            delay(UNDO_WINDOW_MILLIS)
            commitDelete(task.id)
        }
        pendingDeletes[task.id] = PendingDelete(task, timer)
        com.example.ui.AppMessages.show(
            message = getApplication<Application>().getString(R.string.groups_task_deleted),
            actionLabel = getApplication<Application>().getString(R.string.common_undo),
            onAction = { undoDelete(task.id) }
        )
    }

    private fun undoDelete(taskId: String) {
        // Too late (already deleted on the server) means there is nothing left to bring back.
        val pending = pendingDeletes.remove(taskId) ?: return
        pending.timer.cancel()
        hiddenTaskIds.update { it - taskId }
    }

    /** Deletes on the server for real. Safe to call twice: the second call finds nothing waiting. */
    private fun commitDelete(taskId: String) {
        val pending = pendingDeletes.remove(taskId) ?: return
        val task = pending.task
        reminderScheduler.cancel(task.groupId, task.id)
        repository.deleteTask(task.groupId, task.id) { e ->
            // The server refused: show the task again so the list matches what is really there.
            hiddenTaskIds.update { it - taskId }
            viewModelScope.launch {
                _snackbarMessage.emit(failureText(R.string.groups_error_delete_task, e))
            }
        }
    }

    /** Closing the app must not undo a delete: whatever is still waiting is deleted now. */
    override fun onCleared() {
        pendingDeletes.keys.toList().forEach { commitDelete(it) }
        super.onCleared()
    }

    
    fun setMemberRole(member: GroupMember, makeAdmin: Boolean) {
        if (!requireOnline()) return
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            repository.setMemberRole(groupId, member.uid, if (makeAdmin) "admin" else "member")
                .onSuccess {
                    _snackbarMessage.emit(
                        if (makeAdmin) str(R.string.group_vm_now_admin, member.displayName)
                        else str(R.string.group_vm_no_longer_admin, member.displayName)
                    )
                }
                .onFailure { e ->
                    _snackbarMessage.emit(failureText(R.string.groups_error_change_role, e))
                }
        }
    }

    fun transferOwnership(newOwnerUid: String) {
        if (!requireOnline()) return
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            repository.transferOwnership(groupId, newOwnerUid)
                .onSuccess {
                    _snackbarMessage.emit(str(R.string.group_vm_ownership_transferred))
                }
                .onFailure { e ->
                    val msg = if (e.message?.contains("group_limit_reached") == true) {
                        str(R.string.groups_error_transfer_limit, GroupRepository.MAX_GROUPS_PER_OWNER)
                    } else {
                        failureText(R.string.groups_error_transfer_ownership, e)
                    }
                    _snackbarMessage.emit(msg)
                }
        }
    }

    fun removeMember(member: GroupMember) {
        if (!requireOnline()) return
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            repository.removeMember(groupId, member.uid)
                .onSuccess { _snackbarMessage.emit(str(R.string.group_vm_member_removed, member.displayName)) }
                .onFailure { e -> _snackbarMessage.emit(failureText(R.string.groups_error_remove_member, e)) }
        }
    }

    fun leaveCurrentGroup(onSuccess: () -> Unit) {
        if (!requireOnline()) return
        val user = _currentUser.value ?: return
        val groupId = _selectedGroupId.value ?: return

        viewModelScope.launch {
            _isActionLoading.value = true
            val result = repository.leaveGroup(groupId, user.uid)
            _isActionLoading.value = false
            result.onSuccess {
                clearSelectedGroup()
                reminderScheduler.cancelGroup(groupId)
                onSuccess()
            }.onFailure { e ->
                _snackbarMessage.emit(failureText(R.string.groups_error_leave_group, e))
            }
        }
    }

    fun deleteCurrentGroup(username: String, onSuccess: () -> Unit) {
        if (!requireOnline()) return
        val user = _currentUser.value ?: return
        val groupId = _selectedGroupId.value ?: return

        viewModelScope.launch {
            _isActionLoading.value = true
            val result = repository.deleteGroup(groupId, username, user.uid)
            _isActionLoading.value = false
            result.onSuccess {
                clearSelectedGroup()
                reminderScheduler.cancelGroup(groupId)
                onSuccess()
            }.onFailure { e ->
                _snackbarMessage.emit(failureText(R.string.groups_error_delete_group, e))
            }
        }
    }

    fun updateGroupProfile(newName: String, newUsername: String, onComplete: (Boolean, String?) -> Unit) {
        if (!isOnline.value) { onComplete(false, offlineMessage); return }
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = repository.updateGroupProfile(groupId, newName, newUsername)
            _isActionLoading.value = false
            result.onSuccess {
                _snackbarMessage.emit(str(R.string.group_vm_settings_updated))
                onComplete(true, null)
            }.onFailure { e ->
                onComplete(false, groupErrorText(e, R.string.groups_error_update_group_failed))
            }
        }
    }

    fun regenerateGroupCode(onComplete: (Boolean, String?) -> Unit) {
        if (!isOnline.value) { onComplete(false, offlineMessage); return }
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = repository.regenerateGroupCode(groupId)
            _isActionLoading.value = false
            result.onSuccess { newCode ->
                _snackbarMessage.emit(str(R.string.group_new_join_code, newCode))
                onComplete(true, newCode)
            }.onFailure { e ->
                onComplete(false, e.message ?: str(R.string.groups_error_regenerate_code_failed))
            }
        }
    }

    private companion object {
        const val TAG = "GroupsViewModel"

        /** How long a deleted task can be brought back. Matches how long the Undo message stays on screen. */
        const val UNDO_WINDOW_MILLIS = 10_000L
    }
}
