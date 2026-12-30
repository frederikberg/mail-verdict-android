package com.frederikberg.mailverdict.nav

import android.content.Context
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.alerts.AlertsRoute
import com.frederikberg.mailverdict.alerts.UnsentNotices
import com.frederikberg.mailverdict.alerts.alertsStore
import com.frederikberg.mailverdict.calendar.QuickEventSheetHost
import com.frederikberg.mailverdict.calendar.SHORT_WINDOW_DP
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.calendar.rememberNow
import com.frederikberg.mailverdict.compose.ComposeOverlay
import com.frederikberg.mailverdict.compose.ComposeRoute
import com.frederikberg.mailverdict.compose.composeArea
import com.frederikberg.mailverdict.compose.toIntent
import com.frederikberg.mailverdict.compose.toRoute
import com.frederikberg.mailverdict.kit.alerts.UnsentNotice
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.compose.ComposeArea
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.maillist.ListScope
import com.frederikberg.mailverdict.kit.push.PushDestination
import com.frederikberg.mailverdict.kit.push.resolve
import com.frederikberg.mailverdict.kit.search.MessagePlace
import com.frederikberg.mailverdict.kit.search.place
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.BarTap
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.shell.Shell
import com.frederikberg.mailverdict.launch.LaunchTarget
import com.frederikberg.mailverdict.launch.area
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import com.frederikberg.mailverdict.mailboxes.MailboxesRoute
import com.frederikberg.mailverdict.maillist.MailListRoute
import com.frederikberg.mailverdict.maillist.mailArea
import com.frederikberg.mailverdict.maillist.toListScope
import com.frederikberg.mailverdict.push.CalendarReminderQuestionHost
import com.frederikberg.mailverdict.push.PushSettingsRoute
import com.frederikberg.mailverdict.search.SearchRoute
import com.frederikberg.mailverdict.security.LetDeviceInOverlay
import com.frederikberg.mailverdict.settings.SettingsScreen
import com.frederikberg.mailverdict.shell.ShellBar
import com.frederikberg.mailverdict.shell.ShellRail
import com.frederikberg.mailverdict.shell.ShellTags
import com.frederikberg.mailverdict.shell.calendarServersStore
import com.frederikberg.mailverdict.shell.rememberInvitationBadge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.ZoneId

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
        /** Opened from the mail with one person: their search, from or to this address. */
        val searchAddress: String? = null,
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
}

@Composable
fun AppNavigation(
    graph: AppGraph,
    connection: Connection,
    versionName: String,
    onSignOut: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    // Created with the connection, so what the last run left unsent is delivered without waiting for a screen to ask.
    remember(connection) { graph.mailArea(connection) }
    val alerts = remember(connection) { graph.alertsStore(connection) }
    val alertBadge by alerts.badge.collectAsState()
    LaunchedEffect(alerts) { alerts.start() }
    val alertsState by alerts.state.collectAsState()

    // Whether the graph holds Calendar and Contacts at all is the build's decision, fixed for the process: with the
    // switch off, the graph below is the mail app's alone, no calendar server is asked for and no bar is drawn.
    // With it on, the server's word decides whether they are offered, and the bar follows that.
    val shell = graph.shell
    val mounted = shell.mounted
    val shellState by shell.state.collectAsState()
    val backStack by navController.currentBackStackEntryAsState()
    val (currentArea, place) = rememberShellLocation(navController)
    // Which entries are selecting several things right now; the bar leaves while the one on show is.
    val selections = remember { mutableStateMapOf<String, Boolean>() }
    val selecting = backStack?.id?.let { selections[it] } == true
    val barShows = mounted && shellState.barShows(place, selecting)
    val mailboxesSnackbar = remember { SnackbarHostState() }
    var mailboxesSnackbarHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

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

    // What this phone already holds, or has sent or saved, is not told of a second time.
    val keptMails by compose.unsent.mails.collectAsState()
    val answered by compose.unsent.answered.collectAsState()
    val unsentNotices =
        remember(alertsState.notifications, keptMails, answered) {
            UnsentNotice.of(alertsState.notifications, answered + keptMails.mapNotNull { it.outboxId })
        }
    LaunchedEffect(alertsState.notifications, keptMails) { compose.link(alertsState.notifications) }
    // Sent or saved from here, so put away on the server too, again after any failure to reach it.
    val puttingAway = remember(connection) { mutableSetOf<Int>() }
    LaunchedEffect(alertsState.notifications, answered) {
        alertsState.notifications
            .filter { it.outboxId in answered && puttingAway.add(it.id) }
            .forEach { notification ->
                scope.launch {
                    alerts.acknowledge(notification)
                    puttingAway.remove(notification.id)
                }
            }
    }
    var takingUp by remember(connection) { mutableStateOf(false) }
    val openFromServer = { outboxId: String ->
        if (!takingUp) {
            takingUp = true
            scope.launch {
                try {
                    when (val taken = compose.takeUp(outboxId)) {
                        is ComposeArea.TakenUp.Open -> openComposer(taken.intent)
                        is ComposeArea.TakenUp.Refused -> compose.notify(taken.message)
                    }
                } finally {
                    takingUp = false
                }
            }
        }
    }

    if (mounted) {
        // A cold start reopens the area the person was in; a restored back stack already holds it.
        var coldStartDone by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (coldStartDone) return@LaunchedEffect
            coldStartDone = true
            if (graph.deepLinks.pending.value == null) shell.coldStartArea()?.let(navController::openArea)
        }
        LaunchedEffect(currentArea) {
            shell.entered(currentArea)
            // Events declined while looking stay in the List only until the person leaves the calendar.
            if (currentArea != RootArea.Calendar) graph.calendarStore(connection).leftCalendar()
        }
        ShellFollowsServer(connection, shell, navController)
        if (shellState.offered) ShellFollowsServers(graph, connection, navController)
        val announcement = stringResource(R.string.shell_announcement)
        val context = LocalContext.current
        LaunchedEffect(barShows, currentArea, place) {
            // News only to somebody who knew the app without the bar.
            val first = shell.takeAnnouncement(currentArea, place, selecting)
            if (first && context.wasUpdated()) {
                // Shown from the navigation's own scope: said once, it stays its time whatever recomposes.
                scope.launch {
                    mailboxesSnackbar.showSnackbar(
                        announcement,
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                }
            }
        }
    }

    // Collected rather than keyed on the pending value: consuming it must not cancel the lookup it started.
    LaunchedEffect(graph, connection) {
        graph.deepLinks.pending.filterNotNull().collect { link ->
            graph.deepLinks.consume(link)
            // With the areas reachable, a target opens in its own area, and there exactly as it always did.
            shell.land(link.area, navController.currentArea())?.let(navController::openArea)
            when (link) {
                is LaunchTarget.Notification ->
                    when (
                        val destination =
                            link.target.resolve(
                                graph.mailArea(connection).resolver,
                                connection.api,
                                calendarShown = shell.state.value.reachable,
                            )
                    ) {
                        is PushDestination.Message -> openPlace(destination.place)
                        is PushDestination.Chat ->
                            navController.navigate(AssistantRoutes.Chat(chatId = destination.chatId))
                        PushDestination.Alerts -> navController.navigate(Route.Alerts)
                        PushDestination.Mailboxes -> navController.popBackStack<Route.Mailboxes>(inclusive = false)
                        PushDestination.Accounts -> navController.navigate(Route.Accounts)
                        // Its area is opened already, which is where the contacts are.
                        PushDestination.Contacts -> Unit
                        PushDestination.WaitingDevice -> navController.openWaitingDevice(connection, scope)
                        is PushDestination.CalendarEvent,
                        is PushDestination.CalendarDay,
                        is PushDestination.CalendarInvitations,
                        ->
                            navController.openFromNotification(graph, connection, destination)
                    }
                is LaunchTarget.Mailto -> openComposer(ComposeIntent(ComposeIntent.Kind.Mailto(link.url)))
                LaunchTarget.NewMessage -> openComposer(ComposeIntent(ComposeIntent.Kind.New()))
                LaunchTarget.OpenTickets ->
                    navController.navigate(OrdersDestination(openTickets = true)) { popUpTo(Route.Mailboxes) }
                LaunchTarget.NewAssistantChat -> {
                    navController.navigate(AssistantRoutes.Chats) { popUpTo(Route.Mailboxes) }
                    navController.navigate(AssistantRoutes.newChat(focusComposer = true))
                }
                LaunchTarget.NewContact -> navController.openNewContact(shell)
                LaunchTarget.NewEvent -> navController.openNewEvent(graph, connection)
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
    val setupEntry =
        setupMailboxesEntry(
            shellState,
            stringResource(R.string.shell_setup_row),
            stringResource(R.string.shell_setup_row_action),
        ) { navController.navigate(AreasSetupDestination) }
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
            setupEntry?.let(::add)
        }
    val calendarContactsRow =
        if (shellState.showsSettingsRow) {
            val leadsToServers = shellState.settingsRowLeadsToServers
            stringResource(
                if (leadsToServers) R.string.shell_settings_row_servers else R.string.shell_settings_row_setup,
            ) to {
                navController.navigate(if (leadsToServers) CalendarSettingsDestination else AreasSetupDestination)
            }
        } else {
            null
        }

    val notices: @Composable () -> Unit = {
        UnsentNotices(
            unsentNotices,
            onOpenAccounts = { navController.navigate(Route.Accounts) },
            onPutAway = { scope.launch { alerts.putAway(it) } },
            onOpen = openFromServer,
        )
    }

    // The mail app's destinations; with the areas mounted they are the Mail area's graph.
    val mailDestinations: androidx.navigation.NavGraphBuilder.() -> Unit = {
        composable<Route.Mailboxes> {
            val listState = rememberLazyListState()
            if (mounted) {
                LaunchedEffect(listState) {
                    shell.backToTop.filter { it == RootArea.Mail }.collect { listState.animateScrollToItem(0) }
                }
            }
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
                // Until the server answers, the bell shows the count the Mail tab's dot was drawn from.
                alertBadge = alertBadge ?: shellState.memory.bellCount ?: 0,
                onOpenSearch = { navController.navigate(Route.Search()) },
                onOpenAlerts = { navController.navigate(Route.Alerts) },
                onOpenAccounts = { navController.navigate(Route.Accounts) },
                onOpenSecurity = { navController.navigate(SecurityDestination) },
                entries = mailboxesEntries,
                onSetupChat = { navController.navigate(AssistantRoutes.Chat(chatId = it)) },
                onAddByHand = { navController.navigate(Route.AddAccount) },
                notices = notices,
                unsent = compose.unsent,
                onOpenUnsent = { openComposer(ComposeIntent(ComposeIntent.Kind.Unsent, it.id)) },
                listState = listState,
                // With the bar, the round create button makes the area's thing here too, as on every root.
                floatingActionButton = {
                    if (shellState.reachable) {
                        // The mail list's own Compose button, so one action looks the same one tap apart.
                        ExtendedFloatingActionButton(
                            onClick = { openComposer(ComposeIntent(ComposeIntent.Kind.New())) },
                            icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            text = { Text(stringResource(R.string.shell_compose)) },
                            modifier = Modifier.testTag(ShellTags.COMPOSE),
                        )
                    }
                },
                snackbarHost = {
                    if (mounted) {
                        SnackbarHost(
                            mailboxesSnackbar,
                            Modifier.onSizeChanged { mailboxesSnackbarHeight = with(density) { it.height.toDp() } },
                        )
                    }
                },
                // Under the bar the list's last rows scroll clear of the create button, and of the message
                // above it while that shows.
                bottomInset = if (shellState.reachable) FAB_ROOM + mailboxesSnackbarHeight else 0.dp,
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
                unsentMails =
                    compose.unsent.mails
                        .collectAsState()
                        .value.size,
                onTheme = graph.preferences::setTheme,
                onDarkensMail = graph.preferences::setDarkensMail,
                onSignOut = onSignOut,
                onBack = { navController.popBackStack() },
                onOpenRules = { navController.navigate(Route.Rules) },
                onOpenMailSettings = { navController.navigate(Route.MailSettings) },
                onOpenSecurity = { navController.navigate(SecurityDestination) },
                onOpenAccessKeys = { navController.navigate(AccessKeysDestination) },
                onOpenUnifiedViews = { navController.navigate(UnifiedViewsDestination) },
                onOpenAccountOrder = { navController.navigate(AccountOrderDestination) },
                onOpenAssistant = assistant?.let { { navController.navigate(AssistantRoutes.Settings) } },
                onOpenAdmin = { navController.navigate(AdminSettingsDestination(it.id)) },
                calendarContacts = calendarContactsRow,
            )
        }
        accountDestinations(graph, connection, navController)
        ordersDestinations(graph, connection, navController)
        spamReviewDestinations(graph, connection, navController)
        setupDestinations(connection, navController)
        assistantDestinations(graph, connection, navController, openMessageById, openComposer)
        composable<Route.Search> { entry ->
            val route = entry.toRoute<Route.Search>()
            SearchRoute(
                graph = graph,
                onOpenSecurity = { navController.navigate(SecurityDestination) },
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
                onOpenUnsent = openFromServer,
                answered = answered,
                graph = graph,
                store = alerts,
                onOpenMessage = { openMessageById(it) },
                onOpenChat = { navController.navigate(AssistantRoutes.Chat(chatId = it)) },
                onOpenWaitingDevice = { navController.openWaitingDevice(connection, scope) },
                onOpenPushSettings = { navController.navigate(Route.PushSettings) },
                onBack = { navController.popBackStack() },
            )
        }
        composable<Route.PushSettings> {
            PushSettingsRoute(
                graph = graph,
                onBack = { navController.popBackStack() },
                // Calendar settings opened this screen: going there again goes back, so Back always leads out.
                onOpenCalendarNotifications =
                    {
                        if (!navController.popBackStack<CalendarSettingsDestination>(inclusive = false)) {
                            navController.navigate(CalendarSettingsDestination)
                        }
                    }.takeIf { shellState.reachable },
            )
        }
        composable<Route.MailList> { entry ->
            val route = entry.toRoute<Route.MailList>()
            if (mounted) {
                // The list's own store, the one its route shows: its selection takes the bar away.
                val store =
                    remember(entry) { graph.mailArea(connection).list(route.toListScope(), route.aroundMessageId) }
                val listSelecting by remember(store) { store.state.map { it.isSelecting } }.collectAsState(false)
                LaunchedEffect(listSelecting) { selections[entry.id] = listSelecting }
                DisposableEffect(entry.id) { onDispose { selections.remove(entry.id) } }
            }
            MailListRoute(
                graph = graph,
                connection = connection,
                scope = route.toListScope(),
                title = route.title,
                aroundMessageId = route.aroundMessageId,
                onBack = { navController.popBackStack() },
                onOpenMessage = { row, folders -> navController.navigate(route.readerRoute(row.id, folders)) },
                onCompose = openComposer,
                notices = notices,
                onSearch = {
                    navController.navigate(
                        Route.Search(route.accountId, route.folderId, route.title.takeIf { route.folderId != null }),
                    )
                },
            )
        }
        readerDestinations(graph, connection, navController, openComposer)
        composable<Route.Compose> { entry ->
            val intent = remember(entry) { entry.toRoute<Route.Compose>().toIntent() }
            ComposeRoute(graph, connection, intent, onClose = { navController.popBackStack() }) {
                navController.openPage(it, overComposer = true)
            }
        }
    }

    val content: @Composable BoxScope.() -> Unit = {
        if (mounted) {
            NavHost(navController, startDestination = MailArea, popEnterTransition = popEnterPastReader) {
                navigation<MailArea>(startDestination = Route.Mailboxes) {
                    mailDestinations()
                    shellDestinations(graph, connection, navController)
                }
                navigation<CalendarArea>(startDestination = CalendarDestination()) {
                    calendarDestinations(graph, connection, navController)
                }
                navigation<ContactsArea>(startDestination = ContactsDestination) {
                    contactsDestinations(graph, connection, navController) { id, selectingNow ->
                        if (selectingNow) selections[id] = true else selections.remove(id)
                    }
                }
            }
            // The quick sheet over whatever shows; More opens the form where the person is.
            QuickEventSheetHost(graph, connection) { form, source ->
                navController.navigate(EventEditorDestination.new(form, source, fromQuick = true))
            }
            CalendarReminderQuestionHost(graph, currentArea)
        } else {
            NavHost(
                navController,
                startDestination = Route.Mailboxes,
                popEnterTransition = popEnterPastReader,
            ) { mailDestinations() }
        }
        ComposeOverlay(
            compose,
            accountNames,
            onOpen = openComposer,
            onShowUnsent = { navController.popBackStack<Route.Mailboxes>(inclusive = false) },
            clearance = if (backStack?.destination?.hasCreateButton() == true) CREATE_BUTTON_ROOM else 0.dp,
        )
    }
    val letDeviceIn: @Composable () -> Unit = {
        LetDeviceInOverlay(
            connection.waysIn,
            busyWriting = backStack?.destination?.isWriting() == true,
            onSaid = compose::notify,
        )
    }

    if (!mounted) {
        Box(Modifier.fillMaxSize(), content = content)
        letDeviceIn()
        return
    }
    // The bar sits under the screens, so what floats at a screen's bottom (a floating button, a snackbar, the
    // undo-send capsule) stays above it; the screens are told the system's navigation bar is the bar's. A short window
    // (a phone on its side) has a rail at the start instead, so the screens keep their height.
    var barHeight by remember { mutableStateOf(0.dp) }
    val today = rememberNow(graph.calendarClock).atZone(ZoneId.systemDefault()).toLocalDate()
    // Asked for only once there is a calendar to ask about.
    val invitations = if (shellState.reachable) rememberInvitationBadge(graph, connection) else null
    val onTap = { tapped: RootArea ->
        when (val tap = shell.tap(tapped, currentArea)) {
            is BarTap.Open -> navController.openArea(tap.area)
            BarTap.BackToTop ->
                if (!navController.backToAreaRoot(currentArea)) shell.askBackToTop(currentArea)
            null -> Unit
        }
    }
    // The first frame's answer, and the navigation's first naming of the screen on show, put the bar there or not
    // without growing in; only a later change animates.
    val barVisibility = remember(backStack != null) { MutableTransitionState(barShows) }
    barVisibility.targetState = barShows
    if (LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP) {
        Row(Modifier.fillMaxSize()) {
            androidx.compose.animation.AnimatedVisibility(
                barVisibility,
                enter = expandHorizontally(),
                exit = shrinkHorizontally(),
            ) {
                ShellRail(currentArea, today.dayOfMonth, invitations, shellState.mailTabDot, onTap)
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (barShows) {
                            Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                        } else {
                            Modifier
                        },
                    ),
                content = content,
            )
        }
        letDeviceIn()
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .consumeWindowInsets(PaddingValues(bottom = barHeight))
                // From the bar's first frame, before its height is measured: a screen told nothing then pads the
                // system's navigation bar, and what floats at its foot (+, Today) drops into place a frame later.
                .then(
                    if (barShows) {
                        Modifier.consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    } else {
                        Modifier
                    },
                ),
            content = content,
        )
        // Measured around the bar, so the height reaches zero once the bar has gone.
        Box(Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } }) {
            androidx.compose.animation.AnimatedVisibility(
                barVisibility,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                ShellBar(currentArea, today.dayOfMonth, invitations, shellState.mailTabDot, onTap)
            }
        }
    }
    letDeviceIn()
}

/**
 * Reads the person's calendar servers while the areas are offered: the bar appears with the first and leaves
 * with the last, putting a person who stood in Calendar or Contacts back on Mail.
 */
@Composable
private fun ShellFollowsServers(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
    val servers = remember(connection) { graph.calendarServersStore(connection) }
    LaunchedEffect(servers) { servers.start() }
    val state by servers.state.collectAsState()
    LaunchedEffect(state.hasCalendarServer) {
        val has = state.hasCalendarServer ?: return@LaunchedEffect
        if (graph.shell.serversRead(has, navController.currentArea())) navController.leaveAreas()
        if (!has) {
            navController.popBackStack<CalendarServersDestination>(inclusive = true)
            navController.popBackStack<CalendarSettingsDestination>(inclusive = true)
        }
    }
}

/**
 * Takes the server's answer to who is signed in, each time it arrives: whether it offers the two areas. A server
 * that stops offering them takes them off the screen.
 */
@Composable
private fun ShellFollowsServer(
    connection: Connection,
    shell: Shell,
    navController: NavHostController,
) {
    val me by connection.me.me.collectAsState()
    LaunchedEffect(me) {
        val features = me?.features ?: return@LaunchedEffect
        if (shell.serverAnswered(features, navController.currentArea())) navController.leaveAreas()
    }
}

/** Security, where a waiting device is listed, with the question about it over it. */
private fun NavHostController.openWaitingDevice(
    connection: Connection,
    scope: CoroutineScope,
) {
    navigate(SecurityDestination) { launchSingleTop = true }
    scope.launch { connection.waysIn.askAboutAll() }
}

/** A floating button with its margins: what a list under it leaves free at its end. */
private val FAB_ROOM = 88.dp

/** Whether something is being written here that a question must not cover. */
private fun NavDestination.isWriting(): Boolean =
    hasRoute<Route.Compose>() || hasRoute<EventEditorDestination>() || hasRoute<ContactEditorDestination>()

/** Whether the screen has the round or wide create button at its bottom end. */
private fun NavDestination.hasCreateButton(): Boolean =
    hasRoute<Route.Mailboxes>() ||
        hasRoute<Route.MailList>() ||
        hasRoute<CalendarDestination>() ||
        hasRoute<ContactsDestination>()

private val CREATE_BUTTON_ROOM = 72.dp

/** The area of the screen on show. */
private fun NavHostController.currentArea(): RootArea = currentBackStackEntry?.destination?.area() ?: RootArea.Mail

/** The list route that shows [MessagePlace.messageId] in the place it belongs. */
internal fun MessagePlace.listRoute(): Route.MailList =
    when (val scope = scope) {
        is ListScope.Folder -> Route.MailList(title, scope.accountId, scope.folderId, aroundMessageId = messageId)
        is ListScope.Unified ->
            Route.MailList(title, unifiedViewId = scope.viewId, unifiedName = scope.name, aroundMessageId = messageId)
    }

/** Installed as an earlier version once, not fresh as this one. */
private fun Context.wasUpdated(): Boolean =
    packageManager.getPackageInfo(packageName, 0).let { it.lastUpdateTime != it.firstInstallTime }
