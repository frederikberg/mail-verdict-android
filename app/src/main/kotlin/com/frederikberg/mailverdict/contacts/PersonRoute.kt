package com.frederikberg.mailverdict.contacts

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.api.getContact
import com.frederikberg.mailverdict.kit.api.resolveContact
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.PersonMail
import com.frederikberg.mailverdict.kit.contacts.PersonMailLookup
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.avatarPhotos
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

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
    onMail: (String) -> Unit,
    onGroup: (ContactFilter) -> Unit,
) {
    val store = remember(connection) { graph.contactStore(connection) }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    val onPhone = contactId?.let { state.book.contact(it) } ?: email?.let { state.book.byEmail(it) }

    // Asked of the server only when the phone's copy, once opened, does not hold the person.
    var asked by remember { mutableStateOf<Lookup>(Lookup.NotYet) }
    LaunchedEffect(state.opened, onPhone == null) {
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
    val mail by produceState<PersonMail?>(null, addresses) {
        if (addresses.isEmpty()) return@produceState
        value =
            try {
                PersonMailLookup.of(connection.api, addresses)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiError) {
                null
            }
    }

    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.person_copied)
    if (person == null) {
        Unknown(missing = contactId != null && asked is Lookup.Answered, onBack = onBack)
        return
    }
    CompositionLocalProvider(LocalAvatarPhotos provides remember(connection) { graph.avatarPhotos(connection) }) {
        PersonScreen(
            person = person,
            deleted = deleted,
            mail = mail,
            today = LocalDate.now(),
            snackbar = snackbar,
            callbacks =
                PersonCallbacks(
                    onBack = onBack,
                    onMail = onMail,
                    onCall = { hand(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it, null))) },
                    onMessage = { hand(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", it, null))) },
                    onDirections = {
                        hand(
                            context,
                            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(it))),
                        )
                    },
                    onWebsite = { hand(context, Intent(Intent.ACTION_VIEW, Uri.parse(webAddress(it)))) },
                    onCopy = { text ->
                        context
                            .getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText(text, text))
                        scope.launch { snackbar.showSnackbar(copied) }
                    },
                    onShare = { text ->
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        hand(context, Intent.createChooser(send, null))
                    },
                    onGroup = onGroup,
                ),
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

private const val NOT_FOUND = 404

/** Nothing to show yet, or a contact that no longer exists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Unknown(
    missing: Boolean,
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
        }
    }
}

/** "lena-hofmann.example.com" as an address a browser opens. */
private fun webAddress(url: String): String = if (url.contains("://")) url else "https://$url"

/** The person's own apps do the rest: the dialer, messages, maps, a browser, a share target. */
private fun hand(
    context: Context,
    intent: Intent,
) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No app on the phone handles this; nothing to do.
    }
}
