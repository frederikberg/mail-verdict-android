package com.frederikberg.mailverdict.contacts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.SearchResult
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.EventNotes
import com.frederikberg.mailverdict.kit.contacts.ContactBirthday
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactGroupCard
import com.frederikberg.mailverdict.kit.contacts.ContactLabels
import com.frederikberg.mailverdict.kit.contacts.ContactNames
import com.frederikberg.mailverdict.kit.contacts.PersonActions
import com.frederikberg.mailverdict.kit.contacts.PersonEventRow
import com.frederikberg.mailverdict.kit.contacts.PersonEvents
import com.frederikberg.mailverdict.kit.contacts.PersonMail
import com.frederikberg.mailverdict.ui.Avatar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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
    const val LOAD_FAILED = "person-load-failed"
    const val LOAD_RETRY = "person-load-retry"
    const val MAIL_FAILED = "person-mail-failed"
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
    /** A group's list; null over the composer, where a group's "Mail all" would start a second message. */
    val onGroup: ((ContactFilter) -> Unit)?,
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
    /** The person's mail could not be read: the section says so, as the events' does. */
    mailFailed: Boolean = false,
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
            mail?.takeIf { it.latest.isNotEmpty() }?.let { MailSection(called, person.addresses(), it, callbacks) }
            if (mailFailed) {
                SectionTitle(stringResource(R.string.person_mail_with, called))
                Card {
                    Text(
                        stringResource(R.string.person_mail_failed, called),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier
                                .padding(
                                    horizontal = 16.dp,
                                    vertical = 14.dp,
                                ).testTag(PersonTags.MAIL_FAILED),
                    )
                }
            }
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
    // greyed, which would read as "no address". In a row; two to a row where a label would not fit its tile
    // whole, measured at this width and text size.
    val buttons = listOfNotNull(mail.takeIf { callbacks.canMail }, call, message, directions)
    val labels =
        listOfNotNull(
            stringResource(R.string.person_mail).takeIf { callbacks.canMail },
            stringResource(R.string.person_call),
            stringResource(R.string.person_message),
            stringResource(R.string.person_directions),
        )
    BoxWithConstraints {
        val tile = (maxWidth - ACTION_GAP * (buttons.size - 1)) / buttons.size - ACTION_LABEL_INSET * 2
        val inOneRow = fitsOnOneLine(actionLabelStyle(), labels.map { it to tile })
        val rows = if (inOneRow) listOf(buttons) else buttons.chunked(2)
        Column(verticalArrangement = Arrangement.spacedBy(ACTION_GAP)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ACTION_GAP)) {
                    row.forEach { button -> button(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private val ACTION_GAP = 8.dp
private val ACTION_LABEL_INSET = 4.dp

@Composable
private fun actionLabelStyle() = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)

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
                    style = actionLabelStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = ACTION_LABEL_INSET),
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
                contentPadding = PaddingValues(horizontal = ADD_PADDING),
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
                contentPadding = PaddingValues(horizontal = ADD_PADDING),
                modifier = modifier.heightIn(min = 52.dp).testTag(PersonTags.ADD_TO_A_CONTACT),
            ) {
                Text(stringResource(R.string.person_add_to_a_contact), textAlign = TextAlign.Center)
            }
        }
    }
    // Side by side; one above the other where either's words would not fit its half on one line.
    BoxWithConstraints {
        val half = (maxWidth - ACTION_GAP) / 2 - ADD_PADDING * 2
        val sideBySide =
            fitsOnOneLine(
                MaterialTheme.typography.labelLarge,
                listOfNotNull(
                    callbacks.onAddToContacts?.let {
                        stringResource(R.string.person_add_to_contacts) to half - ADD_ICON
                    },
                    callbacks.onAddToAContact?.let { stringResource(R.string.person_add_to_a_contact) to half },
                ),
            )
        if (sideBySide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ACTION_GAP)) {
                add(Modifier.weight(1f))
                addTo(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(ACTION_GAP)) {
                add(Modifier.fillMaxWidth())
                addTo(Modifier.fillMaxWidth())
            }
        }
    }
}

private val ADD_PADDING = 12.dp

/** The person-plus icon of Add to contacts and the gap after it. */
private val ADD_ICON = 28.dp

/** One labelled value: what a tap does with it, and a long press copies it. [trailing] is a second action on the right. */
private class Line(
    val label: String,
    val value: String,
    val onTap: (() -> Unit)?,
    val trailing: Pair<Painter, () -> Unit>? = null,
    val trailingLabel: String? = null,
    /** The value as drawn, where it differs from what is copied and acted on. */
    val shown: String = value,
    /** One unit (a phone number): drawn unbroken where it fits its line, else broken only between its words. */
    val whole: Boolean = false,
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
            val style = MaterialTheme.typography.bodyLarge
            if (line.whole) {
                BoxWithConstraints {
                    val fits = oneLineWidth(line.shown, style) <= maxWidth
                    Text(if (fits) line.shown.replace(' ', '\u00A0') else line.shown, style = style)
                }
            } else {
                Text(line.shown, style = style)
            }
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
                whole = true,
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
            ) { Text(linkedNotes(notes, callbacks), style = MaterialTheme.typography.bodyLarge) }
        }
    }
    val groups =
        contact.categories.map { it to ContactFilter.Category(it) } +
            person.groupCards.map { it.name to ContactFilter.GroupCard(it.id) }
    if (groups.isNotEmpty()) {
        SectionTitle(stringResource(R.string.person_groups))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { (name, filter) ->
                val icon: @Composable () -> Unit = {
                    Icon(
                        if (filter is ContactFilter.GroupCard) {
                            rememberVectorPainter(Icons.Default.Lock)
                        } else {
                            painterResource(R.drawable.ic_contact_group)
                        },
                        contentDescription = null,
                        Modifier.size(18.dp),
                    )
                }
                val open = callbacks.onGroup
                if (open != null) {
                    AssistChip(
                        onClick = { open(filter) },
                        label = { Text(name) },
                        leadingIcon = icon,
                        modifier = Modifier.testTag(PersonTags.group(name)),
                    )
                } else {
                    GroupTag(name, icon, Modifier.testTag(PersonTags.group(name)))
                }
            }
        }
    }
}

/**
 * A group the contact is in, named and not opened: a filled label without the outline that makes a chip look
 * pressable.
 */
@Composable
private fun GroupTag(
    name: String,
    icon: @Composable () -> Unit,
    modifier: Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(vertical = 8.dp),
    ) {
        Row(
            Modifier.heightIn(min = 32.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            icon()
            Text(name, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * A note with its web links, mail addresses and numbers tappable, found by the same rule as an event's notes: a
 * link opens the browser, an address a new mail (only where a mail may be started), a number the dialer. A long
 * press on the note still copies all of it.
 */
@Composable
private fun linkedNotes(
    notes: String,
    callbacks: PersonCallbacks,
): AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    val style = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
    return remember(notes, color, callbacks) {
        buildAnnotatedString {
            EventNotes.parts(notes).forEachIndexed { index, part ->
                val open: (() -> Unit)? =
                    when (part) {
                        is EventNotes.Part.Text -> null
                        is EventNotes.Part.Link ->
                            when {
                                part.url.startsWith("mailto:") ->
                                    if (callbacks.canMail) {
                                        (
                                            {
                                                callbacks.onMail(
                                                    part.url.removePrefix("mailto:"),
                                                )
                                            }
                                        )
                                    } else {
                                        null
                                    }
                                part.url.startsWith("tel:") -> ({ callbacks.onCall(part.url.removePrefix("tel:")) })
                                else -> ({ callbacks.onWebsite(part.url) })
                            }
                    }
                val text =
                    when (part) {
                        is EventNotes.Part.Text -> part.text
                        is EventNotes.Part.Link -> part.text
                    }
                if (open == null) {
                    append(text)
                } else {
                    withLink(LinkAnnotation.Clickable("note:$index", style) { open() }) { append(text) }
                }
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

/** The person's mail addresses, which "Mail with" searched. */
private fun Person.addresses(): List<String> =
    when (this) {
        is Person.Contact -> contact.emails.map { it.email }
        is Person.Address -> listOf(email)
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
    /** The person's addresses: a mail from one of them is "from", any other "to". */
    addresses: List<String>,
    mail: PersonMail,
    callbacks: PersonCallbacks,
) {
    val large = largeText()
    val clock =
        CalendarClock(
            ZoneId.systemDefault(),
            android.text.format.DateFormat
                .is24HourFormat(LocalContext.current),
        )
    val now = Instant.now()
    SectionTitle(stringResource(R.string.person_mail_with, called))
    Card {
        mail.latest.forEach { message ->
            MailRow(
                message,
                mail.line(message, called, addresses),
                mail.date(message, now, clock),
                large,
                callbacks.onOpenMail,
            )
        }
        mail.allMail.forEach { line ->
            AllMailRow(
                // One line names the person; several are each their address, under the section's own name.
                if (mail.allMailNamesThePerson) AllMailTitle.Person(called) else AllMailTitle.Address(line.address),
                line.count,
                callbacks.onAllMail?.let { all -> { all(line.address) } },
                Modifier.testTag(PersonTags.allMail(line.address)),
            )
        }
    }
}

/**
 * One of the latest mails: subject, which way it went and its first words, and the date beside them; at the largest text the date
 * goes under them and each takes two lines, so the subject still says what the mail is about.
 */
@Composable
private fun MailRow(
    message: SearchResult,
    line: String,
    dateText: String,
    large: Boolean,
    open: ((SearchResult) -> Unit)?,
) {
    val lines = if (large) 2 else 1
    val date: @Composable (Modifier) -> Unit = {
        Text(
            dateText,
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
                line,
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

/** What an "All mail" line is titled by: the person, or one of their addresses. */
private sealed interface AllMailTitle {
    data class Person(
        val called: String,
    ) : AllMailTitle

    data class Address(
        val address: String,
    ) : AllMailTitle
}

/**
 * The search for one address and its count. "All mail with Lena  47 mails" on one line where both fit, the
 * count under the words where they do not. An address is the line's title alone, its count always under it, and
 * an address too long for the line breaks after its "@", never inside a name.
 */
@Composable
private fun AllMailRow(
    title: AllMailTitle,
    count: Int,
    open: (() -> Unit)?,
    modifier: Modifier,
) {
    val style = MaterialTheme.typography.bodyLarge
    val words =
        when (title) {
            is AllMailTitle.Person -> stringResource(R.string.person_all_mail_with, title.called)
            is AllMailTitle.Address -> title.address
        }
    val counted = pluralStringResource(R.plurals.person_mails, count, count)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
            .then(modifier),
    ) {
        val room = maxWidth - ALL_MAIL_INSET * 2 - if (open != null) CHEVRON else 0.dp
        val besideFits =
            title is AllMailTitle.Person &&
                oneLineWidth(words, style) + ALL_MAIL_GAP + oneLineWidth(counted, style) <= room
        val shown = if (title is AllMailTitle.Address) addressLines(words, style, room) else words
        Row(
            Modifier.padding(horizontal = ALL_MAIL_INSET, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val color =
                if (open !=
                    null
                ) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            if (besideFits) {
                Text(shown, style = style, color = color, modifier = Modifier.weight(1f).padding(end = ALL_MAIL_GAP))
                Text(counted, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(Modifier.weight(1f)) {
                    Text(shown, style = style, color = color)
                    Text(
                        counted,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
}

private val ALL_MAIL_INSET = 16.dp
private val CHEVRON = 24.dp

private val ALL_MAIL_GAP = 12.dp

/**
 * [address] in lines that fit [room]: whole where it fits, else broken after its "@" and, where the domain is
 * longer still, before one of its dots ("lena@" / "studio-kaltwasser.example" / ".org"), never inside a name.
 */
@Composable
internal fun addressLines(
    address: String,
    style: TextStyle,
    room: Dp,
): String {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(address, style, room, measurer, density) {
        fun fits(text: String) =
            measurer.measure(text, style, softWrap = false, maxLines = 1, density = density).size.width <=
                with(density) { room.toPx() }
        if (fits(address)) return@remember address
        val at = address.lastIndexOf('@')
        // The domain's parts, each with the dot in front of it, packed into as few lines as fit.
        val parts = DOMAIN_PARTS.findAll(address.substring(at + 1)).map { it.value }
        val lines = mutableListOf(address.substring(0, at + 1), "")
        for (part in parts) {
            if (lines.last().isEmpty() || fits(lines.last() + part)) {
                lines[lines.lastIndex] = lines.last() + part
            } else {
                lines += part
            }
        }
        lines.joinToString("\n")
    }
}

private val DOMAIN_PARTS = Regex("[.][^.]*|[^.]+")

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
