package com.frederikberg.mailverdict.contacts

import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.contacts.ApiContactBookSource
import com.frederikberg.mailverdict.kit.contacts.ContactStore
import com.frederikberg.mailverdict.kit.contacts.FileContactCopy
import com.frederikberg.mailverdict.kit.contacts.NoContactCopy
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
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
