package com.frederikberg.mailverdict.maillist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.actions.ActionMenuItems
import com.frederikberg.mailverdict.actions.ActionTags
import com.frederikberg.mailverdict.actions.ConfirmDeleteForeverDialog
import com.frederikberg.mailverdict.actions.MovePickerSheet
import com.frederikberg.mailverdict.ai.rememberAiProviders
import com.frederikberg.mailverdict.calendar.rememberNow
import com.frederikberg.mailverdict.kit.actions.ActionGroup
import com.frederikberg.mailverdict.kit.actions.FolderActions
import com.frederikberg.mailverdict.kit.actions.MessageActionSet
import com.frederikberg.mailverdict.kit.actions.MoveTarget
import com.frederikberg.mailverdict.kit.actions.UiAction
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.maillist.ListScope
import com.frederikberg.mailverdict.kit.maillist.ListSelection
import com.frederikberg.mailverdict.kit.maillist.MailRowData
import com.frederikberg.mailverdict.kit.reader.UnifiedViewRef
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.mailboxes.FolderTarget
import com.frederikberg.mailverdict.mailboxes.rememberFolderActionsHost
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import kotlinx.coroutines.launch
import java.time.ZoneId

/** The list wired to its store. The store outlives this screen, so the reader and back find the rows, the window and the place where they were. */
@Composable
fun MailListRoute(
    graph: AppGraph,
    connection: Connection,
    scope: ListScope,
    title: String,
    aroundMessageId: String?,
    onBack: () -> Unit,
    onOpenMessage: (row: MailRowData, folderIds: Set<String>) -> Unit,
    onCompose: (ComposeIntent) -> Unit = {},
    onSearch: () -> Unit = {},
    notices: @Composable () -> Unit = {},
) {
    val area = remember(connection) { graph.mailArea(connection) }
    val store = remember(area, scope, aroundMessageId) { area.list(scope, aroundMessageId) }
    val state by store.state.collectAsState()
    val reachability by connection.reachability.collectAsState()
    val listState = rememberMailListState(state.identity, state.rows, store.savedViewport)
    val coroutines = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val queue by area.actions.state.collectAsState()
    var moving by remember { mutableStateOf<Set<String>?>(null) }
    var moveTargets by remember { mutableStateOf<List<MoveTarget>?>(null) }
    var confirmForever by remember { mutableStateOf<Set<String>?>(null) }
    var confirmWhole by remember { mutableStateOf<WholeAction?>(null) }
    val avatarPhotos = remember(connection) { graph.avatarPhotos(connection) }
    val photos by area.avatars.photos.collectAsState()
    val accountIds = remember(state.rows) { state.rows.mapTo(HashSet()) { it.accountId } }
    LaunchedEffect(accountIds) { area.avatars.ensure(accountIds) }

    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    LaunchedEffect(store, zone, now.atZone(zone).toLocalDate()) { store.datesTurned() }

    val folderActions =
        rememberFolderActionsHost(remember(connection) { FolderActions(connection.api) }) { store.refresh() }

    LaunchedEffect(store) {
        when (scope) {
            is ListScope.Folder -> area.recent.recordFolderView()
            is ListScope.Unified -> area.recent.recordUnifiedView(UnifiedViewRef(scope.viewId, scope.name))
        }
        store.start()
    }

    // A whole-folder selection is one account and one folder whatever rows are loaded; any other selection is its rows.
    fun accountsOf(ids: Set<String>): Set<String> {
        val whole = store.state.value.wholeSelection
        return if (whole != null) setOf(whole.accountId) else store.accountsOf(ids)
    }

    fun foldersOf(ids: Set<String>): Set<String> {
        val whole = store.state.value.wholeSelection
        return if (whole != null) setOf(whole.folderId) else store.foldersOf(ids)
    }

    // The folders a move can go to are read when the picker opens.
    LaunchedEffect(moving) {
        val ids = moving ?: return@LaunchedEffect
        moveTargets = null
        val account = accountsOf(ids).singleOrNull()
        moveTargets = account?.let { runCatching { area.moveTargets(it) }.getOrDefault(emptyList()) }.orEmpty()
    }

    fun run(
        action: UiAction,
        ids: Set<String>,
    ) {
        val whole = store.state.value.wholeSelection != null
        val asksFirst = action.action?.let { ListSelection.needsConfirmation(it) } == true
        when {
            action == UiAction.MoveTo -> moving = ids
            whole && asksFirst -> confirmWhole = WholeAction(action)
            whole -> coroutines.launch { store.performOnWholeSelection(action) }
            action == UiAction.DeleteForever -> confirmForever = ids
            else -> store.perform(action, ids)
        }
    }

    CompositionLocalProvider(LocalAvatarPhotos provides avatarPhotos) {
        MailListScreen(
            ai = rememberAiProviders(graph, connection),
            title = title,
            state = state,
            listState = listState,
            offline = OfflineNotice.make(reachability, state.savedCopyAtMs),
            refreshing = refreshing,
            onBack = onBack,
            onRefresh = {
                coroutines.launch {
                    refreshing = true
                    store.pullToRefresh()
                    refreshing = false
                }
            },
            onOpenRow = { row ->
                // A saved draft opens in the composer, the way the web opens it in its draft editor.
                if (row.isDraft) {
                    onCompose(ComposeIntent(ComposeIntent.Kind.Draft(row.id)))
                } else {
                    store.didOpen(row.id)
                    val folders =
                        when (scope) {
                            is ListScope.Folder -> setOf(scope.folderId)
                            is ListScope.Unified -> state.context.memberFolderIds.ifEmpty { setOf(row.folderId) }
                        }
                    onOpenMessage(row, folders)
                }
            },
            onLongPressRow = { store.startSelecting(it.id) },
            onToggleSelection = { store.toggleSelection(it.id) },
            onUnreadOnly = { coroutines.launch { store.setUnreadOnly(it) } },
            onThreaded = { coroutines.launch { store.setThreaded(it) } },
            onRetry = { coroutines.launch { store.retry() } },
            onLoadOlder = { coroutines.launch { store.loadOlder() } },
            onLoadNewer = { coroutines.launch { store.loadNewer() } },
            onJumpToLatest = { coroutines.launch { store.jumpToLatest() } },
            onSelectLoaded = store::selectLoaded,
            onSelectAll = { coroutines.launch { store.selectAll() } },
            onDeselectAll = store::deselectAll,
            onStartSelecting = store::startSelecting,
            photos = photos,
            onStopSelecting = store::stopSelecting,
            onLanded = { store.consumeLanding() },
            onViewport = { anchor -> anchor?.let(store::saveViewport) },
            onDismissNotice = store::dismissNotice,
            selectionActions = {
                val ids = state.selectedIds
                val context = store.actionContext(ids)
                val skip = if (accountsOf(ids).size > 1) setOf(UiAction.MoveTo) else emptySet()
                SelectionActions(MessageActionSet.groups(context), skip) { run(it, ids) }
            },
            actions =
                ListActions(
                    notices = area.actions.notices,
                    attention = queue.summary,
                    swipeEnd = { MessageActionSet.swipeEnd(store.actionContext(setOf(it.id))) },
                    swipeStart = { MessageActionSet.swipeStart(store.actionContext(setOf(it.id))) },
                    onSwipe = { row, action -> run(action, setOf(row.id)) },
                    onUndo = area.actions::undo,
                    onRetryAction = { area.actions.retry(listOf(it)) },
                ),
            onSearch = onSearch,
            notices = notices,
            onCompose = { onCompose(ComposeIntent(ComposeIntent.Kind.New((scope as? ListScope.Folder)?.accountId))) },
            moreMenu = { close ->
                if (scope is ListScope.Folder) {
                    val target = FolderTarget(scope.accountId, scope.folderId, title, state.context.totalCount ?: 0)
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.maillist_mark_all_read)) },
                        onClick = {
                            close()
                            folderActions.askMarkAllRead(target)
                        },
                        modifier = Modifier.testTag(MailListTags.MARK_ALL_READ),
                    )
                    if (FolderActions.canEmpty(state.rows.any { it.isGlacier })) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.maillist_empty_folder),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                close()
                                folderActions.askEmpty(target)
                            },
                            modifier = Modifier.testTag(MailListTags.EMPTY_FOLDER),
                        )
                    }
                }
            },
        )
    }
    folderActions.Dialogs()

    moving?.let { ids ->
        val account = accountsOf(ids).singleOrNull()
        val folders = foldersOf(ids)
        MovePickerSheet(
            targets = moveTargets,
            excludingFolderIds = if (folders.size == 1) folders else emptySet(),
            recentIds = account?.let(area.recentMoves::recentIds).orEmpty(),
            count = state.selectionCount.takeIf { store.state.value.wholeSelection != null } ?: ids.size,
            onPick = { target ->
                area.recentMoves.record(target.accountId, target.folderId)
                when {
                    // The picker already asked about the glacier, with the count; any other target asks here.
                    store.state.value.wholeSelection == null ->
                        store.perform(UiAction.MoveTo, ids, target.folderId, target.name, target.isGlacier)
                    target.isGlacier ->
                        coroutines.launch {
                            store.performOnWholeSelection(
                                UiAction.MoveTo,
                                target.folderId,
                                target.name,
                            )
                        }
                    else -> confirmWhole = WholeAction(UiAction.MoveTo, target.folderId, target.name)
                }
                moving = null
            },
            onDismiss = { moving = null },
        )
    }
    confirmWhole?.let { pending ->
        ConfirmWholeSelectionDialog(
            action = pending.action,
            count = state.selectionCount,
            onConfirm = {
                confirmWhole = null
                coroutines.launch {
                    store.performOnWholeSelection(
                        pending.action,
                        pending.targetFolderId,
                        pending.targetName,
                    )
                }
            },
            onDismiss = { confirmWhole = null },
        )
    }
    confirmForever?.let { ids ->
        ConfirmDeleteForeverDialog(
            count = ids.size,
            onConfirm = {
                store.perform(UiAction.DeleteForever, ids)
                confirmForever = null
            },
            onDismiss = { confirmForever = null },
        )
    }
}

/** An action on a whole-folder selection waiting for its count to be confirmed; [targetFolderId] is where a move goes. */
private data class WholeAction(
    val action: UiAction,
    val targetFolderId: String? = null,
    val targetName: String? = null,
)

/** Archive and Delete at hand, the rest of what the selection allows behind a menu. */
@Composable
fun RowScope.SelectionActions(
    groups: List<ActionGroup>,
    skip: Set<UiAction>,
    onAction: (UiAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val destructive = groups.firstOrNull { it.kind == ActionGroup.Kind.Destructive }?.actions?.firstOrNull()
    val archives = groups.any { UiAction.Archive in it.actions }
    if (archives) {
        IconButton(
            onClick = { onAction(UiAction.Archive) },
            modifier = Modifier.testTag(ActionTags.menu(UiAction.Archive)),
        ) {
            Icon(painterResource(R.drawable.ic_mail_archive), contentDescription = UiAction.Archive.title)
        }
    }
    if (destructive != null) {
        IconButton(onClick = { onAction(destructive) }, modifier = Modifier.testTag(ActionTags.menu(destructive))) {
            Icon(Icons.Default.Delete, contentDescription = destructive.title)
        }
    }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(MailListTags.SELECTION_MENU)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.maillist_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ActionMenuItems(
                groups = groups.filter { it.kind != ActionGroup.Kind.Destructive },
                skip = skip + UiAction.Archive,
                onAction = {
                    open = false
                    onAction(it)
                },
            )
        }
    }
}
