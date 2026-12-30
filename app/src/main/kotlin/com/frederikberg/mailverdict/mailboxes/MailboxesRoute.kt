package com.frederikberg.mailverdict.mailboxes

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.ai.rememberAiProviders
import com.frederikberg.mailverdict.kit.actions.FolderActions
import com.frederikberg.mailverdict.kit.compose.UnsentMail
import com.frederikberg.mailverdict.kit.compose.UnsentMailStore
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesFolderRow
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesStore
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesUnifiedRow
import com.frederikberg.mailverdict.maillist.mailArea
import com.frederikberg.mailverdict.security.WaysInCardState
import kotlinx.coroutines.launch

private fun MailboxesFolderRow.target() = FolderTarget(accountId, id, displayName, totalCount)

/**
 * The overview wired to its store: one store per connection, live while the screen is on, health
 * polled only while it is visible.
 */
@Composable
fun MailboxesRoute(
    graph: AppGraph,
    connection: Connection,
    onOpenFolder: (MailboxesFolderRow) -> Unit,
    onOpenUnified: (MailboxesUnifiedRow) -> Unit,
    onOpenSettings: () -> Unit,
    alertBadge: Int = 0,
    onOpenSearch: () -> Unit = {},
    onOpenAlerts: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenSecurity: () -> Unit = {},
    entries: List<MailboxesEntry> = emptyList(),
    onSetupChat: (chatId: String) -> Unit = {},
    onAddByHand: () -> Unit = {},
    unsent: UnsentMailStore? = null,
    onOpenUnsent: (UnsentMail) -> Unit = {},
    notices: @Composable () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    bottomInset: Dp = 0.dp,
) {
    val store =
        remember(connection) {
            MailboxesStore(
                connection.api,
                graph.appScope,
                graph.preferences,
                cache = graph.mailArea(connection).cache,
            ).also {
                it.follow(connection.liveEventHub.events, connection.liveEventHub.pathRestored)
            }
        }
    val folders = rememberFolderActionsHost(remember(connection) { FolderActions(connection.api) }) { store.load() }
    val state by store.state.collectAsState()
    val waysIn by connection.waysIn.state.collectAsState()
    val reachability by connection.reachability.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val unsentMails =
        unsent
            ?.mails
            ?.collectAsState()
            ?.value
            .orEmpty()

    LaunchedEffect(store) { store.load() }
    LaunchedEffect(unsent) { unsent?.refresh() }
    DisposableEffect(store) {
        store.startSyncStatusPolling()
        onDispose { store.stopSyncStatusPolling() }
    }

    if (!state.hasAnyAccount) {
        FirstOpenRoute(graph, connection, onOpenSettings, onSetupChat, onAddByHand)
        return
    }
    MailboxesScreen(
        state = state,
        refreshing = refreshing,
        offline = OfflineNotice.make(reachability),
        onRefresh = {
            scope.launch {
                refreshing = true
                store.load()
                refreshing = false
            }
        },
        onToggleCollapsed = store::toggleCollapsed,
        onOpenFolder = onOpenFolder,
        onOpenUnified = onOpenUnified,
        onOpenSettings = onOpenSettings,
        alertBadge = alertBadge,
        onOpenSearch = onOpenSearch,
        onOpenAlerts = onOpenAlerts,
        onOpenAccounts = onOpenAccounts,
        entries = entries,
        unsent = unsentMails,
        notices = notices,
        onOpenUnsent = onOpenUnsent,
        onRemoveUnsent = { unsent?.remove(it) },
        waysInCard =
            if (waysIn.showsCard) {
                val custody = waysIn.unlock?.waysIn?.custody == true
                WaysInCardState(custody, onOpenSecurity, connection.waysIn::later)
            } else {
                null
            },
        ai = rememberAiProviders(graph, connection),
        folderCommands =
            FolderCommands(
                markAllRead = { folders.askMarkAllRead(it.target()) },
                empty = { folders.askEmpty(it.target()) },
                newInside = { folders.askNew(it.accountId, it.id) },
                delete = { folders.askDelete(it.target()) },
                newFolder = { folders.askNew(it, null) },
            ),
        listState = listState,
        floatingActionButton = floatingActionButton,
        snackbarHost = snackbarHost,
        bottomInset = bottomInset,
    )
    folders.Dialogs()
}
