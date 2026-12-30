package com.frederikberg.mailverdict.mailboxes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.ai.AiProviderQuestion
import com.frederikberg.mailverdict.ai.AiProviderTags
import com.frederikberg.mailverdict.ai.AiProvidersUi
import com.frederikberg.mailverdict.alerts.AlertBell
import com.frederikberg.mailverdict.contract.FolderKind
import com.frederikberg.mailverdict.kit.accounts.AccountProblem
import com.frederikberg.mailverdict.kit.actions.FolderActions
import com.frederikberg.mailverdict.kit.compose.UnsentMail
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.stores.mailboxes.AccountConnectionState
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesAccountSection
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesFolderRow
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesState
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesSupport
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesUnifiedRow
import com.frederikberg.mailverdict.security.WaysInCard
import com.frederikberg.mailverdict.security.WaysInCardState
import com.frederikberg.mailverdict.security.WaysInCardTags
import com.frederikberg.mailverdict.ui.NavigationRow
import com.frederikberg.mailverdict.ui.OfflineLine
import java.time.Instant

/** What a long press on a folder row or an account header offers; null where the screen offers none. */
class FolderCommands(
    val markAllRead: (MailboxesFolderRow) -> Unit,
    val empty: (MailboxesFolderRow) -> Unit,
    val newInside: (MailboxesFolderRow) -> Unit,
    val delete: (MailboxesFolderRow) -> Unit,
    val newFolder: (accountId: String) -> Unit,
)

object MailboxesTags {
    const val LIST = "mailboxes-list"
    const val SETTINGS = "mailboxes-settings"
    const val SEARCH = "mailboxes-search"
    const val ACCOUNTS = "mailboxes-accounts"
    const val TOTAL = "mailboxes-total"

    fun unsent(id: String) = "unsent:$id"

    fun removeUnsent(id: String) = "unsent-remove:$id"

    const val CONFIRM_REMOVE_UNSENT = "unsent-remove-confirm"

    fun entry(id: String) = "entry:$id"

    fun folder(id: String) = "folder:$id"

    fun unified(id: String) = "unified:$id"

    fun header(key: String) = "header:$key"

    fun folderMenu(action: String) = "folder-menu:$action"

    const val ACCOUNT_NEW_FOLDER = "account-new-folder"
}

/**
 * The root screen: the unified views, then one collapsible section per account with its folders and
 * counts. A few dozen uniform rows at most, so every row is composed and the list only has to keep
 * its identity: rows are keyed by id, so a count changing under the reader moves nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MailboxesScreen(
    state: MailboxesState,
    refreshing: Boolean,
    offline: OfflineNotice?,
    onRefresh: () -> Unit,
    onToggleCollapsed: (String) -> Unit,
    onOpenFolder: (MailboxesFolderRow) -> Unit,
    onOpenUnified: (MailboxesUnifiedRow) -> Unit,
    onOpenSettings: () -> Unit,
    alertBadge: Int = 0,
    onOpenSearch: () -> Unit = {},
    onOpenAlerts: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    entries: List<MailboxesEntry> = emptyList(),
    /** Mail begun on this phone and never sent, each by name until it is opened or removed. */
    unsent: List<UnsentMail> = emptyList(),
    onOpenUnsent: (UnsentMail) -> Unit = {},
    onRemoveUnsent: (UnsentMail) -> Unit = {},
    /** What is said above everything: mail that was not sent. */
    notices: @Composable () -> Unit = {},
    /** The card about ways back in; null while it does not show. */
    waysInCard: WaysInCardState? = null,
    /** The question about AI providers; nothing shows while none is open. */
    ai: AiProvidersUi? = null,
    folderCommands: FolderCommands? = null,
    listState: LazyListState = rememberLazyListState(),
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    /** Room at the list's end, so its last rows scroll clear of what floats over its bottom. */
    bottomInset: Dp = 0.dp,
) {
    var removing by remember { mutableStateOf<UnsentMail?>(null) }
    removing?.let { mail ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.unsent_remove_title)) },
            text = {
                val words = if (mail.outboxId == null) R.string.unsent_remove_text else R.string.unsent_remove_taken_up
                Text(stringResource(words, mail.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        removing = null
                        onRemoveUnsent(mail)
                    },
                    modifier = Modifier.testTag(MailboxesTags.CONFIRM_REMOVE_UNSENT),
                ) { Text(stringResource(R.string.unsent_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text(stringResource(R.string.compose_cancel)) }
            },
        )
    }
    Scaffold(
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.mailboxes_title)) },
                    actions = {
                        IconButton(onClick = onOpenSearch, modifier = Modifier.testTag(MailboxesTags.SEARCH)) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search_title))
                        }
                        AlertBell(alertBadge, onOpenAlerts)
                        IconButton(onClick = onOpenSettings, modifier = Modifier.testTag(MailboxesTags.SETTINGS)) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = stringResource(R.string.mailboxes_settings),
                            )
                        }
                    },
                )
                OfflineLine(offline)
                notices()
            }
        },
        floatingActionButton = floatingActionButton,
        snackbarHost = snackbarHost,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = bottomInset),
                    modifier = Modifier.fillMaxSize().testTag(MailboxesTags.LIST),
                ) {
                    banner(state, onRefresh)
                    // One card at a time: the question about AI providers goes first.
                    if (ai != null && ai.state.open.isNotEmpty()) {
                        item(key = AiProviderTags.QUESTION) { AiProviderQuestion(ai) }
                    } else {
                        waysInCard?.let {
                            item(key = WaysInCardTags.CARD) { WaysInCard(it.custody, it.onOpen, it.onLater) }
                        }
                    }
                    unsentSection(unsent, onOpenUnsent) { removing = it }
                    if (state.isLoading) loadingRow() else unifiedSection(state, onToggleCollapsed, onOpenUnified)
                    state.accountSections.forEach {
                        accountSection(
                            it,
                            state,
                            onToggleCollapsed,
                            onOpenFolder,
                            folderCommands,
                        )
                    }
                    entriesSection(entries)
                    item(key = "accounts-row") {
                        HorizontalDivider()
                        NavigationRow(
                            stringResource(R.string.mailboxes_accounts_row),
                            null,
                            onOpenAccounts,
                            Modifier.testTag(MailboxesTags.ACCOUNTS),
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.banner(
    state: MailboxesState,
    onRetry: () -> Unit,
) {
    state.loadError?.let { error ->
        item(key = "load-error") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    stringResource(R.string.mailboxes_load_error, error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text(stringResource(R.string.mailboxes_retry)) }
            }
        }
    }
}

/** Neither the server nor a saved copy has said yet what there is. */
private fun LazyListScope.loadingRow() =
    item(key = "loading") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(
                stringResource(R.string.mailboxes_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

private fun LazyListScope.unsentSection(
    mails: List<UnsentMail>,
    onOpen: (UnsentMail) -> Unit,
    onRemove: (UnsentMail) -> Unit,
) {
    if (mails.isEmpty()) return
    item(key = "unsent-header") {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            Text(stringResource(R.string.unsent_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.unsent_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    items(mails, key = { MailboxesTags.unsent(it.id) }) { mail ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .testTag(MailboxesTags.unsent(mail.id))
                    .fillMaxWidth()
                    .clickable { onOpen(mail) }
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (mail.mayHaveArrived) stringResource(R.string.unsent_maybe_sent, mail.title) else mail.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                )
                val saved = MailFormat.listDate(Instant.ofEpochMilli(mail.savedAtMs).toString())
                Text(
                    listOf(mail.detail, saved).filter { it.isNotEmpty() }.joinToString(" · "),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { onRemove(mail) }, modifier = Modifier.testTag(MailboxesTags.removeUnsent(mail.id))) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.unsent_remove))
            }
        }
    }
}

private fun LazyListScope.unifiedSection(
    state: MailboxesState,
    onToggleCollapsed: (String) -> Unit,
    onOpen: (MailboxesUnifiedRow) -> Unit,
) {
    val collapsed = state.isCollapsed(MailboxesSupport.UNIFIED_KEY)
    item(key = MailboxesTags.header(MailboxesSupport.UNIFIED_KEY)) {
        SectionHeader(
            collapsed,
            { onToggleCollapsed(MailboxesSupport.UNIFIED_KEY) },
            Modifier.testTag(MailboxesTags.header(MailboxesSupport.UNIFIED_KEY)),
        ) {
            Text(stringResource(R.string.mailboxes_unified), style = MaterialTheme.typography.titleSmall)
        }
    }
    if (collapsed) return
    if (state.unifiedRows.isEmpty() && !state.isLoading && state.loadError == null) {
        item(key = "no-unified") {
            Text(
                stringResource(R.string.mailboxes_no_unified),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
    items(state.unifiedRows, key = { MailboxesTags.unified(it.id) }) { row ->
        RowLine(
            leading = { Text(row.emoji ?: "📥") },
            title = row.name,
            trailing = row.contributingAccountEmojis.takeIf { it.size > 1 }?.joinToString(""),
            badge = row.unreadCount,
            total = MailboxesSupport.shownTotal(null, row.totalCount, state.showFolderTotals),
            modifier = Modifier.testTag(MailboxesTags.unified(row.id)).clickable { onOpen(row) },
        )
    }
}

private fun LazyListScope.accountSection(
    section: MailboxesAccountSection,
    state: MailboxesState,
    onToggleCollapsed: (String) -> Unit,
    onOpenFolder: (MailboxesFolderRow) -> Unit,
    commands: FolderCommands?,
) {
    val collapsed = state.isCollapsed(section.collapseKey)
    item(key = MailboxesTags.header(section.collapseKey)) {
        var menu by remember { mutableStateOf(false) }
        Box {
            SectionHeader(
                collapsed,
                { onToggleCollapsed(section.collapseKey) },
                Modifier.testTag(MailboxesTags.header(section.collapseKey)),
                onLongClick = commands?.let { { menu = true } },
            ) {
                section.emoji?.let { Text("$it ") }
                Text(section.name, style = MaterialTheme.typography.titleSmall)
                when (section.connectionState) {
                    AccountConnectionState.Ok -> Unit
                    AccountConnectionState.Retrying -> Chip(stringResource(R.string.mailboxes_chip_retrying), false)
                    AccountConnectionState.NeverConnected -> Chip(stringResource(R.string.mailboxes_chip_error), true)
                }
            }
            if (commands != null) {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folder_new)) },
                        onClick = {
                            menu = false
                            commands.newFolder(section.id)
                        },
                        modifier = Modifier.testTag(MailboxesTags.ACCOUNT_NEW_FOLDER),
                    )
                }
            }
        }
    }
    if (collapsed) return
    if (section.connectionState == AccountConnectionState.NeverConnected) {
        item(key = "never-connected:${section.id}") {
            Text(
                section.stateError?.let(AccountProblem::sentence) ?: stringResource(R.string.mailboxes_account_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        return
    }
    items(section.folders, key = { MailboxesTags.folder(it.id) }) { folder ->
        var menu by remember { mutableStateOf(false) }
        Box {
            RowLine(
                leading = { Text(folderGlyph(folder)) },
                title = folder.displayName,
                trailing = null,
                badge = folder.badgeCount,
                total = MailboxesSupport.shownTotal(folder.specialUse, folder.totalCount, state.showFolderTotals),
                modifier =
                    Modifier.testTag(MailboxesTags.folder(folder.id)).combinedClickable(
                        onClick = { onOpenFolder(folder) },
                        onLongClick = commands?.let { { menu = true } },
                    ),
            )
            if (commands != null) {
                FolderMenu(folder, menu, { menu = false }, commands)
            }
        }
    }
}

private fun LazyListScope.entriesSection(entries: List<MailboxesEntry>) {
    if (entries.isEmpty()) return
    item(key = "entries-divider") { HorizontalDivider() }
    items(entries, key = { MailboxesTags.entry(it.id) }) { entry ->
        RowLine(
            leading = { Icon(entry.icon, contentDescription = null) },
            title = entry.label,
            trailing = null,
            badge = entry.badge,
            modifier = Modifier.testTag(MailboxesTags.entry(entry.id)).clickable(onClick = entry.onClick),
            action = entry.action,
        )
    }
}

@Composable
private fun FolderMenu(
    folder: MailboxesFolderRow,
    expanded: Boolean,
    onDismiss: () -> Unit,
    commands: FolderCommands,
) {
    @Composable
    fun item(
        tag: String,
        label: Int,
        destructive: Boolean = false,
        action: (MailboxesFolderRow) -> Unit,
    ) = DropdownMenuItem(
        text = {
            Text(
                stringResource(label),
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        },
        onClick = {
            onDismiss()
            action(folder)
        },
        modifier = Modifier.testTag(MailboxesTags.folderMenu(tag)),
    )
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            folder.displayName,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        item("mark-all-read", R.string.maillist_mark_all_read, action = commands.markAllRead)
        if (FolderActions.canEmpty(folder.isGlacier)) {
            item("empty", R.string.maillist_empty_folder, destructive = true, action = commands.empty)
        }
        if (!folder.isGlacier) item("new-inside", R.string.folder_new_inside, action = commands.newInside)
        if (FolderActions.canDelete(folder.specialUse, folder.isGlacier)) {
            item("delete", R.string.folder_delete, destructive = true, action = commands.delete)
        }
    }
}

private fun folderGlyph(folder: MailboxesFolderRow): String =
    when {
        folder.kind == FolderKind.Glacier -> "❄️"
        folder.specialUse == "inbox" -> "📥"
        folder.specialUse == "drafts" -> "📝"
        folder.specialUse == "sent" -> "📤"
        folder.specialUse == "archive" -> "🗄️"
        folder.specialUse == "junk" -> "🚫"
        folder.specialUse == "trash" -> "🗑️"
        else -> "📁"
    }

@Composable
private fun SectionHeader(
    collapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    title: @Composable () -> Unit,
) {
    Column(modifier) {
        HorizontalDivider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = onToggle,
                        onLongClick = onLongClick,
                    ).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) { title() }
            Icon(
                if (collapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                contentDescription =
                    stringResource(if (collapsed) R.string.mailboxes_expand else R.string.mailboxes_collapse),
            )
        }
    }
}

@Composable
private fun RowLine(
    leading: @Composable () -> Unit,
    title: String,
    trailing: String?,
    badge: Int,
    modifier: Modifier = Modifier,
    total: Int? = null,
    action: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        leading()
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        trailing?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        Box(Modifier.weight(1f))
        action?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        if (badge > 0) Chip("$badge", false)
        if (total != null) FolderTotal(total)
    }
}

/** A row's total message count, dimmed, in a column of one width so the totals of every row line up with or without a badge before them. */
@Composable
private fun FolderTotal(total: Int) {
    val description = pluralStringResource(R.plurals.mailboxes_total_description, total, total)
    Text(
        MailboxesSupport.shortCount(total),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier =
            Modifier
                .widthIn(min = 40.dp)
                .semantics { contentDescription = description }
                .testTag(MailboxesTags.TOTAL),
    )
}

@Composable
private fun Chip(
    text: String,
    error: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (error) colors.errorContainer else colors.secondaryContainer,
        modifier = Modifier.padding(start = 8.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (error) colors.onErrorContainer else colors.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
