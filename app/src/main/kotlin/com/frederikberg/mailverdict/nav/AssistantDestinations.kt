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
import com.frederikberg.mailverdict.contacts.rememberConnections
import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterIntent
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.kit.assistant.setsUpAccounts
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.settings.AdminSettingsCategory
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
        val accountId: String? = null,
        /** Puts the keyboard up in the message field when the screen opens. */
        val focusComposer: Boolean = false,
    ) : Route {
        val starter: ChatStarter
            get() =
                ChatStarter(
                    ChatStarterKind(starterKind),
                    messageId = messageId,
                    intent = intent?.let(::ChatStarterIntent),
                    accountId = accountId,
                )
    }

    @Serializable
    data object Settings : Route

    /** Adding a mail account: its address, then a chat that asks for the rest and tests it. */
    @Serializable
    data object Setup : Route

    /**
     * A new chat opened on [kind]: blank from the list, `rule` to describe a rule, `mail` on an open message,
     * `fix_account` on an account in error, `setup_dav` for calendars and contacts said in the person's words.
     */
    fun newChat(
        kind: ChatStarterKind = ChatStarterKind.Blank,
        messageId: String? = null,
        intent: ChatStarterIntent? = null,
        accountId: String? = null,
        focusComposer: Boolean = false,
    ): Chat =
        Chat(
            draftKey = UUID.randomUUID().toString(),
            starterKind = kind.raw,
            messageId = messageId,
            intent = intent?.raw,
            accountId = accountId,
            focusComposer = focusComposer,
        )
}

/** The assistant's state, read again whenever the screen shows; null until it has been read. */
@Composable
fun rememberAssistantState(
    graph: AppGraph,
    connection: Connection,
): AssistantState? {
    val store = remember(connection) { graph.assistantChatsStore(connection) }
    LaunchedEffect(store) { store.refreshState() }
    return store.state
        .collectAsState()
        .value.assistant
}

/** Add account: a chat when the assistant can set it up, the account form otherwise. */
fun NavHostController.navigateToAddAccount(
    graph: AppGraph,
    connection: Connection,
) {
    val state =
        graph
            .assistantChatsStore(connection)
            .state.value.assistant
    navigate(if (state.setsUpAccounts) AssistantRoutes.Setup else Route.AddAccount)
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
            onAddAccount = { navController.navigateToAddAccount(graph, connection) },
            onDescribeRule = { navController.navigate(AssistantRoutes.newChat(ChatStarterKind.Rule)) },
            onOpenSettings = { navController.navigate(AssistantRoutes.Settings) },
            onAddKey = { navController.navigate(AdminSettingsDestination(AdminSettingsCategory.Ai.id)) },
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
            focusComposer = route.focusComposer,
            navigation =
                AssistantChatNavigation(
                    onBack = back,
                    onOpenMessage = onOpenMessage,
                    onOpenFolder = { accountId, folderId, name ->
                        navController.navigate(Route.MailList(name, accountId, folderId = folderId))
                    },
                    onOpenAccount = { navController.navigate(Route.Account(it)) },
                    onOpenRules = { navController.navigate(Route.Rules) },
                    onOpenOrder = { navController.navigate(OrderDestination(it)) },
                    connections = graph.rememberConnections(),
                    onOpenPage = navController::openPage,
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
            onManual = {
                navController.navigate(Route.AddAccount) { popUpTo(AssistantRoutes.Setup) { inclusive = true } }
            },
            onCalendars = {
                navController.navigate(AssistantRoutes.newChat(ChatStarterKind.SetupDav)) {
                    popUpTo(AssistantRoutes.Setup) { inclusive = true }
                }
            },
            onCreated = { chatId ->
                navController.navigate(AssistantRoutes.Chat(chatId = chatId)) {
                    popUpTo(AssistantRoutes.Setup) { inclusive = true }
                }
            },
        )
    }
}
