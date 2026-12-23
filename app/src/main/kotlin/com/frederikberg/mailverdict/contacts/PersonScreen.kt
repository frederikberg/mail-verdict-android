package com.frederikberg.mailverdict.contacts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.SearchResult
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.contacts.ContactBirthday
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactGroupCard
import com.frederikberg.mailverdict.kit.contacts.ContactLabels
import com.frederikberg.mailverdict.kit.contacts.ContactNames
import com.frederikberg.mailverdict.kit.contacts.PersonActions
import com.frederikberg.mailverdict.kit.contacts.PersonEventRow
import com.frederikberg.mailverdict.kit.contacts.PersonEvents
import com.frederikberg.mailverdict.kit.contacts.PersonMail
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.search.SearchRowFormat
import com.frederikberg.mailverdict.ui.Avatar
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object PersonTags {
    const val PAGE = "person-page"
    const val EDIT = "person-edit"
    const val MORE = "person-more"
    const val SHARE = "person-share"
    const val COPY_ADDRESS = "person-copy-address"
    const val READ_ONLY = "person-read-only"
    const val NOT_A_CONTACT = "person-not-a-contact"
    const val DELETED = "person-deleted"
    const val ADD_TO_CONTACTS = "person-add-to-contacts"
    const val ADD_TO_A_CONTACT = "person-add-to-a-contact"
    const val COPY_TO_MY_BOOK = "person-copy-to-my-book"
    const val NEW_EVENT = "person-new-event"
    const val EVENTS_FAILED = "person-events-failed"
    const val BIRTHDAY = "person-birthday"
    const val DELETE = "person-delete"
    const val ADD_TO_GROUP = "person-add-to-group"
    const val COPY_TO_ANOTHER_BOOK = "person-copy-to-another-book"
    const val NOTES = "person-notes"
    const val BAR_NAME = "person-bar-name"

    fun action(name: String) = "person-action:$name"

    fun line(value: String) = "person-line:$value"

    fun message(value: String) = "person-message:$value"

    fun group(name: String) = "person-group:$name"

    fun mail(id: String) = "person-mail:$id"

    fun allMail(address: String) = "person-all-mail:$address"

    fun event(id: String) = "person-event:$id"

    fun choice(value: String) = "person-choice:$value"
}

/** Who the page is about: a contact, or someone known only by a mail address (and the name the mail gave them). */
sealed interface Person {
    data class Contact(
        val contact: ContactResponse,
        /** The group cards the contact is a member of, shown beside its categories. */
        val groupCards: List<ContactGroupCard> = emptyList(),
        /** The address book it is in, for its name and its server's. */
        val addressbook: AddressbookSummaryResponse? = null,
    ) : Person

    data class Address(
        val email: String,
        val name: String?,
    ) : Person
}

/** The four hand-off buttons and where each line of the page leads; a null action is not built yet, and its control is left out or greyed. */
class PersonCallbacks(
    val onBack: () -> Unit,
    val onMail: (String) -> Unit,
    val onCall: (String) -> Unit,
    val onMessage: (String) -> Unit,
    val onDirections: (String) -> Unit,
    val onWebsite: (String) -> Unit,
    val onCopy: (String) -> Unit,
    val onShare: (String) -> Unit,
    val onGroup: (ContactFilter) -> Unit,
    val onEdit: (() -> Unit)? = null,
    val onAddToContacts: (() -> Unit)? = null,
    val onAddToAContact: (() -> Unit)? = null,
    val onCopyToMyBook: (() -> Unit)? = null,
    val onOpenMail: ((SearchResult) -> Unit)? = null,
    /** The mail search for one of the person's addresses: "All mail with ...". */
    val onAllMail: ((address: String) -> Unit)? = null,
    val onOpenEvent: ((PersonEventRow) -> Unit)? = null,
    val onNewEvent: (() -> Unit)? = null,
    /** False where a new message would start under one being written: Mail is left out, an address only copies. */
    val canMail: Boolean = true,
    /** Deletes a contact, asking first; offered only for one the person may change. */
    val onDelete: (() -> Unit)? = null,
    /** Puts the contact in a group: one of [groups], or a new one named in place. */
    val onAddToGroup: ((String) -> Unit)? = null,
    val groups: List<String> = emptyList(),
    /** Opens the form on a copy of the contact, for another address book than its own. */
    val onCopyToAnotherBook: (() -> Unit)? = null,
)

/**
 * A person's page, read-only: the header, Mail, Call, Message and Directions (greyed without the data
 * each needs; a long press lists every address or number), the lines (a tap acts, a long press copies),
 * birthday, groups, the latest mail with them and the way to an event with them. The same page serves a
 * mail address that is no contact, with Add to contacts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonScreen(
    person: Person,
    deleted: Boolean,
    mail: PersonMail?,
    today: LocalDate,
    snackbar: SnackbarHostState,
    callbacks: PersonCallbacks,
    events: PersonEvents? = null,
) {
    val contact = (person as? Person.Contact)?.contact
    val readOnly = contact?.readOnly == true
    var menu by remember { mutableStateOf(false) }
    var groupMenu by remember { mutableStateOf(false) }
    val changeable = contact != null && !readOnly && !deleted
    val shareText = remember(person) { shareText(person) }
    // Once the name in the header has scrolled under the bar, the bar says whose page this is.
    var barBottom by remember { mutableFloatStateOf(0f) }
    var nameBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val nameInBar = nameBottom <= barBottom
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.onGloballyPositioned { barBottom = it.positionInRoot().y + it.size.height },
                title = {
                    if (nameInBar) {
                        Text(
                            shownName(person),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag(PersonTags.BAR_NAME),
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (contact != null && !readOnly && !deleted) {
                        callbacks.onEdit?.let { edit ->
                            IconButton(onClick = edit, modifier = Modifier.testTag(PersonTags.EDIT)) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.person_edit))
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.testTag(PersonTags.MORE)) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.person_more))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            when (person) {
                                is Person.Contact -> {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.person_share)) },
                                        onClick = {
                                            menu = false
                                            callbacks.onShare(shareText)
                                        },
                                        modifier = Modifier.testTag(PersonTags.SHARE),
                                    )
                                    if (changeable && callbacks.onAddToGroup != null) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.contacts_add_to_group)) },
                                            onClick = {
                                                menu = false
                                                groupMenu = true
                                            },
                                            modifier = Modifier.testTag(PersonTags.ADD_TO_GROUP),
                                        )
                                    }
                                    val copy = callbacks.onCopyToAnotherBook
                                    if (copy != null && !readOnly && !deleted) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.person_copy_to_another_book)) },
                                            onClick = {
                                                menu = false
                                                copy()
                                            },
                                            modifier = Modifier.testTag(PersonTags.COPY_TO_ANOTHER_BOOK),
                                        )
                                    }
                                    val delete = callbacks.onDelete
                                    if (delete != null && changeable) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(R.string.person_delete),
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                menu = false
                                                delete()
                                            },
                                            modifier = Modifier.testTag(PersonTags.DELETE),
                                        )
                                    }
                                }
                                is Person.Address -> {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.person_share)) },
                                        onClick = {
                                            menu = false
                                            callbacks.onShare(shareText)
                                        },
                                        modifier = Modifier.testTag(PersonTags.SHARE),
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.person_copy_address)) },
                                        onClick = {
                                            menu = false
                                            callbacks.onCopy(person.email)
                                        },
                                        modifier = Modifier.testTag(PersonTags.COPY_ADDRESS),
                                    )
                                }
                            }
                        }
                        callbacks.onAddToGroup?.let { add ->
                            GroupMenu(groupMenu, callbacks.groups, { groupMenu = false }, add)
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
                .testTag(PersonTags.PAGE),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (deleted) DeletedBanner()
            if (readOnly && contact != null) ReadOnlyBanner(contact.addressbookName)
            Header(person) { nameBottom = it }
            val actions =
                when (person) {
                    is Person.Contact -> PersonActions.of(person.contact)
                    is Person.Address -> PersonActions.ofAddress(person.email)
                }
            ActionButtons(actions, callbacks)
            when (person) {
                is Person.Contact -> ContactLines(person, today, callbacks)
                is Person.Address -> AddButtons(callbacks)
            }
            if (readOnly) {
                callbacks.onCopyToMyBook?.let {
                    OutlinedButton(
                        onClick = it,
                        modifier = Modifier.fillMaxWidth().testTag(PersonTags.COPY_TO_MY_BOOK),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_contact_copy),
                            contentDescription = null,
                            Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.person_copy_to_my_book))
                    }
                }
            }
            val called = calledName(person)
            mail?.takeIf { it.latest.isNotEmpty() }?.let { MailSection(called, it, callbacks) }
            EventsSection(called, events, callbacks)
            if (person is Person.Contact) {
                val book = person.addressbook
                Text(
                    stringResource(
                        R.string.person_in_addressbook,
                        person.contact.addressbookName,
                        book?.davAccountName.orEmpty(),
                    ).let { if (book == null) it.substringBefore(" on ") else it },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

/** "Lena" for Lena Hofmann; a contact without a name, or an address, is called by what is shown. */
private fun calledName(person: Person): String =
    when (person) {
        is Person.Contact -> ContactNames.called(person.contact)
        is Person.Address ->
            person.name
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { ContactNames.withoutTitles(it).substringBefore(' ') } ?: person.email
    }

/** The contact as plain text: name, role, then each number, address, postal address and website on its own line. */
private fun shareText(person: Person): String =
    when (person) {
        is Person.Address -> listOfNotNull(person.name, person.email).joinToString("\n")
        is Person.Contact -> {
            val c = person.contact
            buildList {
                add(ContactNames.shown(c))
                ContactNames.role(c).takeIf { it.isNotEmpty() }?.let(::add)
                c.phones.forEach { add("${ContactLabels.phone(it.type)}: ${it.number}") }
                c.emails.forEach { add("${ContactLabels.email(it.type)}: ${it.email}") }
                c.addresses.forEach {
                    add(
                        "${ContactLabels.address(it.label)}: ${ContactNames.addressLines(it).joinToString(", ")}",
                    )
                }
                c.urls.forEach(::add)
            }.joinToString("\n")
        }
    }

@Composable
private fun DeletedBanner() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth().testTag(PersonTags.DELETED),
    ) {
        Text(
            stringResource(R.string.person_deleted),
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun ReadOnlyBanner(addressbook: String) {
    val text = stringResource(R.string.person_read_only, addressbook)
    val at = text.indexOf(addressbook)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag(PersonTags.READ_ONLY),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Lock, contentDescription = null, Modifier.size(22.dp))
            Text(
                buildAnnotatedString {
                    append(text)
                    if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), at, at + addressbook.length)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

/** The name the header shows in large: a contact's shown name, or the name the mail gave an address. */
private fun shownName(person: Person): String =
    when (person) {
        is Person.Contact -> ContactNames.shown(person.contact)
        is Person.Address -> person.name?.takeIf { it.isNotBlank() } ?: person.email
    }

@Composable
private fun Header(
    person: Person,
    onNameBottom: (Float) -> Unit,
) {
    val name = shownName(person)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (person) {
            is Person.Contact -> ContactAvatar(person.contact, HEADER_AVATAR)
            is Person.Address -> Avatar(person.email, ContactNames.withoutTitles(name), null, size = HEADER_AVATAR)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            name,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.onGloballyPositioned { onNameBottom(it.positionInRoot().y + it.size.height) },
        )
        val subtitle =
            when (person) {
                is Person.Contact -> ContactNames.role(person.contact)
                is Person.Address -> person.email.takeIf { person.name?.isNotBlank() == true }.orEmpty()
            }
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (person is Person.Address) {
            Spacer(Modifier.height(6.dp))
            BirthdayPill(
                stringResource(R.string.person_not_a_contact),
                PillTone.Plain,
                withIcon = false,
                modifier = Modifier.testTag(PersonTags.NOT_A_CONTACT),
            )
        }
    }
}

@Composable
private fun ActionButtons(
    actions: PersonActions,
    callbacks: PersonCallbacks,
) {
    val mail: @Composable (Modifier) -> Unit = {
        ActionButton(
            "mail",
            actions.mail,
            callbacks.onMail,
            stringResource(R.string.person_mail),
            rememberVectorPainter(Icons.Outlined.Email),
            it,
        )
    }
    val call: @Composable (Modifier) -> Unit = {
        ActionButton(
            "call",
            actions.call,
            callbacks.onCall,
            stringResource(R.string.person_call),
            rememberVectorPainter(Icons.Outlined.Call),
            it,
        )
    }
    val message: @Composable (Modifier) -> Unit = {
        ActionButton(
            "message",
            actions.message,
            callbacks.onMessage,
            stringResource(R.string.person_message),
            painterResource(R.drawable.ic_contact_message),
            it,
        )
    }
    val directions: @Composable (Modifier) -> Unit = {
        ActionButton(
            "directions",
            actions.directions,
            callbacks.onDirections,
            stringResource(R.string.person_directions),
            painterResource(R.drawable.ic_contact_directions),
            it,
        )
    }
    // Over the composer the message being written is the one to this person: Mail is left out rather than
    // greyed, which would read as "no address". In a row; two to a row at the largest text, so every word fits.
    val buttons = listOfNotNull(mail.takeIf { callbacks.canMail }, call, message, directions)
    val rows = if (largeText()) buttons.chunked(2) else listOf(buttons)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { button -> button(Modifier.weight(1f)) }
            }
        }
    }
}

/** One of the four: the first value on a tap, every value on a long press, greyed and inert without any. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionButton(
    name: String,
    values: List<String>,
    act: (String) -> Unit,
    label: String,
    icon: Painter,
    modifier: Modifier,
) {
    val enabled = values.isNotEmpty()
    var choosing by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (enabled) colors.secondaryContainer else colors.surfaceContainer,
            contentColor = if (enabled) colors.onSecondaryContainer else colors.onSurface.copy(alpha = DISABLED_ALPHA),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 76.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .combinedClickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = { act(values.first()) },
                        onLongClick = { if (values.size > 1) choosing = true },
                    ).testTag(PersonTags.action(name)),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, contentDescription = null, Modifier.size(24.dp))
                Spacer(Modifier.height(6.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            values.forEach { value ->
                DropdownMenuItem(
                    text = { Text(value) },
                    onClick = {
                        choosing = false
                        act(value)
                    },
                    modifier = Modifier.testTag(PersonTags.choice(value)),
                )
            }
        }
    }
}

private const val DISABLED_ALPHA = 0.38f
private val HEADER_AVATAR = 96.dp

@Composable
private fun AddButtons(callbacks: PersonCallbacks) {
    if (callbacks.onAddToContacts == null && callbacks.onAddToAContact == null) return
    val add: @Composable (Modifier) -> Unit = { modifier ->
        callbacks.onAddToContacts?.let {
            Button(
                onClick = it,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = modifier.heightIn(min = 52.dp).testTag(PersonTags.ADD_TO_CONTACTS),
            ) {
                Icon(painterResource(R.drawable.ic_contact_add), contentDescription = null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.person_add_to_contacts), textAlign = TextAlign.Center)
            }
        }
    }
    val addTo: @Composable (Modifier) -> Unit = { modifier ->
        callbacks.onAddToAContact?.let {
            FilledTonalButton(
                onClick = it,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = modifier.heightIn(min = 52.dp).testTag(PersonTags.ADD_TO_A_CONTACT),
            ) {
                Text(stringResource(R.string.person_add_to_a_contact), textAlign = TextAlign.Center)
            }
        }
    }
    // Side by side; one above the other at the largest text, where two would not fit their words.
    if (largeText()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            add(Modifier.fillMaxWidth())
            addTo(Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            add(Modifier.weight(1f))
            addTo(Modifier.weight(1f))
        }
    }
}

/** One labelled value: what a tap does with it, and a long press copies it. [trailing] is a second action on the right. */
private class Line(
    val label: String,
    val value: String,
    val onTap: (() -> Unit)?,
    val trailing: Pair<Painter, () -> Unit>? = null,
    val trailingLabel: String? = null,
)

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) { Column { content() } }
}

/** A card of lines of one kind, its icon beside the first. */
@Composable
private fun LineCard(
    icon: Painter,
    lines: List<Line>,
    callbacks: PersonCallbacks,
) {
    if (lines.isEmpty()) return
    Card {
        lines.forEachIndexed { index, line ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp))
            LineRow(if (index == 0) icon else null, line, callbacks.onCopy)
        }
    }
}

/**
 * A tap does what [onTap] says and a long press copies; without [onTap] a tap does nothing and shows nothing,
 * so nothing ripples that then stays as it was.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.tapOrCopy(
    onTap: (() -> Unit)?,
    onCopy: () -> Unit,
): Modifier {
    val label = stringResource(R.string.person_copy)
    val copy by rememberUpdatedState(onCopy)
    return if (onTap != null) {
        combinedClickable(onClick = onTap, onLongClick = onCopy, onLongClickLabel = label)
    } else {
        pointerInput(Unit) { detectTapGestures(onLongPress = { copy() }) }
            .semantics {
                onLongClick(label) {
                    copy()
                    true
                }
            }
    }
}

@Composable
private fun LineRow(
    icon: Painter?,
    line: Line,
    onCopy: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .tapOrCopy(line.onTap) { onCopy(line.value) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(PersonTags.line(line.value)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(40.dp)) {
            icon?.let { Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Column(Modifier.weight(1f)) {
            Text(
                line.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(line.value, style = MaterialTheme.typography.bodyLarge)
        }
        line.trailing?.let { (trailingIcon, act) ->
            IconButton(onClick = act, modifier = Modifier.testTag(PersonTags.message(line.value))) {
                Icon(trailingIcon, contentDescription = line.trailingLabel, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactLines(
    person: Person.Contact,
    today: LocalDate,
    callbacks: PersonCallbacks,
) {
    val contact = person.contact
    val message = painterResource(R.drawable.ic_contact_message)
    val directions = painterResource(R.drawable.ic_contact_directions)
    LineCard(
        rememberVectorPainter(Icons.Outlined.Phone),
        contact.phones.map {
            Line(
                ContactLabels.phone(it.type),
                it.number,
                onTap = { callbacks.onCall(it.number) },
                trailing =
                    if (ContactLabels.takesMessages(it.type)) message to { callbacks.onMessage(it.number) } else null,
                trailingLabel = stringResource(R.string.person_message_number, it.number),
            )
        },
        callbacks,
    )
    LineCard(
        rememberVectorPainter(Icons.Outlined.Email),
        contact.emails.map {
            Line(
                ContactLabels.email(it.type),
                it.email,
                onTap = if (callbacks.canMail) ({ callbacks.onMail(it.email) }) else null,
            )
        },
        callbacks,
    )
    LineCard(
        rememberVectorPainter(Icons.Outlined.Place),
        contact.addresses.map {
            val lines = ContactNames.addressLines(it)
            val oneLine = lines.joinToString(", ")
            Line(
                ContactLabels.address(it.label),
                lines.joinToString("\n"),
                onTap = { callbacks.onDirections(oneLine) },
                trailing = directions to { callbacks.onDirections(oneLine) },
                trailingLabel = stringResource(R.string.person_directions),
            )
        },
        callbacks,
    )
    ContactBirthday.parse(contact.birthday)?.let { BirthdayCard(contact.birthday.orEmpty(), it, today, callbacks) }
    LineCard(
        painterResource(R.drawable.ic_contact_website),
        contact.urls.map { url ->
            Line(stringResource(R.string.person_website), url, onTap = { callbacks.onWebsite(url) })
        },
        callbacks,
    )
    contact.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { notes ->
        SectionTitle(stringResource(R.string.person_notes))
        Card {
            Box(
                Modifier
                    .fillMaxWidth()
                    .tapOrCopy(null) { callbacks.onCopy(notes) }
                    .padding(16.dp)
                    .testTag(PersonTags.NOTES),
            ) { Text(notes, style = MaterialTheme.typography.bodyLarge) }
        }
    }
    val groups =
        contact.categories.map { it to ContactFilter.Category(it) } +
            person.groupCards.map { it.name to ContactFilter.GroupCard(it.id) }
    if (groups.isNotEmpty()) {
        SectionTitle(stringResource(R.string.person_groups))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { (name, filter) ->
                AssistChip(
                    onClick = { callbacks.onGroup(filter) },
                    label = { Text(name) },
                    leadingIcon = {
                        Icon(
                            if (filter is ContactFilter.GroupCard) {
                                rememberVectorPainter(
                                    Icons.Default.Lock,
                                )
                            } else {
                                painterResource(R.drawable.ic_contact_group)
                            },
                            contentDescription = null,
                            Modifier.size(18.dp),
                        )
                    },
                    modifier = Modifier.testTag(PersonTags.group(name)),
                )
            }
        }
    }
}

@Composable
private fun BirthdayCard(
    raw: String,
    birthday: ContactBirthday,
    today: LocalDate,
    callbacks: PersonCallbacks,
) {
    val date =
        DateTimeFormatter
            .ofPattern(if (birthday.year != null) "d MMMM yyyy" else "d MMMM", LocalConfiguration.current.locales[0])
            .format(birthday.monthDay.atYear(birthday.year ?: today.year))
    val days = birthday.daysUntil(today)
    val turns = birthday.turns(today)
    val pill =
        when {
            turns != null && days == 0 -> stringResource(R.string.person_turns_today, turns)
            turns != null && days == 1 -> stringResource(R.string.person_turns_tomorrow, turns)
            turns != null -> stringResource(R.string.person_turns_in, turns, days)
            days == 0 -> stringResource(R.string.person_today)
            days == 1 -> stringResource(R.string.person_tomorrow)
            else -> stringResource(R.string.person_in_days, days)
        }
    val tone =
        when {
            days == 0 -> PillTone.Today
            days <= ContactBirthday.SOON_DAYS -> PillTone.Soon
            else -> PillTone.Plain
        }
    Card {
        Row(
            Modifier
                .fillMaxWidth()
                .tapOrCopy(null) { callbacks.onCopy(date.ifEmpty { raw }) }
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(PersonTags.BIRTHDAY),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(40.dp)) {
                Icon(
                    painterResource(R.drawable.ic_contact_birthday),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.person_birthday),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(date, style = MaterialTheme.typography.bodyLarge)
            }
            BirthdayPill(pill, tone, withIcon = false)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp),
    )
}

@Composable
private fun MailSection(
    called: String,
    mail: PersonMail,
    callbacks: PersonCallbacks,
) {
    val large = largeText()
    SectionTitle(stringResource(R.string.person_mail_with, called))
    Card {
        mail.latest.forEach { message -> MailRow(message, large, callbacks.onOpenMail) }
        mail.allMail.forEach { line ->
            AllMailRow(
                if (mail.allMailNamesThePerson) called else line.address,
                line.count,
                large,
                callbacks.onAllMail?.let { all -> { all(line.address) } },
                Modifier.testTag(PersonTags.allMail(line.address)),
            )
        }
    }
}

/**
 * One of the latest mails: subject, a line of its text and the date beside them; at the largest text the date
 * goes under them and each takes two lines, so the subject still says what the mail is about.
 */
@Composable
private fun MailRow(
    message: SearchResult,
    large: Boolean,
    open: ((SearchResult) -> Unit)?,
) {
    val lines = if (large) 2 else 1
    val date: @Composable (Modifier) -> Unit = {
        Text(
            MailFormat.listDate(message.receivedAt),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = it,
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (open != null) Modifier.clickable { open(message) } else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(PersonTags.mail(message.id)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            // Regular weight: in the mail list bold means unread, which these rows do not say.
            Text(
                message.subject?.trim().orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                SearchRowFormat.snippetRuns(message.snippet).joinToString("") { it.text },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
            if (large) date(Modifier)
        }
        if (!large) date(Modifier.padding(start = 12.dp))
    }
}

/**
 * "All mail with Lena  47 messages": the search for one address and its count beside it, or under it at the
 * largest text, where the two side by side would squeeze the words into a column.
 */
@Composable
private fun AllMailRow(
    whom: String,
    count: Int,
    large: Boolean,
    open: (() -> Unit)?,
    modifier: Modifier,
) {
    val title: @Composable (Modifier) -> Unit = {
        Text(
            stringResource(R.string.person_all_mail_with, whom),
            style = MaterialTheme.typography.bodyLarge,
            color = if (open != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = it,
        )
    }
    val messages: @Composable () -> Unit = {
        Text(
            pluralStringResource(R.plurals.person_messages, count, count),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .then(modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (large) {
            Column(Modifier.weight(1f)) {
                title(Modifier)
                messages()
            }
        } else {
            title(Modifier.weight(1f).padding(end = 12.dp))
            messages()
        }
        if (open != null) {
            Icon(
                Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The person's next events, each opening its page, then "New event with ..." where events can be made. Left out
 * while the events load and when there are none and nothing to make: it never says "None".
 */
@Composable
private fun EventsSection(
    called: String,
    events: PersonEvents?,
    callbacks: PersonCallbacks,
) {
    val rows = (events as? PersonEvents.Loaded)?.rows.orEmpty()
    val failed = events == PersonEvents.Failed
    val newEvent = callbacks.onNewEvent
    if (rows.isEmpty() && !failed && newEvent == null) return
    SectionTitle(stringResource(R.string.person_events_with, called))
    Card {
        if (failed) {
            Text(
                stringResource(R.string.person_events_failed, called),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp).testTag(PersonTags.EVENTS_FAILED),
            )
        }
        rows.forEach { row -> EventRow(row, callbacks.onOpenEvent) }
        newEvent?.let {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = it)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag(PersonTags.NEW_EVENT),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(16.dp))
                Text(
                    stringResource(R.string.person_new_event_with, called),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** One event: its calendar's dot, the title, and when and where. */
@Composable
private fun EventRow(
    row: PersonEventRow,
    onOpen: ((PersonEventRow) -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onOpen != null) Modifier.clickable { onOpen(row) } else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(PersonTags.event(row.objectId)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(CalendarColor.argb(row.color))),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            // Regular weight, as the mail rows above: nothing here is unread. Two lines each, so the time and
            // place still read at the largest text.
            Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                row.detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
