package com.frederikberg.mailverdict.contacts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.contacts.ApiContactBookSource
import com.frederikberg.mailverdict.kit.contacts.Connections
import com.frederikberg.mailverdict.kit.contacts.ContactDraftStore
import com.frederikberg.mailverdict.kit.contacts.ContactEditor
import com.frederikberg.mailverdict.kit.contacts.ContactFormTarget
import com.frederikberg.mailverdict.kit.contacts.ContactStore
import com.frederikberg.mailverdict.kit.contacts.FileContactCopy
import com.frederikberg.mailverdict.kit.contacts.FileContactDrafts
import com.frederikberg.mailverdict.kit.contacts.FixtureContactWrites
import com.frederikberg.mailverdict.kit.contacts.NoContactCopy
import com.frederikberg.mailverdict.kit.contacts.NoContactDrafts
import com.frederikberg.mailverdict.kit.contacts.SaveOutcome
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import java.io.File

/**
 * The address book of [connection], kept for as long as it lasts so the list keeps its place and its
 * filter across visits. Kept on the phone in the app's own files, one directory per server; a fixture
 * run keeps nothing on the phone, and its writes answer what was sent.
 */
fun AppGraph.contactStore(connection: Connection): ContactStore =
    connectionStores.get(connection, ContactStore::class) { scope ->
        val copy =
            if (fixtureMode) {
                NoContactCopy
            } else {
                FileContactCopy(File(File(contactsRoot, serverDirectory(connection.serverUrl)), "contacts.json"))
            }
        val source = ApiContactBookSource(connection.api)
        ContactStore(if (fixtureMode) FixtureContactWrites(source) else source, copy, scope).also {
            it.follow(connection.liveEventHub.events, connection.liveEventHub.pathRestored)
        }
    }

/** The contact forms' drafts of [connection], beside its address book and removed with it on sign-out; a fixture run keeps none. */
private fun AppGraph.contactDrafts(connection: Connection): ContactDraftStore =
    connectionStores.get(connection, ContactDraftStore::class) {
        if (fixtureMode) {
            NoContactDrafts
        } else {
            FileContactDrafts(File(File(contactsRoot, serverDirectory(connection.serverUrl)), "drafts"))
        }
    }

/** One contact form's editor; its draft writes run on the connection's scope, so they finish after the form is gone. */
fun AppGraph.contactEditor(
    connection: Connection,
    target: ContactFormTarget,
): ContactEditor =
    connectionStores.get(connection, ContactEditorScope::class) { ContactEditorScope(it) }.let {
        ContactEditor(target, contactStore(connection), contactDrafts(connection), it.scope)
    }

/** The connection's scope, kept for the contact forms' draft writes. */
private class ContactEditorScope(
    val scope: CoroutineScope,
)

/** The contact forms' saves of [connection], which outlast the form's own screen. */
fun AppGraph.contactSaves(connection: Connection): ContactSaves =
    connectionStores.get(connection, ContactSaves::class) { ContactSaves(it) }

/**
 * Saves of the contact forms, run on the connection's scope: a rotation during Save neither cancels the request
 * nor loses its answer, so the form that comes back waits for it instead of offering Save a second time (which,
 * for a new contact the server had taken, would make two). Used from the main thread only.
 */
class ContactSaves(
    private val scope: CoroutineScope,
) {
    private val running = mutableMapOf<ContactFormTarget, Deferred<SaveOutcome>>()

    /** The save under way for [target], or [save] started. */
    fun start(
        target: ContactFormTarget,
        save: suspend () -> SaveOutcome,
    ): Deferred<SaveOutcome> =
        running[target]?.takeIf { it.isActive } ?: scope.async { save() }.also { running[target] = it }

    fun of(target: ContactFormTarget): Deferred<SaveOutcome>? = running[target]

    /** The form took [save]'s answer. */
    fun taken(
        target: ContactFormTarget,
        save: Deferred<SaveOutcome>,
    ) {
        if (running[target] === save) running.remove(target)
    }
}

/**
 * Where a person or an event named on a mail screen, in the composer or in an assistant chat leads: only where
 * the areas are reachable (offered, and the person has a calendar server), as on the iPhone. A person without a
 * calendar server keeps the mail screens as they were; a reachable area's destinations are always mounted, so a
 * line never points at a page the app does not have.
 */
val AppGraph.connections: Connections get() = Connections(areasOn = shell.state.value.reachable)

/**
 * [connections] as a screen follows it: a screen composed before the servers answered (a reader opened from a
 * notification on a cold start) gains its links once the areas become reachable, without being opened again.
 */
@Composable
fun AppGraph.rememberConnections(): Connections {
    val state by shell.state.collectAsState()
    return remember(state.reachable) { Connections(areasOn = state.reachable) }
}
