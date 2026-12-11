package com.frederikberg.mailverdict.nav

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.contract.ChatStarterIntent
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.kit.assistant.canChat
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.maillist.ListScope
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.reader.ReaderRoute

/** The reader, paging through the list it was opened from when the route names one. */
fun NavGraphBuilder.readerDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
    onCompose: (ComposeIntent) -> Unit,
) {
    composable<Route.Reader> { entry ->
        val route = entry.toRoute<Route.Reader>()
        val assistant = rememberAssistantState(graph, connection)
        ReaderRoute(
            graph = graph,
            connection = connection,
            messageId = route.messageId,
            folderIds = route.folderIds.toSet(),
            list = route.listScope(),
            listAroundId = route.listAroundId,
            onBack = { navController.popBackStack() },
            onCompose = onCompose,
            onAskAssistant =
                if (assistant.canChat) {
                    { messageId ->
                        navController.navigate(
                            AssistantRoutes.newChat(ChatStarterKind.Mail, messageId, ChatStarterIntent.Ask),
                        )
                    }
                } else {
                    null
                },
        )
    }
}

/** The reader opened on [messageId] from this list, which it then pages through. */
fun Route.MailList.readerRoute(
    messageId: String,
    folderIds: Set<String>,
): Route.Reader =
    Route.Reader(
        messageId = messageId,
        folderIds = folderIds.toList(),
        listAccountId = accountId,
        listFolderId = folderId,
        listViewId = unifiedViewId,
        listViewName = unifiedName ?: title,
        listAroundId = aroundMessageId,
    )

private fun Route.Reader.listScope(): ListScope? =
    when {
        listViewId != null -> ListScope.Unified(listViewId, listViewName.orEmpty())
        listAccountId != null && listFolderId != null -> ListScope.Folder(listAccountId, listFolderId)
        else -> null
    }
