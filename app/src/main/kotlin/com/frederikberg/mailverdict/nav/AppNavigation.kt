package com.frederikberg.mailverdict.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.alerts.AlertsRoute
import com.frederikberg.mailverdict.alerts.alertsStore
import com.frederikberg.mailverdict.compose.ComposeOverlay
import com.frederikberg.mailverdict.compose.ComposeRoute
import com.frederikberg.mailverdict.compose.composeArea
import com.frederikberg.mailverdict.compose.toIntent
import com.frederikberg.mailverdict.compose.toRoute
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.maillist.ListScope
import com.frederikberg.mailverdict.kit.push.PushDestination
import com.frederikberg.mailverdict.kit.push.resolve
import com.frederikberg.mailverdict.kit.search.MessagePlace
import com.frederikberg.mailverdict.kit.search.place
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.launch.LaunchTarget
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import com.frederikberg.mailverdict.mailboxes.MailboxesRoute
import com.frederikberg.mailverdict.maillist.MailListRoute
import com.frederikberg.mailverdict.maillist.mailArea
import com.frederikberg.mailverdict.maillist.toListScope
import com.frederikberg.mailverdict.push.PushSettingsRoute
import com.frederikberg.mailverdict.search.SearchRoute
import com.frederikberg.mailverdict.settings.SettingsScreen
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Every destination of the signed-in app. Serializable so the back stack survives process death. */
sealed interface Route {
    @Serializable
    data object Mailboxes : Route

    @Serializable
    data object Settings : Route

    /** One folder's messages or one unified view's; [title] is what the top bar shows. */
    @Serializable
    data class MailList(
        val title: String,
        val accountId: String? = null,
        val folderId: String? = null,
        val unifiedViewId: String? = null,
        val unifiedName: String? = null,
        /** Opens the window around this message instead of at the newest edge. */
        val aroundMessageId: String? = null,
    ) : Route

    /**
     * One conversation, opened on the message [messageId]; [folderIds] are the folders its list shows.
     * The rest names the list it was opened from, which the reader pages through: a mail list (the `list`
     * fields, [readerRoute]), search results (the search opened from [searchAccountId] / [searchFolderId]),
     * the spam review queue, or an order's mails.
     */
    @Serializable
    data class Reader(
        val messageId: String,
        val folderIds: List<String> = emptyList(),
        val listAccountId: String? = null,
        val listFolderId: String? = null,
        val listViewId: String? = null,
        val listViewName: String? = null,
        val listAroundId: String? = null,
        val fromSearch: Boolean = false,
        val searchAccountId: String? = null,
        val searchFolderId: String? = null,
        val fromSpamReview: Boolean = false,
        val orderId: String? = null,
    ) : Route

    /** Search, optionally narrowed to where it was opened from; [scopeLabel] names that place. */
    @Serializable
    data class Search(
        val accountId: String? = null,
        val folderId: String? = null,
        val scopeLabel: String? = null,
    ) : Route

    @Serializable
    data object Alerts : Route

    @Serializable
    data object PushSettings : Route

    /** A composer; [kind] says what opened it and the other fields name what it starts from ([com.frederikberg.mailverdict.compose.toIntent]). */
    @Serializable
    data class Compose(
        val id: String,
        val kind: String,
        val messageId: String? = null,
        val accountId: String? = null,
        val pendingSendId: String? = null,
        val mailto: String? = null,
    ) : Route

    @Serializable
    data object Accounts : Route

    @Serializable
    data object AddAccount : Route

    @Serializable
    data class Account(
        val accountId: String,
    ) : Route

    @Serializable
    data class EditAccount(
        val accountId: String,
    ) : Route

    @Serializable
    data object Rules : Route

    @Serializable
    data object MailSettings : Route

    @Serializable
    data object SignIns : Route
}

@Composable
fun AppNavigation(
    graph: AppGraph,
    connection: Connection,
    versionName: String,
    onSignOut: () -> Unit,
) {
    // Created with the connection, so what the last run left unsent is delivered without waiting for a screen to ask.
    remember(connection) { graph.mailArea(connection) }
    val navController = rememberNavController()
    val alerts = remember(connection) { graph.alertsStore(connection) }
    val alertBadge by alerts.badge.collectAsState()
    LaunchedEffect(alerts) { alerts.refreshBadge() }

    // A message named only by its id (an alert, a notification) is first placed in the list it now belongs
    // to, so Back lands there.
    val openPlace = { place: MessagePlace ->
        val list = place.listRoute()
        navController.navigate(list)
        navController.navigate(list.readerRoute(place.messageId, place.folderIds))
    }
    val scope = rememberCoroutineScope()
    val openMessageById = { messageId: String ->
        scope.launch {
            graph
                .mailArea(connection)
                .resolver
                .place(connection.api, messageId)
                ?.let(openPlace)
        }
        Unit
    }
    val compose = remember(connection) { graph.composeArea(connection) }
    val openComposer = { intent: ComposeIntent -> navController.navigate(intent.toRoute()) }
    // Collected rather than keyed on the pending value: consuming it must not cancel the lookup it started.
    LaunchedEffect(graph, connection) {
        graph.deepLinks.pending.filterNotNull().collect { link ->
            graph.deepLinks.consume(link)
            when (link) {
                is LaunchTarget.Notification ->
                    when (val destination = link.target.resolve(graph.mailArea(connection).resolver, connection.api)) {
                        is PushDestination.Message -> openPlace(destination.place)
                        is PushDestination.Chat ->
                            navController.navigate(AssistantRoutes.Chat(chatId = destination.chatId))
                        PushDestination.Alerts -> navController.navigate(Route.Alerts)
                    }
                is LaunchTarget.Mailto -> openComposer(ComposeIntent(ComposeIntent.Kind.Mailto(link.url)))
                LaunchTarget.NewMessage -> openComposer(ComposeIntent(ComposeIntent.Kind.New()))
                LaunchTarget.OpenTickets ->
                    navController.navigate(OrdersDestination(openTickets = true)) { popUpTo(Route.Mailboxes) }
                LaunchTarget.NewAssistantChat -> {
                    navController.navigate(AssistantRoutes.Chats) { popUpTo(Route.Mailboxes) }
                    navController.navigate(AssistantRoutes.newChat(focusComposer = true))
                }
            }
        }
    }

    var accountNames by remember(connection) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(connection) {
        accountNames =
            runCatching { connection.api.listAccounts().associate { it.id to it.name } }.getOrDefault(emptyMap())
    }

    // Each area adds its own row to the overview here, one line per area.
    val assistantEntry = assistantMailboxesEntry(graph, connection) { navController.navigate(AssistantRoutes.Chats) }
    val ordersLabel = stringResource(R.string.orders_title)
    val spamReviewEntry = spamReviewMailboxesEntry { navController.navigate(SpamReviewDestination) }
    val calendarEntry =
        calendarMailboxesEntry(
            graph,
            stringResource(R.string.calendar_title),
        ) { navController.navigate(CalendarDestination()) }
    val contactsEntry =
        contactsMailboxesEntry(
            graph,
            stringResource(R.string.contacts_title),
        ) { navController.navigate(ContactsDestination) }
    val mailboxesEntries =
        buildList<MailboxesEntry> {
            add(assistantEntry)
            add(spamReviewEntry)
            add(
                MailboxesEntry(
                    "orders",
                    ordersLabel,
                    Icons.Default.ShoppingCart,
                    onClick = { navController.navigate(OrdersDestination()) },
                ),
            )
            calendarEntry?.let(::add)
            contactsEntry?.let(::add)
        }

    Box(Modifier.fillMaxSize()) {
        NavHost(navController, startDestination = Route.Mailboxes) {
            composable<Route.Mailboxes> {
                MailboxesRoute(
                    graph = graph,
                    connection = connection,
                    onOpenFolder = {
                        navController.navigate(Route.MailList(it.displayName, it.accountId, folderId = it.id))
                    },
                    onOpenUnified = {
                        navController.navigate(Route.MailList(it.name, unifiedViewId = it.id, unifiedName = it.name))
                    },
                    onOpenSettings = { navController.navigate(Route.Settings) },
                    alertBadge = alertBadge,
                    onOpenSearch = { navController.navigate(Route.Search()) },
                    onOpenAlerts = { navController.navigate(Route.Alerts) },
                    onOpenAccounts = { navController.navigate(Route.Accounts) },
                    entries = mailboxesEntries,
                    onSetupChat = { navController.navigate(AssistantRoutes.Chat(chatId = it)) },
                    onAddByHand = { navController.navigate(Route.AddAccount) },
                )
            }
            composable<Route.Settings> {
                val theme by graph.preferences.theme.collectAsState()
                val darkensMail by graph.preferences.darkensMail.collectAsState()
                val me by connection.me.me.collectAsState()
                val assistant = rememberAssistantState(graph, connection)
                SettingsScreen(
                    theme = theme,
                    darkensMail = darkensMail,
                    serverUrl = connection.serverUrl,
                    me = me,
                    versionName = versionName,
                    onTheme = graph.preferences::setTheme,
                    onDarkensMail = graph.preferences::setDarkensMail,
                    onSignOut = onSignOut,
                    onBack = { navController.popBackStack() },
                    onOpenRules = { navController.navigate(Route.Rules) },
                    onOpenMailSettings = { navController.navigate(Route.MailSettings) },
                    onOpenSignIns = { navController.navigate(Route.SignIns) },
                    onOpenAccessKeys = { navController.navigate(AccessKeysDestination) },
                    onOpenUnifiedViews = { navController.navigate(UnifiedViewsDestination) },
                    onOpenAccountOrder = { navController.navigate(AccountOrderDestination) },
                    onOpenAssistant = assistant?.let { { navController.navigate(AssistantRoutes.Settings) } },
                    onOpenAdmin = { navController.navigate(AdminSettingsDestination(it.id)) },
                )
            }
            accountDestinations(graph, connection, navController, onSignOut)
            ordersDestinations(graph, connection, navController)
            spamReviewDestinations(graph, connection, navController)
            if (graph.calendarContactsSwitchOn) {
                calendarDestinations(graph, connection, navController)
                contactsDestinations(graph, connection, navController)
            }
            setupDestinations(connection, navController)
            assistantDestinations(graph, connection, navController, openMessageById, openComposer)
            composable<Route.Search> { entry ->
                val route = entry.toRoute<Route.Search>()
                SearchRoute(
                    graph = graph,
                    connection = connection,
                    accountId = route.accountId,
                    folderId = route.folderId,
                    scopeLabel = route.scopeLabel,
                    // The reader pages through these results, in their order.
                    onOpenMessage = { target ->
                        navController.navigate(
                            Route.Reader(
                                target.messageId,
                                listOf(target.folderId),
                                fromSearch = true,
                                searchAccountId = route.accountId,
                                searchFolderId = route.folderId,
                            ),
                        )
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable<Route.Alerts> {
                AlertsRoute(
                    graph = graph,
                    store = alerts,
                    onOpenMessage = { openMessageById(it) },
                    onOpenChat = { navController.navigate(AssistantRoutes.Chat(chatId = it)) },
                    onOpenPushSettings = { navController.navigate(Route.PushSettings) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable<Route.PushSettings> {
                PushSettingsRoute(graph = graph, onBack = { navController.popBackStack() })
            }
            composable<Route.MailList> { entry ->
                val route = entry.toRoute<Route.MailList>()
                MailListRoute(
                    graph = graph,
                    connection = connection,
                    scope = route.toListScope(),
                    title = route.title,
                    aroundMessageId = route.aroundMessageId,
                    onBack = { navController.popBackStack() },
                    onOpenMessage = { row, folders -> navController.navigate(route.readerRoute(row.id, folders)) },
                    onCompose = openComposer,
                )
            }
            readerDestinations(graph, connection, navController, openComposer)
            composable<Route.Compose> { entry ->
                val intent = remember(entry) { entry.toRoute<Route.Compose>().toIntent() }
                ComposeRoute(graph, connection, intent, onClose = { navController.popBackStack() })
            }
        }
        ComposeOverlay(compose, accountNames, onRestore = openComposer)
    }
}

/** The list route that shows [MessagePlace.messageId] in the place it belongs. */
internal fun MessagePlace.listRoute(): Route.MailList =
    when (val scope = scope) {
        is ListScope.Folder -> Route.MailList(title, scope.accountId, scope.folderId, aroundMessageId = messageId)
        is ListScope.Unified ->
            Route.MailList(title, unifiedViewId = scope.viewId, unifiedName = scope.name, aroundMessageId = messageId)
    }
