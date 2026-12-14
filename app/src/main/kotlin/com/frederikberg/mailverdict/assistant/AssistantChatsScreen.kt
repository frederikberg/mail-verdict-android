package com.frederikberg.mailverdict.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.AssistantUnavailableReason
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.contract.ChatStatus
import com.frederikberg.mailverdict.contract.ChatSummary
import com.frederikberg.mailverdict.kit.assistant.AssistantChatsState
import com.frederikberg.mailverdict.kit.assistant.canChat
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object AssistantChatsTags {
    const val LIST = "assistant-chats-list"
    const val NEW = "assistant-chats-new"
    const val MENU = "assistant-chats-menu"
    const val MENU_SETTINGS = "assistant-chats-menu-settings"
    const val MENU_ADD_ACCOUNT = "assistant-chats-menu-add-account"
    const val MENU_DESCRIBE_RULE = "assistant-chats-menu-describe-rule"
    const val NOTICE_OK = "assistant-provider-notice-ok"
    const val UNAVAILABLE = "assistant-unavailable"

    fun chat(id: String) = "assistant-chat-row:$id"
}

class AssistantChatsCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onOpen: (ChatSummary) -> Unit,
    val onNewChat: () -> Unit,
    val onAddAccount: () -> Unit,
    val onDescribeRule: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onAcknowledgeNotice: () -> Unit,
    val onLoadMore: () -> Unit,
)

/**
 * The person's chats, newest activity first: each row's glyph says how it started and an amber line marks
 * one that waits for them. New chat sits at the bottom edge, where the thumb is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantChatsScreen(
    state: AssistantChatsState,
    /** Null until read, so the notice never flashes for someone who has seen it. */
    providerNoticeAcknowledged: Boolean?,
    callbacks: AssistantChatsCallbacks,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val assistant = state.assistant
    val canStart = assistant.canChat
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.assistant_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier.testTag(AssistantChatsTags.MENU),
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.assistant_menu))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.assistant_add_account)) },
                                onClick = {
                                    menuOpen = false
                                    callbacks.onAddAccount()
                                },
                                modifier = Modifier.testTag(AssistantChatsTags.MENU_ADD_ACCOUNT),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.assistant_describe_rule)) },
                                enabled = canStart,
                                onClick = {
                                    menuOpen = false
                                    callbacks.onDescribeRule()
                                },
                                modifier = Modifier.testTag(AssistantChatsTags.MENU_DESCRIBE_RULE),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.assistant_settings)) },
                                onClick = {
                                    menuOpen = false
                                    callbacks.onOpenSettings()
                                },
                                modifier = Modifier.testTag(AssistantChatsTags.MENU_SETTINGS),
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (canStart) {
                ExtendedFloatingActionButton(
                    onClick = callbacks.onNewChat,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.assistant_new_chat)) },
                    modifier = Modifier.testTag(AssistantChatsTags.NEW),
                )
            }
        },
    ) { padding ->
        val listState = rememberLazyListState()
        LaunchedEffect(listState, state.nextCursor) {
            snapshotFlow {
                listState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            }.collect { last ->
                if (state.nextCursor != null && last >= listState.layoutInfo.totalItemsCount - 5) callbacks.onLoadMore()
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding).testTag(AssistantChatsTags.LIST),
        ) {
            state.errorMessage?.let { message ->
                item(key = "error") {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.assistant_load_error, message),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = callbacks.onRetry) { Text(stringResource(R.string.assistant_retry)) }
                    }
                }
            }
            if (assistant != null && providerNoticeAcknowledged == false) {
                item(key = "provider-notice") { ProviderNotice(assistant, callbacks.onAcknowledgeNotice) }
            }
            if (assistant != null) {
                unavailableLine(assistant)?.let { line ->
                    item(key = "unavailable") {
                        Text(
                            line(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp).testTag(AssistantChatsTags.UNAVAILABLE),
                        )
                    }
                }
            }
            if (state.isLoading) {
                item(key = "loading") {
                    Box(
                        Modifier.fillMaxWidth().padding(24.dp),
                    ) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
                }
            } else if (state.hasLoaded && state.chats.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.assistant_chats_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(state.chats, key = { it.id }) { chat ->
                ChatRow(chat) { callbacks.onOpen(chat) }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ProviderNotice(
    assistant: AssistantState,
    onOk: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                assistant.provider?.let { stringResource(R.string.assistant_provider_notice, it) }
                    ?: stringResource(R.string.assistant_provider_notice_unnamed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            TextButton(onClick = onOk, modifier = Modifier.align(Alignment.End).testTag(AssistantChatsTags.NOTICE_OK)) {
                Text(stringResource(R.string.assistant_provider_notice_ok))
            }
        }
    }
}

private val resetDay = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

/** Why no chat can start, or null when one can. */
private fun unavailableLine(assistant: AssistantState): (@Composable () -> String)? =
    when {
        !assistant.available ->
            {
                {
                    stringResource(
                        when (assistant.unavailableReason) {
                            AssistantUnavailableReason.NoProviderKey -> R.string.assistant_unavailable_no_key
                            AssistantUnavailableReason.ProviderUnsupported -> R.string.assistant_unavailable_provider
                            AssistantUnavailableReason.DisabledForUser -> R.string.assistant_unavailable_disabled
                            AssistantUnavailableReason.OwnKeyUnreadable -> R.string.assistant_unavailable_own_key
                            else -> R.string.assistant_unavailable_other
                        },
                    )
                }
            }
        assistant.allowance.exhausted ->
            {
                {
                    stringResource(
                        R.string.assistant_allowance_used_up,
                        MailFormat
                            .parseInstant(
                                assistant.allowance.resetsAt,
                            )?.atZone(ZoneId.systemDefault())
                            ?.let(resetDay::format)
                            .orEmpty(),
                    )
                }
            }
        else -> null
    }

private fun starterGlyph(kind: ChatStarterKind): String =
    when (kind) {
        ChatStarterKind.Mail -> "✉️"
        ChatStarterKind.Rule -> "⚙️"
        ChatStarterKind.SetupMail -> "📬"
        ChatStarterKind.SetupDav -> "🗓️"
        ChatStarterKind.FixAccount -> "🔧"
        else -> "💬"
    }

@Composable
private fun ChatRow(
    chat: ChatSummary,
    onClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(
                    onClick = onClick,
                ).padding(16.dp)
                .testTag(AssistantChatsTags.chat(chat.id)),
    ) {
        Text(starterGlyph(chat.starterKind), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row {
                Text(
                    chat.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    MailFormat.listDate(chat.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (chat.status) {
                ChatStatus.Waiting ->
                    Text(
                        "● " + stringResource(R.string.assistant_waiting_for_you),
                        style = MaterialTheme.typography.labelMedium,
                        color = AssistantAmber,
                    )
                ChatStatus.Running ->
                    Text(
                        stringResource(R.string.assistant_working),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                ChatStatus.Failed ->
                    Text(
                        stringResource(R.string.assistant_failed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                else -> Unit
            }
            Text(
                chat.preview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
