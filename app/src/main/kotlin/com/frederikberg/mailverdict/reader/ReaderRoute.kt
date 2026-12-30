package com.frederikberg.mailverdict.reader

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.core.content.FileProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.actions.ConfirmDeleteForeverDialog
import com.frederikberg.mailverdict.actions.MovePickerSheet
import com.frederikberg.mailverdict.contacts.contactStore
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.ChatStarterIntent
import com.frederikberg.mailverdict.kit.actions.MessageActionSet
import com.frederikberg.mailverdict.kit.actions.MoveTarget
import com.frederikberg.mailverdict.kit.actions.UiAction
import com.frederikberg.mailverdict.kit.api.getAttachment
import com.frederikberg.mailverdict.kit.api.getEvent
import com.frederikberg.mailverdict.kit.calendar.InvitationCard
import com.frederikberg.mailverdict.kit.calendar.InvitationCardModel
import com.frederikberg.mailverdict.kit.calendar.InvitationStore
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.compose.MailtoLink
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage
import com.frederikberg.mailverdict.kit.contacts.Connections
import com.frederikberg.mailverdict.kit.contacts.ContactAddition
import com.frederikberg.mailverdict.kit.contacts.ContactStore
import com.frederikberg.mailverdict.kit.contacts.NewEventRequest
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.reader.MailScheme
import com.frederikberg.mailverdict.kit.reader.PageDirection
import com.frederikberg.mailverdict.kit.reader.PhoneNumbers
import com.frederikberg.mailverdict.kit.reader.ReaderAttachment
import com.frederikberg.mailverdict.kit.reader.ReaderBody
import com.frederikberg.mailverdict.kit.reader.ReaderListSource
import com.frederikberg.mailverdict.kit.reader.ReaderMessage
import com.frederikberg.mailverdict.kit.reader.ReaderNavigation
import com.frederikberg.mailverdict.kit.reader.ReaderPagingStore
import com.frederikberg.mailverdict.kit.reader.ReaderRemoval
import com.frederikberg.mailverdict.kit.reader.ReaderSlot
import com.frederikberg.mailverdict.kit.reader.ReaderStore
import com.frederikberg.mailverdict.kit.reader.countLine
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.mailArea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId

/**
 * The reader wired to its stores. Opened from a list ([source]: a folder, search results, the spam review
 * queue, an order's mails), it pages sideways through that list's messages, the row above to the left;
 * settling on a page marks it read, and taking the message out of its folder, or out of the list, moves on
 * to the next one. Opened from anywhere else it shows the one conversation.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReaderRoute(
    graph: AppGraph,
    connection: Connection,
    messageId: String,
    folderIds: Set<String>,
    source: ReaderListSource? = null,
    onBack: () -> Unit,
    onCompose: (ComposeIntent) -> Unit = {},
    /** Opens a chat about a message for an intent (ask, summarise, draft a reply, add to the calendar); null where the assistant cannot start one. */
    onAssistant: ((messageId: String, intent: ChatStarterIntent) -> Unit)? = null,
    /** Where a sender, a recipient and an invitation's event lead; with the areas off, nowhere new. */
    connections: Connections = Connections(areasOn = false),
    onOpenPage: (ConnectionPage) -> Unit = {},
    /** "Add to a contact..." for a phone number in a message. */
    onAddToAContact: (ContactAddition) -> Unit = {},
    /** "New event from this mail", where the calendar area is part of the app. */
    onNewEvent: ((NewEventRequest) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val area = remember(connection) { graph.mailArea(connection) }
    val reader = remember(connection) { graph.readerArea(connection, context) }
    val scope = rememberCoroutineScope()

    var currentId by rememberSaveable { mutableStateOf(messageId) }
    val paging = remember(source) { ReaderPagingStore(currentId, source) }
    val pagingState by paging.state.collectAsState()

    fun storeOf(id: String): ReaderStore =
        reader.page(
            id,
            when {
                // Its other mails have rows of their own: what is unread there stays folded, and marked.
                source != null && !source.groupsConversations -> emptySet()
                id == messageId -> folderIds
                else -> source?.folderIds(id) ?: folderIds
            },
        )

    val current = remember(pagingState.currentId) { storeOf(pagingState.currentId) }
    val state by current.state.collectAsState()
    val reachability by connection.reachability.collectAsState()
    val queue by area.actions.state.collectAsState()
    val schemeChoices by reader.schemes.choices.collectAsState()
    val darkensMail by graph.preferences.darkensMail.collectAsState()

    // Each page reads its conversation once per visit to the reader, not again each time it comes back into view.
    val loaded = remember { HashSet<String>() }

    // The list the reader pages through changing under it: a live delete, a move from another device, the list catching up with an action taken here.
    LaunchedEffect(paging, source) {
        val source = source ?: return@LaunchedEffect
        source.changes.collect { if (paging.refresh()) scope.launch { storeOf(paging.currentId).leftItsList() } }
    }
    LaunchedEffect(pagingState.currentId) {
        currentId = pagingState.currentId
        current.settle()
        source?.didOpen(pagingState.currentId)
    }
    LaunchedEffect(pagingState.older, pagingState.newer) { paging.loadMoreIfNeeded() }

    var moving by remember { mutableStateOf<UiAction?>(null) }
    var moveTargets by remember { mutableStateOf<List<MoveTarget>?>(null) }
    var confirmForever by remember { mutableStateOf(false) }
    // A search belongs to the message it was opened over: moving to another page closes it.
    var findOn by rememberSaveable { mutableStateOf<String?>(null) }
    val findOpen = findOn == pagingState.currentId
    var findQuery by rememberSaveable { mutableStateOf("") }
    var findIndex by rememberSaveable { mutableIntStateOf(0) }
    var findCount by remember { mutableIntStateOf(0) }
    var invitationDialog by remember { mutableStateOf<InvitationDialog?>(null) }
    var linkMenu by remember { mutableStateOf<LinkMenu?>(null) }

    LaunchedEffect(moving) {
        if (moving == null) return@LaunchedEffect
        moveTargets = null
        moveTargets =
            current
                .accountOf(pagingState.currentId)
                ?.let {
                    runCatching { area.moveTargets(it) }.getOrDefault(emptyList())
                }.orEmpty()
    }

    /** The current message left its folder through an action taken here: on to the next one, or back to the list when none is left. */
    fun leave(
        id: String,
        along: Set<String> = emptySet(),
    ) {
        when (paging.remove(id, along)) {
            ReaderRemoval.Exhausted -> onBack()
            else -> Unit
        }
    }

    fun perform(
        action: UiAction,
        id: String,
        target: MoveTarget? = null,
    ) {
        val store = storeOf(pagingState.currentId)
        val along = if (action.ofConversation) store.takenWith(id) else emptySet()
        if (store.perform(action, id, target?.folderId, target?.name, target?.isGlacier == true)) leave(id, along)
    }

    fun run(
        action: UiAction,
        target: String = pagingState.currentId,
    ) {
        ComposeIntent.answering(action, target)?.let {
            onCompose(it)
            return
        }
        when (action) {
            UiAction.MoveTo, UiAction.MoveConversationTo -> moving = action
            UiAction.DeleteForever -> confirmForever = true
            UiAction.ConfirmVerdict, UiAction.CorrectVerdict ->
                scope.launch {
                    val confirming = action == UiAction.ConfirmVerdict
                    val moved = current.rule(target, confirming) { source?.didRule(target) }
                    // A queue of mails to rule on is done with one that was ruled, wherever the mail stays.
                    if (moved || source != null && target !in source.rowIds) leave(target)
                }
            else -> perform(action, target)
        }
    }

    val web =
        remember(connection, area) {
            MessageWebContext(
                serverUrl = connection.serverUrl,
                loadResource = area.resources::load,
                onNavigate = {
                    when {
                        it is ReaderNavigation.Mailto -> onCompose(ComposeIntent(ComposeIntent.Kind.Mailto(it.url)))
                        it is ReaderNavigation.Phone &&
                            connections.areasOn &&
                            it.url.startsWith("tel:", ignoreCase = true) ->
                            linkMenu = LinkMenu.Phone(it.url)
                        else -> open(context, it)
                    }
                },
            )
        }

    fun openAttachmentOf(
        store: ReaderStore,
        message: ReaderMessage,
        attachment: ReaderAttachment,
    ) {
        scope.launch {
            runCatching { openAttachment(context, graph, connection, message, attachment) }
                .onFailure {
                    store.reportNotice(
                        when (it) {
                            is ActivityNotFoundException -> resources.getString(R.string.reader_no_app_for_attachment)
                            is ApiError -> resources.getString(R.string.reader_attachment_failed, it.userMessage)
                            else -> resources.getString(R.string.reader_attachment_failed, it.message.orEmpty())
                        },
                    )
                }
        }
    }

    /** The answer of an invitation in no calendar yet: into [calendar] with it, once the person saw what is mailed. */
    fun answerFrom(
        card: InvitationStore,
        reply: Reply,
        calendar: CalendarResponse,
    ) {
        val model = card.model.value ?: return
        when {
            model.confirmationFrom(calendar, reply) != null ->
                invitationDialog = InvitationDialog.Confirm(card, reply, calendar)
            model.invitation.organizer != null -> current.reportNotice(InvitationCardModel.NO_IDENTITY)
            else ->
                scope.launch { card.addAndRespond(calendar.id, reply, sendReply = false)?.let(current::reportNotice) }
        }
    }

    fun invitationCallbacks(
        store: ReaderStore,
        id: String,
    ): InvitationCallbacks {
        val card = store.invitations.value[id] ?: return InvitationCallbacks()

        fun request(block: suspend InvitationStore.() -> String?) {
            scope.launch { card.block()?.let(store::reportNotice) }
        }
        return InvitationCallbacks(
            onAnswer = { reply ->
                val model = card.model.value
                if (model?.answersOnAdding == true) {
                    val calendar = model.answeringCalendars.singleOrNull()
                    if (calendar == null) {
                        invitationDialog = InvitationDialog.Pick(card, reply)
                    } else {
                        answerFrom(card, reply, calendar)
                    }
                } else if (model?.confirmation(reply) != null) {
                    invitationDialog = InvitationDialog.Confirm(card, reply)
                } else {
                    request { respond(reply, sendReply = false) }
                }
            },
            onAdd = {
                val calendars =
                    card.model.value
                        ?.writableCalendars
                        .orEmpty()
                if (calendars.size ==
                    1
                ) {
                    request { add(calendars.single().id) }
                } else {
                    invitationDialog = InvitationDialog.Pick(card)
                }
            },
            onDetails = {
                val page =
                    card.model.value
                        ?.invitation
                        ?.objectId
                        ?.let { connections.event(it) }
                if (page != null) onOpenPage(page) else invitationDialog = InvitationDialog.Details(card)
            },
            onNote = { invitationDialog = InvitationDialog.Note(card) },
            onRetry = { request { retry() } },
            onSendAgain = { request { sendAgain() } },
            onConfirmChange = { request { confirmChange() } },
        )
    }

    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val themeScheme = MailScheme.forTheme(dark, darkensMail)
    val opened = state.messages.firstOrNull { it.id == state.openedId }
    // Only an adaptive body has a second drawing to switch to; any other is shown as written.
    val schemeShown =
        (opened?.body as? ReaderBody.Html)?.takeIf { it.isAdaptive }?.let { schemeChoices[opened.id] ?: themeScheme }

    @Composable
    fun Page(
        id: String,
        modifier: Modifier,
    ) {
        val store = remember(id) { storeOf(id) }
        val pageState by store.state.collectAsState()
        val cards by store.invitations.collectAsState()
        val models = cards.mapValues { (_, card) -> card.model.collectAsState().value }
        LaunchedEffect(store) { if (loaded.add(id)) store.load() }
        val isCurrent = id == pagingState.currentId
        ReaderPage(
            state = pageState,
            web = web,
            onRetry = { scope.launch { store.load() } },
            onToggle = store::toggleExpanded,
            onShowImages = { message -> scope.launch { store.loadImages(message) } },
            onShowFullBody = store::showFullBody,
            onOpenAttachment = { message, attachment -> openAttachmentOf(store, message, attachment) },
            answers = { message -> store.actionContext(message)?.let(MessageActionSet::compose) },
            onAnswer = { action, message -> run(action, message) },
            extras =
                PageExtras(
                    invitations =
                        models
                            .mapNotNull { (key, model) ->
                                model?.let {
                                    key to
                                        InvitationCard.from(
                                            it,
                                            ZoneId.systemDefault(),
                                            DateFormat.is24HourFormat(context),
                                        )
                                }
                            }.toMap(),
                    invitationCallbacks = { message -> invitationCallbacks(store, message) },
                    schemes = schemeChoices,
                    themeScheme = themeScheme,
                    requested = reader.appearance,
                    countLine = pageState.countLine(folderIds),
                    onSeen = store::wasOnScreen,
                    find = if (isCurrent && findOpen) FindQuery(findQuery, findIndex) else null,
                    onFindCount = { findCount = it },
                    onAddress =
                        if (connections.areasOn) {
                            { message, role, written -> linkMenu = LinkMenu.Address(message, role, written) }
                        } else {
                            null
                        },
                ),
            modifier = modifier.testTag(ReaderTags.page(id)),
        )
    }

    val pages = pagingState.pages
    val pagerState =
        rememberPagerState(initialPage = pages.indexOf(ReaderSlot.Message(pagingState.currentId))) { pages.size }

    // Settling on a side page makes it the current one; the pages are then rebuilt around it, keyed, so the pager stays where it is.
    LaunchedEffect(pagerState, paging) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { settled ->
            val now = paging.state.value
            when (val slot = now.pages.getOrNull(settled)) {
                is ReaderSlot.Message ->
                    if (slot.id != now.currentId) {
                        paging.move(if (slot.id == now.olderId) PageDirection.Older else PageDirection.Newer)
                    }
                ReaderSlot.LoadingMore -> paging.loadMoreIfNeeded()
                null -> Unit
            }
        }
    }
    // A move that did not come from a swipe (the arrows, an archive moving on) brings the pager to the current page.
    LaunchedEffect(pagingState.currentId, pages.size) {
        val index = pages.indexOf(ReaderSlot.Message(pagingState.currentId))
        if (index >= 0 &&
            index != pagerState.currentPage &&
            !pagerState.isScrollInProgress
        ) {
            pagerState.scrollToPage(index)
        }
    }

    // A number in a plain-text body is a link like any other; with the areas on it offers the person's book too.
    val systemUris = LocalUriHandler.current
    val uris =
        remember(systemUris, connections.areasOn) {
            if (!connections.areasOn) {
                systemUris
            } else {
                object : UriHandler {
                    override fun openUri(uri: String) {
                        if (uri.startsWith("tel:", ignoreCase = true)) {
                            linkMenu = LinkMenu.Phone(uri)
                        } else {
                            systemUris.openUri(uri)
                        }
                    }
                }
            }
        }
    CompositionLocalProvider(LocalUriHandler provides uris) {
        ReaderScreen(
            state = state,
            offline = OfflineNotice.make(reachability, state.savedCopyAtMs),
            web = web,
            onBack = onBack,
            onRetry = { scope.launch { current.load() } },
            onToggle = current::toggleExpanded,
            onShowImages = { scope.launch { current.loadImages(it) } },
            onShowFullBody = current::showFullBody,
            onOpenAttachment = { message, attachment -> openAttachmentOf(current, message, attachment) },
            onDismissNotice = current::dismissNotice,
            actions =
                ReaderActions(
                    notices = area.actions.notices,
                    // Reading the state of the queue is what makes the menu follow an action just taken (Mark as unread turning into Mark as read).
                    groups =
                        queue.let {
                            current
                                .actionContext(
                                    pagingState.currentId,
                                )?.let(MessageActionSet::forMessage)
                                .orEmpty()
                        },
                    onAction = { run(it) },
                    onUndo = area.actions::undo,
                    onRetryAction = { area.actions.retry(listOf(it)) },
                ),
            tools =
                ReaderTools(
                    paging =
                        source?.let {
                            ReaderPaging(
                                hasNewer = pagingState.newerId != null,
                                hasOlder = pagingState.olderId != null,
                                onNewer = { paging.move(PageDirection.Newer) },
                                onOlder = { paging.move(PageDirection.Older) },
                            )
                        },
                    find =
                        if (findOpen) {
                            FindBar(
                                query = findQuery,
                                index = if (findCount > 0) Math.floorMod(findIndex, findCount) else 0,
                                count = findCount,
                                onQuery = {
                                    findQuery = it
                                    findIndex = 0
                                },
                                onStep = { findIndex += it },
                                onClose = {
                                    findOn = null
                                    findQuery = ""
                                    findIndex = 0
                                    findCount = 0
                                },
                            )
                        } else {
                            null
                        },
                    onFind = {
                        if (opened != null && opened.id !in state.expandedIds) current.toggleExpanded(opened.id)
                        findOn = pagingState.currentId
                        findQuery = ""
                        findIndex = 0
                        findCount = 0
                    },
                    onAssistant = onAssistant?.let { start -> { intent -> start(pagingState.currentId, intent) } },
                    offersContacts = connections.areasOn,
                    onNewEvent =
                        onNewEvent?.takeIf { connections.areasOn }?.let { start ->
                            { start(NewEventRequest.from(state.subject, pagingState.currentId)) }
                        },
                    schemeTarget = schemeShown?.other,
                    onToggleScheme = {
                        if (opened != null &&
                            schemeShown != null
                        ) {
                            reader.schemes.toggle(opened.id, schemeShown, themeScheme)
                        }
                    },
                ),
            pager = { modifier ->
                HorizontalPager(
                    state = pagerState,
                    key = { index -> pages.getOrNull(index)?.key() ?: index },
                    // A page is a whole conversation: it is laid out before the reader swipes onto it, never while they do.
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !findOpen,
                    modifier = modifier.fillMaxSize().testTag(ReaderTags.PAGER),
                ) { index ->
                    when (val slot = pages.getOrNull(index)) {
                        is ReaderSlot.Message -> Page(slot.id, Modifier.fillMaxSize())
                        else -> LoadingMorePage()
                    }
                }
            },
        )
    }

    moving?.let { action ->
        val id = pagingState.currentId
        val account = current.accountOf(id)
        MovePickerSheet(
            targets = moveTargets,
            excludingFolderIds = setOfNotNull(current.folderOf(id)),
            recentIds = account?.let(area.recentMoves::recentIds).orEmpty(),
            onPick = { target ->
                area.recentMoves.record(target.accountId, target.folderId)
                moving = null
                perform(action, id, target)
            },
            count =
                if (action.ofConversation) {
                    current.actionContext(id)?.conversationMails ?: 1
                } else {
                    1
                },
            onDismiss = { moving = null },
        )
    }
    if (confirmForever) {
        ConfirmDeleteForeverDialog(
            count = 1,
            onConfirm = {
                confirmForever = false
                perform(UiAction.DeleteForever, pagingState.currentId)
            },
            onDismiss = { confirmForever = false },
        )
    }
    linkMenu?.let { menu ->
        LinkMenuSheet(
            menu,
            state.messages,
            remember(connection) { graph.contactStore(connection) },
            connections,
            onOpenPage,
            onAddToAContact,
            onCompose,
            onDismiss = { linkMenu = null },
        )
    }
    InvitationDialogs(
        dialog = invitationDialog,
        onClose = { invitationDialog = null },
        onFailure = current::reportNotice,
        onPicked = { card, reply, calendar -> answerFrom(card, reply, calendar) },
        loadEvent = { objectId -> runCatching { connection.api.getEvent(objectId) } },
    )
}

/** What a tapped address or phone number opened. */
private sealed interface LinkMenu {
    class Address(
        val message: ReaderMessage,
        val role: AddressRole,
        val written: String,
    ) : LinkMenu

    /** A number's `tel:` link as tapped: the plain text's, or the one the page's link carries. */
    class Phone(
        val url: String,
    ) : LinkMenu
}

@Composable
private fun LinkMenuSheet(
    menu: LinkMenu,
    messages: List<ReaderMessage>,
    contacts: ContactStore,
    connections: Connections,
    onOpenPage: (ConnectionPage) -> Unit,
    onAddToAContact: (ContactAddition) -> Unit,
    onCompose: (ComposeIntent) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val copied = stringResource(R.string.connection_copied)

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        // From Android 13 the system confirms a copy itself; a second line would say it twice.
        if (Build.VERSION.SDK_INT <
            Build.VERSION_CODES.TIRAMISU
        ) {
            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
        }
    }
    when (menu) {
        is LinkMenu.Address -> {
            val email = MailFormat.email(menu.written).trim()
            val lines =
                buildList {
                    connections.person(menu.written)?.let { link ->
                        add(
                            LinkMenuLine(
                                link.title,
                                ReaderLinkMenuTags.SHOW_PERSON,
                                LinkMenuIcons.person,
                                leads = true,
                            ) {
                                onOpenPage(link.page)
                            },
                        )
                    }
                    add(
                        LinkMenuLine(
                            stringResource(R.string.connection_new_message_to, email),
                            ReaderLinkMenuTags.NEW_MESSAGE,
                            LinkMenuIcons.mail,
                        ) {
                            onCompose(
                                ComposeIntent(ComposeIntent.Kind.Mailto(MailtoLink(to = listOf(email)).toUrl())),
                            )
                        },
                    )
                    add(
                        LinkMenuLine(
                            stringResource(R.string.connection_copy_address),
                            ReaderLinkMenuTags.COPY,
                            LinkMenuIcons.copy,
                        ) {
                            copy(email)
                        },
                    )
                    if (menu.role != AddressRole.From) {
                        add(
                            LinkMenuLine(
                                stringResource(R.string.connection_copy_all),
                                ReaderLinkMenuTags.COPY_ALL,
                                LinkMenuIcons.copy,
                            ) {
                                copy((menu.message.toWritten + menu.message.ccWritten).joinToString(", "))
                            },
                        )
                    }
                }
            ReaderLinkMenu(email, lines, onDismiss)
        }
        is LinkMenu.Phone -> {
            // The number as the mail writes it ("+49 241 123456"), which the menu shows and a contact keeps; the
            // link itself carries only its digits.
            val written =
                remember(menu.url, messages) {
                    messages.firstNotNullOfOrNull { PhoneNumbers.writtenIn(it.body, menu.url) }
                        ?: PhoneNumbers.number(menu.url)
                }
            LaunchedEffect(contacts) { contacts.start() }
            val book by contacts.state.collectAsState()
            // A contact's number names them and leads to their page; any other can be added to someone.
            val owner = remember(book.book, written) { book.book.ownerOfPhone(written) }
            val number = menu.url.substringAfter(':')
            // Call first and the person last, where the address menu puts the person first: a number is mostly
            // tapped to call it, an address to see who it is. Both orders are meant.
            ReaderLinkMenu(
                written,
                listOfNotNull(
                    LinkMenuLine(
                        stringResource(R.string.connection_call),
                        ReaderLinkMenuTags.CALL,
                        LinkMenuIcons.call,
                    ) {
                        open(context, ReaderNavigation.Phone("tel:$number"))
                    },
                    LinkMenuLine(
                        stringResource(R.string.connection_message),
                        ReaderLinkMenuTags.MESSAGE,
                        LinkMenuIcons.message,
                    ) {
                        open(context, ReaderNavigation.Phone("sms:$number"))
                    },
                    owner
                        ?.let { connections.contact(it.contactId) }
                        ?.let { page ->
                            LinkMenuLine(
                                stringResource(R.string.connection_show, owner.name),
                                ReaderLinkMenuTags.SHOW_PERSON,
                                LinkMenuIcons.person,
                                leads = true,
                            ) { onOpenPage(page) }
                        }
                        ?: LinkMenuLine(
                            stringResource(R.string.connection_add_to_a_contact),
                            ReaderLinkMenuTags.ADD_TO_A_CONTACT,
                            LinkMenuIcons.add,
                        ) { onAddToAContact(ContactAddition.Phone(written)) },
                ),
                onDismiss,
                subtitle = owner?.line,
            )
        }
    }
}

/** The sheet or dialog an invitation card opened. */
private sealed interface InvitationDialog {
    val card: InvitationStore

    class Confirm(
        override val card: InvitationStore,
        val reply: Reply,
        /** Where the event goes with the answer; null for one that is in a calendar already. */
        val calendar: CalendarResponse? = null,
    ) : InvitationDialog

    class Pick(
        override val card: InvitationStore,
        /** The answer to give from the calendar picked; null to add the event alone. */
        val reply: Reply? = null,
    ) : InvitationDialog

    class Note(
        override val card: InvitationStore,
    ) : InvitationDialog

    class Details(
        override val card: InvitationStore,
    ) : InvitationDialog
}

@Composable
private fun InvitationDialogs(
    dialog: InvitationDialog?,
    onClose: () -> Unit,
    onFailure: (String) -> Unit,
    onPicked: (InvitationStore, Reply, CalendarResponse) -> Unit,
    loadEvent: suspend (String) -> Result<com.frederikberg.mailverdict.contract.EventInstanceOut>,
) {
    val scope = rememberCoroutineScope()
    val model =
        dialog
            ?.card
            ?.model
            ?.collectAsState()
            ?.value ?: return

    fun request(block: suspend () -> String?) {
        scope.launch { block()?.let(onFailure) }
    }
    when (dialog) {
        is InvitationDialog.Confirm ->
            ReplyConfirmationSheet(
                initialNote = model.comment,
                confirmation = { note ->
                    val calendar = dialog.calendar
                    if (calendar == null) {
                        model.confirmation(dialog.reply, note)
                    } else {
                        model.confirmationFrom(calendar, dialog.reply, note)
                    }
                },
                onAnswer = { note, sendReply ->
                    onClose()
                    dialog.card.setComment(note)
                    val calendar = dialog.calendar
                    request {
                        if (calendar == null) {
                            dialog.card.respond(dialog.reply, sendReply)
                        } else {
                            dialog.card.addAndRespond(calendar.id, dialog.reply, sendReply)
                        }
                    }
                },
                onDismiss = { note ->
                    dialog.card.setComment(note)
                    onClose()
                },
            )
        is InvitationDialog.Pick ->
            CalendarPickerDialog(
                calendars = if (dialog.reply == null) model.writableCalendars else model.answeringCalendars,
                onPick = {
                    onClose()
                    val reply = dialog.reply
                    if (reply == null) request { dialog.card.add(it.id) } else onPicked(dialog.card, reply, it)
                },
                alwaysUseFor =
                    model.invitation.organizer
                        ?.email
                        .takeIf { !model.isForwarded },
                alwaysUse = model.alwaysUseCalendar,
                onToggleAlwaysUse = dialog.card::toggleAlwaysUse,
                onDismiss = onClose,
            )
        is InvitationDialog.Note ->
            InvitationNoteDialog(
                initial = model.comment,
                onSave = {
                    dialog.card.setComment(it)
                    onClose()
                },
                onDismiss = onClose,
            )
        is InvitationDialog.Details -> {
            val objectId = model.invitation.objectId ?: return
            EventDetailsSheet(load = { loadEvent(objectId) }, calendars = model.calendars, onDismiss = onClose)
        }
    }
}

private fun ReaderSlot.key(): String =
    when (this) {
        is ReaderSlot.Message -> id
        ReaderSlot.LoadingMore -> "loading-more"
    }

/** A link tapped in a message leaves the app; the page itself never navigates. */
private fun open(
    context: Context,
    navigation: ReaderNavigation,
) {
    val intent =
        when (navigation) {
            is ReaderNavigation.Web -> Intent(Intent.ACTION_VIEW, Uri.parse(navigation.url))
            is ReaderNavigation.Mailto -> Intent(Intent.ACTION_SENDTO, Uri.parse(navigation.url))
            // The dialer and the messaging app both open with the number filled in and wait for the person to send or call.
            is ReaderNavigation.Phone ->
                if (navigation.url.startsWith("sms", ignoreCase = true)) {
                    Intent(Intent.ACTION_SENDTO, Uri.parse(navigation.url))
                } else {
                    Intent(Intent.ACTION_DIAL, Uri.parse(navigation.url))
                }
            is ReaderNavigation.Anchor, ReaderNavigation.Ignore -> return
        }
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No app handles this kind of link; nothing to do.
    }
}

/** Downloads the attachment through the authenticated client into the cache and hands it to whichever app opens that type. */
private suspend fun openAttachment(
    context: Context,
    graph: AppGraph,
    connection: Connection,
    message: ReaderMessage,
    attachment: ReaderAttachment,
) {
    val raw = connection.api.getAttachment(message.id, attachment.id)
    val file =
        withContext(Dispatchers.IO) {
            File(
                graph.mailCacheRoot,
                "attachments/${message.id}-${attachment.id}/${safeFileName(attachment.filename)}",
            ).also {
                it.parentFile?.mkdirs()
                it.writeBytes(raw.data)
            }
        }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, attachment.contentType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun safeFileName(name: String): String =
    name
        .replace(
            Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"),
            "_",
        ).take(120)
        .ifBlank {
            "attachment"
        }
