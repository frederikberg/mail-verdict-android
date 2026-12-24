package com.frederikberg.mailverdict.contacts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.AddCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoSource
import com.frederikberg.mailverdict.kit.contacts.AddressFields
import com.frederikberg.mailverdict.kit.contacts.ContactBirthday
import com.frederikberg.mailverdict.kit.contacts.ContactForm
import com.frederikberg.mailverdict.kit.contacts.ContactLabels
import com.frederikberg.mailverdict.kit.contacts.LabelledValue
import com.frederikberg.mailverdict.kit.contacts.LineSlot
import com.frederikberg.mailverdict.kit.contacts.RemovedLines
import com.frederikberg.mailverdict.ui.Avatar
import com.frederikberg.mailverdict.ui.KeyboardLeavesTheWindowInPlace
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.MonthDay
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle

object ContactEditorTags {
    const val FORM = "contact-form"
    const val CLOSE = "contact-form-close"
    const val SAVE = "contact-form-save"
    const val SAVE_REASON = "contact-form-save-reason"
    const val PROBLEM = "contact-form-problem"
    const val RESTORED = "contact-form-restored"
    const val RESTORED_DISCARD = "contact-form-restored-discard"
    const val DISCARDED = "contact-form-discarded"
    const val DISCARDED_UNDO = "contact-form-discarded-undo"
    const val PHOTO_REMOVED = "contact-form-photo-removed"
    const val PHOTO = "contact-form-photo"
    const val GIVEN = "contact-form-given"
    const val FAMILY = "contact-form-family"
    const val COMPANY = "contact-form-company"
    const val TITLE = "contact-form-title"
    const val BIRTHDAY = "contact-form-birthday"
    const val YEAR_UNKNOWN = "contact-form-year-unknown"
    const val SHOWN_AS = "contact-form-shown-as"
    const val NOTES = "contact-form-notes"
    const val NEW_GROUP = "contact-form-new-group"
    const val NEW_GROUP_NAME = "contact-form-new-group-name"
    const val ADDRESSBOOK = "contact-form-addressbook"
    const val DELETE = "contact-form-delete"
    const val DISCARD = "contact-form-discard"
    const val KEEP_EDITING = "contact-form-keep-editing"

    fun value(
        kind: String,
        index: Int,
    ) = "contact-form-$kind:$index"

    fun label(
        kind: String,
        index: Int,
    ) = "contact-form-$kind-label:$index"

    fun remove(
        kind: String,
        index: Int,
    ) = "contact-form-$kind-remove:$index"

    fun add(kind: String) = "contact-form-$kind-add"

    /** Why Save refuses a line, under it. */
    fun refused(
        kind: String,
        index: Int,
    ) = "contact-form-$kind-refused:$index"

    /** A line removed from a list, shown struck through with its Undo until the form closes. */
    fun removed(kind: String) = "contact-form-$kind-removed"

    fun choice(label: String) = "contact-form-choice:$label"

    fun group(name: String) = "contact-form-group:$name"
}

/** The words of a restored draft: when it was typed, and whether the contact changed since. */
data class RestoredNotice(
    val savedAtMs: Long,
    val contactChangedSince: Boolean,
)

/** Everything the form shows besides the fields themselves. */
data class ContactEditorView(
    val form: ContactForm,
    val isNew: Boolean,
    /** The form differs from what it opened with: closing it asks first. */
    val dirty: Boolean,
    /** What picks the avatar's colour. */
    val identity: String,
    /** The contact's own photo, shown while the form leaves the photo as it is. */
    val photo: AvatarPhotoSource?,
    /** A picture picked in this form, decoded. */
    val newPhoto: ImageBitmap?,
    /** Every group of the address book, offered as chips. */
    val knownGroups: List<String>,
    /** Where a new contact can go. */
    val addressbooks: List<AddressbookSummaryResponse>,
    val restored: RestoredNotice? = null,
    /** The person discarded the restored draft; it can still be brought back. */
    val discarded: Boolean = false,
    val saving: Boolean = false,
    /** What happened to the last save, in words, when it did not go through. */
    val problem: String? = null,
    /** The groups the address book keeps the contact in, which the form shows and cannot change. */
    val lockedGroups: List<String> = emptyList(),
)

/** What the photo menu asks for. */
enum class PhotoChoice { Pick, Take, Remove }

class ContactEditorCallbacks(
    val onChange: (ContactForm) -> Unit,
    val onSave: () -> Unit,
    /** Leaves the form; its draft goes, since the person either had nothing to keep or chose Discard. */
    val onClose: () -> Unit,
    /** Shows the form as it was without the restored draft; the draft waits for [onUndoDiscard]. */
    val onDiscardRestored: () -> Unit,
    val onPhoto: (PhotoChoice) -> Unit,
    /** Asks before deleting; null on a new contact. */
    val onDelete: (() -> Unit)? = null,
    /** Brings the discarded draft back into the form. */
    val onUndoDiscard: () -> Unit = {},
)

/**
 * The contact form, a full-screen page: photo, first and last name, company and job title, labelled lists of
 * phones, mail addresses, postal addresses (five fields each) and websites, birthday, groups as chips,
 * notes, the address book of a new contact, and Delete contact at the end of an edit. Every field carries
 * its label above its value. Save stays off until the form can be saved ([ContactForm.canSave]); the
 * reason, a refused line's own reason under it, and what became of a save that did not go through, sit under the bar, where they are seen however
 * far down the person is. A removed line stays in its place, struck through, with Undo, until the form
 * closes. Closing with changes asks first; Back does the same.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactEditorScreen(
    view: ContactEditorView,
    today: LocalDate,
    zone: ZoneId,
    callbacks: ContactEditorCallbacks,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val close = { if (view.dirty) asking = true else callbacks.onClose() }
    BackHandler(enabled = view.dirty) { asking = true }
    val backAsks = { event: KeyEvent ->
        val asks = view.dirty && event.key == Key.Back
        if (asks && event.type == KeyEventType.KeyUp) asking = true
        asks
    }
    val form = view.form
    val change = callbacks.onChange
    val ids = rememberSaveable(saver = LineIds.Saver) { LineIds() }
    val labelsAbove = labelsAbove()
    KeyboardLeavesTheWindowInPlace()
    CompositionLocalProvider(LocalLabelsAbove provides labelsAbove) {
        Scaffold(
            // Back with a field in focus asks at once, before the keyboard or the field takes the key: a first Back
            // that only hid the keyboard or dropped the cursor read as a Back that did nothing.
            modifier =
                Modifier
                    .onPreInterceptKeyBeforeSoftKeyboard(backAsks)
                    .onPreviewKeyEvent(backAsks),
            topBar = {
                Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                    TopBar(view, close, callbacks.onSave)
                    PinnedNotes(view)
                }
            },
        ) { padding ->
            // A form replaced as a whole (a draft discarded or brought back) starts without removed lines.
            key(view.restored != null, view.discarded) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp, bottom = 32.dp)
                        .testTag(ContactEditorTags.FORM),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    view.restored?.let { Restored(it, today, zone, callbacks.onDiscardRestored) }
                    if (view.discarded) Discarded(callbacks.onUndoDiscard)
                    PhotoHeader(view, callbacks.onPhoto) { change(form.copy(photo = it)) }
                    NameCard(form, change)
                    LabelledList(
                        kind = "phone",
                        values = form.phones,
                        choices = ContactLabels.phoneChoices,
                        shown = ContactLabels::phone,
                        addText = stringResource(R.string.contact_form_add_phone),
                        keyboard = KeyboardType.Phone,
                        ids = ids,
                        refused = form.phonesWithoutDigit,
                        refusal = stringResource(R.string.contact_form_phone_without_digit),
                        onChange = { change(form.copy(phones = it)) },
                    )
                    LabelledList(
                        kind = "email",
                        values = form.emails,
                        choices = ContactLabels.emailChoices,
                        shown = ContactLabels::email,
                        addText = stringResource(R.string.contact_form_add_email),
                        keyboard = KeyboardType.Email,
                        ids = ids,
                        onChange = { change(form.copy(emails = it)) },
                    )
                    Addresses(form.addresses, ids) { change(form.copy(addresses = it)) }
                    Birthday(form.birthday, today) { change(form.copy(birthday = it)) }
                    Websites(form.urls, ids) { change(form.copy(urls = it)) }
                    Groups(form.groups, view.knownGroups, view.lockedGroups) { change(form.copy(groups = it)) }
                    Notes(form.notes) { change(form.copy(notes = it)) }
                    if (view.isNew && view.addressbooks.size > 1) {
                        AddressbookRow(form.addressbookId, view.addressbooks) { change(form.copy(addressbookId = it)) }
                    }
                    callbacks.onDelete?.let { DeleteRow(it) }
                }
            }
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.contact_form_discard_title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        callbacks.onClose()
                    },
                    modifier = Modifier.testTag(ContactEditorTags.DISCARD),
                ) { Text(stringResource(R.string.contact_form_discard)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { asking = false },
                    modifier = Modifier.testTag(ContactEditorTags.KEEP_EDITING),
                ) { Text(stringResource(R.string.contact_form_keep_editing)) }
            },
        )
    }
}

/**
 * The cursor in the line just added, so "Add phone" is followed by typing at once, with the keyboard the line
 * asks for (the phone pad for a number). [added] names the new line's place in its list.
 */
private class NewLineFocus {
    var index by mutableStateOf<Int?>(null)
    val requester = FocusRequester()

    fun added(at: Int) {
        index = at
    }
}

/** The focus target of the line at [at], when it is the one just added. */
private fun Modifier.takesCursorIf(
    focus: NewLineFocus,
    at: Int,
): Modifier = if (focus.index == at) focusRequester(focus.requester) else this

@Composable
private fun rememberNewLineFocus(): NewLineFocus {
    val focus = remember { NewLineFocus() }
    LaunchedEffect(focus.index) {
        if (focus.index == null) return@LaunchedEffect
        // The line is drawn by now: its field takes the cursor once, then the next added line will.
        focus.requester.requestFocus()
        focus.index = null
    }
    return focus
}

/** Ids for removed lines, unique within one form; kept with the removed lines, so an id is never given twice. */
private class LineIds(
    private var next: Long = 0L,
) {
    fun next(): Long = next++

    companion object {
        val Saver = Saver<LineIds, Long>(save = { it.next }, restore = { LineIds(it) })
    }
}

/**
 * The lines removed from one list as saved instance state: a rotation, a theme switch or the system ending the
 * app keeps each struck-through line with its Undo, as the form keeps what was typed.
 */
private fun <T> removedLinesSaver(value: KSerializer<T>): Saver<RemovedLines<T>, String> {
    val serializer = RemovedLines.serializer(value)
    return Saver(
        save = { ContractJson.encodeToString(serializer, it) },
        restore = { ContractJson.decodeFromString(serializer, it) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(
    view: ContactEditorView,
    close: () -> Unit,
    onSave: () -> Unit,
) {
    val form = view.form
    TopAppBar(
        title = {
            Text(stringResource(if (view.isNew) R.string.contact_form_new else R.string.contact_form_edit))
        },
        navigationIcon = {
            IconButton(onClick = close, modifier = Modifier.testTag(ContactEditorTags.CLOSE)) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.contact_form_close))
            }
        },
        actions = {
            Button(
                onClick = onSave,
                enabled = form.canSave && !view.saving,
                modifier = Modifier.padding(end = 12.dp).testTag(ContactEditorTags.SAVE),
            ) {
                Text(stringResource(if (view.saving) R.string.contact_form_saving else R.string.contact_form_save))
            }
        },
    )
}

/**
 * Why Save is off, and what became of a save that did not go through: under the bar, outside the scrolling form.
 * Once the reason has shown, its place is kept while the form is open: the first letter typed takes the reason
 * away, and the fields under it stay where the person is typing.
 */
@Composable
private fun PinnedNotes(view: ContactEditorView) {
    val blocked = !view.form.knownBy
    val problem = view.problem
    var reasonHeight by rememberSaveable { mutableIntStateOf(0) }
    if (!blocked && problem == null && reasonHeight == 0) return
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (blocked) {
            Note(
                stringResource(R.string.contact_form_save_reason),
                ContactEditorTags.SAVE_REASON,
                error = false,
                modifier = Modifier.onSizeChanged { reasonHeight = maxOf(reasonHeight, it.height) },
            )
        } else if (reasonHeight > 0) {
            Spacer(Modifier.height(with(LocalDensity.current) { reasonHeight.toDp() }))
        }
        problem?.let { Note(it, ContactEditorTags.PROBLEM, error = true) }
    }
}

@Composable
private fun Note(
    text: String,
    tag: String,
    error: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (error) colors.errorContainer else colors.surfaceContainerHigh,
        contentColor = if (error) colors.onErrorContainer else colors.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().testTag(tag),
    ) {
        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** "Restored what you had typed at 13:52", the day named when it was not today, and Discard. */
@Composable
private fun Restored(
    notice: RestoredNotice,
    today: LocalDate,
    zone: ZoneId,
    onDiscard: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val at = Instant.ofEpochMilli(notice.savedAtMs).atZone(zone)
    val time = DateTimeFormatter.ofPattern(clockPattern(), locale).format(at)
    val whenText =
        if (at.toLocalDate() == today) {
            stringResource(R.string.contact_form_restored_at, time)
        } else {
            stringResource(
                R.string.contact_form_restored_on,
                DateTimeFormatter.ofPattern("EEE d MMM", locale).format(at),
                time,
            )
        }
    val text =
        if (notice.contactChangedSince) {
            whenText + " " + stringResource(R.string.contact_form_restored_changed)
        } else {
            whenText
        }
    NoticeWithAction(
        text,
        stringResource(R.string.contact_form_discard),
        ContactEditorTags.RESTORED,
        ContactEditorTags.RESTORED_DISCARD,
        onDiscard,
    )
}

/** In place of the restored line once it was discarded: the draft is still on the phone, and Undo brings it back. */
@Composable
private fun Discarded(onUndo: () -> Unit) =
    NoticeWithAction(
        stringResource(R.string.contact_form_restored_discarded),
        stringResource(R.string.contact_form_undo),
        ContactEditorTags.DISCARDED,
        ContactEditorTags.DISCARDED_UNDO,
        onUndo,
    )

@Composable
private fun NoticeWithAction(
    text: String,
    action: String,
    tag: String,
    actionTag: String,
    onAction: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        val button = @Composable {
            TextButton(
                onClick = onAction,
                modifier = Modifier.testTag(actionTag),
            ) { Text(action) }
        }
        // Side by side; at the largest text the button goes under the sentence, which beside it would wrap into a
        // narrow column of a word or two a line.
        if (largeText()) {
            Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { button() }
            }
        } else {
            Row(
                Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                button()
            }
        }
    }
}

/** "13:52" or "1:52 PM", as the phone's region and its 24-hour setting have it. */
@Composable
internal fun clockPattern(): String =
    if (android.text.format.DateFormat
            .is24HourFormat(LocalContext.current)
    ) {
        "HH:mm"
    } else {
        "h:mm a"
    }

/**
 * The photo, or the initials of a contact that has a name; a new contact shows the camera until it is saved,
 * so its colour does not change with every letter typed. Remove photo leaves "Photo removed" with Undo.
 */
@Composable
private fun PhotoHeader(
    view: ContactEditorView,
    onPhoto: (PhotoChoice) -> Unit,
    setPhoto: (String?) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    // What the form's photo was before Remove photo, while Undo can still put it back.
    var beforeRemoval by rememberSaveable(stateSaver = Removal.Saver) { mutableStateOf<Removal?>(null) }
    val removed = view.form.photo == "" || (beforeRemoval != null && view.newPhoto == null)
    val hasPhoto = view.newPhoto != null || (!removed && view.photo != null)
    val name =
        listOf(view.form.given, view.form.family)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifEmpty { view.form.company }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(CircleShape).clickable { menu = true }) {
            val picked = view.newPhoto
            when {
                picked != null ->
                    Image(
                        picked,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp),
                    )
                view.isNew || name.isBlank() ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.size(96.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(R.drawable.ic_contact_camera),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }
                else -> Avatar(view.identity, name, if (removed) null else view.photo, size = 96.dp)
            }
        }
        val removal = beforeRemoval
        if (removal != null && view.newPhoto == null) {
            Row(Modifier.testTag(ContactEditorTags.PHOTO_REMOVED), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.contact_form_photo_removed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    beforeRemoval = null
                    setPhoto(removal.photo)
                }) { Text(stringResource(R.string.contact_form_undo)) }
            }
        }
        Box {
            if (removal == null || view.newPhoto != null) {
                TextButton(onClick = { menu = true }, modifier = Modifier.testTag(ContactEditorTags.PHOTO)) {
                    Text(
                        stringResource(
                            if (hasPhoto) R.string.contact_form_change_photo else R.string.contact_form_add_photo,
                        ),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.contact_form_photo_pick)) },
                    onClick = {
                        menu = false
                        beforeRemoval = null
                        onPhoto(PhotoChoice.Pick)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.contact_form_photo_take)) },
                    onClick = {
                        menu = false
                        beforeRemoval = null
                        onPhoto(PhotoChoice.Take)
                    },
                )
                if (hasPhoto) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.contact_form_photo_remove)) },
                        onClick = {
                            menu = false
                            beforeRemoval = Removal(view.form.photo)
                            onPhoto(PhotoChoice.Remove)
                        },
                    )
                }
            }
        }
    }
}

/** The form's photo before it was removed: null for the contact's own, or a picture picked in the form. */
private class Removal(
    val photo: String?,
) {
    companion object {
        /** Saved as a list holding the photo, or empty when nothing was removed. */
        val Saver =
            Saver<Removal?, ArrayList<String?>>(
                save = { removal -> removal?.let { arrayListOf(it.photo) } ?: arrayListOf() },
                restore = { saved -> if (saved.isEmpty()) null else Removal(saved[0]) },
            )
    }
}

@Composable
private fun FormCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) { Column(Modifier.padding(vertical = 4.dp)) { content() } }
}

@Composable
private fun CardDivider(start: Int = 16) = HorizontalDivider(Modifier.padding(start = start.dp, end = 16.dp))

/** A field with its label above the value; empty, it shows the label alone, which says what belongs in it. */
@Composable
private fun Field(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    tag: String,
    capitalization: KeyboardCapitalization,
) {
    val focus = LocalFocusManager.current
    TextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
        colors = plainFieldColors(),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}

/**
 * A value beside its label column: the field with a narrow inset, so a mail address of ordinary length fits
 * one line beside its label. [label] above the value is for the parts of an address.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ValueField(
    value: String,
    onValue: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    maxLines: Int = 1,
) {
    val focus = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val colors = plainFieldColors()
    val style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    BasicTextField(
        value = value,
        // A line break is never part of a number, an address or a website.
        onValueChange = { onValue(it.replace("\n", "")) },
        textStyle = style,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        singleLine = maxLines == 1,
        maxLines = maxLines,
        keyboardOptions =
            KeyboardOptions(capitalization = capitalization, keyboardType = keyboard, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth().testTag(tag),
    ) { inner ->
        TextFieldDefaults.DecorationBox(
            value = value,
            innerTextField = inner,
            enabled = true,
            singleLine = maxLines == 1,
            visualTransformation = VisualTransformation.None,
            interactionSource = interaction,
            label = label?.let { { Text(it) } },
            placeholder = placeholder?.let { { Text(it) } },
            colors = colors,
            contentPadding =
                if (label != null) {
                    TextFieldDefaults.contentPaddingWithLabel(start = VALUE_INSET, end = VALUE_END)
                } else {
                    TextFieldDefaults.contentPaddingWithoutLabel(start = VALUE_INSET, end = VALUE_END)
                },
        )
    }
}

/** The postal code's share of its line beside the city. */
private const val POSTAL_SHARE = 0.4f

/** How far a value sits from the edge of its column: the same for every value of the form, so they line up. */
private val VALUE_INSET = 8.dp
private val VALUE_END = 4.dp

@Composable
private fun plainFieldColors() =
    TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        focusedIndicatorColor = MaterialTheme.colorScheme.primary,
        unfocusedIndicatorColor = MaterialTheme.colorScheme.surfaceContainer,
    )

@Composable
private fun NameCard(
    form: ContactForm,
    change: (ContactForm) -> Unit,
) {
    FormCard {
        Field(
            form.given,
            { change(form.copy(given = it)) },
            stringResource(R.string.contact_form_given),
            ContactEditorTags.GIVEN,
            capitalization = KeyboardCapitalization.Words,
        )
        CardDivider()
        Field(
            form.family,
            { change(form.copy(family = it)) },
            stringResource(R.string.contact_form_family),
            ContactEditorTags.FAMILY,
            capitalization = KeyboardCapitalization.Words,
        )
        CardDivider()
        Field(
            form.company,
            { change(form.copy(company = it)) },
            stringResource(R.string.contact_form_company),
            ContactEditorTags.COMPANY,
            capitalization = KeyboardCapitalization.Words,
        )
        CardDivider()
        Field(
            form.title,
            { change(form.copy(title = it)) },
            stringResource(R.string.contact_form_title),
            ContactEditorTags.TITLE,
            capitalization = KeyboardCapitalization.Sentences,
        )
    }
    // Without a name the contact is called by something else: said before Save, not found out after it.
    form.borrowedName?.let {
        Text(
            stringResource(R.string.contact_form_shown_as, it),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp).testTag(ContactEditorTags.SHOWN_AS),
        )
    }
}

/** The red minus that removes an entry. */
@Composable
private fun RemoveButton(
    tag: String,
    description: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
        Icon(
            painterResource(R.drawable.ic_contact_remove),
            contentDescription = description,
            tint = MaterialTheme.colorScheme.error,
        )
    }
}

/** The plus row that adds an entry, in the theme's primary like its words, so it follows the phone's palette. */
@Composable
private fun AddRow(
    text: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.AddCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * The label of an entry and the short menu it is picked from; the check marks the one it has. Custom...
 * takes a word of the person's own, typed in place.
 */
@Composable
private fun LabelPicker(
    shown: String,
    choices: List<Pair<String, String>>,
    tag: String,
    modifier: Modifier,
    onPick: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    // A typed label is the line's label from its first letter, so Save, Back and the draft all see it.
    var custom by rememberSaveable { mutableStateOf<String?>(null) }
    Box(modifier) {
        val typing = custom
        if (typing != null) {
            TextField(
                value = typing,
                onValueChange = {
                    custom = it
                    it.trim().takeIf { label -> label.isNotEmpty() }?.let(onPick)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { custom = null }),
                colors = plainFieldColors(),
                textStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().testTag("$tag-custom"),
            )
        } else {
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { menu = true }
                    .padding(vertical = 12.dp, horizontal = 4.dp)
                    .testTag(tag),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    shown,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            choices.forEach { (word, raw) ->
                DropdownMenuItem(
                    text = { Text(word) },
                    leadingIcon = {
                        if (word ==
                            shown
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null)
                        } else {
                            Spacer(Modifier.size(24.dp))
                        }
                    },
                    onClick = {
                        menu = false
                        onPick(raw)
                    },
                    modifier = Modifier.testTag(ContactEditorTags.choice(word)),
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.contact_form_label_custom)) },
                leadingIcon = { Spacer(Modifier.size(24.dp)) },
                onClick = {
                    menu = false
                    custom = ""
                },
                modifier = Modifier.testTag(ContactEditorTags.choice("custom")),
            )
        }
    }
}

private val LABEL_WIDTH = 76.dp

/** What a label picker takes beside its word in the column: its padding and the least its arrow needs. */
private val LABEL_PICKER_CHROME = 20.dp

/** Whether every label of the form goes above its value: decided once for the whole form, so the lines line up. */
private val LocalLabelsAbove = staticCompositionLocalOf { false }

/**
 * Labels go above their values when one of the words the label column can hold (the menus' words, "birthday",
 * "website") would not fit it on one line at this text size; a word of the person's own is cut instead.
 */
@Composable
private fun labelsAbove(): Boolean {
    val menuWords =
        (ContactLabels.phoneChoices + ContactLabels.emailChoices + ContactLabels.addressChoices).map { it.first }
    val plainWords = listOf(stringResource(R.string.person_birthday), stringResource(R.string.person_website))
    return !fitsOnOneLine(
        MaterialTheme.typography.bodyLarge,
        menuWords.map { it to LABEL_WIDTH - LABEL_PICKER_CHROME } + plainWords.map { it to LABEL_WIDTH - 4.dp },
    )
}

/**
 * A label and its value: the label in a column of its own beside the value, or above it where that column could
 * not hold the labels' words ([labelsAbove]).
 */
@Composable
private fun RowScope.LabelAndValue(
    label: @Composable (Modifier) -> Unit,
    value: @Composable (Modifier) -> Unit,
) {
    if (LocalLabelsAbove.current) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            label(Modifier)
            value(Modifier)
        }
    } else {
        label(Modifier.width(LABEL_WIDTH))
        value(Modifier.weight(1f))
    }
}

private const val VALUE_LINES = 3

/**
 * A removed line in its place: its label and value struck through, and Undo where the value's minus was.
 * It stays until the form closes, so a slip of the thumb costs one tap to mend.
 */
@Composable
private fun RemovedRow(
    label: String,
    value: String,
    tag: String,
    onUndo: () -> Unit,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val removedText = stringResource(R.string.contact_form_removed, "$label $value")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(REMOVE_SLOT))
        // Read out as "Removed mobile +49 …": the strike-through says it only to the eye.
        Row(
            Modifier.weight(1f).clearAndSetSemantics { contentDescription = removedText },
            verticalAlignment = Alignment.CenterVertically,
        ) { RemovedWords(label, value, color) }
        TextButton(onClick = onUndo, modifier = Modifier.testTag("$tag-undo")) {
            Text(stringResource(R.string.contact_form_undo))
        }
    }
}

@Composable
private fun RowScope.RemovedWords(
    label: String,
    value: String,
    color: Color,
) {
    LabelAndValue(
        label = { modifier ->
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = color,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 1,
                modifier = modifier.padding(start = 4.dp),
            )
        },
        value = { modifier ->
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge,
                color = color,
                textDecoration = TextDecoration.LineThrough,
                maxLines = VALUE_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = modifier.padding(horizontal = VALUE_INSET),
            )
        },
    )
}

/** The width the red minus takes at the start of a line, kept empty on a removed one so its words stay in place. */
private val REMOVE_SLOT = 48.dp

@Composable
private fun LabelledList(
    kind: String,
    values: List<LabelledValue>,
    choices: List<Pair<String, String>>,
    shown: (String?) -> String,
    addText: String,
    keyboard: KeyboardType,
    ids: LineIds,
    onChange: (List<LabelledValue>) -> Unit,
    /** The places of lines Save refuses, each with [refusal] under it. */
    refused: Set<Int> = emptySet(),
    refusal: String = "",
) {
    val remove = stringResource(R.string.contact_form_remove)
    var removed by rememberSaveable(stateSaver = removedLinesSaver(LabelledValue.serializer())) {
        mutableStateOf(RemovedLines<LabelledValue>())
    }
    val newLine = rememberNewLineFocus()
    FormCard {
        removed.slots(values).forEach { slot ->
            when (slot) {
                is LineSlot.Removed ->
                    RemovedRow(shown(slot.line.value.type), slot.line.value.value, ContactEditorTags.removed(kind)) {
                        val (back, now) = removed.undo(values, slot.line.id)
                        removed = now
                        onChange(back)
                    }
                is LineSlot.Kept -> {
                    val index = slot.index
                    val entry = slot.value
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RemoveButton(ContactEditorTags.remove(kind, index), remove) {
                            val (rest, now) = removed.remove(values, index, ids.next())
                            removed = now
                            onChange(rest)
                        }
                        LabelAndValue(
                            label = { modifier ->
                                LabelPicker(
                                    shown(entry.type),
                                    choices,
                                    ContactEditorTags.label(kind, index),
                                    modifier,
                                ) { raw ->
                                    onChange(values.mapIndexed { i, v -> if (i == index) v.copy(type = raw) else v })
                                }
                            },
                            // A long address wraps rather than hiding its end.
                            value = { modifier ->
                                ValueField(
                                    entry.value,
                                    { text ->
                                        onChange(
                                            values.mapIndexed { i, v -> if (i == index) v.copy(value = text) else v },
                                        )
                                    },
                                    ContactEditorTags.value(kind, index),
                                    modifier.takesCursorIf(newLine, index),
                                    placeholder = addText.substringAfter(' '),
                                    keyboard = keyboard,
                                    maxLines = VALUE_LINES,
                                )
                            },
                        )
                    }
                    // Under the line, so nothing above what is being typed moves when it shows or goes.
                    if (index in refused) {
                        Text(
                            refusal,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier =
                                Modifier
                                    .padding(start = REMOVE_SLOT + VALUE_INSET, end = VALUE_END, bottom = 8.dp)
                                    .testTag(ContactEditorTags.refused(kind, index)),
                        )
                    }
                }
            }
            CardDivider(start = 56)
        }
        AddRow(addText, ContactEditorTags.add(kind)) {
            newLine.added(values.size)
            onChange(values + LabelledValue(type = choices.first().second))
        }
    }
}

@Composable
private fun Addresses(
    addresses: List<AddressFields>,
    ids: LineIds,
    onChange: (List<AddressFields>) -> Unit,
) {
    val remove = stringResource(R.string.contact_form_remove)
    var removed by rememberSaveable(stateSaver = removedLinesSaver(AddressFields.serializer())) {
        mutableStateOf(RemovedLines<AddressFields>())
    }
    val newLine = rememberNewLineFocus()

    fun update(
        index: Int,
        edit: (AddressFields) -> AddressFields,
    ) = onChange(addresses.mapIndexed { i, a -> if (i == index) edit(a) else a })
    FormCard {
        removed.slots(addresses).forEach { slot ->
            when (slot) {
                is LineSlot.Removed -> {
                    val gone = slot.line.value
                    RemovedRow(
                        ContactLabels.address(gone.label),
                        listOf(gone.street, gone.postalCode, gone.city, gone.region, gone.country)
                            .filter { it.isNotBlank() }
                            .joinToString(", "),
                        ContactEditorTags.removed("address"),
                    ) {
                        val (back, now) = removed.undo(addresses, slot.line.id)
                        removed = now
                        onChange(back)
                    }
                }
                is LineSlot.Kept -> {
                    val index = slot.index
                    val address = slot.value
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        RemoveButton(ContactEditorTags.remove("address", index), remove) {
                            val (rest, now) = removed.remove(addresses, index, ids.next())
                            removed = now
                            onChange(rest)
                        }
                        LabelAndValue(
                            label = { modifier ->
                                LabelPicker(
                                    ContactLabels.address(address.label),
                                    ContactLabels.addressChoices,
                                    ContactEditorTags.label("address", index),
                                    modifier,
                                ) { raw -> update(index) { it.copy(label = raw) } }
                            },
                            value = { modifier ->
                                AddressParts(
                                    address,
                                    index,
                                    modifier,
                                    Modifier.takesCursorIf(newLine, index),
                                ) { edit -> update(index, edit) }
                            },
                        )
                    }
                }
            }
            CardDivider(start = 56)
        }
        AddRow(stringResource(R.string.contact_form_add_address), ContactEditorTags.add("address")) {
            newLine.added(addresses.size)
            onChange(addresses + AddressFields(label = ContactLabels.addressChoices.first().second))
        }
    }
}

/** An address's five parts: street, postal code and city side by side, region, country. */
@Composable
private fun AddressParts(
    address: AddressFields,
    index: Int,
    modifier: Modifier,
    streetModifier: Modifier,
    update: ((AddressFields) -> AddressFields) -> Unit,
) {
    Column(modifier) {
        ValueField(
            address.street,
            { v -> update { it.copy(street = v) } },
            ContactEditorTags.value("street", index),
            streetModifier,
            label = stringResource(R.string.contact_form_street),
            capitalization = KeyboardCapitalization.Words,
        )
        CardDivider(start = 0)
        val postalLabel = stringResource(R.string.contact_form_postal_code)
        val postal: @Composable (Modifier) -> Unit = {
            ValueField(
                address.postalCode,
                { v -> update { it.copy(postalCode = v) } },
                ContactEditorTags.value("postal-code", index),
                it,
                label = postalLabel,
            )
        }
        val city: @Composable (Modifier) -> Unit = {
            ValueField(
                address.city,
                { v -> update { it.copy(city = v) } },
                ContactEditorTags.value("city", index),
                it,
                label = stringResource(R.string.contact_form_city),
                capitalization = KeyboardCapitalization.Words,
            )
        }
        // Side by side where "Postal code" fits its share of the line; one under the other where it would wrap.
        BoxWithConstraints {
            val postalShare = maxWidth * POSTAL_SHARE - VALUE_INSET - VALUE_END
            if (fitsOnOneLine(MaterialTheme.typography.bodyLarge, listOf(postalLabel to postalShare))) {
                Row {
                    postal(Modifier.weight(POSTAL_SHARE))
                    city(Modifier.weight(1f - POSTAL_SHARE))
                }
            } else {
                Column {
                    postal(Modifier)
                    CardDivider(start = 0)
                    city(Modifier)
                }
            }
        }
        CardDivider(start = 0)
        ValueField(
            address.region,
            { v -> update { it.copy(region = v) } },
            ContactEditorTags.value("region", index),
            label = stringResource(R.string.contact_form_region),
            placeholder = stringResource(R.string.contact_form_region_hint),
            capitalization = KeyboardCapitalization.Words,
        )
        CardDivider(start = 0)
        ValueField(
            address.country,
            { v -> update { it.copy(country = v) } },
            ContactEditorTags.value("country", index),
            label = stringResource(R.string.contact_form_country),
            capitalization = KeyboardCapitalization.Words,
        )
    }
}

/**
 * The birthday: none yet is an Add row; set, its date with a minus, and a tap opens day, month and year
 * pickers in place with "Year unknown". A removed birthday stays struck through with Undo.
 */
@Composable
private fun Birthday(
    raw: String,
    today: LocalDate,
    onChange: (String) -> Unit,
) {
    val parsed = ContactBirthday.parse(raw)
    var open by rememberSaveable { mutableStateOf(false) }
    var removed by rememberSaveable { mutableStateOf<String?>(null) }
    // The birthday as it was when "Year unknown" went on, so switching it off gives that year back.
    var beforeYearUnknown by rememberSaveable { mutableStateOf<String?>(null) }
    FormCard {
        if (raw.isEmpty()) {
            removed?.let { before ->
                RemovedRow(
                    stringResource(R.string.person_birthday),
                    birthdayText(ContactBirthday.parse(before), before, today),
                    ContactEditorTags.removed("birthday"),
                ) {
                    removed = null
                    onChange(before)
                }
                CardDivider(start = 56)
            }
            AddRow(stringResource(R.string.contact_form_add_birthday), ContactEditorTags.BIRTHDAY) {
                removed = null
                onChange(ContactBirthday.text(MonthDay.from(today), null))
                open = true
            }
            return@FormCard
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RemoveButton(ContactEditorTags.remove("birthday", 0), stringResource(R.string.contact_form_remove)) {
                removed = raw
                onChange("")
                open = false
            }
            LabelAndValue(
                label = { modifier ->
                    Text(
                        stringResource(R.string.person_birthday),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = modifier.padding(start = 4.dp),
                    )
                },
                value = { modifier -> BirthdayValue(parsed, raw, today, modifier) { open = !open } },
            )
        }
        if (open && parsed != null) {
            CardDivider(start = 0)
            // Opened at the form's foot, the pickers come into view: a tap that opened them out of sight read as dead.
            val pickers = remember { BringIntoViewRequester() }
            LaunchedEffect(Unit) { pickers.bringIntoView() }
            BirthdayPickers(parsed, today, onChange, Modifier.bringIntoViewRequester(pickers)) { unknown ->
                if (unknown) {
                    beforeYearUnknown = raw
                    onChange(ContactBirthday.text(parsed.monthDay, null))
                } else {
                    onChange(ContactBirthday.withYearAgain(raw, beforeYearUnknown, today))
                }
            }
        }
    }
}

/** "12 March 1992", or "12 March" without a year; the stored text when it cannot be read. */
@Composable
private fun birthdayText(
    parsed: ContactBirthday?,
    raw: String,
    today: LocalDate,
): String {
    val locale = LocalConfiguration.current.locales[0]
    return parsed?.let {
        DateTimeFormatter
            .ofPattern(if (it.year != null) "d MMMM yyyy" else "d MMMM", locale)
            .format(it.monthDay.atYear(it.year ?: today.year))
    } ?: raw
}

/** The birthday as it reads; a tap opens the pickers. */
@Composable
private fun BirthdayValue(
    parsed: ContactBirthday?,
    raw: String,
    today: LocalDate,
    modifier: Modifier,
    onTap: () -> Unit,
) {
    Text(
        birthdayText(parsed, raw, today),
        style = MaterialTheme.typography.bodyLarge,
        modifier =
            modifier
                .clickable(onClick = onTap)
                .padding(horizontal = VALUE_INSET, vertical = 14.dp)
                .testTag(ContactEditorTags.BIRTHDAY),
    )
}

/** Day, month and year as the form's other fields look (outlined, named), each opening its list. */
@Composable
private fun BirthdayPickers(
    birthday: ContactBirthday,
    today: LocalDate,
    onChange: (String) -> Unit,
    modifier: Modifier,
    onYearUnknown: (Boolean) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val year = birthday.year
    val month = birthday.monthDay.month
    val days = (1..month.maxLength()).toList()
    val day: @Composable (Modifier) -> Unit = { modifier ->
        Choice(
            stringResource(R.string.contact_form_day),
            birthday.monthDay.dayOfMonth.toString(),
            days.map { it.toString() },
            "day",
            modifier,
        ) { picked ->
            onChange(ContactBirthday.text(MonthDay.of(month, picked.toInt()), year))
        }
    }
    val monthChoice: @Composable (Modifier) -> Unit = { modifier ->
        Choice(
            stringResource(R.string.contact_form_month),
            month.getDisplayName(DateTextStyle.FULL_STANDALONE, locale),
            Month.entries.map { it.getDisplayName(DateTextStyle.FULL_STANDALONE, locale) },
            "month",
            modifier,
        ) { picked ->
            val m = Month.entries.first { it.getDisplayName(DateTextStyle.FULL_STANDALONE, locale) == picked }
            onChange(
                ContactBirthday.text(MonthDay.of(m, birthday.monthDay.dayOfMonth.coerceAtMost(m.maxLength())), year),
            )
        }
    }
    val yearChoice: @Composable (Modifier) -> Unit = { modifier ->
        if (year != null) {
            Choice(
                stringResource(R.string.contact_form_year),
                year.toString(),
                (today.year downTo today.year - YEARS_BACK).map { it.toString() },
                "year",
                modifier,
            ) { picked ->
                onChange(ContactBirthday.text(birthday.monthDay, picked.toInt()))
            }
        } else {
            Spacer(modifier)
        }
    }
    val longestMonth =
        Month.entries.map { it.getDisplayName(DateTextStyle.FULL_STANDALONE, locale) }.maxBy { it.length }
    BoxWithConstraints(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        val width = maxWidth
        Column {
            // Side by side, each as wide as its share; one under the other where a share could not hold its longest
            // value ("30", the longest month, "1992") beside the arrow, measured at this width and text size.
            val room = width - PICKER_GAP * 2
            val share = room / (DAY_WEIGHT + MONTH_WEIGHT + YEAR_WEIGHT)
            val sideBySide =
                fitsOnOneLine(
                    MaterialTheme.typography.bodyLarge,
                    listOf(
                        "30" to share * DAY_WEIGHT - CHOICE_CHROME,
                        longestMonth to share * MONTH_WEIGHT - CHOICE_CHROME,
                        "1992" to share * YEAR_WEIGHT - CHOICE_CHROME,
                    ),
                )
            if (sideBySide) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(PICKER_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    day(Modifier.weight(DAY_WEIGHT))
                    monthChoice(Modifier.weight(MONTH_WEIGHT))
                    yearChoice(Modifier.weight(YEAR_WEIGHT))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(PICKER_GAP)) {
                    day(Modifier.fillMaxWidth())
                    monthChoice(Modifier.fillMaxWidth())
                    if (year != null) yearChoice(Modifier.fillMaxWidth())
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.contact_form_year_unknown),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = year == null,
                    onCheckedChange = onYearUnknown,
                    modifier = Modifier.testTag(ContactEditorTags.YEAR_UNKNOWN),
                )
            }
        }
    }
}

private const val YEARS_BACK = 120

/** A menu entry's height (Material's), which the list scrolls by to open on its value. */
private val MENU_ITEM = 48.dp
private val PICKER_GAP = 8.dp

/** An outlined field's insets on both sides and the arrow beside its value. */
private val CHOICE_CHROME = 16.dp * 2 + 20.dp
private const val DAY_WEIGHT = 0.85f
private const val MONTH_WEIGHT = 1.65f
private const val YEAR_WEIGHT = 1.1f

/**
 * One part of a date as an outlined field with its name, like every other field of the form rather than a
 * chip; a tap anywhere on it opens the list to pick from.
 */
@Composable
private fun Choice(
    label: String,
    shown: String,
    options: List<String>,
    tag: String,
    modifier: Modifier,
    onPick: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    // The list opens on the value it holds, not on its first entry.
    val menuScroll = rememberScrollState()
    val itemHeight = with(LocalDensity.current) { MENU_ITEM.roundToPx() }
    LaunchedEffect(menu) {
        if (menu) menuScroll.scrollTo(maxOf(options.indexOf(shown) - 2, 0) * itemHeight)
    }
    Box(modifier) {
        OutlinedTextField(
            value = shown,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, maxLines = 1) },
            // As a suffix rather than a trailing icon, which would take 48 dp of a narrow field.
            suffix = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, Modifier.size(20.dp)) },
            modifier = Modifier.fillMaxWidth(),
        )
        // The field only shows the value; the layer over it takes the tap, so no keyboard comes up.
        Box(
            Modifier
                .matchParentSize()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(4.dp))
                .clickable(role = Role.DropdownList) { menu = true }
                .testTag("contact-form-birthday-$tag"),
        )
        DropdownMenu(
            expanded = menu,
            onDismissRequest = { menu = false },
            modifier = Modifier.heightIn(max = 320.dp),
            scrollState = menuScroll,
        ) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = {
                    menu = false
                    onPick(option)
                })
            }
        }
    }
}

@Composable
private fun Websites(
    urls: List<String>,
    ids: LineIds,
    onChange: (List<String>) -> Unit,
) {
    val remove = stringResource(R.string.contact_form_remove)
    val label = stringResource(R.string.contact_form_website)
    var removed by rememberSaveable(stateSaver = removedLinesSaver(String.serializer())) {
        mutableStateOf(RemovedLines<String>())
    }
    val newLine = rememberNewLineFocus()
    FormCard {
        removed.slots(urls).forEach { slot ->
            when (slot) {
                is LineSlot.Removed ->
                    RemovedRow(label, slot.line.value, ContactEditorTags.removed("website")) {
                        val (back, now) = removed.undo(urls, slot.line.id)
                        removed = now
                        onChange(back)
                    }
                is LineSlot.Kept -> {
                    val index = slot.index
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RemoveButton(ContactEditorTags.remove("website", index), remove) {
                            val (rest, now) = removed.remove(urls, index, ids.next())
                            removed = now
                            onChange(rest)
                        }
                        LabelAndValue(
                            label = { modifier ->
                                Text(
                                    label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = modifier.padding(start = 4.dp),
                                )
                            },
                            value = { modifier ->
                                ValueField(
                                    slot.value,
                                    { text -> onChange(urls.mapIndexed { i, u -> if (i == index) text else u }) },
                                    ContactEditorTags.value("website", index),
                                    modifier.takesCursorIf(newLine, index),
                                    keyboard = KeyboardType.Uri,
                                    maxLines = VALUE_LINES,
                                )
                            },
                        )
                    }
                }
            }
            CardDivider(start = 56)
        }
        AddRow(
            stringResource(R.string.contact_form_add_website),
            ContactEditorTags.add("website"),
        ) {
            newLine.added(urls.size)
            onChange(urls + "")
        }
    }
}

/**
 * Every group of the book as a chip, ticked when the contact is in it; New group names one in place. A group
 * the address book keeps the contact in is shown ticked with its lock, and cannot be untied here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Groups(
    groups: List<String>,
    known: List<String>,
    locked: List<String>,
    onChange: (List<String>) -> Unit,
) {
    var naming by rememberSaveable { mutableStateOf<String?>(null) }
    // A new group's name is in the form while it is typed, so Save, Back and the draft all see it; the groups
    // before it began are what each keystroke starts from.
    var before by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val typedName = naming?.trim()?.takeIf { it.isNotEmpty() && it !in before.orEmpty() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(stringResource(R.string.person_groups))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            locked.forEach { name ->
                val description = stringResource(R.string.contact_form_group_locked, name)
                FilterChip(
                    selected = true,
                    enabled = false,
                    onClick = {},
                    label = { Text(name) },
                    leadingIcon = {
                        Icon(Icons.Default.Lock, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize))
                    },
                    modifier =
                        Modifier.semantics { contentDescription = description }.testTag(
                            ContactEditorTags.group(name),
                        ),
                )
            }
            // The name being typed shows in its field, not as a chip changing with every letter.
            (known + groups).distinct().filterNot { it in locked || it == typedName }.forEach { name ->
                val selected = name in groups
                FilterChip(
                    selected = selected,
                    onClick = {
                        before = before?.let { if (selected) it - name else it + name }
                        onChange(if (selected) groups - name else groups + name)
                    },
                    label = { Text(name) },
                    leadingIcon =
                        if (selected) {
                            {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    Modifier.size(FilterChipDefaults.IconSize),
                                )
                            }
                        } else {
                            null
                        },
                    modifier = Modifier.testTag(ContactEditorTags.group(name)),
                )
            }
            if (naming == null) {
                AssistChip(
                    onClick = {
                        before = groups
                        naming = ""
                    },
                    label = { Text(stringResource(R.string.contact_form_new_group)) },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag(ContactEditorTags.NEW_GROUP),
                )
            }
        }
        naming?.let { typed ->
            val add = {
                naming = null
                before = null
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = typed,
                    onValueChange = {
                        naming = it
                        val start = before ?: groups
                        val name = it.trim()
                        onChange(if (name.isEmpty() || name in start) start else start + name)
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.contact_form_group_name)) },
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done,
                        ),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    colors = plainFieldColors(),
                    modifier =
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .testTag(ContactEditorTags.NEW_GROUP_NAME),
                )
                TextButton(onClick = add) { Text(stringResource(R.string.contacts_add)) }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp),
    )
}

@Composable
private fun Notes(
    notes: String,
    onChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(stringResource(R.string.person_notes))
        FormCard {
            TextField(
                value = notes,
                onValueChange = onChange,
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = plainFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag(ContactEditorTags.NOTES),
            )
        }
    }
}

@Composable
private fun AddressbookRow(
    selected: String?,
    books: List<AddressbookSummaryResponse>,
    onPick: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    FormCard {
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { menu = true }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag(ContactEditorTags.ADDRESSBOOK),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.contact_form_addressbook),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val book = books.firstOrNull { it.id == selected }
                    Text(
                        book?.let { "${it.displayName} · ${it.davAccountName}" }.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                modifier = Modifier.widthIn(min = 240.dp),
            ) {
                books.forEach { book ->
                    DropdownMenuItem(
                        text = { Text("${book.displayName} · ${book.davAccountName}") },
                        onClick = {
                            menu = false
                            onPick(book.id)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteRow(onDelete: () -> Unit) {
    FormCard {
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clickable(onClick = onDelete)
                .padding(horizontal = 16.dp)
                .testTag(ContactEditorTags.DELETE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(16.dp))
            Text(
                stringResource(R.string.contact_form_delete),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
