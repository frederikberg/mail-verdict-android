package com.frederikberg.mailverdict.assistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.contract.ChatSummary
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsStore
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.launch

/** The chat list wired to its store; the provider notice is acknowledged as the person's own setting. */
@Composable
fun AssistantChatsRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onOpen: (ChatSummary) -> Unit,
    onNewChat: () -> Unit,
    onAddAccount: () -> Unit,
    onDescribeRule: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val store = remember(connection) { graph.assistantChatsStore(connection) }
    val settings = remember(connection) { graph.assistantSettingsStore(connection) }
    val state by store.state.collectAsState()
    val settingsState by settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.load() }
    LaunchedEffect(settings) { settings.load() }
    AssistantChatsScreen(
        state = state,
        providerNoticeAcknowledged = settingsState.providerNoticeAcknowledged,
        callbacks =
            AssistantChatsCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onOpen = onOpen,
                onNewChat = onNewChat,
                onAddAccount = onAddAccount,
                onDescribeRule = onDescribeRule,
                onOpenSettings = onOpenSettings,
                onAcknowledgeNotice = {
                    scope.launch { settings.set(AssistantSettingsStore.PROVIDER_NOTICE_ACKNOWLEDGED, true) }
                },
                onLoadMore = { scope.launch { store.loadMore() } },
            ),
    )
}
