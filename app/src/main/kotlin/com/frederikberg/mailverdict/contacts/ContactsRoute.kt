package com.frederikberg.mailverdict.contacts

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.calendar.CalendarEditing.Message
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.kit.contacts.BulkOutcome
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactListItem
import com.frederikberg.mailverdict.kit.contacts.ContactSelection
import com.frederikberg.mailverdict.kit.contacts.ContactsOffline
import com.frederikberg.mailverdict.kit.contacts.MailCorrespondents
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.avatarPhotos
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The contacts list wired to the address book on the phone. With a [group] it is that group's list, pushed
 * from a person's page: it filters by the group without moving the main list's chip, and Back returns.
 */
@Composable
fun ContactsRoute(
    graph: AppGraph,
    connection: Connection,
    onOpen: (ContactResponse) -> Unit,
    onOpenAddress: (email: String, name: String) -> Unit,
    onNew: (email: String?, name: String?) -> Unit,
    onMail: (List<String>) -> Unit,
    group: ContactFilter? = null,
    onBack: () -> Unit = {},
    /** Hears whether several contacts are being selected. */
    onSelecting: (Boolean) -> Unit = {},
    /** Each emission scrolls the list back to its first row. */
    backToTop: Flow<Unit>? = null,
    /** A sentence left for the list by the screen that closed onto it ("Contact deleted"), said once. */
    says: String? = null,
    onSaid: () -> Unit = {},
) {
    val store = remember(connection) { graph.contactStore(connection) }
    LaunchedEffect(store) { store.start() }
    val stored by store.state.collectAsState()
    val state = if (group != null) stored.copy(filter = group) else stored
    val reachability by connection.reachability.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    // Searched off the main thread; the last answer stays until the next one is ready, so typing never flashes an empty list.
    val matches by produceState(emptyList(), state.book, query) {
        value = withContext(Dispatchers.Default) { state.book.search(query) }
    }
    var fromMail by remember { mutableStateOf(emptyList<ContactSearchHitOut>()) }
    // The text the mail last answered for: until it is the text typed, "nothing found" is not known yet.
    var mailAnswered by remember { mutableStateOf("") }
    val book by rememberUpdatedState(state.book)
    LaunchedEffect(query) {
        if (query.isBlank()) {
            fromMail = emptyList()
            mailAnswered = query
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
        mailAnswered = query
    }
    var refreshing by remember { mutableStateOf(false) }

    // Ids rather than contacts, so a selection survives a rotation and follows live changes.
    var selected by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(says) {
        val said = says ?: return@LaunchedEffect
        onSaid()
        // On the screen's own scope, so taking the sentence does not cut it short.
        scope.launch { snackbar.showSnackbar(said, withDismissAction = true) }
    }
    val readOnly = stringResource(R.string.contacts_group_read_only)
    val resources = LocalResources.current
    val messages = remember(connection) { graph.contactMessages(connection) }
    ContactMessages(messages, snackbar, stringResource(R.string.contact_form_undo))

    fun chosen() = selected.orEmpty().mapNotNull { state.book.contact(it) }

    /** Ends the selection, or keeps selected the contacts an action could not reach. */
    fun finish(outcome: BulkOutcome) {
        selected = outcome.failed.map { it.first.id }.ifEmpty { null }
    }

    val groupName =
        when (group) {
            is ContactFilter.Category -> group.name
            is ContactFilter.GroupCard ->
                state.book.groupCards
                    .firstOrNull { it.id == group.id }
                    ?.name
                    .orEmpty()
            else -> null
        }

    val selectingNow = selected != null
    LaunchedEffect(selectingNow) { onSelecting(selectingNow) }
    var toTop by remember { mutableIntStateOf(0) }
    LaunchedEffect(backToTop) { backToTop?.collect { toTop++ } }

    // Back first ends a selection, then leaves the search, then the list.
    BackHandler(enabled = selected != null) { selected = null }
    BackHandler(enabled = selected == null && query.isNotEmpty()) { query = "" }

    CompositionLocalProvider(LocalAvatarPhotos provides remember(connection) { graph.avatarPhotos(connection) }) {
        ContactsScreen(
            state = state,
            query = query,
            results = ContactSearchResults(matches, fromMail, mailPending = mailAnswered != query),
            recent = state.recent,
            today = LocalDate.now(),
            offline = ContactsOffline.notice(reachability, state.unreachable, state.completeAtMs?.let { savedAt(it) }),
            place = store.places[state.filter],
            callbacks =
                ContactsCallbacks(
                    onOpen = onOpen,
                    onOpenAddress = onOpenAddress,
                    onQuery = { query = it },
                    onFilter = store::setFilter,
                    onRefresh = {
                        scope.launch {
                            refreshing = true
                            try {
                                store.refresh().join()
                            } finally {
                                refreshing = false
                            }
                        }
                    },
                    onPlace = { filter, key, offset -> store.places[filter] = key to offset },
                    onNew = { onNew(null, null) },
                    onAddCorrespondent = { onNew(it.email, it.name) },
                    onSelect = { selected = emptyList() },
                    onMailShown = {
                        val shown = state.book.rows(state.filter).mapNotNull { (it as? ContactListItem.Row)?.contact }
                        onMail(ContactSelection.recipients(shown))
                    },
                    selection =
                        SelectionCallbacks(
                            onToggle = { c ->
                                val now = selected.orEmpty()
                                selected = if (c.id in now) now - c.id else now + c.id
                            },
                            onSelectAll = {
                                val shown =
                                    state.book
                                        .rows(
                                            state.filter,
                                        ).mapNotNull { (it as? ContactListItem.Row)?.contact?.id }
                                selected = shown
                                scope.launch {
                                    snackbar.showSnackbar(
                                        resources.getQuantityString(
                                            R.plurals.contacts_selected_all,
                                            shown.size,
                                            shown.size,
                                        ),
                                    )
                                }
                            },
                            onDone = { selected = null },
                            onMail = {
                                onMail(ContactSelection.recipients(chosen()))
                                selected = null
                            },
                            onAddToGroup = { group ->
                                val contacts = chosen()
                                messages.launchWrite {
                                    val outcome = ContactSelection.addToGroup(store, contacts, group, readOnly)
                                    finish(outcome)
                                    // Thirty put in the wrong group would be thirty forms to open: Undo takes
                                    // the group off exactly those the action put in it.
                                    val takeBack: suspend () -> Unit = {
                                        val back = ContactSelection.removeFromGroup(store, outcome.changed, group)
                                        val ungrouped = ContactSelection.ungroupOutcome(group, back)
                                        messages.say(
                                            Message(ungrouped, messages.now(), refusal = back.failed.isNotEmpty()),
                                        )
                                    }
                                    messages.say(
                                        Message(
                                            ContactSelection.groupOutcome(group, outcome),
                                            messages.now(),
                                            undo = takeBack.takeIf { outcome.changed.isNotEmpty() },
                                            refusal = outcome.failed.isNotEmpty(),
                                        ),
                                    )
                                }
                            },
                            onDelete = {
                                val contacts = chosen()
                                scope.launch {
                                    val outcome = ContactSelection.delete(store, contacts)
                                    finish(outcome)
                                    val said = ContactSelection.deleteOutcome(outcome)
                                    if (outcome.failed.isEmpty()) {
                                        snackbar.showSnackbar(
                                            said,
                                        )
                                    } else {
                                        snackbar.showRefusal(said)
                                    }
                                }
                            },
                        ),
                ),
            selected = selected?.toSet(),
            snackbar = snackbar,
            refreshing = refreshing,
            group = groupName?.let { GroupList(it, onBack) },
            scrollToTop = toTop,
        )
    }
}

/** How long typing pauses before the server is asked for people from the mail. */
private const val MAIL_SEARCH_PAUSE_MS = 250L
