package com.frederikberg.mailverdict.mailboxes

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.BulkActionResponse
import com.frederikberg.mailverdict.contract.SelectionSnapshotResponse
import com.frederikberg.mailverdict.kit.actions.FolderActions
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object FolderActionTags {
    const val CONFIRM = "folder-action-confirm"
    const val CANCEL = "folder-action-cancel"
    const val NAME_FIELD = "folder-action-name"
    const val MESSAGE_OK = "folder-action-ok"
}

/** The folder a command is about. */
data class FolderTarget(
    val accountId: String,
    val folderId: String,
    val name: String,
    val totalCount: Int,
)

private sealed interface FolderDialog {
    data class ConfirmEmpty(
        val target: FolderTarget,
        val snapshot: SelectionSnapshotResponse,
    ) : FolderDialog

    data class ConfirmMarkRead(
        val target: FolderTarget,
    ) : FolderDialog

    data class ConfirmDelete(
        val target: FolderTarget,
    ) : FolderDialog

    data class NewFolder(
        val accountId: String,
        val parentId: String?,
    ) : FolderDialog

    data class Message(
        val text: String,
    ) : FolderDialog
}

/**
 * Runs the folder-wide commands and owns their dialogs, one instance per screen: a count is asked for
 * before anything destructive is confirmed, a refusal from the server is shown as its own message, and
 * [onChanged] runs after anything that changed what a folder holds.
 */
class FolderActionsHost(
    private val actions: FolderActions,
    private val scope: CoroutineScope,
    private val onChanged: suspend () -> Unit,
) {
    private var dialog by mutableStateOf<FolderDialog?>(null)

    /** Which mails were unread is not remembered, so it cannot be undone and is asked about. */
    fun askMarkAllRead(target: FolderTarget) {
        dialog = FolderDialog.ConfirmMarkRead(target)
    }

    fun askEmpty(target: FolderTarget) =
        scope.launch {
            attempt {
                val snapshot = actions.countForEmptying(target.accountId, target.folderId)
                dialog = FolderDialog.ConfirmEmpty(target, snapshot)
            }
        }

    fun askDelete(target: FolderTarget) {
        dialog = FolderDialog.ConfirmDelete(target)
    }

    fun askNew(
        accountId: String,
        parentId: String?,
    ) {
        dialog = FolderDialog.NewFolder(accountId, parentId)
    }

    private fun launchAction(block: suspend () -> Any?) =
        scope.launch {
            attempt {
                val result = block()
                onChanged()
                if (result is BulkActionResponse) {
                    FolderActions.failure(result)?.let { dialog = FolderDialog.Message(it) }
                }
            }
        }

    private suspend fun attempt(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            dialog = FolderDialog.Message(e.userMessage)
        }
    }

    @Composable
    fun Dialogs() {
        when (val current = dialog) {
            null -> Unit
            is FolderDialog.ConfirmEmpty ->
                ConfirmDialog(
                    title = stringResource(R.string.folder_empty_title),
                    text =
                        if (current.snapshot.count == 0) {
                            stringResource(R.string.folder_empty_nothing, current.target.name)
                        } else {
                            pluralStringResource(
                                R.plurals.folder_empty_text,
                                current.snapshot.count,
                                current.target.name,
                                current.snapshot.count,
                            )
                        },
                    confirm = stringResource(R.string.folder_empty_confirm).takeIf { current.snapshot.count > 0 },
                ) {
                    dialog = null
                    launchAction {
                        actions.emptyFolder(
                            current.target.accountId,
                            current.target.folderId,
                            current.snapshot,
                        )
                    }
                }
            is FolderDialog.ConfirmMarkRead ->
                ConfirmDialog(
                    title = stringResource(R.string.folder_mark_read_title),
                    text = stringResource(R.string.folder_mark_read_text, current.target.name),
                    confirm = stringResource(R.string.maillist_mark_all_read),
                    destructive = false,
                ) {
                    dialog = null
                    launchAction { actions.markAllAsRead(current.target.accountId, current.target.folderId) }
                }
            is FolderDialog.ConfirmDelete ->
                ConfirmDialog(
                    title = stringResource(R.string.folder_delete_title),
                    text =
                        pluralStringResource(
                            R.plurals.folder_delete_text,
                            current.target.totalCount,
                            current.target.name,
                            current.target.totalCount,
                        ),
                    confirm = stringResource(R.string.folder_delete_confirm),
                ) {
                    dialog = null
                    launchAction { actions.deleteFolder(current.target.folderId, current.target.totalCount) }
                }
            is FolderDialog.NewFolder -> NewFolderDialog(current)
            is FolderDialog.Message ->
                ConfirmDialog(title = stringResource(R.string.folder_failed_title), text = current.text, confirm = null)
        }
    }

    /** [confirm] null shows the text with a plain OK instead of a choice. */
    @Composable
    private fun ConfirmDialog(
        title: String,
        text: String,
        confirm: String?,
        destructive: Boolean = true,
        onConfirm: () -> Unit = {},
    ) {
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = {
                if (confirm != null) {
                    TextButton(onClick = onConfirm, modifier = Modifier.testTag(FolderActionTags.CONFIRM)) {
                        Text(
                            confirm,
                            color =
                                if (destructive) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                        )
                    }
                } else {
                    TextButton(onClick = { dialog = null }, modifier = Modifier.testTag(FolderActionTags.MESSAGE_OK)) {
                        Text(stringResource(R.string.folder_ok))
                    }
                }
            },
            dismissButton =
                if (confirm != null) {
                    {
                        TextButton(onClick = { dialog = null }, modifier = Modifier.testTag(FolderActionTags.CANCEL)) {
                            Text(stringResource(R.string.actions_cancel))
                        }
                    }
                } else {
                    null
                },
        )
    }

    @Composable
    private fun NewFolderDialog(current: FolderDialog.NewFolder) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.folder_new_title)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.folder_new_name)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.testTag(FolderActionTags.NAME_FIELD),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        dialog = null
                        launchAction { actions.createFolder(current.accountId, name, current.parentId) }
                    },
                    modifier = Modifier.testTag(FolderActionTags.CONFIRM),
                ) { Text(stringResource(R.string.folder_new_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }, modifier = Modifier.testTag(FolderActionTags.CANCEL)) {
                    Text(stringResource(R.string.actions_cancel))
                }
            },
        )
    }
}

@Composable
fun rememberFolderActionsHost(
    actions: FolderActions,
    onChanged: suspend () -> Unit,
): FolderActionsHost {
    val scope = rememberCoroutineScope()
    return remember(actions, scope) { FolderActionsHost(actions, scope, onChanged) }
}
