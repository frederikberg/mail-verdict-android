package com.frederikberg.mailverdict.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.compose.toRoute
import com.frederikberg.mailverdict.contacts.ContactsRoute
import com.frederikberg.mailverdict.contacts.PersonRoute
import com.frederikberg.mailverdict.contacts.contactStore
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import kotlinx.serialization.Serializable

/** The contacts list. */
@Serializable
data object ContactsDestination : Route

/** A person: a contact by [contactId], or any mail address ([email]) that is not one, with the [name] the mail gave it. */
@Serializable
data class ContactDestination(
    val contactId: String? = null,
    val email: String? = null,
    val name: String? = null,
) : Route

/** The contact form: a new contact, or the edit of [contactId]; [email] and [name] fill a new one. */
@Serializable
data class ContactEditorDestination(
    val contactId: String? = null,
    val email: String? = null,
    val name: String? = null,
) : Route

/** The contacts screens. */
fun NavGraphBuilder.contactsDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
    composable<ContactsDestination> {
        ContactsRoute(
            graph = graph,
            connection = connection,
            onOpen = { navController.navigate(ContactDestination(contactId = it.id)) },
            onOpenAddress = { email, name -> navController.navigate(ContactDestination(email = email, name = name)) },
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
            onMail = { navController.navigate(ComposeIntent(ComposeIntent.Kind.Mailto("mailto:$it")).toRoute()) },
            onGroup = { filter ->
                graph.contactStore(connection).setFilter(filter)
                if (!navController.popBackStack<ContactsDestination>(inclusive = false)) {
                    navController.navigate(ContactsDestination)
                }
            },
        )
    }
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
