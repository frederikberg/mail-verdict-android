package com.frederikberg.mailverdict.contacts

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.SearchResult
import com.frederikberg.mailverdict.kit.api.getContact
import com.frederikberg.mailverdict.kit.api.resolveContact
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.contacts.ContactAddition
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactNames
import com.frederikberg.mailverdict.kit.contacts.ContactSelection
import com.frederikberg.mailverdict.kit.contacts.PersonEventRow
import com.frederikberg.mailverdict.kit.contacts.PersonEvents
import com.frederikberg.mailverdict.kit.contacts.PersonMail
import com.frederikberg.mailverdict.kit.contacts.PersonMailLookup
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.avatarPhotos
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId

/**
 * A person's page wired to the address book on the phone: a contact opens from the copy at once and
 * follows its live changes; one not on the phone yet, or an address, is asked of the server. A contact
 * that disappears while open stays on screen with a line saying it was deleted.
 */
@Composable
fun PersonRoute(
    graph: AppGraph,
    connection: Connection,
    contactId: String?,
    email: String?,
    name: String?,
    onBack: () -> Unit,
    /** A new mail to an address, from the account of the newest mail with the person where there is one. */
    onMail: (address: String, accountId: String?) -> Unit,
    /** A group's list; null where a group's list is not offered (over the composer). */
    onGroup: ((ContactFilter) -> Unit)?,
    onEdit: (contactId: String) -> Unit,
    onAddToContacts: (email: String, name: String?) -> Unit,
    onAddToAContact: (email: String, name: String?) -> Unit,
    onCopyToMyBook: (contactId: String) -> Unit,
    onCopyToAnotherBook: (contactId: String) -> Unit,
    onDeleted: () -> Unit,
    /** What "Add to a contact..." just added to this contact: the page says so, with Undo. */
    added: ContactAddition? = null,
    /** [added] was the contact's already, so nothing was written: the page says that instead. */
    alreadyHad: Boolean = false,
    /** One of the person's latest mails, in the reader paging through the search it was found under. */
    onOpenMail: ((SearchResult, address: String) -> Unit)? = null,
    /** The mail search from or to the person's address. */
    onAllMail: ((address: String) -> Unit)? = null,
    onOpenEvent: ((PersonEventRow) -> Unit)? = null,
    /** False over the composer: a second message is not started from under the first. */
    canMail: Boolean = true,
    /** "New event with …": the quick sheet with the person's name and first address; null leaves it out. */
    onNewEvent: ((name: String?, email: String?) -> Unit)? = null,
) {
    val store = remember(connection) { graph.contactStore(connection) }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    val onPhone = contactId?.let { state.book.contact(it) } ?: email?.let { state.book.byEmail(it) }

    // Asked of the server only when the phone's copy, once opened, does not hold the person.
    var asked by remember { mutableStateOf<Lookup>(Lookup.NotYet) }
    LaunchedEffect(state.opened, onPhone == null, asked == Lookup.NotYet) {
        if (!state.opened || onPhone != null || asked != Lookup.NotYet) return@LaunchedEffect
        asked =
            try {
                Lookup.Answered(
                    when {
                        contactId != null -> connection.api.getContact(contactId)
                        email != null -> connection.api.resolveContact(email)
                        else -> null
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                if (e.statusCode == NOT_FOUND) Lookup.Answered(null) else Lookup.Failed
            }
    }
    val current = onPhone ?: (asked as? Lookup.Answered)?.contact
    var lastShown by remember { mutableStateOf<ContactResponse?>(null) }
    if (current != null && current != lastShown) lastShown = current
    val shown = current ?: lastShown
    val deleted = current == null && lastShown != null

    val person: Person? =
        when {
            shown != null ->
                Person.Contact(
                    shown,
                    state.book.groupCardsOf(shown),
                    state.book.addressbooks.firstOrNull { it.id == shown.addressbookId },
                )
            email != null && contactId == null && asked != Lookup.NotYet -> Person.Address(email, name)
            else -> null
        }
    val addresses =
        when (person) {
            is Person.Contact -> person.contact.emails.map { it.email }
            is Person.Address -> listOf(person.email)
            null -> emptyList()
        }
    val mailLookup by produceState<MailLookup>(MailLookup.Loading, addresses) {
        if (addresses.isEmpty()) return@produceState
        value =
            try {
                MailLookup.Done(PersonMailLookup.of(connection.api, addresses))
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiError) {
                MailLookup.Failed
            }
    }
    val mail = (mailLookup as? MailLookup.Done)?.mail

    // The next events with the person, only where events can be opened.
    val context = LocalContext.current
    val clock24 =
        android.text.format.DateFormat
            .is24HourFormat(context)
    val events by produceState<PersonEvents?>(null, addresses, onOpenEvent != null) {
        if (onOpenEvent == null || addresses.isEmpty()) return@produceState
        value =
            try {
                PersonEvents.load(
                    connection.api,
                    addresses,
                    graph.calendarClock(),
                    CalendarClock(ZoneId.systemDefault(), clock24),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiError) {
                PersonEvents.Failed
            }
    }
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.person_copied)
    val readOnlyReason = stringResource(R.string.contacts_group_read_only)
    var deleting by rememberSaveable { mutableStateOf(false) }
    var addedSaid by rememberSaveable { mutableStateOf(false) }
    val addedText = stringResource(R.string.person_added_address)
    val hadNumber = stringResource(R.string.person_already_has_number)
    val hadAddress = stringResource(R.string.person_already_has_address)
    val undo = stringResource(R.string.contact_form_undo)
    val undoFailed = stringResource(R.string.person_undo_failed)
    val noApp = stringResource(R.string.person_no_app)

    // A tablet without a dialer, a phone without maps: said, rather than a button that highlights and does nothing.
    fun handOff(intent: Intent) {
        if (!hand(context, intent)) scope.launch { snackbar.showSnackbar(noApp) }
    }
    // Said once, where the address went: a row tapped one too high gave it to the wrong person.
    val addedTo = (person as? Person.Contact)?.contact
    LaunchedEffect(added, addedTo != null) {
        if (added == null || addedTo == null || addedSaid) return@LaunchedEffect
        addedSaid = true
        if (alreadyHad) {
            val name = ContactNames.shown(addedTo)
            snackbar.showSnackbar(
                if (added is ContactAddition.Phone) hadNumber.format(name) else hadAddress.format(name, added.value),
            )
            return@LaunchedEffect
        }
        val answer =
            snackbar.showSnackbar(
                addedText.format(added.value, ContactNames.shown(addedTo)),
                undo,
                duration = SnackbarDuration.Long,
            )
        if (answer != SnackbarResult.ActionPerformed) return@LaunchedEffect
        try {
            val now =
                store.state.value.book
                    .contact(addedTo.id) ?: return@LaunchedEffect
            added.undo(now)?.let { store.update(now.id, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            snackbar.showRefusal(undoFailed.format(e.userMessage))
        }
    }
    if (person == null) {
        Unknown(
            missing = contactId != null && asked is Lookup.Answered,
            failed = asked == Lookup.Failed,
            onRetry = { asked = Lookup.NotYet },
            onBack = onBack,
        )
        return
    }
    CompositionLocalProvider(LocalAvatarPhotos provides remember(connection) { graph.avatarPhotos(connection) }) {
        PersonScreen(
            person = person,
            deleted = deleted,
            mail = mail,
            mailFailed = mailLookup == MailLookup.Failed,
            events = events,
            today = LocalDate.now(),
            snackbar = snackbar,
            callbacks =
                PersonCallbacks(
                    onBack = onBack,
                    onMail = { address ->
                        // The newest mail with the person names the account to write from; a tap before it is
                        // read waits a moment for it rather than writing from the default account.
                        scope.launch {
                            val known =
                                withTimeoutOrNull(MAIL_WAIT_MS) {
                                    snapshotFlow { mailLookup }.first { it != MailLookup.Loading }
                                }
                            onMail(address, (known as? MailLookup.Done)?.mail?.lastAccountId)
                        }
                    },
                    canMail = canMail,
                    onOpenMail =
                        onOpenMail?.let { open ->
                            { message -> mail?.foundUnder?.get(message.id)?.let { open(message, it) } }
                        },
                    onAllMail = onAllMail,
                    onOpenEvent = onOpenEvent,
                    onNewEvent =
                        onNewEvent?.let { start ->
                            {
                                val name =
                                    when (person) {
                                        is Person.Contact -> person.contact.summary
                                        is Person.Address -> person.name
                                        null -> null
                                    }
                                start(name, addresses.firstOrNull())
                            }
                        },
                    onCall = { handOff(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it, null))) },
                    onMessage = { handOff(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", it, null))) },
                    onDirections = { handOff(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(it)))) },
                    onWebsite = { handOff(Intent(Intent.ACTION_VIEW, Uri.parse(webAddress(it)))) },
                    onCopy = { text ->
                        context
                            .getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText(text, text))
                        // From Android 13 the system confirms a copy itself; a second line would say it twice.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            scope.launch { snackbar.showSnackbar(copied) }
                        }
                    },
                    onShare = { text ->
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        handOff(Intent.createChooser(send, null))
                    },
                    onGroup = onGroup,
                    onEdit = (person as? Person.Contact)?.let { { onEdit(it.contact.id) } },
                    onAddToContacts = (person as? Person.Address)?.let { { onAddToContacts(it.email, it.name) } },
                    onAddToAContact = (person as? Person.Address)?.let { { onAddToAContact(it.email, it.name) } },
                    onCopyToMyBook =
                        (person as? Person.Contact)
                            ?.takeIf { it.contact.readOnly && state.book.addressbooks.any { b -> !b.readOnly } }
                            ?.let { { onCopyToMyBook(it.contact.id) } },
                    onDelete = (person as? Person.Contact)?.let { { deleting = true } },
                    onAddToGroup =
                        (person as? Person.Contact)?.let { shown ->
                            { group: String ->
                                scope.launch {
                                    val outcome =
                                        ContactSelection.addToGroup(store, listOf(shown.contact), group, readOnlyReason)
                                    val answer =
                                        if (outcome.failed.isEmpty()) {
                                            snackbar.showSnackbar(
                                                resources.getString(R.string.person_added_to_group, group.trim()),
                                                undo.takeIf { outcome.changed.isNotEmpty() },
                                                duration = SnackbarDuration.Long,
                                            )
                                        } else {
                                            snackbar.showRefusal(ContactSelection.groupOutcome(group, outcome))
                                        }
                                    if (answer == SnackbarResult.ActionPerformed) {
                                        val back = ContactSelection.removeFromGroup(store, outcome.changed, group)
                                        if (back.failed.isNotEmpty()) {
                                            snackbar.showRefusal(ContactSelection.ungroupOutcome(group, back))
                                        }
                                    }
                                }
                            }
                        },
                    groups = state.book.categoryNames(),
                    onCopyToAnotherBook =
                        (person as? Person.Contact)
                            ?.takeIf { shown ->
                                state.book.addressbooks.any { !it.readOnly && it.id != shown.contact.addressbookId }
                            }?.let { { onCopyToAnotherBook(it.contact.id) } },
                ),
        )
    }
    val doomed = (person as? Person.Contact)?.contact
    if (deleting && doomed != null) {
        val question = ContactSelection.deleteQuestion(listOf(doomed))
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(question.title) },
            text = { Text(question.text) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = false
                        scope.launch {
                            try {
                                store.delete(doomed.id)
                                onDeleted()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: ApiError) {
                                snackbar.showRefusal(resources.getString(R.string.person_delete_failed, e.userMessage))
                            }
                        }
                    },
                    modifier = Modifier.testTag(PersonTags.DELETE + "-confirm"),
                ) { Text(stringResource(R.string.contacts_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.contacts_delete_cancel)) }
            },
        )
    }
}

private sealed interface Lookup {
    data object NotYet : Lookup

    data object Failed : Lookup

    data class Answered(
        val contact: ContactResponse?,
    ) : Lookup
}

/** The person's latest mail: asked, answered, or not answered. */
private sealed interface MailLookup {
    data object Loading : MailLookup

    data object Failed : MailLookup

    data class Done(
        val mail: PersonMail,
    ) : MailLookup
}

private const val NOT_FOUND = 404

/** How long Mail waits for the person's newest mail, which names the account to write from. */
private const val MAIL_WAIT_MS = 1_500L

/** Nothing to show yet, a contact that no longer exists, or one the server could not be asked about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Unknown(
    missing: Boolean,
    failed: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        if (missing) {
            Text(
                stringResource(R.string.person_deleted),
                style = MaterialTheme.typography.bodyLarge,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp)
                        .testTag(PersonTags.DELETED),
            )
        } else if (failed) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp)
                    .testTag(PersonTags.LOAD_FAILED),
            ) {
                Text(stringResource(R.string.person_load_failed), style = MaterialTheme.typography.bodyLarge)
                TextButton(onClick = onRetry, modifier = Modifier.testTag(PersonTags.LOAD_RETRY)) {
                    Text(stringResource(R.string.person_load_retry))
                }
            }
        }
    }
}

/** "lena-hofmann.example.com" as an address a browser opens. */
private fun webAddress(url: String): String = if (url.contains("://")) url else "https://$url"

/** The person's own apps do the rest: the dialer, messages, maps, a browser, a share target. False when none can. */
private fun hand(
    context: Context,
    intent: Intent,
): Boolean =
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
