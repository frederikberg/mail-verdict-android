package com.frederikberg.mailverdict.contacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.contacts.ContactAddition
import com.frederikberg.mailverdict.kit.contacts.ContactNames
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.avatarPhotos
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ContactPickerTags {
    const val SEARCH = "contact-picker-search"
    const val WRITING = "contact-picker-writing"

    fun row(id: String) = "contact-picker:$id"
}

/**
 * "Add to a contact...": the contacts the person may change, searchable; a tap adds the mail address or
 * phone number of [addition] to that contact and opens its page. A refusal stays on the picker with the server's words.
 */
@Composable
fun ContactPickerRoute(
    graph: AppGraph,
    connection: Connection,
    addition: ContactAddition,
    onBack: () -> Unit,
    /** The contact, and whether anything was written: a contact that had the value already is only opened. */
    onAdded: (ContactResponse, Boolean) -> Unit,
) {
    val store = remember(connection) { graph.contactStore(connection) }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // One write at a time: a second tap while the first is out would add the value twice, or to a second person.
    var writing by remember { mutableStateOf<String?>(null) }
    val resources = LocalResources.current
    val writable =
        remember(state.book, query) {
            val all = if (query.isBlank()) state.book.contacts else state.book.search(query).map { it.contact }
            all.filterNot { it.readOnly }
        }
    CompositionLocalProvider(LocalAvatarPhotos provides remember(connection) { graph.avatarPhotos(connection) }) {
        ContactPickerScreen(addition.value, query, { query = it }, writable, snackbar, onBack, writing) { contact ->
            if (writing != null) return@ContactPickerScreen
            writing = contact.id
            scope.launch {
                try {
                    // Asked of the contact as the book holds it now, not of the row's copy.
                    val now =
                        store.state.value.book
                            .contact(contact.id) ?: contact
                    val request = addition.request(now)
                    val saved = request?.let { store.update(now.id, it) }
                    // The page opens from the main thread whichever thread the write came back on.
                    withContext(Dispatchers.Main.immediate) { onAdded(saved ?: now, saved != null) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiError) {
                    writing = null
                    snackbar.showRefusal(resources.getString(R.string.person_add_address_failed, e.userMessage))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactPickerScreen(
    email: String,
    query: String,
    onQuery: (String) -> Unit,
    contacts: List<ContactResponse>,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    /** The contact being written to: its row shows the write under way, and no row takes a tap meanwhile. */
    writing: String?,
    onPick: (ContactResponse) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.picker_title, email),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(R.string.contacts_search)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                shape = RoundedCornerShape(50),
                colors =
                    TextFieldDefaults.colors(
                        focusedIndicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedIndicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 16.dp,
                            vertical = 4.dp,
                        ).testTag(ContactPickerTags.SEARCH),
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(contacts, key = { it.id }) { contact ->
                    val name = ContactNames.shown(contact)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = writing == null) { onPick(contact) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag(ContactPickerTags.row(contact.id)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ContactAvatar(contact, 40.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            contact.emails.firstOrNull()?.let {
                                Text(
                                    it.email,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (contact.id == writing) {
                            CircularProgressIndicator(
                                Modifier.size(24.dp).testTag(ContactPickerTags.WRITING),
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}
