package com.frederikberg.mailverdict.contacts

import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.contacts.ApiContactBookSource
import com.frederikberg.mailverdict.kit.contacts.Connections
import com.frederikberg.mailverdict.kit.contacts.ContactDraftStore
import com.frederikberg.mailverdict.kit.contacts.ContactEditor
import com.frederikberg.mailverdict.kit.contacts.ContactFormTarget
import com.frederikberg.mailverdict.kit.contacts.ContactStore
import com.frederikberg.mailverdict.kit.contacts.FileContactCopy
import com.frederikberg.mailverdict.kit.contacts.FileContactDrafts
import com.frederikberg.mailverdict.kit.contacts.NoContactCopy
import com.frederikberg.mailverdict.kit.contacts.NoContactDrafts
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import kotlinx.coroutines.CoroutineScope
import java.io.File

/**
 * The address book of [connection], kept for as long as it lasts so the list keeps its place and its
 * filter across visits. Kept on the phone in the app's own files, one directory per server; a fixture
 * run keeps nothing.
 */
fun AppGraph.contactStore(connection: Connection): ContactStore =
    connectionStores.get(connection, ContactStore::class) { scope ->
        val copy =
            if (fixtureMode) {
                NoContactCopy
            } else {
                FileContactCopy(File(File(contactsRoot, serverDirectory(connection.serverUrl)), "contacts.json"))
            }
        ContactStore(ApiContactBookSource(connection.api), copy, scope).also {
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

/**
 * Where a person or an event named on a mail screen, in the composer or in an assistant chat leads: only where
 * the areas are reachable (offered, and the person has a calendar server), as on the iPhone. A person without a
 * calendar server keeps the mail screens as they were; a reachable area's destinations are always mounted, so a
 * line never points at a page the app does not have.
 */
val AppGraph.connections: Connections get() = Connections(areasOn = shell.state.value.reachable)
