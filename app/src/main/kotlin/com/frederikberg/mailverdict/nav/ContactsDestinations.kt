package com.frederikberg.mailverdict.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.compose.toRoute
import com.frederikberg.mailverdict.contacts.ContactEditorRoute
import com.frederikberg.mailverdict.contacts.ContactPickerRoute
import com.frederikberg.mailverdict.contacts.ContactsRoute
import com.frederikberg.mailverdict.contacts.PersonRoute
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.compose.MailtoLink
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactFormTarget
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

/** The contacts list. */
@Serializable
data object ContactsDestination : Route

/**
 * A person: a contact by [contactId], or any mail address ([email]) that is not one, with the [name] the mail
 * gave it. [added] is an address just added to the contact from "Add to a contact...", which the page names
 * with Undo.
 */
@Serializable
data class ContactDestination(
    val contactId: String? = null,
    val email: String? = null,
    val name: String? = null,
    val added: String? = null,
) : Route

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

/** "Add to a contact...": picks the contact [email] is added to. */
@Serializable
data class ContactPickerDestination(
    val email: String,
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
        ContactsRoute(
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
        val route = entry.toRoute<ContactDestination>()
        PersonRoute(
            graph = graph,
            connection = connection,
            contactId = route.contactId,
            email = route.email,
            name = route.name,
            onBack = { navController.popBackStack() },
            onMail = { navController.navigate(mailTo(listOf(it))) },
            onGroup = { filter ->
                navController.navigate(
                    ContactGroupDestination(
                        category = (filter as? ContactFilter.Category)?.name,
                        groupCard = (filter as? ContactFilter.GroupCard)?.id,
                    ),
                )
            },
            onEdit = { navController.navigate(ContactEditorDestination(contactId = it)) },
            onAddToContacts = {
                email,
                name,
                ->
                navController.navigate(ContactEditorDestination(email = email, name = name))
            },
            onAddToAContact = { email, _ -> navController.navigate(ContactPickerDestination(email)) },
            onCopyToMyBook = { navController.navigate(ContactEditorDestination(copyOf = it)) },
            onCopyToAnotherBook = { navController.navigate(ContactEditorDestination(copyOf = it)) },
            onDeleted = { navController.backToList() },
            added = route.added,
        )
    }
    composable<ContactEditorDestination> { entry ->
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
            onDeleted = { navController.backToList() },
        )
    }
    composable<ContactPickerDestination> { entry ->
        val route = entry.toRoute<ContactPickerDestination>()
        ContactPickerRoute(
            graph = graph,
            connection = connection,
            email = route.email,
            onBack = { navController.popBackStack() },
            onAdded = { contact ->
                navController.navigate(ContactDestination(contactId = contact.id, added = route.email)) {
                    popUpTo<ContactPickerDestination> { inclusive = true }
                }
            },
        )
    }
}

/** A new mail to [recipients] in the composer. */
private fun mailTo(recipients: List<String>) =
    ComposeIntent(ComposeIntent.Kind.Mailto(MailtoLink(to = recipients).toUrl())).toRoute()

/** Back to the contacts list, wherever the stack came from. */
private fun NavHostController.backToList() {
    if (!popBackStack<ContactsDestination>(inclusive = false)) navigate(ContactsDestination)
}

/**
 * The way into the contacts list while the area has no place in the app's navigation: a row on Mailboxes,
 * in a fixture run only. Null otherwise, so a person using the app never meets it.
 */
fun contactsMailboxesEntry(
    graph: AppGraph,
    label: String,
    onOpen: () -> Unit,
): MailboxesEntry? =
    if (graph.fixtureMode && graph.calendarContactsSwitchOn) {
        MailboxesEntry("contacts", label, Icons.Default.Person, onClick = onOpen)
    } else {
        null
    }
