package com.frederikberg.mailverdict.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.shell.ShellPlace
import com.frederikberg.mailverdict.kit.shell.ShellState
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import com.frederikberg.mailverdict.shell.AreasSetupRoute
import com.frederikberg.mailverdict.shell.CalendarServersRoute
import com.frederikberg.mailverdict.shell.ShellTags
import kotlinx.serialization.Serializable

/** The mail area's graph: Mailboxes and everything mail pushes on it. The start of the app. */
@Serializable
data object MailArea : Route

/** The calendar area's graph. */
@Serializable
data object CalendarArea : Route

/** The contacts area's graph. */
@Serializable
data object ContactsArea : Route

/** What a person without a calendar server is offered: setting one up. */
@Serializable
data object AreasSetupDestination : Route

/** The person's calendar servers, their state, Sync now and Change password. */
@Serializable
data object CalendarServersDestination : Route

/** The area [this] destination belongs to: the area graph it sits in, Mail where the areas are not mounted. */
fun NavDestination.area(): RootArea =
    hierarchy.firstNotNullOfOrNull {
        when {
            it.hasRoute<CalendarArea>() -> RootArea.Calendar
            it.hasRoute<ContactsArea>() -> RootArea.Contacts
            else -> null
        }
    } ?: RootArea.Mail

/** Where [this] destination stands for the bar: an area's root, a list that keeps the bar, or pushed. */
fun NavDestination.shellPlace(): ShellPlace =
    when {
        hasRoute<Route.Mailboxes>() || hasRoute<CalendarDestination>() || hasRoute<ContactsDestination>() ->
            ShellPlace.Root
        hasRoute<Route.MailList>() || hasRoute<OrdersDestination>() -> ShellPlace.List
        else -> ShellPlace.Pushed
    }

/** The area and the bar's place of the screen on show. */
data class ShellLocation(
    val area: RootArea,
    val place: ShellPlace,
)

/**
 * Where the screen on show stands, from the first frame on. The navigation's current entry is collected from a flow
 * and is null in the first composition, while the screens themselves already draw: a back stack restored after the
 * process ended shows the Calendar a frame (seconds on a busy phone) before the entry names it. Until it does, the
 * answer is the one saved with the screen's state, or Mailboxes, which a fresh start draws first.
 */
@Composable
fun rememberShellLocation(navController: NavHostController): ShellLocation {
    val entry by navController.currentBackStackEntryAsState()
    var savedArea by rememberSaveable { mutableStateOf(RootArea.Mail) }
    var savedPlace by rememberSaveable { mutableStateOf(ShellPlace.Root) }
    val destination = entry?.destination ?: return ShellLocation(savedArea, savedPlace)
    val location = ShellLocation(destination.area(), destination.shellPlace())
    SideEffect {
        savedArea = location.area
        savedPlace = location.place
    }
    return location
}

private fun RootArea.graphRoute(): Route =
    when (this) {
        RootArea.Mail -> MailArea
        RootArea.Calendar -> CalendarArea
        RootArea.Contacts -> ContactsArea
    }

/**
 * Shows [area] where it was left: the area on show keeps its stack for later, and [area]'s own comes back.
 * The start of the app stays at the bottom, so Back from Calendar or Contacts returns to Mail.
 */
fun NavHostController.openArea(area: RootArea) {
    navigate(area.graphRoute()) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Back to [area]'s root, whatever was pushed on it; false when the root is already on show. */
fun NavHostController.backToAreaRoot(area: RootArea): Boolean =
    when (area) {
        RootArea.Mail -> popBackStack<Route.Mailboxes>(inclusive = false)
        RootArea.Calendar -> popBackStack<CalendarDestination>(inclusive = false)
        RootArea.Contacts -> popBackStack<ContactsDestination>(inclusive = false)
    }

/** The areas left: what Calendar and Contacts held is dropped, and the person is on Mail. */
fun NavHostController.leaveAreas() {
    openArea(RootArea.Mail)
    clearBackStack<CalendarArea>()
    clearBackStack<ContactsArea>()
}

/** The set-up page and the calendar servers' page, part of the Mail area: both are reached from Mailboxes and Settings. */
fun NavGraphBuilder.shellDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<AreasSetupDestination> {
        AreasSetupRoute(
            graph = graph,
            connection = connection,
            onBack = back,
            onSetUpWithAssistant = { navController.navigate(AssistantRoutes.newChat(ChatStarterKind.SetupDav)) },
        )
    }
    composable<CalendarServersDestination> { CalendarServersRoute(graph, connection, onBack = back) }
}

/** "Calendar and contacts: Set up" on Mailboxes, for a person the areas are offered to who has no calendar server. */
@Composable
fun setupMailboxesEntry(
    state: ShellState,
    label: String,
    action: String,
    onOpen: () -> Unit,
): MailboxesEntry? =
    if (state.showsSetupRow) {
        MailboxesEntry(
            ShellTags.SETUP_ROW,
            label,
            ImageVector.vectorResource(R.drawable.ic_shell_calendar),
            onClick = onOpen,
            action = action,
        )
    } else {
        null
    }
