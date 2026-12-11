package com.frederikberg.mailverdict.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.assistant.AssistantChatNavigation
import com.frederikberg.mailverdict.assistant.AssistantChatRoute
import com.frederikberg.mailverdict.assistant.AssistantChatsRoute
import com.frederikberg.mailverdict.assistant.AssistantSettingsRoute
import com.frederikberg.mailverdict.assistant.AssistantSetupRoute
import com.frederikberg.mailverdict.assistant.assistantChatsStore
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterIntent
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import kotlinx.serialization.Serializable
import java.util.UUID

/** The assistant's screens. */
object AssistantRoutes {
    @Serializable
    data object Chats : Route

    /**
     * One chat by [chatId], or a chat not opened yet: [draftKey] names that one draft, and the starter
     * fields say what it is opened on. Its first message creates it.
     */
    @Serializable
    data class Chat(
        val chatId: String? = null,
        val draftKey: String = "",
        val starterKind: String = ChatStarterKind.Blank.raw,
        val messageId: String? = null,
        val intent: String? = null,
    ) : Route {
        val starter: ChatStarter
            get() =
                ChatStarter(
                    ChatStarterKind(starterKind),
                    messageId = messageId,
                    intent = intent?.let(::ChatStarterIntent),
                )
    }

    @Serializable
    data object Settings : Route

    /** Adding a mail account: a short form, then a chat that tests it. */
    @Serializable
    data object Setup : Route

    /** A new chat opened on [kind]: blank from the list, `rule` to describe a rule, `mail` on an open message. */
    fun newChat(
        kind: ChatStarterKind = ChatStarterKind.Blank,
        messageId: String? = null,
        intent: ChatStarterIntent? = null,
    ): Chat =
        Chat(
            draftKey = UUID.randomUUID().toString(),
            starterKind = kind.raw,
            messageId = messageId,
            intent = intent?.raw,
        )
}

/** The assistant's row on the mailbox overview, its badge the number of chats waiting for the person. */
@Composable
fun assistantMailboxesEntry(
    graph: AppGraph,
    connection: Connection,
    onOpen: () -> Unit,
): MailboxesEntry {
    val store = remember(connection) { graph.assistantChatsStore(connection) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.refreshState() }
    return MailboxesEntry(
        id = "assistant",
        label = stringResource(R.string.assistant_title),
        icon = Icons.Default.Face,
        onClick = onOpen,
        badge = state.waitingChats,
    )
}

/**
 * The assistant's list, chat, settings and account setup. A chip opens the app's own screens: a message in
 * the reader ([onOpenMessage]), a draft in the composer ([onCompose]), a folder, an account, the rules page.
 */
fun NavGraphBuilder.assistantDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
    onOpenMessage: (messageId: String) -> Unit,
    onCompose: (ComposeIntent) -> Unit,
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<AssistantRoutes.Chats> {
        AssistantChatsRoute(
            graph = graph,
            connection = connection,
            onBack = back,
            onOpen = { navController.navigate(AssistantRoutes.Chat(chatId = it.id)) },
            onNewChat = { navController.navigate(AssistantRoutes.newChat()) },
            onAddAccount = { navController.navigate(AssistantRoutes.Setup) },
            onDescribeRule = { navController.navigate(AssistantRoutes.newChat(ChatStarterKind.Rule)) },
            onOpenSettings = { navController.navigate(AssistantRoutes.Settings) },
        )
    }
    composable<AssistantRoutes.Chat> { entry ->
        val route = entry.toRoute<AssistantRoutes.Chat>()
        AssistantChatRoute(
            graph = graph,
            connection = connection,
            chatId = route.chatId,
            draftKey = route.draftKey,
            starter = route.starter,
            navigation =
                AssistantChatNavigation(
                    onBack = back,
                    onOpenMessage = onOpenMessage,
                    onOpenFolder = { accountId, folderId, name ->
                        navController.navigate(Route.MailList(name, accountId, folderId = folderId))
                    },
                    onOpenAccount = { navController.navigate(Route.Account(it)) },
                    onOpenRules = { navController.navigate(Route.Rules) },
                    onCompose = onCompose,
                    onCreated = { chatId ->
                        navController.navigate(AssistantRoutes.Chat(chatId = chatId)) {
                            popUpTo(route) { inclusive = true }
                        }
                    },
                ),
        )
    }
    composable<AssistantRoutes.Settings> { AssistantSettingsRoute(graph, connection, onBack = back) }
    composable<AssistantRoutes.Setup> {
        AssistantSetupRoute(
            graph = graph,
            connection = connection,
            onBack = back,
            onCreated = { chatId ->
                navController.navigate(AssistantRoutes.Chat(chatId = chatId)) {
                    popUpTo(AssistantRoutes.Setup) { inclusive = true }
                }
            },
        )
    }
}
