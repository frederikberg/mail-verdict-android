package com.frederikberg.mailverdict.contacts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.calendar.CappedFontScale
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.kit.contacts.BirthdayMark
import com.frederikberg.mailverdict.kit.contacts.ContactBirthday
import com.frederikberg.mailverdict.kit.contacts.ContactChip
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactListItem
import com.frederikberg.mailverdict.kit.contacts.ContactMatch
import com.frederikberg.mailverdict.kit.contacts.ContactNames
import com.frederikberg.mailverdict.kit.contacts.ContactSelection
import com.frederikberg.mailverdict.kit.contacts.ContactsState
import com.frederikberg.mailverdict.kit.contacts.MatchField
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.shell.ShellSlot
import com.frederikberg.mailverdict.ui.Avatar
import com.frederikberg.mailverdict.ui.CreateButton
import com.frederikberg.mailverdict.ui.OfflineCapsule
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle

object ContactsTags {
    const val SEARCH = "contacts-search"
    const val LIST = "contacts-list"
    const val RESULTS = "contacts-results"
    const val MORE = "contacts-more"
    const val REFRESH = "contacts-refresh"
    const val NEW = "contacts-new"
    const val READING = "contacts-reading"
    const val REFRESH_FAILED = "contacts-refresh-failed"
    const val RETRY = "contacts-retry"
    const val EMPTY = "contacts-empty"
    const val FIRST_LOAD = "contacts-first-load"
    const val OFFLINE = "contacts-offline"
    const val FAST_SCROLL_THUMB = "contacts-fast-scroll"
    const val FAST_SCROLL_BUBBLE = "contacts-fast-scroll-bubble"
    const val NO_MATCH = "contacts-no-match"
    const val SELECTION_BAR = "contacts-selection-bar"
    const val SELECT_ALL = "contacts-select-all"
    const val SELECT_DONE = "contacts-select-done"
    const val SELECTED_MAIL = "contacts-selected-mail"
    const val SELECTED_GROUP = "contacts-selected-group"
    const val SELECTED_DELETE = "contacts-selected-delete"
    const val DELETE_CONFIRM = "contacts-delete-confirm"
    const val NEW_GROUP = "contacts-new-group"
    const val NEW_GROUP_NAME = "contacts-new-group-name"
    const val MAIL_SHOWN = "contacts-mail-shown"

    fun check(id: String) = "contact-check:$id"

    fun groupChoice(name: String) = "contacts-group-choice:$name"

    fun row(id: String) = "contact:$id"

    fun header(letter: String) = "section:$letter"

    fun chip(label: String) = "chip:$label"

    fun correspondent(email: String) = "correspondent:$email"

    fun add(email: String) = "correspondent-add:$email"
}

/**
 * What the list can do. A null action is one that is not built yet: its control is left out rather than
 * shown and doing nothing.
 */
class ContactsCallbacks(
    val onOpen: (ContactResponse) -> Unit,
    val onOpenAddress: (email: String, name: String) -> Unit,
    val onQuery: (String) -> Unit,
    val onFilter: (ContactFilter) -> Unit,
    val onRefresh: () -> Unit,
    /** The row at the top of the list for a filter and its offset, as the reader leaves it. */
    val onPlace: (ContactFilter, String, Int) -> Unit,
    val onNew: (() -> Unit)? = null,
    val onAddCorrespondent: ((ContactSearchHitOut) -> Unit)? = null,
    val onSelect: (() -> Unit)? = null,
    val onAddressbooks: (() -> Unit)? = null,
    val selection: SelectionCallbacks? = null,
    /** A new mail to everyone the list shows (a group's list, or the list under a group chip). */
    val onMailShown: (() -> Unit)? = null,
)

/** Several contacts at once; the list's long press starts it with that contact. */
class SelectionCallbacks(
    val onToggle: (ContactResponse) -> Unit,
    /** Selects every contact the current filter shows. */
    val onSelectAll: () -> Unit,
    val onDone: () -> Unit,
    val onMail: () -> Unit,
    val onAddToGroup: (String) -> Unit,
    /** Deletes the selected contacts, once the question was answered. */
    val onDelete: () -> Unit,
)

/**
 * A search's two parts: the contacts it found on the phone, and people from the mail who are in no address
 * book. [mailPending] is true while the mail has not answered for the text as it is now.
 */
data class ContactSearchResults(
    val matches: List<ContactMatch> = emptyList(),
    val fromMail: List<ContactSearchHitOut> = emptyList(),
    val mailPending: Boolean = false,
)

/** A list pushed for one group, from a person's page: the group's name in the bar and Back; no search or chips. */
class GroupList(
    val name: String,
    val onBack: () -> Unit,
)

/** What a list row and a section heading measure, from the text styles and the font scale, so every row of a kind has one height. */
data class ContactRowMetrics(
    val nameLine: Dp,
    val secondLine: Dp,
    val headerLine: Dp,
) {
    val rowHeight: Dp get() = ROW_PADDING * 2 + nameLine + secondLine
    val headerHeight: Dp get() = HEADER_TOP + headerLine + HEADER_BOTTOM

    companion object {
        val ROW_PADDING = 10.dp
        val HEADER_TOP = 14.dp
        val HEADER_BOTTOM = 2.dp
    }
}

@Composable
fun rememberContactRowMetrics(): ContactRowMetrics {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    return remember(typography, density) {
        fun TextStyle.line(): Dp =
            with(
                density,
            ) { (if (lineHeight.isSpecified) lineHeight else fontSize * 1.25f).toDp() }
        ContactRowMetrics(typography.bodyLarge.line(), typography.bodyMedium.line(), typography.titleSmall.line())
    }
}

/**
 * The contacts list: a search field, the group chips and the contacts in sections by their shown name,
 * with a fast-scroll thumb. Typing searches every field on the phone at once, then adds people from the
 * mail who are in no address book. The list opens from the copy on the phone; its states (first read,
 * offline, a failed refresh, an empty book) are lines around the list, never a list replaced by a spinner
 * once there is something to show.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    state: ContactsState,
    query: String,
    results: ContactSearchResults,
    recent: List<ContactResponse>,
    today: LocalDate,
    offline: OfflineNotice?,
    place: Pair<String, Int>?,
    callbacks: ContactsCallbacks,
    selected: Set<String>? = null,
    snackbar: SnackbarHostState? = null,
    /** A pull to refresh is under way. */
    refreshing: Boolean = false,
    group: GroupList? = null,
    /** A change scrolls the list back to its first row: the Contacts tab pressed while the list shows. */
    scrollToTop: Int = 0,
) {
    var menu by remember { mutableStateOf(false) }
    // The chips' place outlives the row, which leaves while a search shows its results.
    val chipsState = rememberLazyListState()
    val selecting = selected != null && callbacks.selection != null
    // Counts climb while the first read runs; none is shown until it is the book's.
    val counted = state.reading == null
    val shown =
        remember(state.book, state.filter) {
            state.book.rows(state.filter).mapNotNull { (it as? ContactListItem.Row)?.contact }
        }
    // "Mail all" belongs to a group: on a group's list, or the main list with a group chip chosen.
    val mailShown =
        callbacks.onMailShown
            ?.takeIf { group != null || state.filter != ContactFilter.All }
            ?.let { mail ->
                ContactSelection
                    .recipients(shown)
                    .size
                    .takeIf { it > 0 }
                    ?.let { it to mail }
            }
    Scaffold(
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        bottomBar = {
            val selection = callbacks.selection
            if (selected != null && selection != null) SelectionBar(state, selected, selection)
        },
        topBar = {
            if (selected != null && callbacks.selection != null) {
                val ids = shown.mapTo(HashSet()) { it.id }
                SelectionTopBar(selected.size, selected.count { it !in ids }, callbacks.selection)
            } else {
                // The count is what the list holds: a chosen chip's "10 of 318", so the title never claims the
                // whole book over a filtered list.
                val size = if (group != null) shown.size else state.book.size
                val filtered = group == null && state.filter != ContactFilter.All
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                group?.name ?: stringResource(R.string.contacts_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (size > 0 && counted) {
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (filtered) {
                                        stringResource(R.string.contacts_count_of, count(shown.size), count(size))
                                    } else {
                                        count(size)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        group?.let {
                            IconButton(onClick = it.onBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.back),
                                )
                            }
                        }
                    },
                    actions = {
                        if (group != null) {
                            mailShown?.let { (count, mail) ->
                                TextButton(onClick = mail, modifier = Modifier.testTag(ContactsTags.MAIL_SHOWN)) {
                                    Text(stringResource(R.string.contacts_mail_all, count))
                                }
                            }
                        }
                        Box {
                            IconButton(onClick = { menu = true }, modifier = Modifier.testTag(ContactsTags.MORE)) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.contacts_more),
                                )
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (group == null) {
                                    mailShown?.let { (count, mail) ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.contacts_mail_all, count)) },
                                            onClick = {
                                                menu = false
                                                mail()
                                            },
                                            modifier = Modifier.testTag(ContactsTags.MAIL_SHOWN),
                                        )
                                    }
                                }
                                callbacks.onSelect?.let { select ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.contacts_select)) },
                                        onClick = {
                                            menu = false
                                            select()
                                        },
                                    )
                                }
                                callbacks.onAddressbooks?.let { books ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.contacts_addressbooks)) },
                                        onClick = {
                                            menu = false
                                            books()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.contacts_refresh)) },
                                    onClick = {
                                        menu = false
                                        callbacks.onRefresh()
                                    },
                                    modifier = Modifier.testTag(ContactsTags.REFRESH),
                                )
                            }
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            // The empty book has its own Add button, and a group's list is reached to look, not to add.
            if (!selecting && !state.isEmpty && group == null) {
                callbacks.onNew?.let { onNew ->
                    CreateButton(onClick = onNew, modifier = Modifier.testTag(ContactsTags.NEW)) {
                        Icon(
                            painterResource(R.drawable.ic_contact_add),
                            contentDescription = stringResource(R.string.contacts_new),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                if (!selecting && group == null) {
                    SearchField(query, callbacks.onQuery)
                    StatusLine(state, query, offline != null, callbacks)
                }
                when {
                    query.isNotBlank() && !selecting && group == null ->
                        SearchResults(query, results, state.filter, callbacks)
                    state.isEmpty -> EmptyBook(state, callbacks.onNew)
                    state.book.size == 0 -> FirstLoad(state)
                    else ->
                        BookList(
                            state,
                            if (selecting || group != null) emptyList() else recent,
                            today,
                            place,
                            callbacks,
                            selected,
                            refreshing,
                            chips = group == null,
                            counted = counted,
                            scrollToTop = scrollToTop,
                            chipsState = chipsState,
                        )
                }
            }
            // The bottom slot: a snackbar alone while it shows, otherwise the capsule.
            ShellSlot(
                toastShowing = snackbar?.currentSnackbarData != null,
                todayWanted = false,
                // The slot sits over the list's lowest rows and stops growing at a large text size, as the
                // calendar's does, so the capsule stays one line over the rows rather than three.
                capsule =
                    offline?.let {
                        { _ -> CappedFontScale { OfflineCapsule(it, Modifier.testTag(ContactsTags.OFFLINE)) } }
                    },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    TextField(
        value = query,
        onValueChange = onQuery,
        placeholder = {
            Text(stringResource(R.string.contacts_search), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.contacts_search_clear))
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(50),
        colors =
            TextFieldDefaults.colors(
                focusedIndicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedIndicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The results are already there: the search key puts the keyboard away, which frees the rest of them.
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag(ContactsTags.SEARCH),
    )
}

/**
 * "Fetching contacts, 400 of 1,180" while the book is read; a refresh that failed says which copy is shown
 * and offers Retry, unless the offline capsule already says the list is a saved one ([offline]).
 */
@Composable
private fun StatusLine(
    state: ContactsState,
    query: String,
    offline: Boolean,
    callbacks: ContactsCallbacks,
) {
    val reading = state.reading
    val error = state.refreshError
    when {
        reading != null && state.book.size > 0 && query.isBlank() ->
            Text(
                readingText(reading.read, reading.total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp).testTag(ContactsTags.READING),
            )
        error != null && reading == null && !offline ->
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp).testTag(ContactsTags.REFRESH_FAILED),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val saved = state.completeAtMs?.let { savedAt(it) }
                Text(
                    if (saved != null) {
                        stringResource(R.string.contacts_refresh_failed_saved, saved)
                    } else {
                        stringResource(R.string.contacts_refresh_failed)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = callbacks.onRefresh, modifier = Modifier.testTag(ContactsTags.RETRY)) {
                    Text(stringResource(R.string.contacts_retry))
                }
            }
    }
}

@Composable
private fun readingText(
    read: Int,
    total: Int?,
): String =
    when {
        total != null -> stringResource(R.string.contacts_fetching_of, count(read), count(total))
        read == 0 -> stringResource(R.string.contacts_fetching_start)
        else -> stringResource(R.string.contacts_fetching, count(read))
    }

private fun count(n: Int): String = NumberFormat.getIntegerInstance().format(n)

/** When the shown copy was saved: its time today, its day and time before. */
@Composable
internal fun savedAt(ms: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val at = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val clock = clockPattern()
    val pattern = if (at.toLocalDate() == LocalDate.now()) clock else "d MMM, $clock"
    return DateTimeFormatter.ofPattern(pattern, locale).format(at)
}

/** Nothing on the phone yet: the first read is under way, or the copy is still being opened. */
@Composable
private fun FirstLoad(state: ContactsState) {
    Column(
        Modifier.fillMaxSize().padding(top = 96.dp).testTag(ContactsTags.FIRST_LOAD),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CircularProgressIndicator()
        val reading = state.reading
        if (reading != null) {
            Text(
                readingText(reading.read, reading.total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyBook(
    state: ContactsState,
    onNew: (() -> Unit)?,
) {
    val books = state.book.addressbooks
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .padding(top = 72.dp)
            .testTag(ContactsTags.EMPTY),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(76.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_contact_people),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        // No address book at all (the server lists none, as when it stops letting MailVerdict in): nothing can be added
        // here, and the list is not empty but missing.
        val noBook = books.isEmpty() && state.completeAtMs != null
        Text(
            stringResource(if (noBook) R.string.contacts_no_book_title else R.string.contacts_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                noBook -> stringResource(R.string.contacts_no_book)
                else ->
                    books.singleOrNull()?.let {
                        stringResource(R.string.contacts_empty_one, it.displayName, it.davAccountName)
                    } ?: stringResource(R.string.contacts_empty_many)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        onNew?.takeIf { !noBook }?.let {
            Spacer(Modifier.height(24.dp))
            Button(onClick = it, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(R.drawable.ic_contact_add), contentDescription = null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.contacts_empty_add))
            }
        }
    }
}

@Composable
private fun Chips(
    chips: List<ContactChip>,
    selected: ContactFilter,
    counted: Boolean,
    listState: LazyListState,
    onFilter: (ContactFilter) -> Unit,
) {
    val all = stringResource(R.string.contacts_chip_all)
    // What filters the list is always in sight: a chosen chip outside the row's view (set elsewhere, or far to
    // the right when the row comes back) is scrolled to once the row is laid out.
    val chosen = chips.indexOfFirst { it.filter == selected }
    LaunchedEffect(chosen, chips.size) {
        if (chosen < 0) return@LaunchedEffect
        // The row as it was laid out in the frame just drawn.
        withFrameNanos {}
        val layout = listState.layoutInfo
        if (layout.visibleItemsInfo.isEmpty()) return@LaunchedEffect
        val item = layout.visibleItemsInfo.firstOrNull { it.index == chosen }
        val inView =
            item != null &&
                item.offset >= layout.viewportStartOffset &&
                item.offset + item.size <= layout.viewportEndOffset - layout.afterContentPadding
        if (!inView) listState.scrollToItem(chosen)
    }
    // The chip's name is already in the grey of an unselected chip: its count is lighter and thinner still. On the
    // selected chip's fill that grey would vanish, so there the count is the chip's own ink, thinner and softer.
    val countStyle = SpanStyle(color = MaterialTheme.colorScheme.outline, fontWeight = FontWeight.Normal)
    val selectedCountStyle =
        SpanStyle(
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
            fontWeight = FontWeight.Normal,
        )
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(chips, key = { it.filter.toString() }) { chip ->
            // The count in grey, so "Book club 7" does not read as a name.
            val label =
                buildAnnotatedString {
                    append(if (chip.filter == ContactFilter.All) all else chip.label)
                    if (counted && chip.filter != ContactFilter.All) {
                        withStyle(if (chip.filter == selected) selectedCountStyle else countStyle) {
                            append(" " + count(chip.count))
                        }
                    }
                }
            val locked = stringResource(R.string.contacts_group_locked, chip.label)
            FilterChip(
                selected = chip.filter == selected,
                onClick = { onFilter(chip.filter) },
                label = { Text(label, maxLines = 1) },
                leadingIcon =
                    if (chip.locked) {
                        {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                Modifier.size(FilterChipDefaults.IconSize),
                            )
                        }
                    } else {
                        null
                    },
                modifier =
                    Modifier
                        .testTag(ContactsTags.chip(chip.label.ifEmpty { "all" }))
                        .then(if (chip.locked) Modifier.semantics { contentDescription = locked } else Modifier),
            )
        }
    }
}

/** The list keeps its place per filter by the key of the row at its top, so a return lands on the same contact. */
@Composable
private fun rememberBookListState(
    filter: ContactFilter,
    items: List<String>,
    place: Pair<String, Int>?,
): LazyListState =
    remember(filter) {
        val index = place?.let { (key, _) -> items.indexOf(key) } ?: -1
        if (index >= 0) LazyListState(index, place!!.second) else LazyListState()
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookList(
    state: ContactsState,
    recent: List<ContactResponse>,
    today: LocalDate,
    place: Pair<String, Int>?,
    callbacks: ContactsCallbacks,
    selected: Set<String>?,
    refreshing: Boolean,
    chips: Boolean,
    counted: Boolean,
    scrollToTop: Int,
    chipsState: LazyListState,
) {
    val metrics = rememberContactRowMetrics()
    val rows =
        remember(state.book, state.filter, chips) {
            val all = state.book.rows(state.filter)
            // A group's own list of a handful of people would be mostly letter headings: those come with a longer one.
            if (!chips && all.count { it is ContactListItem.Row } < GROUP_LETTERS_FROM) {
                all.filterIsInstance<ContactListItem.Row>()
            } else {
                all
            }
        }
    val chipList = remember(state.book) { state.book.chips() }
    val showRecent = recent.isNotEmpty() && state.filter == ContactFilter.All
    val keys = remember(rows, showRecent) { listOfNotNull(if (showRecent) RECENT_KEY else null) + rows.map { it.key } }
    val listState = rememberBookListState(state.filter, keys, place)
    LaunchedEffect(scrollToTop) { if (scrollToTop > 0) listState.animateScrollToItem(0) }
    val currentKeys by rememberUpdatedState(keys)
    val onPlace by rememberUpdatedState(callbacks.onPlace)
    LaunchedEffect(listState, state.filter) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) -> currentKeys.getOrNull(index)?.let { onPlace(state.filter, it, offset) } }
    }
    if (chips && chipList.size > 1) {
        Box(
            Modifier.padding(vertical = 4.dp),
        ) { Chips(chipList, state.filter, counted, chipsState, callbacks.onFilter) }
    }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = callbacks.onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 96.dp),
            modifier = Modifier.fillMaxSize().testTag(ContactsTags.LIST),
        ) {
            if (showRecent) {
                item(key = RECENT_KEY) { RecentRow(recent, callbacks.onOpen) }
            }
            items(rows, key = { it.key }, contentType = { it::class }) { item ->
                when (item) {
                    is ContactListItem.Header -> SectionHeader(item.letter, metrics)
                    is ContactListItem.Row -> {
                        val selection = callbacks.selection
                        ContactRow(
                            item.contact,
                            AnnotatedString(secondLine(item.contact)),
                            null,
                            null,
                            ContactBirthday.parse(item.contact.birthday)?.mark(today),
                            today,
                            metrics,
                            onClick = {
                                if (selected != null && selection != null) {
                                    selection.onToggle(item.contact)
                                } else {
                                    callbacks.onOpen(item.contact)
                                }
                            },
                            selected = selected?.let { item.contact.id in it },
                            onLongClick = selection?.let { { it.onToggle(item.contact) } }.takeIf { selected == null },
                        )
                    }
                }
            }
        }
        if (keys.size >= FAST_SCROLL_MIN_ITEMS) {
            FastScroller(
                listState,
                keys.size,
                letterAt = { index ->
                    // The section of the row at the top: the nearest heading at or above it.
                    (index downTo 0)
                        .asSequence()
                        .mapNotNull {
                            (
                                rows.getOrNull(
                                    it - (keys.size - rows.size),
                                ) as? ContactListItem.Header
                            )?.letter
                        }.firstOrNull()
                },
            )
        }
    }
}

private const val RECENT_KEY = "recent"

/** From this many contacts a group's own list is cut by letter headings, as the iPhone's is. */
private const val GROUP_LETTERS_FROM = 12

/**
 * The row's second line: the company, else the first mail address, else the first number; never the one a
 * contact without a name is already shown by.
 */
private fun secondLine(contact: ContactResponse): String {
    val shown = ContactNames.shown(contact)
    return listOfNotNull(
        contact.organization?.takeIf { it.isNotBlank() },
        contact.emails.firstOrNull()?.email,
        contact.phones.firstOrNull()?.number,
    ).firstOrNull { it != shown }.orEmpty()
}

@Composable
private fun SectionHeader(
    letter: String,
    metrics: ContactRowMetrics,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(metrics.headerHeight)
            .padding(start = 24.dp, top = ContactRowMetrics.HEADER_TOP, bottom = ContactRowMetrics.HEADER_BOTTOM)
            .testTag(ContactsTags.header(letter)),
    ) {
        Text(
            letter,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * The bar of a selection: Done, how many are selected, and Select all. A selection outlives a change of chip,
 * so the title says how many of the selected the list does not show: the actions reach them too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    hidden: Int,
    selection: SelectionCallbacks,
) {
    TopAppBar(
        title = {
            Text(
                if (hidden > 0) {
                    stringResource(R.string.contacts_selected_hidden, count, hidden)
                } else {
                    stringResource(R.string.contacts_selected, count)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = selection.onDone, modifier = Modifier.testTag(ContactsTags.SELECT_DONE)) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.contacts_select_done))
            }
        },
        actions = {
            TextButton(onClick = selection.onSelectAll, modifier = Modifier.testTag(ContactsTags.SELECT_ALL)) {
                Text(stringResource(R.string.contacts_select_all))
            }
        },
    )
}

/**
 * What can be done to the selected contacts, in place of the list's bottom: Mail (to the first address of
 * each), Add to group (a group of the book, or a new one), and Delete, which asks first, naming them.
 */
@Composable
private fun SelectionBar(
    state: ContactsState,
    selected: Set<String>,
    selection: SelectionCallbacks,
) {
    val chosen = state.book.contacts.filter { it.id in selected }
    val recipients = ContactSelection.recipients(chosen)
    var groups by remember { mutableStateOf(false) }
    // The question stays through a rotation, as the selection it asks about does.
    var asking by rememberSaveable { mutableStateOf(false) }
    val any = chosen.isNotEmpty()
    BottomAppBar(modifier = Modifier.testTag(ContactsTags.SELECTION_BAR)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            BarAction(
                stringResource(R.string.contacts_select_mail, recipients.size),
                Icons.Outlined.Email,
                ContactsTags.SELECTED_MAIL,
                enabled = recipients.isNotEmpty(),
                onClick = selection.onMail,
            )
            Box {
                BarAction(
                    stringResource(R.string.contacts_add_to_group),
                    null,
                    ContactsTags.SELECTED_GROUP,
                    enabled = any,
                    drawable = R.drawable.ic_contact_group,
                    onClick = { groups = true },
                )
                GroupMenu(groups, state.book.categoryNames(), { groups = false }, selection.onAddToGroup)
            }
            BarAction(
                stringResource(R.string.contacts_delete),
                Icons.Outlined.Delete,
                ContactsTags.SELECTED_DELETE,
                enabled = any,
                tint = MaterialTheme.colorScheme.error,
                onClick = { asking = true },
            )
        }
    }
    if (asking) {
        val question = ContactSelection.deleteQuestion(chosen)
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(question.title) },
            text = { Text(question.text) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        selection.onDelete()
                    },
                    modifier = Modifier.testTag(ContactsTags.DELETE_CONFIRM),
                ) { Text(stringResource(R.string.contacts_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) { Text(stringResource(R.string.contacts_delete_cancel)) }
            },
        )
    }
}

/** The book's groups to pick one from, and New group, which asks for a name; the pick goes to [onPick]. */
@Composable
internal fun GroupMenu(
    expanded: Boolean,
    groups: List<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    // The name typed so far, kept through a rotation.
    var naming by rememberSaveable { mutableStateOf<String?>(null) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        groups.forEach { name ->
            DropdownMenuItem(
                text = { Text(name) },
                onClick = {
                    onDismiss()
                    onPick(name)
                },
                modifier = Modifier.testTag(ContactsTags.groupChoice(name)),
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.contact_form_new_group)) },
            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
            onClick = {
                onDismiss()
                naming = ""
            },
            modifier = Modifier.testTag(ContactsTags.NEW_GROUP),
        )
    }
    naming?.let { typed ->
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(stringResource(R.string.contact_form_new_group)) },
            text = {
                TextField(
                    value = typed,
                    onValueChange = { naming = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.contacts_new_group_name)) },
                    modifier = Modifier.testTag(ContactsTags.NEW_GROUP_NAME),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        naming = null
                        typed.trim().takeIf { it.isNotEmpty() }?.let(onPick)
                    },
                    enabled = typed.isNotBlank(),
                ) { Text(stringResource(R.string.contacts_add)) }
            },
            dismissButton = {
                TextButton(onClick = { naming = null }) { Text(stringResource(R.string.contacts_delete_cancel)) }
            },
        )
    }
}

@Composable
private fun BarAction(
    label: String,
    icon: ImageVector?,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
    drawable: Int? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val color = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.testTag(tag)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                icon != null -> Icon(icon, contentDescription = null, tint = color)
                drawable != null -> Icon(painterResource(drawable), contentDescription = null, tint = color)
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
        }
    }
}

/**
 * One contact at the list's fixed height: avatar, name, one second line and a birthday pill. A search
 * passes the matched part's highlights and the icon of the field the second line comes from.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactRow(
    contact: ContactResponse,
    second: AnnotatedString,
    secondIcon: FieldIcon?,
    nameHighlight: IntRange?,
    birthday: BirthdayMark?,
    /** The day a [BirthdayMark.Soon] is counted from; null where a row carries no birthday. */
    today: LocalDate?,
    metrics: ContactRowMetrics,
    onClick: () -> Unit,
    /** Null outside selection; whether the row is selected during it. */
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val name = ContactNames.shown(contact)
    Row(
        Modifier
            .fillMaxWidth()
            .height(metrics.rowHeight)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = ContactRowMetrics.ROW_PADDING)
            .clipToBounds()
            .testTag(ContactsTags.row(contact.id)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            Checkbox(
                checked = selected,
                onCheckedChange = null,
                modifier = Modifier.padding(end = 8.dp).testTag(ContactsTags.check(contact.id)),
            )
        }
        ContactAvatar(contact, AVATAR)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                highlighted(name, nameHighlight),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(metrics.nameLine),
            )
            Row(Modifier.height(metrics.secondLine), verticalAlignment = Alignment.CenterVertically) {
                secondIcon?.let { FieldIconView(it) }
                Text(
                    second,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // At the largest text the cake alone, in its colour: the word beside it would cut the name the row is for.
        val word = !largeText()
        when (birthday) {
            BirthdayMark.Today ->
                BirthdayPill(
                    stringResource(R.string.contacts_birthday_today),
                    PillTone.Today,
                    Modifier.padding(start = 8.dp),
                    withWord = word,
                )
            is BirthdayMark.Soon -> {
                val locale = LocalConfiguration.current.locales[0]
                // A week ahead falls on today's weekday, which would read as today: that one names its date.
                val text =
                    if (birthday.day.dayOfWeek == today?.dayOfWeek) {
                        DateTimeFormatter.ofPattern("d MMM", locale).format(birthday.day)
                    } else {
                        birthday.day.dayOfWeek.getDisplayName(DateTextStyle.SHORT, locale)
                    }
                BirthdayPill(text, PillTone.Soon, Modifier.padding(start = 8.dp), withWord = word)
            }
            null -> Unit
        }
    }
}

private val AVATAR = 40.dp

/** The icon in front of a search result's second line, saying which field matched. */
private sealed interface FieldIcon {
    data class Vector(
        val image: ImageVector,
    ) : FieldIcon

    data class Drawable(
        val id: Int,
    ) : FieldIcon
}

@Composable
private fun FieldIconView(icon: FieldIcon) {
    val modifier = Modifier.padding(end = 4.dp).size(16.dp)
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    when (icon) {
        is FieldIcon.Vector -> Icon(icon.image, contentDescription = null, modifier, tint = tint)
        is FieldIcon.Drawable -> Icon(painterResource(icon.id), contentDescription = null, modifier, tint = tint)
    }
}

/** Where the first word of [query] is in [text], whatever its case; null when it is not there. */
private fun wordIn(
    text: String,
    query: String,
): IntRange? {
    val word = query.trim().substringBefore(' ')
    val at = if (word.isEmpty()) -1 else text.indexOf(word, ignoreCase = true)
    return if (at >= 0) at until at + word.length else null
}

private fun iconOf(field: MatchField): FieldIcon? =
    when (field) {
        MatchField.Name -> null
        MatchField.Email -> FieldIcon.Vector(Icons.Outlined.Email)
        MatchField.Phone -> FieldIcon.Vector(Icons.Outlined.Phone)
        MatchField.Company -> FieldIcon.Drawable(R.drawable.ic_contact_company)
        MatchField.Title -> FieldIcon.Drawable(R.drawable.ic_contact_title)
        MatchField.Notes -> FieldIcon.Drawable(R.drawable.ic_contact_notes)
        MatchField.Group -> FieldIcon.Drawable(R.drawable.ic_contact_group)
        MatchField.Website -> FieldIcon.Drawable(R.drawable.ic_contact_website)
        MatchField.Address -> FieldIcon.Vector(Icons.Outlined.Place)
    }

@Composable
private fun SearchResults(
    query: String,
    results: ContactSearchResults,
    filter: ContactFilter,
    callbacks: ContactsCallbacks,
) {
    val metrics = rememberContactRowMetrics()
    // A different query is a different list, which starts at its top.
    val listState = remember(query) { LazyListState() }
    if (results.matches.isEmpty() && results.fromMail.isEmpty()) {
        // While the mail has not answered, "nothing found" would be replaced a moment later.
        Text(
            if (results.mailPending) {
                stringResource(R.string.contacts_search_looking)
            } else {
                stringResource(R.string.contacts_search_none, query.trim())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp).testTag(ContactsTags.NO_MATCH),
        )
        return
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 96.dp),
        modifier = Modifier.fillMaxSize().testTag(ContactsTags.RESULTS),
    ) {
        if (results.matches.isNotEmpty()) {
            item(key = "matches") {
                // A search looks through the whole book whatever chip was chosen; the heading says so.
                val heading =
                    if (filter == ContactFilter.All) R.string.contacts_search_contacts else R.string.contacts_search_all
                ResultsHeader(stringResource(heading, results.matches.size), metrics)
            }
            items(results.matches, key = { it.contact.id }) { match ->
                val usual = secondLine(match.contact)
                val second =
                    if (match.field == MatchField.Name) {
                        highlighted(usual, wordIn(usual, query))
                    } else {
                        highlighted(match.text, match.highlight)
                    }
                // A symbol only says why a row is here when its second line is not the one the row always shows.
                val icon = if (match.field == MatchField.Name || match.text == usual) null else iconOf(match.field)
                ContactRow(
                    match.contact,
                    second,
                    icon,
                    match.nameHighlight,
                    null,
                    null,
                    metrics,
                    onClick = { callbacks.onOpen(match.contact) },
                )
            }
        }
        if (results.fromMail.isNotEmpty()) {
            item(
                key = "from-mail",
            ) { ResultsHeader(stringResource(R.string.contacts_search_mail, results.fromMail.size), metrics) }
            items(results.fromMail, key = { "mail:" + it.email.lowercase() }) { hit ->
                CorrespondentRow(hit, query, metrics, callbacks)
            }
        }
    }
}

/** A heading of the results; it wraps rather than cutting off its count, since a new query is a new list. */
@Composable
private fun ResultsHeader(
    text: String,
    metrics: ContactRowMetrics,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = metrics.headerHeight)
            .padding(start = 24.dp, end = 16.dp)
            .padding(top = ContactRowMetrics.HEADER_TOP, bottom = ContactRowMetrics.HEADER_BOTTOM),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Someone from the mail who is in no address book: their page on a tap, and Add, which opens the form filled in. */
@Composable
private fun CorrespondentRow(
    hit: ContactSearchHitOut,
    query: String,
    metrics: ContactRowMetrics,
    callbacks: ContactsCallbacks,
) {
    val name = hit.name.ifBlank { hit.email }
    val word = query.trim().lowercase()
    val at = name.lowercase().indexOf(word)
    val nameRange = if (at >= 0 && word.isNotEmpty()) at until at + word.length else null
    val lastMail = hit.lastExchangedAt?.let { lastMailText(it) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(metrics.rowHeight)
            .clickable { callbacks.onOpenAddress(hit.email, hit.name) }
            .padding(horizontal = 16.dp, vertical = ContactRowMetrics.ROW_PADDING)
            .clipToBounds()
            .testTag(ContactsTags.correspondent(hit.email)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(identity = hit.email, displayName = ContactNames.withoutTitles(name), photo = null, size = AVATAR)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                highlighted(name, nameRange),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(metrics.nameLine),
            )
            // The date is what the row adds; the address is on the page a tap opens.
            Text(
                lastMail ?: hit.email.takeIf { hit.name.isNotBlank() }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(metrics.secondLine),
            )
        }
        callbacks.onAddCorrespondent?.let { add ->
            FilledTonalButton(
                onClick = { add(hit) },
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.padding(start = 8.dp).testTag(ContactsTags.add(hit.email)),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.contacts_add))
            }
        }
    }
}

@Composable
private fun lastMailText(iso: String): String? {
    val day = runCatching { OffsetDateTime.parse(iso).toLocalDate() }.getOrNull() ?: return null
    val pattern = if (day.year == LocalDate.now().year) "d MMM" else "d MMM yyyy"
    return stringResource(
        R.string.contacts_last_mail,
        DateTimeFormatter.ofPattern(pattern, LocalConfiguration.current.locales[0]).format(day),
    )
}

/**
 * Up to twelve faces of the people last mailed with, above the list. At the largest text each first name gets
 * a wider column and two lines, so "Clara" is read whole rather than "Cl…"; the row's height follows its text.
 */
@Composable
private fun RecentRow(
    recent: List<ContactResponse>,
    onOpen: (ContactResponse) -> Unit,
) {
    val large = largeText()
    val typography = MaterialTheme.typography
    val nameLines = if (large) 2 else 1
    val height =
        with(LocalDensity.current) {
            typography.titleSmall.lineHeight.toDp() + typography.labelMedium.lineHeight.toDp() * nameLines
        } + RECENT_CHROME
    Column(Modifier.fillMaxWidth().height(height)) {
        Text(
            stringResource(R.string.contacts_recent),
            style = typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(recent.take(RECENT_MAX), key = { it.id }) { contact ->
                val name = ContactNames.shown(contact)
                Column(
                    Modifier.width(if (large) 96.dp else 56.dp).clickable { onOpen(contact) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ContactAvatar(contact, FACE)
                    Text(
                        name.substringBefore(' '),
                        style = typography.labelMedium,
                        maxLines = nameLines,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

private val FACE = 52.dp

/** The faces row beside its two lines of text: the heading's padding, a face, the gap under it and the end. */
private val RECENT_CHROME = 16.dp + FACE + 4.dp + 8.dp
private const val RECENT_MAX = 12
