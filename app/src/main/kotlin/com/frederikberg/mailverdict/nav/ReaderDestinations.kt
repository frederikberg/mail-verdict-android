package com.frederikberg.mailverdict.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.calendarEditing
import com.frederikberg.mailverdict.contacts.rememberConnections
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.kit.assistant.canChat
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.maillist.ListScope
import com.frederikberg.mailverdict.kit.reader.MailListSource
import com.frederikberg.mailverdict.kit.reader.OrderSource
import com.frederikberg.mailverdict.kit.reader.ReaderListSource
import com.frederikberg.mailverdict.kit.reader.SearchSource
import com.frederikberg.mailverdict.kit.reader.SpamReviewSource
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.mailArea
import com.frederikberg.mailverdict.orders.orderDetailStore
import com.frederikberg.mailverdict.reader.ReaderRoute
import com.frederikberg.mailverdict.search.SearchPreferences
import com.frederikberg.mailverdict.search.addressSearchStore
import com.frederikberg.mailverdict.search.searchStore
import com.frederikberg.mailverdict.spamreview.spamReviewStore

/**
 * The reader, paging through the list it was opened from when the route names one ([rememberReaderSource]).
 *
 * The reader leaves without a fade, by Back, its arrow or a screen opened from it: a fade draws the leaving page,
 * and a message's web view with it, into an offscreen layer, where the web view's native drawing has crashed.
 */
fun NavGraphBuilder.readerDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
    onCompose: (ComposeIntent) -> Unit,
) {
    composable<Route.Reader>(
        exitTransition = { ExitTransition.None },
        popExitTransition = { ExitTransition.None },
    ) { entry ->
        val route = entry.toRoute<Route.Reader>()
        val assistant = rememberAssistantState(graph, connection)
        ReaderRoute(
            graph = graph,
            connection = connection,
            messageId = route.messageId,
            folderIds = route.folderIds.toSet(),
            source = rememberReaderSource(graph, connection, route),
            onBack = { navController.popBackStack() },
            onCompose = onCompose,
            onAssistant =
                if (assistant.canChat) {
                    { messageId, intent ->
                        navController.navigate(AssistantRoutes.newChat(ChatStarterKind.Mail, messageId, intent))
                    }
                } else {
                    null
                },
            connections = graph.rememberConnections(),
            onOpenPage = navController::openPage,
            onAddToAContact = { navController.navigate(ContactPickerDestination.of(it)) },
            onNewEvent = { request ->
                graph.calendarEditing(connection).openQuick(QuickEventStore.Context.of(request))
            },
        )
    }
}

/**
 * The navigation's fade in, except for the screen the reader goes back to: that one shows at once, since the
 * reader leaving without a fade would otherwise stay on top, unchanged, for the whole fade.
 */
val popEnterPastReader: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (initialState.destination.hasRoute<Route.Reader>()) {
        EnterTransition.None
    } else {
        fadeIn(animationSpec = tween(NAVIGATION_FADE_MS))
    }
}

/** The length of the navigation's default fade (`NavHost`'s own), kept for every screen but the reader's. */
private const val NAVIGATION_FADE_MS = 700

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

/**
 * The list [route] was opened from, as the store its screen shows: the same rows, window and place, so
 * paging here and the list on Back agree. A store that is not loaded (the process was restarted) loads now;
 * a search is not run again, so the reader shows the one message until the search is.
 */
@Composable
private fun rememberReaderSource(
    graph: AppGraph,
    connection: Connection,
    route: Route.Reader,
): ReaderListSource? {
    val context = LocalContext.current.applicationContext
    val source =
        remember(connection, route) {
            val list = route.listScope()
            when {
                list != null -> MailListSource(graph.mailArea(connection).list(list, route.listAroundId))
                route.searchAddress != null -> SearchSource(graph.addressSearchStore(connection, route.searchAddress))
                route.fromSearch ->
                    SearchSource(
                        graph.searchStore(
                            connection,
                            route.searchAccountId,
                            route.searchFolderId,
                            SearchPreferences(context, graph.fixtureMode),
                        ),
                    )
                route.fromSpamReview -> SpamReviewSource(graph.spamReviewStore(connection))
                route.orderId != null -> OrderSource(graph.orderDetailStore(connection, route.orderId))
                else -> null
            }
        }
    LaunchedEffect(source) {
        val list = route.listScope()
        when {
            list != null -> graph.mailArea(connection).list(list, route.listAroundId).start()
            route.fromSpamReview -> graph.spamReviewStore(connection).let { if (!it.state.value.hasLoaded) it.load() }
            route.orderId != null ->
                graph.orderDetailStore(connection, route.orderId).let { if (it.state.value.order == null) it.load() }
        }
    }
    return source
}

private fun Route.Reader.listScope(): ListScope? =
    when {
        listViewId != null -> ListScope.Unified(listViewId, listViewName.orEmpty())
        listAccountId != null && listFolderId != null -> ListScope.Folder(listAccountId, listFolderId)
        else -> null
    }
