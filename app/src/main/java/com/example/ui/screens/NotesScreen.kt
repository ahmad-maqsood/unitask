package com.example.ui.screens

import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SelectAll
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.local.NoteFolder
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.example.data.repository.NoteRepository
import com.example.util.AppTip
import com.example.util.MarkdownFileReader
import com.example.util.MarkdownReadResult
import com.example.util.NoteExportFormat
import com.example.util.NoteShare
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.NoteListItem
import com.example.util.DateFormats
import java.util.Calendar
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.ui.theme.rememberCourseColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    onOpenNote: (Long) -> Unit,
    onNewNote: () -> Unit,
    onClose: () -> Unit,
    onOpenGuide: () -> Unit,
    viewModel: NotesViewModel = viewModel(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    // True when Notes sits in the bottom bar and is shown inside the main screen like a tab: no back arrow
    // (the arrow that cancels a selection stays).
    embedded: Boolean = false
) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val currentSort by viewModel.sort.collectAsStateWithLifecycle()
    val courses by viewModel.activeCourses.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val folderFilter by viewModel.folderFilter.collectAsStateWithLifecycle()
    val folderCounts by viewModel.folderCounts.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val selectionMode = selectedIds.isNotEmpty()
    val folderNamesById = remember(folders) { folders.associate { it.id to it.name } }
    val folderColorsById = remember(folders) { folders.associate { it.id to it.colorHex } }
    val activeFolder = (folderFilter as? NotesFolderFilter.Folder)
        ?.let { filter -> folders.firstOrNull { it.id == filter.folderId } }

    val context = LocalContext.current
    val uiResources = androidx.compose.ui.platform.LocalResources.current
    val coroutineScope = rememberCoroutineScope()
    var snackbarJob by remember { mutableStateOf<Job?>(null) }
    var showListOverflowMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    // Notes waiting to be moved; the "Move to" dialog shows while this is not null
    var moveRequestIds by remember { mutableStateOf<List<Long>?>(null) }
    // The "New folder" dialog shows while this is true. Notes in newFolderMoveIds go into the new folder.
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderMoveIds by remember { mutableStateOf<List<Long>?>(null) }
    var renameFolderTarget by remember { mutableStateOf<NoteFolder?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<NoteFolder?>(null) }
    var folderDialogError by remember { mutableStateOf<String?>(null) }
    var showFolderMenu by remember { mutableStateOf(false) }
    var showSelectionMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = selectionMode) { viewModel.clearSelection() }

    // Every live note in a folder as export entries (not just the ones the search or filters show)
    suspend fun folderExportNotes(folderId: Long): List<NoteShare.FolderExportNote> =
        viewModel.repository.getNotesInFolder(folderId).map {
            NoteShare.FolderExportNote(fileTitle = noteDisplayTitle(it), title = it.title, body = it.body)
        }

    var saveFolderZipId by rememberSaveable { mutableStateOf<Long?>(null) }
    val saveFolderZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val folderId = saveFolderZipId
        saveFolderZipId = null
        if (uri != null && folderId != null) {
            coroutineScope.launch {
                val items = folderExportNotes(folderId)
                val ok = items.isNotEmpty() && NoteShare.saveFolderZipToUri(context, uri, items)
                snackbarHostState.showSnackbar(
                    if (ok) uiResources.getString(R.string.msg_saved_to_device) else uiResources.getString(R.string.msg_could_not_save_file),
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    fun showMessage(message: String) {
        snackbarJob?.cancel()
        snackbarJob = coroutineScope.launch {
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }
    var saveRequestNoteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var saveRequestFormat by rememberSaveable { mutableStateOf<String?>(null) }
    var shareRequestNoteId by rememberSaveable { mutableStateOf<Long?>(null) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val noteId = saveRequestNoteId
        val formatName = saveRequestFormat
        saveRequestNoteId = null
        saveRequestFormat = null
        if (uri != null && noteId != null && formatName != null) {
            val format = try {
                NoteExportFormat.valueOf(formatName)
            } catch (_: Exception) {
                null
            }
            val targetNote = notes.firstOrNull { it.note.id == noteId }?.note
            coroutineScope.launch {
                if (targetNote != null && format != null) {
                    val currentTitle = if (targetNote.title.isNotBlank()) targetNote.title else noteDisplayTitle(targetNote)
                    val currentBody = targetNote.body
                    val isPdf = (format == NoteExportFormat.PDF)
                    if (isPdf) isWorking = true
                    try {
                        val ok = NoteShare.saveToUri(
                            context = context,
                            uri = uri,
                            title = currentTitle,
                            body = currentBody,
                            format = format
                        )
                        if (isPdf) isWorking = false
                        val message = if (ok) uiResources.getString(R.string.msg_saved_to_device) else uiResources.getString(R.string.msg_could_not_save_file)
                        snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbarHostState.showSnackbar(uiResources.getString(R.string.msg_could_not_save_file), duration = SnackbarDuration.Short)
                    } finally {
                        if (isPdf) isWorking = false
                    }
                } else {
                    snackbarHostState.showSnackbar(uiResources.getString(R.string.msg_could_not_save_file), duration = SnackbarDuration.Short)
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                importNoteFile(context, uri, viewModel, snackbarHostState)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (selectionMode) stringResource(R.string.deadlines_selected, selectedIds.size.toString()) else stringResource(R.string.tools_notes),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    if (selectionMode || !embedded) {
                        IconButton(
                            onClick = { if (selectionMode) viewModel.clearSelection() else onClose() },
                            modifier = Modifier.testTag("notes_back_button")
                        ) {
                            Icon(
                                imageVector = if (selectionMode) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(if (selectionMode) R.string.notes_cancel_selection else R.string.common_back)
                            )
                        }
                    }
                },
                actions = {
                  if (selectionMode) {
                    IconButton(
                        onClick = { viewModel.selectAllShown() },
                        modifier = Modifier.testTag("notes_select_all_button")
                    ) {
                        Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.archive_courses_select_all))
                    }
                    IconButton(
                        onClick = { moveRequestIds = selectedIds.toList() },
                        modifier = Modifier.testTag("notes_move_selected_button")
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = stringResource(R.string.notes_move_to_folder))
                    }
                    IconButton(
                        onClick = {
                            val ids = selectedIds.toList()
                            viewModel.moveNotesToTrash(ids)
                            viewModel.clearSelection()
                            snackbarJob?.cancel()
                            snackbarJob = coroutineScope.launch {
                                val result = snackbarHostState.showSnackbar(
                                    message = uiResources.getQuantityString(R.plurals.notes_moved_to_trash, ids.size, ids.size),
                                    actionLabel = uiResources.getString(R.string.common_undo),
                                    duration = SnackbarDuration.Short
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    viewModel.restoreNotesFromTrash(ids)
                                }
                            }
                        },
                        modifier = Modifier.testTag("notes_delete_selected_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.notes_delete_selected_notes))
                    }
                    Box {
                        IconButton(
                            onClick = { showSelectionMenu = true },
                            modifier = Modifier.testTag("notes_selection_overflow_button")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.notes_more_actions))
                        }
                        DropdownMenu(
                            expanded = showSelectionMenu,
                            onDismissRequest = { showSelectionMenu = false }
                        ) {
                            val selectedNotes = notes.filter { it.note.id in selectedIds }
                            val allPinned = selectedNotes.isNotEmpty() && selectedNotes.all { it.note.isPinned }
                            DropdownMenuItem(
                                text = { Text(stringResource(if (allPinned) R.string.note_editor_unpin else R.string.note_editor_pin)) },
                                leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                                modifier = Modifier.testTag("notes_selection_pin"),
                                onClick = {
                                    showSelectionMenu = false
                                    viewModel.setPinnedForNotes(selectedIds.toList(), !allPinned)
                                    viewModel.clearSelection()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_share_as_one_file)) },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                modifier = Modifier.testTag("notes_selection_share"),
                                onClick = {
                                    showSelectionMenu = false
                                    val chosen = notes.filter { it.note.id in selectedIds }
                                    viewModel.clearSelection()
                                    if (chosen.isNotEmpty()) {
                                        // One note is shared as itself, several as one file with a section each
                                        val text = if (chosen.size == 1) {
                                            chosen[0].note.body
                                        } else {
                                            NoteShare.combinedMarkdown(
                                                chosen.map { noteDisplayTitle(it.note) to it.note.body },
                                                untitled = uiResources.getString(R.string.note_untitled)
                                            )
                                        }
                                        coroutineScope.launch {
                                            try {
                                                NoteShare.shareAsFileAsync(
                                                    context = context,
                                                    title = if (chosen.size == 1) noteDisplayTitle(chosen[0].note) else "UniTask notes",
                                                    body = text,
                                                    format = NoteExportFormat.MD
                                                )
                                            } catch (_: Exception) {
                                                snackbarHostState.showSnackbar(uiResources.getString(R.string.msg_could_not_share_file), duration = SnackbarDuration.Short)
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                  } else {
                    IconButton(
                        onClick = onOpenGuide,
                        modifier = Modifier.testTag("notes_markdown_guide_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = stringResource(R.string.markdown_guide_open)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("notes_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.notes_sort_notes)
                            )
                        }

                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.notes_last_edited),
                                        fontWeight = if (currentSort == NotesSort.UPDATED) FontWeight.Bold else FontWeight.Normal,
                                        color = if (currentSort == NotesSort.UPDATED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    viewModel.setSort(NotesSort.UPDATED)
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.notes_date_created),
                                        fontWeight = if (currentSort == NotesSort.CREATED) FontWeight.Bold else FontWeight.Normal,
                                        color = if (currentSort == NotesSort.CREATED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    viewModel.setSort(NotesSort.CREATED)
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.notes_title_a_to_z),
                                        fontWeight = if (currentSort == NotesSort.TITLE) FontWeight.Bold else FontWeight.Normal,
                                        color = if (currentSort == NotesSort.TITLE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    viewModel.setSort(NotesSort.TITLE)
                                    showSortMenu = false
                                }
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showListOverflowMenu = true },
                            modifier = Modifier.testTag("notes_list_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.note_editor_options)
                            )
                        }

                        DropdownMenu(
                            expanded = showListOverflowMenu,
                            onDismissRequest = { showListOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_folder_ui_new_folder)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.CreateNewFolder,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showListOverflowMenu = false
                                    folderDialogError = null
                                    newFolderMoveIds = null
                                    showNewFolderDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_import_md_or_txt_file)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Description,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showListOverflowMenu = false
                                    importLauncher.launch(
                                        arrayOf(
                                            "text/markdown",
                                            "text/plain",
                                            "text/x-markdown",
                                            "application/octet-stream"
                                        )
                                    )
                                }
                            )
                        }
                    }
                  }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = onNewNote,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.notes_new_note)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("notes_fab_new_note")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setQuery(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("notes_search_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.notes_search_notes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.common_search)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) {
                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.deadlines_clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )

            // Folder chips: pick a folder to look inside it, or start a new one
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    FilterChip(
                        selected = folderFilter is NotesFolderFilter.AllFolders,
                        onClick = { viewModel.setFolderFilter(NotesFolderFilter.AllFolders) },
                        label = { Text(stringResource(R.string.notes_all_notes)) },
                        modifier = Modifier.testTag("notes_folder_all")
                    )
                }
                if (folders.isNotEmpty()) {
                    item {
                        FilterChip(
                            selected = folderFilter is NotesFolderFilter.Unfiled,
                            onClick = { viewModel.setFolderFilter(NotesFolderFilter.Unfiled) },
                            label = { Text(stringResource(R.string.notes_unfiled, folderCounts[null] ?: 0)) },
                            modifier = Modifier.testTag("notes_folder_unfiled")
                        )
                    }
                    items(folders, key = { it.id }) { folder ->
                        FilterChip(
                            selected = (folderFilter as? NotesFolderFilter.Folder)?.folderId == folder.id,
                            onClick = { viewModel.setFolderFilter(NotesFolderFilter.Folder(folder.id)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = folderColorOrNull(folder.colorHex) ?: LocalContentColor.current,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = "${folder.name} (${folderCounts[folder.id] ?: 0})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("notes_folder_${folder.id}")
                        )
                    }
                }
                item {
                    AssistChip(
                        onClick = {
                            folderDialogError = null
                            newFolderMoveIds = null
                            showNewFolderDialog = true
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.CreateNewFolder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(stringResource(R.string.notes_folder_ui_new_folder)) },
                        modifier = Modifier.testTag("notes_folder_new")
                    )
                }
            }

            // Name of the open folder, with rename and delete
            if (activeFolder != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = folderColorOrNull(activeFolder.colorHex) ?: MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = activeFolder.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp)
                            .testTag("notes_open_folder_name")
                    )
                    Box {
                        IconButton(
                            onClick = { showFolderMenu = true },
                            modifier = Modifier.testTag("notes_folder_menu_button")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.notes_folder_options))
                        }
                        DropdownMenu(
                            expanded = showFolderMenu,
                            onDismissRequest = { showFolderMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_edit_folder)) },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    showFolderMenu = false
                                    folderDialogError = null
                                    renameFolderTarget = activeFolder
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_share_folder_as_zip)) },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                modifier = Modifier.testTag("notes_folder_share_zip"),
                                onClick = {
                                    showFolderMenu = false
                                    coroutineScope.launch {
                                        val items = folderExportNotes(activeFolder.id)
                                        if (items.isEmpty()) {
                                            snackbarHostState.showSnackbar(uiResources.getString(R.string.msg_folder_has_no_notes_to_export), duration = SnackbarDuration.Short)
                                        } else if (!NoteShare.shareFolderZip(context, activeFolder.name, items)) {
                                            snackbarHostState.showSnackbar(uiResources.getString(R.string.msg_could_not_share_folder), duration = SnackbarDuration.Short)
                                        }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_save_folder_as_zip)) },
                                leadingIcon = { Icon(Icons.Default.Save, contentDescription = null) },
                                modifier = Modifier.testTag("notes_folder_save_zip"),
                                onClick = {
                                    showFolderMenu = false
                                    if ((folderCounts[activeFolder.id] ?: 0) == 0) {
                                        showMessage(uiResources.getString(R.string.msg_folder_has_no_notes_to_export))
                                    } else {
                                        saveFolderZipId = activeFolder.id
                                        saveFolderZipLauncher.launch(NoteShare.folderZipFileName(activeFolder.name))
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_folder_ui_delete_folder_2)) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                onClick = {
                                    showFolderMenu = false
                                    deleteFolderTarget = activeFolder
                                }
                            )
                        }
                    }
                }
            }

            // Horizontally scrolling filter chips row (shown only when at least one course exists)
            if (courses.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        FilterChip(
                            selected = selectedFilter is NotesFilter.All,
                            onClick = { viewModel.setFilter(NotesFilter.All) },
                            label = { Text(stringResource(R.string.deadlines_all)) },
                            modifier = Modifier.testTag("notes_filter_all")
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedFilter is NotesFilter.NoCourse,
                            onClick = { viewModel.setFilter(NotesFilter.NoCourse) },
                            label = { Text(stringResource(R.string.course_picker_pill_no_course)) },
                            modifier = Modifier.testTag("notes_filter_no_course")
                        )
                    }
                    items(courses, key = { it.id }) { course ->
                        val isSelected = selectedFilter is NotesFilter.Course &&
                            (selectedFilter as NotesFilter.Course).courseId == course.id
                        val courseColor = rememberCourseColor(course.colorHex)
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.setFilter(NotesFilter.Course(course.id)) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(courseColor, CircleShape)
                                    )
                            },
                            label = { Text(course.code) },
                            modifier = Modifier.testTag("notes_filter_course_${course.id}")
                        )
                    }
                }
            }

            // First visit hint with a link to the Notes guide
            OneTimeTip(
                tip = AppTip.NOTES,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // Notes list or empty state
            if (notes.isEmpty()) {
                val isFiltered = searchQuery.isNotEmpty() || selectedFilter !is NotesFilter.All ||
                    folderFilter !is NotesFolderFilter.AllFolders
                val isEmptyFolder = activeFolder != null && searchQuery.isEmpty() &&
                    selectedFilter is NotesFilter.All
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isFiltered) Icons.Default.Search else Icons.Default.EditNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = if (isEmptyFolder) {
                                    stringResource(R.string.notes_empty_folder_title)
                                } else if (isFiltered) {
                                    stringResource(R.string.notes_empty_filtered_title)
                                } else {
                                    stringResource(R.string.notes_empty_title)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = if (isEmptyFolder) {
                                    stringResource(R.string.notes_empty_folder_hint)
                                } else if (isFiltered) {
                                    stringResource(R.string.notes_empty_filtered_hint)
                                } else {
                                    stringResource(R.string.notes_empty_hint)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            if (!isFiltered) {
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = onNewNote,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.notes_add_your_first_note))
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("notes_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(notes, key = { it.note.id }) { item ->
                        NoteCard(
                            modifier = Modifier.animateItem(),
                            item = item,
                            folderName = if (folderFilter is NotesFolderFilter.AllFolders) {
                                item.note.folderId?.let { folderNamesById[it] }
                            } else {
                                null
                            },
                            folderColorHex = item.note.folderId?.let { folderColorsById[it] }.orEmpty(),
                            selectionMode = selectionMode,
                            selected = item.note.id in selectedIds,
                            onClick = {
                                if (selectionMode) viewModel.toggleSelected(item.note.id)
                                else onOpenNote(item.note.id)
                            },
                            onLongClick = { viewModel.toggleSelected(item.note.id) },
                            onMoveToFolder = { moveRequestIds = listOf(item.note.id) },
                            onTogglePin = { viewModel.setPinned(item.note.id, !item.note.isPinned) },
                            onShare = { shareRequestNoteId = item.note.id },
                            onSave = { saveRequestNoteId = item.note.id },
                            onDelete = {
                                val noteId = item.note.id
                                viewModel.moveToTrash(noteId)
                                snackbarJob?.cancel()
                                snackbarJob = coroutineScope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = uiResources.getString(R.string.msg_note_moved_to_recently_deleted),
                                        actionLabel = uiResources.getString(R.string.common_undo),
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        viewModel.restoreFromTrash(noteId)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    moveRequestIds?.let { ids ->
        MoveToFolderDialog(
            noteCount = ids.size,
            folders = folders,
            folderCounts = folderCounts,
            onPickFolder = { folderId ->
                moveRequestIds = null
                viewModel.moveNotesToFolder(ids, folderId)
                viewModel.clearSelection()
                showMessage(
                    if (folderId == null) {
                        uiResources.getQuantityString(R.plurals.notes_moved_out_of_folder, ids.size, ids.size)
                    } else {
                        uiResources.getQuantityString(
                            R.plurals.notes_moved_to_named_folder,
                            ids.size,
                            ids.size,
                            folderNamesById[folderId].orEmpty()
                        )
                    }
                )
            },
            onNewFolder = {
                newFolderMoveIds = ids
                moveRequestIds = null
                folderDialogError = null
                showNewFolderDialog = true
            },
            onDismiss = { moveRequestIds = null }
        )
    }

    if (showNewFolderDialog) {
        val pendingMoveIds = newFolderMoveIds
        FolderNameDialog(
            title = stringResource(R.string.notes_folder_ui_new_folder),
            confirmLabel = stringResource(R.string.common_create),
            onConfirm = { name, colorHex ->
                showNewFolderDialog = false
                newFolderMoveIds = null
                viewModel.createFolder(name, colorHex) { newId ->
                    if (newId > 0L) {
                        if (pendingMoveIds != null) {
                            viewModel.moveNotesToFolder(pendingMoveIds, newId)
                            viewModel.clearSelection()
                            showMessage(
                                uiResources.getQuantityString(
                                    R.plurals.notes_moved_to_new_folder,
                                    pendingMoveIds.size,
                                    pendingMoveIds.size
                                )
                            )
                        } else {
                            viewModel.setFolderFilter(NotesFolderFilter.Folder(newId))
                        }
                    }
                }
            },
            onDismiss = {
                showNewFolderDialog = false
                newFolderMoveIds = null
            }
        )
    }

    renameFolderTarget?.let { folder ->
        FolderNameDialog(
            title = stringResource(R.string.notes_edit_folder),
            confirmLabel = stringResource(R.string.common_save),
            initialName = folder.name,
            initialColorHex = folder.colorHex,
            error = folderDialogError,
            onConfirm = { name, colorHex ->
                viewModel.editFolder(folder.id, name, colorHex) { ok ->
                    if (ok) {
                        renameFolderTarget = null
                        folderDialogError = null
                    } else {
                        folderDialogError = "A folder with that name already exists"
                    }
                }
            },
            onDismiss = {
                renameFolderTarget = null
                folderDialogError = null
            }
        )
    }

    deleteFolderTarget?.let { folder ->
        DeleteFolderDialog(
            folder = folder,
            noteCount = folderCounts[folder.id] ?: 0,
            onConfirm = {
                deleteFolderTarget = null
                viewModel.deleteFolder(folder.id)
                showMessage(uiResources.getString(R.string.notes_folder_deleted))
            },
            onDismiss = { deleteFolderTarget = null }
        )
    }

    if (shareRequestNoteId != null) {
        val targetId = shareRequestNoteId
        val targetNote = notes.firstOrNull { it.note.id == targetId }?.note
        NoteExportDialog(
            title = stringResource(R.string.note_editor_share_as),
            onPick = { format ->
                shareRequestNoteId = null
                if (targetNote != null) {
                    val shareTitle = if (targetNote.title.isNotBlank()) targetNote.title else noteDisplayTitle(targetNote)
                    val shareBody = targetNote.body
                    val isPdf = (format == NoteExportFormat.PDF)
                    coroutineScope.launch {
                        if (isPdf) isWorking = true
                        try {
                            NoteShare.shareAsFileAsync(
                                context = context,
                                title = shareTitle,
                                body = shareBody,
                                format = format
                            )
                        } catch (_: Exception) {
                            snackbarHostState.showSnackbar(uiResources.getString(R.string.msg_could_not_share_file), duration = SnackbarDuration.Short)
                        } finally {
                            if (isPdf) isWorking = false
                        }
                    }
                }
            },
            onDismiss = { shareRequestNoteId = null }
        )
    }

    if (saveRequestNoteId != null && saveRequestFormat == null) {
        val targetId = saveRequestNoteId
        val targetNote = notes.firstOrNull { it.note.id == targetId }?.note
        val defaultNoteName = stringResource(R.string.notes_default_name)
        NoteExportDialog(
            title = stringResource(R.string.note_editor_save_as),
            onPick = { format ->
                saveRequestFormat = format.name
                val realTitle = targetNote?.title.orEmpty()
                val titleForName = if (realTitle.isNotBlank()) realTitle else (targetNote?.let { noteDisplayTitle(it) } ?: defaultNoteName)
                val suggestedName = NoteShare.fileNameFor(titleForName, format)
                saveDocumentLauncher.launch(suggestedName)
            },
            onDismiss = {
                saveRequestNoteId = null
                saveRequestFormat = null
            }
        )
    }

    if (isWorking) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(stringResource(R.string.local_backup_please_wait)) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.note_editor_creating_pdf))
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCard(
    item: NoteListItem,
    folderName: String?,
    folderColorHex: String,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoveToFolder: () -> Unit,
    onTogglePin: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val untitledText = stringResource(R.string.note_untitled)
    val displayTitle = remember(item.note, untitledText) { noteDisplayTitle(item.note, untitledText) }
    val previewText = remember(item.note.body) { notePreviewText(item.note.body, maxLines = 2) }
    val updatedLabel = remember(item.note.updatedAt) { formatNoteDate(item.note.updatedAt) }

    val courseColor = rememberCourseColor(item.courseColorHex)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("note_card_${item.note.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectionMode) {
                        Checkbox(
                            checked = selected,
                            onCheckedChange = null,
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .testTag("note_select_checkbox_${item.note.id}")
                        )
                    }
                    if (item.note.isPinned) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = stringResource(R.string.notes_pinned),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(16.dp)
                                .padding(end = 4.dp)
                                .testTag("note_pin_icon_${item.note.id}")
                        )
                    }
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!selectionMode) Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.notes_note_actions),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (item.note.isPinned) R.string.note_editor_unpin else R.string.note_editor_pin)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.PushPin,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showMenu = false
                                onTogglePin()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.notes_move_to_folder)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier.testTag("note_card_menu_move"),
                            onClick = {
                                showMenu = false
                                onMoveToFolder()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.common_share)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier.testTag("note_card_menu_share"),
                            onClick = {
                                showMenu = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.note_editor_save_to_device)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier.testTag("note_card_menu_save"),
                            onClick = {
                                showMenu = false
                                onSave()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.common_delete)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            if (previewText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!item.courseCode.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = courseColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = item.courseCode,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = courseColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (folderName != null) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = folderColorOrNull(folderColorHex) ?: MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = folderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .testTag("note_folder_label_${item.note.id}")
                        )
                    }
                }

                Text(
                    text = updatedLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatNoteDate(millis: Long): String {
    val now = System.currentTimeMillis()
    val calNow = Calendar.getInstance().apply { timeInMillis = now }
    val calNote = Calendar.getInstance().apply { timeInMillis = millis }
    val isToday = calNow.get(Calendar.YEAR) == calNote.get(Calendar.YEAR) &&
        calNow.get(Calendar.DAY_OF_YEAR) == calNote.get(Calendar.DAY_OF_YEAR)
    return if (isToday) DateFormats.clock(millis) else DateFormats.shortDate(millis)
}


private suspend fun importNoteFile(
    context: Context,
    uri: Uri,
    viewModel: NotesViewModel,
    snackbarHostState: SnackbarHostState
) {
    val (displayName, readResult) = MarkdownFileReader.readFromUri(context, uri)

    when (readResult) {
        is MarkdownReadResult.TooLarge -> {
            snackbarHostState.showSnackbar(context.getString(R.string.msg_file_too_large))
        }
        is MarkdownReadResult.Unreadable -> {
            snackbarHostState.showSnackbar(context.getString(R.string.msg_could_not_read_file))
        }
        is MarkdownReadResult.Success -> {
            try {
                val (rawTitle, rawBody) = NoteShare.noteFromImportedText(displayName, readResult.text)
                if (rawBody.length > NoteRepository.MAX_BODY) {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_file_too_long_for_note, String.format(java.util.Locale.US, "%,d", NoteRepository.MAX_BODY)))
                    return
                }
                val title = rawTitle.take(NoteRepository.MAX_TITLE)
                val body = rawBody.take(NoteRepository.MAX_BODY)
                val newId = viewModel.repository.saveNote(
                    id = 0L,
                    title = title,
                    body = body,
                    courseId = null
                )
                if (newId > 0L) {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_note_imported))
                } else {
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_could_not_read_file))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snackbarHostState.showSnackbar(context.getString(R.string.msg_could_not_read_file))
            }
        }
    }
}