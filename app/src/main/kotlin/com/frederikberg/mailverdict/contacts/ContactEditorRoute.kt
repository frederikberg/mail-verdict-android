package com.frederikberg.mailverdict.contacts

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactForm
import com.frederikberg.mailverdict.kit.contacts.ContactFormTarget
import com.frederikberg.mailverdict.kit.contacts.ContactSelection
import com.frederikberg.mailverdict.kit.contacts.OpenedForm
import com.frederikberg.mailverdict.kit.contacts.SaveOutcome
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.avatarPhotos
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** The form as a saved instance state survives process death: its fields as JSON. */
private val FormSaver =
    Saver<ContactForm?, String>(
        save = { form -> form?.let { ContractJson.encodeToString(ContactForm.serializer(), it) } ?: "" },
        restore = { text ->
            text.takeIf { it.isNotEmpty() }?.let { ContractJson.decodeFromString(ContactForm.serializer(), it) }
        },
    )

/**
 * The contact form wired to the book and the drafts. What the person types is the form's own state (kept
 * across a rotation and process death) and is written to the draft on every change; the draft goes once
 * the server accepted the save or the person discarded it.
 */
@Composable
fun ContactEditorRoute(
    graph: AppGraph,
    connection: Connection,
    target: ContactFormTarget,
    onDone: () -> Unit,
    onSaved: (ContactResponse) -> Unit,
    onDeleted: () -> Unit,
) {
    val store = remember(connection) { graph.contactStore(connection) }
    LaunchedEffect(store) { store.start() }
    val editor = remember(connection, target) { graph.contactEditor(connection, target) }
    val opened by produceState<OpenedForm?>(null, editor) { value = editor.open() }
    val state by store.state.collectAsState()
    var form by rememberSaveable(stateSaver = FormSaver) { mutableStateOf<ContactForm?>(null) }
    var restoredShown by rememberSaveable { mutableStateOf(true) }
    // The restored draft was discarded and can still be brought back, until the person types again.
    var discarded by rememberSaveable { mutableStateOf(false) }
    val saves = remember(connection) { graph.contactSaves(connection) }
    // Saved, so a form brought back while its save is under way waits for that save's answer.
    var saving by rememberSaveable { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current

    // Registered before the form opens, so a picture taken while the process was gone still arrives.
    val offlineText = stringResource(R.string.contact_form_offline)
    val photoFailed = stringResource(R.string.contact_form_photo_failed)
    val takePhoto = rememberSaveable { mutableStateOf<Uri?>(null) }

    fun usePhoto(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val url = withContext(Dispatchers.IO) { ContactPhotos.dataUrl(context.contentResolver, uri) }
            if (url == null) problem = photoFailed else form = form?.copy(photo = url)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { usePhoto(it) }
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
            if (taken) usePhoto(takePhoto.value)
        }

    val start = opened ?: return
    if (start.gone) {
        Gone(onDone)
        return
    }
    if (form == null) form = start.form
    val current = form ?: return
    // A form brought back after the process ended holds on to the discarded draft as the first one did.
    LaunchedEffect(editor) { if (discarded) editor.discardRestored() }
    LaunchedEffect(current) { editor.keep(current) }

    val contact = start.contact?.let { state.book.contact(it.id) ?: it }
    val name = listOf(current.given, current.family).filter { it.isNotBlank() }.joinToString(" ")
    if (discarded && current != start.base) discarded = false
    val view =
        ContactEditorView(
            form = current,
            isNew = target is ContactFormTarget.New,
            dirty = current != start.base,
            identity = current.emails.firstOrNull()?.value ?: name,
            photo = contact?.photoSource,
            newPhoto = remember(current.photo) { ContactPhotos.preview(current.photo) },
            knownGroups =
                remember(
                    state.book,
                ) { state.book.chips().mapNotNull { (it.filter as? ContactFilter.Category)?.name } },
            addressbooks = state.book.addressbooks.filterNot { it.readOnly },
            restored =
                start.restored?.takeIf { restoredShown }?.let {
                    RestoredNotice(
                        it.savedAtMs,
                        it.contactChangedSince,
                    )
                },
            discarded = discarded,
            saving = saving,
            problem = problem,
            lockedGroups = contact?.let { c -> state.book.groupCardsOf(c).map { it.name } }.orEmpty(),
        )

    fun take(outcome: SaveOutcome) {
        when (outcome) {
            is SaveOutcome.Saved -> onSaved(outcome.contact)
            SaveOutcome.Offline -> problem = offlineText
            is SaveOutcome.Refused -> {
                // A refusal about "the address book" names it, also where the form showed no choice.
                val book =
                    contact?.addressbookName
                        ?: state.book.addressbooks
                            .firstOrNull { it.id == current.addressbookId }
                            ?.displayName
                val reason = outcome.reason.trim().removeSuffix(".")
                problem =
                    if (book != null) {
                        resources.getString(R.string.contact_form_refused_in, book, reason)
                    } else {
                        resources.getString(R.string.contact_form_refused, reason)
                    }
            }
        }
    }

    suspend fun await(save: Deferred<SaveOutcome>) {
        try {
            val outcome = save.await()
            saves.taken(target, save)
            take(outcome)
        } finally {
            saving = false
        }
    }
    // A form that comes back while saving (a rotation, a theme switch) takes the answer of the save it started.
    LaunchedEffect(editor) {
        if (!saving) return@LaunchedEffect
        val running = saves.of(target)
        if (running == null) saving = false else await(running)
    }
    CompositionLocalProvider(LocalAvatarPhotos provides remember(connection) { graph.avatarPhotos(connection) }) {
        ContactEditorScreen(
            view = view,
            today = LocalDate.now(),
            zone = ZoneId.systemDefault(),
            callbacks =
                ContactEditorCallbacks(
                    onChange = {
                        form = it
                        problem = null
                    },
                    onSave = {
                        saving = true
                        problem = null
                        val save = saves.start(target) { editor.save(current) }
                        scope.launch { await(save) }
                    },
                    onClose = {
                        scope.launch {
                            editor.discard()
                            onDone()
                        }
                    },
                    onDiscardRestored = {
                        editor.discardRestored()
                        restoredShown = false
                        discarded = true
                        form = start.base
                    },
                    onUndoDiscard = {
                        editor.undoDiscard()
                        discarded = false
                        restoredShown = true
                        start.restored?.let { form = it.form }
                    },
                    onPhoto = { choice ->
                        when (choice) {
                            PhotoChoice.Pick ->
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            PhotoChoice.Take -> {
                                val file =
                                    File(
                                        File(context.cacheDir, "contacts/photos"),
                                        "capture.jpg",
                                    ).apply { parentFile?.mkdirs() }
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                                takePhoto.value = uri
                                camera.launch(uri)
                            }
                            PhotoChoice.Remove -> form = current.copy(photo = if (contact?.photo != null) "" else null)
                        }
                    },
                    onDelete = contact?.let { { deleting = true } },
                ),
        )
    }
    if (deleting && contact != null) {
        val question = ContactSelection.deleteQuestion(listOf(contact))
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
                                store.delete(contact.id)
                                editor.discard()
                                onDeleted()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: ApiError) {
                                problem = resources.getString(R.string.person_delete_failed, e.userMessage)
                            }
                        }
                    },
                    modifier = Modifier.testTag(ContactEditorTags.DELETE + "-confirm"),
                ) { Text(stringResource(R.string.contacts_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.contacts_delete_cancel)) }
            },
        )
    }
}

/** The contact to edit no longer exists: say so, and that what was typed for it waits as a new contact. */
@Composable
private fun Gone(onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        text = { Text(stringResource(R.string.contact_form_gone)) },
        confirmButton = { TextButton(onClick = onDone) { Text(stringResource(android.R.string.ok)) } },
    )
}
