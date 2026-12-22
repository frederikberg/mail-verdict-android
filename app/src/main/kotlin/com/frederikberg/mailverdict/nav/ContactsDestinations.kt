package com.frederikberg.mailverdict.nav

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.serialization.Serializable

/** The contacts list. */
@Serializable
data object ContactsDestination : Route

/** A person: a contact by [contactId], or any mail address ([email]) that is not one. */
@Serializable
data class ContactDestination(
    val contactId: String? = null,
    val email: String? = null,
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
}
