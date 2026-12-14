package com.frederikberg.mailverdict.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.FolderOrderItem
import com.frederikberg.mailverdict.kit.accounts.FolderOrderState
import com.frederikberg.mailverdict.kit.accounts.FolderOrderStore
import com.frederikberg.mailverdict.kit.format.folderDisplayName
import com.frederikberg.mailverdict.ui.DragGrip
import com.frederikberg.mailverdict.ui.ReorderableList

object FolderOrderTags {
    const val LIST = "folder-order-list"
    const val EMPTY = "folder-order-empty"
    const val ERROR = "folder-order-error"

    fun row(folderId: String) = "folder-order:$folderId"

    fun grip(folderId: String) = "folder-order-grip:$folderId"

    fun ai(folderId: String) = "folder-order-ai:$folderId"

    fun visible(folderId: String) = "folder-order-visible:$folderId"
}

class FolderOrderCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onMove: (folderId: String, toIndex: Int) -> Unit,
    val onVisible: (folderId: String, visible: Boolean) -> Unit,
    val onAi: (folderId: String, enabled: Boolean) -> Unit,
)

/**
 * One account's folders in the order the sidebar shows them. A handle drags a folder to its place; the
 * switch shows or hides it in the sidebar; the AI chip, on a folder that has one, says whether its new mail is
 * classified and searchable by meaning. Each change is saved as it is made.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderOrderScreen(
    state: FolderOrderState,
    snackbar: SnackbarHostState,
    callbacks: FolderOrderCallbacks,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.folder_order_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        ReorderableList(
            items = state.folders,
            key = { it.folderId },
            onMove = { from, to -> callbacks.onMove(state.folders[from].folderId, to) },
            moveUpLabel = stringResource(R.string.folder_order_move_up),
            moveDownLabel = stringResource(R.string.folder_order_move_down),
            modifier = Modifier.padding(padding).fillMaxSize().testTag(FolderOrderTags.LIST),
            header = { Header(state, callbacks) },
        ) { folder, reorder ->
            val name = folderDisplayName(folder.imapName, folder.displayName, folder.specialUse)
            Column(Modifier.fillMaxWidth().testTag(FolderOrderTags.row(folder.folderId))) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 4.dp, end = 16.dp),
                ) {
                    DragGrip(
                        stringResource(R.string.folder_order_move, name),
                        reorder,
                        Modifier.testTag(FolderOrderTags.grip(folder.folderId)),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            name,
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (folder.isVisible) null else TextDecoration.LineThrough,
                            color =
                                if (folder.isVisible) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                        if (folder.unreadCount > 0) {
                            Text(
                                stringResource(R.string.folder_order_unread, folder.unreadCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (FolderOrderStore.hasAiSwitch(folder)) AiChip(folder, name, callbacks)
                    val showing = stringResource(R.string.folder_order_visible, name)
                    Switch(
                        checked = folder.isVisible,
                        onCheckedChange = { callbacks.onVisible(folder.folderId, it) },
                        modifier =
                            Modifier
                                .semantics { contentDescription = showing }
                                .testTag(FolderOrderTags.visible(folder.folderId)),
                    )
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Header(
    state: FolderOrderState,
    callbacks: FolderOrderCallbacks,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.folder_order_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.errorMessage?.let {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag(FolderOrderTags.ERROR)) {
                Text(
                    stringResource(R.string.folder_order_error, it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = callbacks.onRetry) { Text(stringResource(R.string.folder_order_retry)) }
            }
        }
        when {
            state.isLoading && state.folders.isEmpty() -> CircularProgressIndicator()
            state.hasLoaded && state.folders.isEmpty() ->
                Text(stringResource(R.string.folder_order_empty), modifier = Modifier.testTag(FolderOrderTags.EMPTY))
        }
    }
}

@Composable
private fun AiChip(
    folder: FolderOrderItem,
    name: String,
    callbacks: FolderOrderCallbacks,
) {
    val description =
        stringResource(if (folder.pipelineEnabled) R.string.folder_order_ai_on else R.string.folder_order_ai_off, name)
    FilterChip(
        selected = folder.pipelineEnabled,
        onClick = { callbacks.onAi(folder.folderId, !folder.pipelineEnabled) },
        label = { Text(stringResource(R.string.folder_order_ai)) },
        modifier =
            Modifier
                .semantics { contentDescription = description }
                .testTag(FolderOrderTags.ai(folder.folderId)),
    )
}
