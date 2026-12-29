package com.frederikberg.mailverdict.compose

import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.compose.ApiComposerBackend
import com.frederikberg.mailverdict.kit.compose.ComposeArea
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.compose.UnsentMailFolders
import com.frederikberg.mailverdict.kit.fixtures.FixtureRecipients
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.mailArea
import com.frederikberg.mailverdict.maillist.serverDirectory
import com.frederikberg.mailverdict.nav.Route
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.io.File

/**
 * The composer stores of [connection]; unsent mail is kept in files per server and person, none at all in a fixture run, whose
 * canned address suggestions are narrowed to what was typed as a server's search would.
 */
fun AppGraph.composeArea(connection: Connection): ComposeArea =
    connectionStores.get(connection, ComposeArea::class) { scope ->
        val backend = ApiComposerBackend(connection.api, mailArea(connection).cache)
        val folders = UnsentMailFolders(File(composeRoot, serverDirectory(connection.serverUrl)))
        ComposeArea(
            connection,
            scope,
            if (fixtureMode) null else folders.store(mailboxOwner(connection.serverUrl)),
            backend,
            if (fixtureMode) {
                { typed -> FixtureRecipients.matching(backend.searchContacts(typed), typed) }
            } else {
                backend::searchContacts
            },
        ).also { area ->
            if (!fixtureMode) {
                scope.launch {
                    connection.me.me.filterNotNull().collect {
                        folders.recognise(it.userId, it.email)
                        area.unsent.refresh()
                    }
                }
            }
        }
    }

/** The navigation route that opens [this] composer. */
fun ComposeIntent.toRoute(): Route.Compose =
    when (val kind = kind) {
        is ComposeIntent.Kind.New -> Route.Compose(id, KIND_NEW, accountId = kind.accountId)
        is ComposeIntent.Kind.Reply -> Route.Compose(id, KIND_REPLY, messageId = kind.messageId)
        is ComposeIntent.Kind.ReplyAll -> Route.Compose(id, KIND_REPLY_ALL, messageId = kind.messageId)
        is ComposeIntent.Kind.Forward -> Route.Compose(id, KIND_FORWARD, messageId = kind.messageId)
        is ComposeIntent.Kind.Draft -> Route.Compose(id, KIND_DRAFT, messageId = kind.messageId)
        ComposeIntent.Kind.Unsent -> Route.Compose(id, KIND_UNSENT)
        is ComposeIntent.Kind.UndoRestore -> Route.Compose(id, KIND_UNDO, pendingSendId = kind.pendingSendId)
        is ComposeIntent.Kind.Mailto -> Route.Compose(id, KIND_MAILTO, mailto = kind.url, accountId = kind.accountId)
    }

fun Route.Compose.toIntent(): ComposeIntent =
    ComposeIntent(
        when (kind) {
            KIND_REPLY -> ComposeIntent.Kind.Reply(messageId!!)
            KIND_REPLY_ALL -> ComposeIntent.Kind.ReplyAll(messageId!!)
            KIND_FORWARD -> ComposeIntent.Kind.Forward(messageId!!)
            KIND_DRAFT -> ComposeIntent.Kind.Draft(messageId!!)
            KIND_UNSENT -> ComposeIntent.Kind.Unsent
            KIND_UNDO -> ComposeIntent.Kind.UndoRestore(pendingSendId!!)
            KIND_MAILTO -> ComposeIntent.Kind.Mailto(mailto.orEmpty(), accountId)
            else -> ComposeIntent.Kind.New(accountId)
        },
        id,
    )

private const val KIND_NEW = "new"
private const val KIND_REPLY = "reply"
private const val KIND_REPLY_ALL = "reply-all"
private const val KIND_FORWARD = "forward"
private const val KIND_DRAFT = "draft"
private const val KIND_UNDO = "undo"
private const val KIND_UNSENT = "unsent"
private const val KIND_MAILTO = "mailto"
