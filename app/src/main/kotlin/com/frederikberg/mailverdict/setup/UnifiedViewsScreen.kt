package com.frederikberg.mailverdict.setup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.contract.UnifiedFolderResponse
import com.frederikberg.mailverdict.kit.format.folderDisplayName
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.settings.UnifiedSetupState
import com.frederikberg.mailverdict.ui.DragGrip
import com.frederikberg.mailverdict.ui.EmojiPickerDialog
import com.frederikberg.mailverdict.ui.ReorderRow
import com.frederikberg.mailverdict.ui.ReorderableList
import com.frederikberg.mailverdict.ui.SectionTitle
import kotlinx.coroutines.launch

object UnifiedViewsTags {
    const val LIST = "unified-views-list"
    const val ERROR = "unified-views-error"
    const val NEW_NAME = "unified-views-new-name"
    const val ADD = "unified-views-add"
    const val RENAME_FIELD = "unified-views-rename-field"
    const val RENAME_SAVE = "unified-views-rename-save"
    const val CONFIRM_DELETE = "unified-views-delete-confirm"

    fun row(id: String) = "unified-view:$id"

    fun emoji(id: String) = "unified-view-emoji:$id"

    fun grip(id: String) = "unified-view-grip:$id"

    fun menu(id: String) = "unified-view-menu:$id"

    fun menuRename(id: String) = "unified-view-rename:$id"

    fun menuDelete(id: String) = "unified-view-delete:$id"

    fun folder(id: String) = "unified-folder:$id"

    fun folderChoice(viewId: String) = "unified-folder-choice:$viewId"
}

/** What the unified views screen asks of its store; each write answers how it ended so the screen can say so. */
class UnifiedViewsCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val create: suspend (name: String) -> WriteOutcome,
    val rename: suspend (viewId: String, name: String) -> WriteOutcome,
    val setEmoji: suspend (viewId: String, emoji: String?) -> WriteOutcome,
    val delete: suspend (viewId: String) -> WriteOutcome,
    val move: suspend (viewId: String, to: Int) -> WriteOutcome,
    val toggleFolderView: suspend (folderId: String, viewId: String) -> WriteOutcome,
)

/**
 * The unified views' setup: each view's icon, name and place in the sidebar, then, per account, which
 * views every folder belongs to. Every change is saved as it is made; a refusal is said in a snackbar and
 * the screen shows what the server holds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedViewsScreen(
    state: UnifiedSetupState,
    snackbar: SnackbarHostState,
    callbacks: UnifiedViewsCallbacks,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var newName by rememberSaveable { mutableStateOf("") }
    var newNameError by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingFor by rememberSaveable { mutableStateOf<String?>(null) }

    fun report(outcome: WriteOutcome) {
        if (outcome is WriteOutcome.Failed) {
            scope.launch {
                snackbar.showSnackbar(
                    resources.getString(R.string.unified_views_not_saved, outcome.message),
                )
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.unified_views_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        ReorderableList(
            items = state.views,
            key = { it.id },
            onMove = { from, to -> scope.launch { report(callbacks.move(state.views[from].id, to)) } },
            moveUpLabel = stringResource(R.string.unified_views_move_up),
            moveDownLabel = stringResource(R.string.unified_views_move_down),
            modifier = Modifier.padding(padding).fillMaxSize().testTag(UnifiedViewsTags.LIST),
            header = {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.unified_views_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.errorMessage?.let { message ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag(UnifiedViewsTags.ERROR),
                        ) {
                            Text(
                                stringResource(R.string.unified_views_error, message),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = callbacks.onRetry,
                            ) { Text(stringResource(R.string.unified_views_retry)) }
                        }
                    }
                    if (state.isLoading && !state.hasLoaded) {
                        Box(
                            Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                    }
                }
            },
            footer = {
                if (state.hasLoaded) {
                    AddRow(
                        name = newName,
                        error = newNameError,
                        onName = {
                            newName = it
                            newNameError = null
                        },
                        onAdd = {
                            val name = newName.trim()
                            if (name.isNotEmpty()) {
                                scope.launch {
                                    val outcome = callbacks.create(name)
                                    if (outcome.isDone) {
                                        newName = ""
                                        newNameError = null
                                    } else if (outcome is WriteOutcome.Failed) {
                                        newNameError =
                                            if (outcome.isConflict) {
                                                resources.getString(R.string.unified_views_exists, name)
                                            } else {
                                                outcome.message
                                            }
                                    }
                                }
                            }
                        },
                    )
                    if (state.views.isEmpty()) {
                        Text(
                            stringResource(R.string.unified_views_none),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    } else {
                        state.accounts.forEach { account ->
                            val folders = state.orderedFolders(account.id)
                            SectionTitle(
                                stringResource(R.string.unified_views_folders_heading, account.name),
                                Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                            )
                            if (folders.isEmpty()) {
                                Text(
                                    stringResource(R.string.unified_views_no_folders),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            folders.forEach { folder ->
                                FolderRow(folder, state.views) { viewId ->
                                    scope.launch { report(callbacks.toggleFolderView(folder.id, viewId)) }
                                }
                            }
                        }
                    }
                }
            },
        ) { view, reorder ->
            ViewRow(
                view = view,
                reorder = reorder,
                onPickEmoji = { pickingFor = view.id },
                onRename = { renaming = view.id },
                onDelete = { deleting = view.id },
            )
        }
    }

    val renamingView = state.views.firstOrNull { it.id == renaming }
    if (renamingView != null) {
        RenameDialog(
            current = renamingView.unifiedName,
            onDismiss = { renaming = null },
            onSave = { name ->
                renaming = null
                scope.launch { report(callbacks.rename(renamingView.id, name)) }
            },
        )
    }
    val deletingView = state.views.firstOrNull { it.id == deleting }
    if (deletingView != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.unified_views_delete_title, deletingView.unifiedName)) },
            text = { Text(stringResource(R.string.unified_views_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        scope.launch { report(callbacks.delete(deletingView.id)) }
                    },
                    modifier = Modifier.testTag(UnifiedViewsTags.CONFIRM_DELETE),
                ) {
                    Text(
                        stringResource(R.string.unified_views_delete_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val pickingView = state.views.firstOrNull { it.id == pickingFor }
    if (pickingView != null) {
        EmojiPickerDialog(
            title = stringResource(R.string.unified_views_pick_icon),
            current = pickingView.emoji,
            onDismiss = { pickingFor = null },
            onPick = { emoji ->
                pickingFor = null
                scope.launch { report(callbacks.setEmoji(pickingView.id, emoji)) }
            },
        )
    }
}

@Composable
private fun ViewRow(
    view: UnifiedFolderResponse,
    reorder: ReorderRow,
    onPickEmoji: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag(UnifiedViewsTags.row(view.id))) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 4.dp, end = 4.dp),
        ) {
            DragGrip(
                stringResource(R.string.unified_views_move, view.unifiedName),
                reorder,
                Modifier.testTag(UnifiedViewsTags.grip(view.id)),
            )
            TextButton(onClick = onPickEmoji, modifier = Modifier.testTag(UnifiedViewsTags.emoji(view.id))) {
                Text(view.emoji ?: "➕", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f).clickable(onClick = onRename).padding(vertical = 10.dp)) {
                Text(view.unifiedName, style = MaterialTheme.typography.bodyLarge)
                Text(
                    pluralStringResource(R.plurals.unified_views_folder_count, view.folders.size, view.folders.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag(UnifiedViewsTags.menu(view.id))) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.unified_views_menu, view.unifiedName),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.unified_views_rename)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                        modifier = Modifier.testTag(UnifiedViewsTags.menuRename(view.id)),
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.unified_views_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                        modifier = Modifier.testTag(UnifiedViewsTags.menuDelete(view.id)),
                    )
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun FolderRow(
    folder: FolderResponse,
    views: List<UnifiedFolderResponse>,
    onToggle: (viewId: String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val chosen = views.filter { it.id in folder.unifiedViewIds }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable { open = true }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag(UnifiedViewsTags.folder(folder.id)),
        ) {
            Text(
                folderDisplayName(folder.imapName, folder.displayName, folder.specialUse),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (chosen.isEmpty()) {
                    stringResource(R.string.unified_views_no_view)
                } else {
                    chosen.joinToString(", ") { it.unifiedName }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            views.forEach { view ->
                DropdownMenuItem(
                    text = { Text(view.unifiedName) },
                    leadingIcon = {
                        if (view.id in folder.unifiedViewIds) {
                            Icon(Icons.Filled.Check, contentDescription = null)
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                    },
                    onClick = {
                        open = false
                        onToggle(view.id)
                    },
                    modifier = Modifier.testTag(UnifiedViewsTags.folderChoice(view.id)),
                )
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun RenameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.unified_views_rename_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onSave(text.trim()) }),
                modifier = Modifier.fillMaxWidth().testTag(UnifiedViewsTags.RENAME_FIELD),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text.trim()) },
                enabled = text.isNotBlank() && text.trim() != current,
                modifier = Modifier.testTag(UnifiedViewsTags.RENAME_SAVE),
            ) { Text(stringResource(R.string.unified_views_rename_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AddRow(
    name: String,
    error: String?,
    onName: (String) -> Unit,
    onAdd: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = onName,
            label = { Text(stringResource(R.string.unified_views_name_label)) },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onAdd() }),
            modifier = Modifier.weight(1f).testTag(UnifiedViewsTags.NEW_NAME),
        )
        Button(
            onClick = onAdd,
            enabled = name.isNotBlank(),
            modifier = Modifier.padding(top = 8.dp).testTag(UnifiedViewsTags.ADD),
        ) { Text(stringResource(R.string.unified_views_add)) }
    }
}
