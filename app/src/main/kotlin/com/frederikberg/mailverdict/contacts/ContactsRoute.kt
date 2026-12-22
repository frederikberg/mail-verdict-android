package com.frederikberg.mailverdict.contacts

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.kit.contacts.MailCorrespondents
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.avatarPhotos
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The contacts list wired to the address book on the phone. */
@Composable
fun ContactsRoute(
    graph: AppGraph,
    connection: Connection,
    onOpen: (ContactResponse) -> Unit,
    onOpenAddress: (email: String, name: String) -> Unit,
) {
    val store = remember(connection) { graph.contactStore(connection) }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    val reachability by connection.reachability.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    // Searched off the main thread; the last answer stays until the next one is ready, so typing never flashes an empty list.
    val matches by produceState(emptyList(), state.book, query) {
        value = withContext(Dispatchers.Default) { state.book.search(query) }
    }
    var fromMail by remember { mutableStateOf(emptyList<ContactSearchHitOut>()) }
    val book by rememberUpdatedState(state.book)
    LaunchedEffect(query) {
        if (query.isBlank()) {
            fromMail = emptyList()
            return@LaunchedEffect
        }
        delay(MAIL_SEARCH_PAUSE_MS)
        fromMail =
            try {
                MailCorrespondents.notInContacts(connection.api, query, book)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiError) {
                emptyList()
            }
    }

    // Back first leaves the search, then the list.
    BackHandler(enabled = query.isNotEmpty()) { query = "" }

    CompositionLocalProvider(LocalAvatarPhotos provides remember(connection) { graph.avatarPhotos(connection) }) {
        ContactsScreen(
            state = state,
            query = query,
            results = ContactSearchResults(matches, fromMail),
            // The contacts last mailed with need a route the server does not have yet; until then the row is absent.
            recent = emptyList(),
            today = LocalDate.now(),
            offline = OfflineNotice.make(reachability, state.completeAtMs.takeIf { state.unreachable }),
            place = store.places[state.filter],
            callbacks =
                ContactsCallbacks(
                    onOpen = onOpen,
                    onOpenAddress = onOpenAddress,
                    onQuery = { query = it },
                    onFilter = store::setFilter,
                    onRefresh = { store.refresh() },
                    onPlace = { filter, key, offset -> store.places[filter] = key to offset },
                ),
        )
    }
}

/** How long typing pauses before the server is asked for people from the mail. */
private const val MAIL_SEARCH_PAUSE_MS = 250L
