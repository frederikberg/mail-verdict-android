package com.frederikberg.mailverdict.assistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.ai.rememberAiProviders
import com.frederikberg.mailverdict.contract.ChatSummary
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.launch

/** The chat list wired to its store. */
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
    onAddKey: () -> Unit,
) {
    val me by connection.me.me.collectAsState()
    val store = remember(connection) { graph.assistantChatsStore(connection) }
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.load() }
    AssistantChatsScreen(
        state = state,
        ai = rememberAiProviders(graph, connection),
        callbacks =
            AssistantChatsCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onOpen = onOpen,
                onNewChat = onNewChat,
                onAddAccount = onAddAccount,
                onDescribeRule = onDescribeRule,
                onOpenSettings = onOpenSettings,
                onLoadMore = { scope.launch { store.loadMore() } },
                onAddKey = onAddKey.takeIf { me?.isAdmin == true },
            ),
    )
}
