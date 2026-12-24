package com.frederikberg.mailverdict.nav

import androidx.compose.runtime.DisposableEffect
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
import com.frederikberg.mailverdict.calendar.calendarEditing
import com.frederikberg.mailverdict.compose.toRoute
import com.frederikberg.mailverdict.contacts.ContactEditorRoute
import com.frederikberg.mailverdict.contacts.ContactPickerRoute
import com.frederikberg.mailverdict.contacts.ContactsRoute
import com.frederikberg.mailverdict.contacts.PersonRoute
import com.frederikberg.mailverdict.contacts.rememberConnections
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.compose.MailtoLink
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage
import com.frederikberg.mailverdict.kit.contacts.ContactAddition
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactFormTarget
import com.frederikberg.mailverdict.kit.contacts.NewEventRequest
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.shell.Shell
import com.frederikberg.mailverdict.search.SearchRoute
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/** The contacts list. */
@Serializable
data object ContactsDestination : Route

/**
 * A person: a contact by [contactId], or any mail address ([email]) that is not one, with the [name] the mail
 * gave it. [added] / [addedPhone] is an address or number just added to the contact from "Add to a
 * contact...", which the page names with Undo, or which the contact [alreadyHad], which the page says instead.
 * [overComposer]: opened from a recipient in the composer.
 */
@Serializable
data class ContactDestination(
    val contactId: String? = null,
    val email: String? = null,
    val name: String? = null,
    val added: String? = null,
    val addedPhone: String? = null,
    val alreadyHad: Boolean = false,
    val overComposer: Boolean = false,
) : Route {
    val addition: ContactAddition?
        get() = added?.let(ContactAddition::Email) ?: addedPhone?.let(ContactAddition::Phone)
}

/**
 * The contact form: a new contact, or the edit of [contactId]; [email] and [name] fill a new one, and
 * [copyOf] names a contact whose fields a new one starts from.
 */
@Serializable
data class ContactEditorDestination(
    val contactId: String? = null,
    val email: String? = null,
    val name: String? = null,
    val copyOf: String? = null,
) : Route

/** One group's list, opened from a person's page: a [category], or a group card by its [groupCard] id. */
@Serializable
data class ContactGroupDestination(
    val category: String? = null,
    val groupCard: String? = null,
) : Route

/** "Add to a contact...": picks the contact [email] or [phone] is added to. */
@Serializable
data class ContactPickerDestination(
    val email: String? = null,
    val phone: String? = null,
) : Route {
    val addition: ContactAddition
        get() = phone?.let(ContactAddition::Phone) ?: ContactAddition.Email(email.orEmpty())

    companion object {
        fun of(addition: ContactAddition) =
            when (addition) {
                is ContactAddition.Email -> ContactPickerDestination(email = addition.value)
                is ContactAddition.Phone -> ContactPickerDestination(phone = addition.value)
            }
    }
}

/** The mail search from or to one person's [address]: "All mail with ...". */
@Serializable
data class PersonMailDestination(
    val address: String,
) : Route

/**
 * The contacts screens. The list is the Contacts area's root: [onSelecting] hears when it selects several
 * contacts, which takes the bar away, and the bar's tab pressed again scrolls it to its top.
 */
fun NavGraphBuilder.contactsDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
    onSelecting: (entryId: String, selecting: Boolean) -> Unit = { _, _ -> },
) {
    composable<ContactsDestination> { entry ->
        DisposableEffect(entry.id) { onDispose { onSelecting(entry.id, false) } }
        val says by entry.savedStateHandle.getStateFlow<String?>(LIST_SAYS, null).collectAsState()
        ContactsRoute(
            says = says,
            onSaid = { entry.savedStateHandle[LIST_SAYS] = null },
            graph = graph,
            connection = connection,
            onOpen = { navController.navigate(ContactDestination(contactId = it.id)) },
            onOpenAddress = { email, name -> navController.navigate(ContactDestination(email = email, name = name)) },
            onNew = { email, name -> navController.navigate(ContactEditorDestination(email = email, name = name)) },
            onMail = { recipients -> navController.navigate(mailTo(recipients)) },
            onSelecting = { onSelecting(entry.id, it) },
            backToTop =
                remember(graph) {
                    graph.shell.backToTop
                        .filter { it == RootArea.Contacts }
                        .map {}
                },
        )
    }
    composable<ContactGroupDestination> { entry ->
        val route = entry.toRoute<ContactGroupDestination>()
        ContactsRoute(
            graph = graph,
            connection = connection,
            onOpen = { navController.navigate(ContactDestination(contactId = it.id)) },
            onOpenAddress = { email, name -> navController.navigate(ContactDestination(email = email, name = name)) },
            onNew = { email, name -> navController.navigate(ContactEditorDestination(email = email, name = name)) },
            onMail = { recipients -> navController.navigate(mailTo(recipients)) },
            group =
                route.groupCard?.let { ContactFilter.GroupCard(it) }
                    ?: ContactFilter.Category(route.category.orEmpty()),
            onBack = { navController.popBackStack() },
        )
    }
    composable<ContactDestination> { entry ->
        val deletedSaid = stringResource(R.string.contact_deleted)
        val route = entry.toRoute<ContactDestination>()
        PersonRoute(
            graph = graph,
            connection = connection,
            contactId = route.contactId,
            email = route.email,
            name = route.name,
            onBack = { navController.popBackStack() },
            onMail = { address, accountId -> navController.navigate(mailTo(listOf(address), accountId)) },
            // Over the composer a group's list would offer "Mail all" and its people Mail: a second message started
            // from under the first. The groups are named there, not opened.
            onGroup =
                if (route.overComposer) {
                    null
                } else {
                    { filter ->
                        navController.navigate(
                            ContactGroupDestination(
                                category = (filter as? ContactFilter.Category)?.name,
                                groupCard = (filter as? ContactFilter.GroupCard)?.id,
                            ),
                        )
                    }
                },
            onEdit = { navController.navigate(ContactEditorDestination(contactId = it)) },
            onAddToContacts = {
                email,
                name,
                ->
                navController.navigate(ContactEditorDestination(email = email, name = name))
            },
            onAddToAContact = { email, _ -> navController.navigate(ContactPickerDestination(email = email)) },
            onCopyToMyBook = { navController.navigate(ContactEditorDestination(copyOf = it)) },
            onCopyToAnotherBook = { navController.navigate(ContactEditorDestination(copyOf = it)) },
            onDeleted = { navController.backToList(deletedSaid) },
            added = route.addition,
            alreadyHad = route.alreadyHad,
            onOpenMail = { message, address ->
                navController.navigate(
                    Route.Reader(message.id, listOf(message.folderId), fromSearch = true, searchAddress = address),
                )
            },
            onAllMail = { navController.navigate(PersonMailDestination(it)) },
            onOpenEvent =
                navController.takeIf { graph.rememberConnections().areasOn }?.let { nav ->
                    { row -> nav.navigate(EventDestination(row.objectId, row.recurrenceId)) }
                },
            canMail = !route.overComposer,
            onNewEvent =
                graph.takeIf { it.rememberConnections().areasOn }?.let {
                    { name, email ->
                        graph
                            .calendarEditing(connection)
                            .openQuick(
                                QuickEventStore.Context.of(NewEventRequest(personName = name, personEmail = email)),
                            )
                    }
                },
        )
    }
    composable<PersonMailDestination> { entry ->
        val route = entry.toRoute<PersonMailDestination>()
        SearchRoute(
            graph = graph,
            connection = connection,
            accountId = null,
            folderId = null,
            scopeLabel = null,
            address = route.address,
            // The reader pages through these results, in their order.
            onOpenMessage = { target ->
                navController.navigate(
                    Route.Reader(
                        target.messageId,
                        listOf(target.folderId),
                        fromSearch = true,
                        searchAddress = route.address,
                    ),
                )
            },
            onBack = { navController.popBackStack() },
        )
    }
    composable<ContactEditorDestination> { entry ->
        val deletedSaid = stringResource(R.string.contact_deleted)
        val route = entry.toRoute<ContactEditorDestination>()
        val target =
            route.contactId?.let { ContactFormTarget.Edit(it) }
                ?: ContactFormTarget.New(route.email, route.name, route.copyOf)
        ContactEditorRoute(
            graph = graph,
            connection = connection,
            target = target,
            onDone = { navController.popBackStack() },
            onSaved = { saved ->
                if (target is ContactFormTarget.Edit) {
                    navController.popBackStack()
                } else {
                    navController.navigate(ContactDestination(contactId = saved.id)) {
                        popUpTo<ContactEditorDestination> { inclusive = true }
                    }
                }
            },
            onDeleted = { navController.backToList(deletedSaid) },
        )
    }
    composable<ContactPickerDestination> { entry ->
        val route = entry.toRoute<ContactPickerDestination>()
        ContactPickerRoute(
            graph = graph,
            connection = connection,
            addition = route.addition,
            onBack = { navController.popBackStack() },
            onAdded = { contact, written ->
                navController.navigate(
                    ContactDestination(
                        contactId = contact.id,
                        added = route.email,
                        addedPhone = route.phone,
                        alreadyHad = !written,
                    ),
                ) {
                    popUpTo<ContactPickerDestination> { inclusive = true }
                }
            },
        )
    }
}

/**
 * Opens a page a mail screen, the composer or an assistant chat leads to, on top of where the tap was. A person
 * opened [overComposer] only shows and hands off: a second message is not started from under the first.
 */
fun NavHostController.openPage(
    page: ConnectionPage,
    overComposer: Boolean = false,
) {
    when (page) {
        is ConnectionPage.Person ->
            navigate(ContactDestination(page.contactId, page.email, page.name, overComposer = overComposer))
        is ConnectionPage.Event -> navigate(EventDestination(page.objectId, page.recurrenceId))
        ConnectionPage.CalendarServers -> navigate(CalendarServersDestination)
    }
}

/**
 * The New contact shortcut: the Contacts area with the empty form over its list. A cold start does not know yet
 * whether the server offers the areas and the person has a calendar server, so it waits a moment for the answers;
 * offered to a person without one it opens the set-up page instead. With the areas off or not offered, nothing:
 * the app opens where it was.
 */
suspend fun NavHostController.openNewContact(shell: Shell) {
    if (!shell.mounted) return
    val known =
        withTimeoutOrNull(SERVERS_WAIT_MS) { shell.state.first { it.offered && it.hasCalendarServer != null } }
            ?: shell.state.value
    if (!known.offered) return
    if (known.reachable) {
        if (currentBackStackEntry?.destination?.area() != RootArea.Contacts) openArea(RootArea.Contacts)
        navigate(ContactEditorDestination())
    } else {
        navigate(AreasSetupDestination)
    }
}

private const val SERVERS_WAIT_MS = 5_000L

/** A new mail to [recipients] in the composer, sent from [accountId] where one is named. */
private fun mailTo(
    recipients: List<String>,
    accountId: String? = null,
) = ComposeIntent(ComposeIntent.Kind.Mailto(MailtoLink(to = recipients).toUrl(), accountId)).toRoute()

/** Back to the contacts list, wherever the stack came from. */
private fun NavHostController.backToList(said: String? = null) {
    if (!popBackStack<ContactsDestination>(inclusive = false)) navigate(ContactsDestination)
    said?.let { currentBackStackEntry?.savedStateHandle?.set(LIST_SAYS, it) }
}

/** What the contacts list says when it shows next, kept in its back-stack entry. */
private const val LIST_SAYS = "contacts-list-says"
