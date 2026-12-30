package com.frederikberg.mailverdict.reader

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.actions.ActionMenuItems
import com.frederikberg.mailverdict.actions.CollectQueueNotices
import com.frederikberg.mailverdict.contract.BodyAppearance
import com.frederikberg.mailverdict.contract.ChatStarterIntent
import com.frederikberg.mailverdict.kit.actions.ActionGroup
import com.frederikberg.mailverdict.kit.actions.QueueNotice
import com.frederikberg.mailverdict.kit.actions.UiAction
import com.frederikberg.mailverdict.kit.calendar.InvitationCard
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.reader.MailScheme
import com.frederikberg.mailverdict.kit.reader.PlainBody
import com.frederikberg.mailverdict.kit.reader.PlainText
import com.frederikberg.mailverdict.kit.reader.ReaderAttachment
import com.frederikberg.mailverdict.kit.reader.ReaderBody
import com.frederikberg.mailverdict.kit.reader.ReaderDocument
import com.frederikberg.mailverdict.kit.reader.ReaderMessage
import com.frederikberg.mailverdict.kit.reader.ReaderPhase
import com.frederikberg.mailverdict.kit.reader.ReaderState
import com.frederikberg.mailverdict.kit.reader.TextFind
import com.frederikberg.mailverdict.ui.OfflineLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

object ReaderTags {
    const val NEW_EVENT = "reader-new-event"
    const val RETRY = "reader-retry"
    const val LIST = "reader-list"
    const val MENU = "reader-menu"
    const val ASK_ASSISTANT = "reader-ask-assistant"
    const val SUMMARISE = "reader-summarise"
    const val DRAFT_REPLY = "reader-draft-reply"
    const val ADD_TO_CALENDAR = "reader-add-to-calendar"
    const val ADD_TO_CONTACTS = "reader-add-to-contacts"
    const val PAGER = "reader-pager"
    const val PREVIOUS = "reader-previous"
    const val NEXT = "reader-next"
    const val LOADING_MORE = "reader-loading-more"
    const val FIND = "reader-find"
    const val FIND_FIELD = "reader-find-field"
    const val FIND_COUNT = "reader-find-count"
    const val FIND_NEXT = "reader-find-next"
    const val FIND_PREVIOUS = "reader-find-previous"
    const val FIND_CLOSE = "reader-find-close"
    const val SCHEME = "reader-scheme"

    const val ARCHIVE = "reader-archive"
    const val DELETE = "reader-delete"
    const val SUBJECT = "reader-subject"
    const val COUNT = "reader-count"

    fun new(id: String) = "reader-new:$id"

    fun message(id: String) = "reader-message:$id"

    fun toggle(id: String) = "reader-toggle:$id"

    fun showImages(id: String) = "reader-show-images:$id"

    fun showAll(id: String) = "reader-show-all:$id"

    fun attachment(id: String) = "reader-attachment:$id"

    fun body(id: String) = "reader-body:$id"

    fun fallback(id: String) = "reader-fallback:$id"

    fun page(id: String) = "reader-page:$id"

    fun answer(
        action: UiAction,
        id: String,
    ) = "reader-answer:${action.name}:$id"

    fun address(
        role: AddressRole,
        id: String,
    ) = "reader-address:${role.name}:$id"

    fun recipients(id: String) = "reader-recipients:$id"
}

/**
 * A conversation, newest message first, under a top bar for the message being read. With [pager] the
 * body is the list's messages one page each, swiped sideways; without it, the one conversation in
 * [state]. Only the opened message starts expanded; every other is a header of one fixed height, so
 * nothing above the message being read changes size while it loads.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    state: ReaderState,
    offline: OfflineNotice?,
    web: MessageWebContext,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggle: (String) -> Unit,
    onShowImages: (String) -> Unit,
    onShowFullBody: (String) -> Unit,
    onOpenAttachment: (ReaderMessage, ReaderAttachment) -> Unit,
    onDismissNotice: () -> Unit,
    actions: ReaderActions = ReaderActions.None,
    tools: ReaderTools = ReaderTools.None,
    extras: PageExtras = PageExtras(),
    pager: (@Composable (Modifier) -> Unit)? = null,
) {
    val snackbar = remember { SnackbarHostState() }
    CollectQueueNotices(actions.notices, snackbar, actions.onUndo, actions.onRetryAction)
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it)
            onDismissNotice()
        }
    }
    Scaffold(
        topBar = {
            val find = tools.find
            Column {
                TopAppBar(
                    title = { if (find != null) FindField(find) },
                    actions = {
                        if (find != null) {
                            FindControls(find)
                        } else {
                            tools.paging?.let { PagingButtons(it) }
                            if (state.phase == ReaderPhase.Loaded) FilingButtons(actions)
                            if (state.phase == ReaderPhase.Loaded &&
                                (actions.groups.isNotEmpty() || tools.hasMenuEntries)
                            ) {
                                ReaderMenu(actions, tools)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                            )
                        }
                    },
                )
                OfflineLine(offline)
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (pager != null) {
                pager(Modifier.fillMaxSize())
            } else {
                ReaderPage(
                    state,
                    web,
                    onRetry,
                    onToggle,
                    onShowImages,
                    onShowFullBody,
                    onOpenAttachment,
                    actions.answers,
                    actions.onAnswer,
                    extras,
                )
            }
        }
    }
}

@Composable
private fun PagingButtons(paging: ReaderPaging) {
    IconButton(onClick = paging.onNewer, enabled = paging.hasNewer, modifier = Modifier.testTag(ReaderTags.PREVIOUS)) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.reader_previous))
    }
    IconButton(onClick = paging.onOlder, enabled = paging.hasOlder, modifier = Modifier.testTag(ReaderTags.NEXT)) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.reader_next))
    }
}

/** Archive and Delete at hand. Where the conversation has several mails each asks first which of the two is meant. */
@Composable
private fun FilingButtons(actions: ReaderActions) {
    val one = actions.groups.filter { it.kind != ActionGroup.Kind.Conversation }

    @Composable
    fun button(
        action: UiAction?,
        whole: UiAction,
        tag: String,
        icon: @Composable (String) -> Unit,
    ) {
        val group = one.firstOrNull { action != null && action in it.actions } ?: return
        val label = group.title(action!!)
        val conversation = actions.groups.firstOrNull { whole in it.actions }
        var open by remember { mutableStateOf(false) }
        Box {
            IconButton(
                onClick = { if (conversation == null) actions.onAction(action) else open = true },
                modifier = Modifier.testTag(tag),
            ) { icon(if (conversation == null) label else action.title) }
            if (conversation != null) {
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    Entry(label, "$tag:one") {
                        open = false
                        actions.onAction(action)
                    }
                    Entry(
                        stringResource(R.string.reader_whole, whole.title, conversation.conversationMails),
                        "$tag:all",
                    ) {
                        open = false
                        actions.onAction(whole)
                    }
                }
            }
        }
    }
    button(UiAction.Archive, UiAction.ArchiveConversation, ReaderTags.ARCHIVE) {
        Icon(painterResource(R.drawable.ic_mail_archive), contentDescription = it)
    }
    val destructive = one.firstOrNull { it.kind == ActionGroup.Kind.Destructive }?.actions?.firstOrNull()
    button(destructive, UiAction.DeleteConversation, ReaderTags.DELETE) {
        Icon(Icons.Default.Delete, contentDescription = it)
    }
}

/** What the bar's own buttons do is not said twice. */
private val IN_THE_BAR =
    setOf(
        UiAction.Archive,
        UiAction.ArchiveConversation,
        UiAction.Delete,
        UiAction.DeleteForever,
        UiAction.DeleteConversation,
    )

/** The shared message actions, then what only the reader offers: find, the assistant and the scheme. */
@Composable
private fun ReaderMenu(
    actions: ReaderActions,
    tools: ReaderTools,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(ReaderTags.MENU)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.maillist_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ActionMenuItems(
                groups = actions.groups,
                skip = IN_THE_BAR,
                onAction = {
                    open = false
                    actions.onAction(it)
                },
            )
            if (tools.hasMenuEntries) HorizontalDivider()
            tools.onFind?.let { onFind ->
                Entry(stringResource(R.string.reader_find), ReaderTags.FIND) {
                    open = false
                    onFind()
                }
            }
            tools.onAssistant?.let { onAssistant ->
                ASSISTANT_STARTERS
                    .filter { it.intent != ChatStarterIntent.AddToContacts || tools.offersContacts }
                    .forEach { starter ->
                        Entry(stringResource(starter.label), starter.tag) {
                            open = false
                            onAssistant(starter.intent)
                        }
                    }
            }
            tools.onNewEvent?.let { start ->
                Entry(stringResource(R.string.calendar_new_event_from_mail), ReaderTags.NEW_EVENT) {
                    open = false
                    start()
                }
            }
            tools.schemeTarget?.let { target ->
                // Named for what choosing it does, as on the web's sun and moon switch.
                val label =
                    if (target ==
                        MailScheme.Dark
                    ) {
                        R.string.reader_show_in_dark
                    } else {
                        R.string.reader_show_original
                    }
                Entry(stringResource(label), ReaderTags.SCHEME) {
                    open = false
                    tools.onToggleScheme()
                }
            }
        }
    }
}

private class AssistantStarter(
    val intent: ChatStarterIntent,
    @StringRes val label: Int,
    val tag: String,
)

/** The assistant's entries of the menu, in the order shown. */
private val ASSISTANT_STARTERS =
    listOf(
        AssistantStarter(ChatStarterIntent.Ask, R.string.reader_ask_assistant, ReaderTags.ASK_ASSISTANT),
        AssistantStarter(ChatStarterIntent.Summarise, R.string.reader_summarise, ReaderTags.SUMMARISE),
        AssistantStarter(ChatStarterIntent.DraftReply, R.string.reader_draft_reply, ReaderTags.DRAFT_REPLY),
        AssistantStarter(ChatStarterIntent.AddToCalendar, R.string.reader_add_to_calendar, ReaderTags.ADD_TO_CALENDAR),
        AssistantStarter(ChatStarterIntent.AddToContacts, R.string.reader_add_to_contacts, ReaderTags.ADD_TO_CONTACTS),
    )

@Composable
private fun Entry(
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick, modifier = Modifier.testTag(tag))
}

@Composable
private fun FindField(find: FindBar) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    TextField(
        value = find.query,
        onValueChange = find.onQuery,
        placeholder = { Text(stringResource(R.string.reader_find_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { find.onStep(1) }),
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag(ReaderTags.FIND_FIELD),
    )
}

@Composable
private fun FindControls(find: FindBar) {
    TextFind.label(find.query, find.index, find.count)?.let {
        Text(
            it,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.testTag(ReaderTags.FIND_COUNT),
        )
    }
    IconButton(onClick = {
        find.onStep(-1)
    }, enabled = find.count > 1, modifier = Modifier.testTag(ReaderTags.FIND_PREVIOUS)) {
        Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.reader_find_previous))
    }
    IconButton(
        onClick = { find.onStep(1) },
        enabled = find.count > 1,
        modifier = Modifier.testTag(ReaderTags.FIND_NEXT),
    ) {
        Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.reader_find_next))
    }
    IconButton(onClick = find.onClose, modifier = Modifier.testTag(ReaderTags.FIND_CLOSE)) {
        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.reader_find_close))
    }
}

/** The page shown while the list's next page loads, beside the last loaded message. */
@Composable
fun LoadingMorePage(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().testTag(ReaderTags.LOADING_MORE),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.reader_loading_more), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One conversation: what a page of the reader shows. */
@Composable
fun ReaderPage(
    state: ReaderState,
    web: MessageWebContext,
    onRetry: () -> Unit,
    onToggle: (String) -> Unit,
    onShowImages: (String) -> Unit,
    onShowFullBody: (String) -> Unit,
    onOpenAttachment: (ReaderMessage, ReaderAttachment) -> Unit,
    answers: (String) -> ActionGroup? = { null },
    onAnswer: (UiAction, String) -> Unit = { _, _ -> },
    extras: PageExtras = PageExtras(),
    modifier: Modifier = Modifier,
) {
    var height by remember { mutableIntStateOf(0) }
    Box(modifier.fillMaxSize().onSizeChanged { height = it.height }) {
        when (val phase = state.phase) {
            ReaderPhase.Loading ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            is ReaderPhase.Failed ->
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(R.string.reader_failed, phase.message),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onRetry, modifier = Modifier.testTag(ReaderTags.RETRY)) {
                        Text(stringResource(R.string.reader_retry))
                    }
                }
            ReaderPhase.Loaded ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag(ReaderTags.LIST)) {
                    Subject(state.subject.ifEmpty { stringResource(R.string.reader_no_subject) })
                    extras.countLine?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier =
                                Modifier
                                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                                    .testTag(ReaderTags.COUNT),
                        )
                    }
                    state.messages.forEach { message ->
                        MessageCard(
                            message = message,
                            expanded = message.id in state.expandedIds,
                            fullBody = message.id in state.fullBodyIds,
                            isNew = message.id in state.newIds || message.isUnread,
                            pageHeight = height,
                            onSeen = { extras.onSeen(message.id) },
                            web = web,
                            onToggle = { onToggle(message.id) },
                            onShowImages = { onShowImages(message.id) },
                            onShowFullBody = { onShowFullBody(message.id) },
                            onOpenAttachment = { onOpenAttachment(message, it) },
                            answers = answers(message.id),
                            onAnswer = { onAnswer(it, message.id) },
                            invitation = extras.invitations[message.id],
                            invitationCallbacks = { extras.invitationCallbacks(message.id) },
                            scheme = extras.schemes[message.id] ?: extras.themeScheme,
                            fallbackNotice =
                                extras.requested == BodyAppearance.Adaptive &&
                                    (message.body as? ReaderBody.Html)?.appearance == BodyAppearance.Plain &&
                                    extras.themeScheme == MailScheme.Dark,
                            find = extras.find.takeIf { message.id == state.openedId },
                            onFindCount = extras.onFindCount,
                            onAddress =
                                extras.onAddress?.let { open ->
                                    { role, written -> open(message, role, written) }
                                },
                        )
                    }
                }
        }
    }
}

private const val SUBJECT_LINES = 4

/** A folded mail's two lines with their margins, each at the size the phone grows it to: larger text grows less. */
private val collapsedHeight: Dp
    @Composable get() = with(LocalDensity.current) { 28.dp + 20.sp.toDp() + 16.sp.toDp() }

/** How long a mail is in front of somebody before it counts as read. */
private const val SEEN_MS = 800L

/** Cut after a few lines, and whole at a tap. */
@Composable
private fun Subject(subject: String) {
    var whole by rememberSaveable(subject) { mutableStateOf(false) }
    var cut by remember(subject) { mutableStateOf(false) }
    val label = stringResource(R.string.reader_subject_whole)
    Text(
        subject,
        style = MaterialTheme.typography.titleLarge,
        maxLines = if (whole) Int.MAX_VALUE else SUBJECT_LINES,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!whole) cut = it.hasVisualOverflow },
        modifier =
            Modifier
                .then(if (cut) Modifier.clickable(onClickLabel = label) { whole = !whole } else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(ReaderTags.SUBJECT),
    )
}

@Composable
private fun MessageCard(
    message: ReaderMessage,
    expanded: Boolean,
    fullBody: Boolean,
    web: MessageWebContext,
    onToggle: () -> Unit,
    onShowImages: () -> Unit,
    onShowFullBody: () -> Unit,
    onOpenAttachment: (ReaderAttachment) -> Unit,
    /** Unread when the conversation was opened. */
    isNew: Boolean = false,
    /** What the page shows at once, for telling whether an unfolded mail is in front of the person. */
    pageHeight: Int = 0,
    onSeen: () -> Unit = {},
    answers: ActionGroup? = null,
    onAnswer: (UiAction) -> Unit = {},
    invitation: InvitationCard? = null,
    invitationCallbacks: () -> InvitationCallbacks = { InvitationCallbacks() },
    scheme: MailScheme = MailScheme.Light,
    /** The body was answered as written although its dark drawing was asked for: a line says why it stays white. */
    fallbackNotice: Boolean = false,
    find: FindQuery? = null,
    onFindCount: (Int) -> Unit = {},
    /** A sender or recipient tapped in the expanded header; null where an address leads nowhere. */
    onAddress: ((AddressRole, String) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    // Only an expanded header names the addresses; a collapsed one is the toggle as a whole.
    val tapAddress = onAddress?.takeIf { expanded }
    // All of the mail, or as much of a long one as fills half the page. A header at the bottom edge is no mail read.
    var inFront by remember(message.id) { mutableStateOf(false) }
    if (expanded) {
        LaunchedEffect(message.id, inFront) {
            if (inFront) {
                delay(SEEN_MS)
                onSeen()
            }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                val shown = it.boundsInRoot().height
                inFront = shown > 0 && shown >= minOf(it.size.height - 1, pageHeight / 2)
            }.testTag(ReaderTags.message(message.id)),
    ) {
        HorizontalDivider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(if (expanded) Modifier else Modifier.height(collapsedHeight))
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag(ReaderTags.toggle(message.id)),
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isNew) {
                        val unread = stringResource(R.string.reader_new)
                        Box(
                            Modifier
                                .padding(end = 8.dp)
                                .size(10.dp)
                                .background(colors.primary, CircleShape)
                                .semantics { contentDescription = unread }
                                .testTag(ReaderTags.new(message.id)),
                        )
                    }
                    if (message.isDraft) {
                        Text(
                            stringResource(R.string.reader_draft) + " · ",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.error,
                        )
                    }
                    Text(
                        message.senderName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isNew) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier
                                .weight(1f)
                                .addressTap(tapAddress, AddressRole.From, message.fromWritten, message.id),
                    )
                    if (!expanded) {
                        Text(
                            message.date,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                if (expanded) {
                    Text(
                        message.senderEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        // Whole, over two lines where it must: a cut address is what a forged sender hides behind.
                        // The same tap as the name's, so the tag stays on the name alone.
                        modifier = Modifier.addressTap(tapAddress, AddressRole.From, message.fromWritten, null),
                    )
                    // On a line of its own: beside a name in large text it would leave the name no room.
                    Text(
                        message.fullDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (message.recipients.isNotEmpty()) {
                        if (tapAddress != null && message.toWritten.isNotEmpty()) {
                            Text(
                                tappableAddresses("to ", message.toWritten) { tapAddress(AddressRole.To, it) },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag(ReaderTags.recipients(message.id)),
                            )
                        } else {
                            Text(
                                message.recipients,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    message.cc?.let {
                        if (tapAddress != null && message.ccWritten.isNotEmpty()) {
                            Text(
                                tappableAddresses(
                                    stringResource(R.string.reader_cc, ""),
                                    message.ccWritten,
                                ) { written -> tapAddress(AddressRole.Cc, written) },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                stringResource(R.string.reader_cc, it),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    Text(
                        message.preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(if (expanded) R.string.reader_collapse else R.string.reader_expand),
            )
        }
        if (expanded) {
            Banners(message)
            invitation?.let { InvitationCardView(it, invitationCallbacks()) }
            message.attachments.forEach { AttachmentRow(it, onClick = { onOpenAttachment(it) }) }
            Body(message, fullBody, web, onShowImages, onShowFullBody, scheme, fallbackNotice, find, onFindCount)
            answers?.let { Answers(it, message.id, onAnswer) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Which header an address was tapped in: the sender's, or a recipient's (To, Cc). */
enum class AddressRole { From, To, Cc }

/** A tap on a header's address, where one leads somewhere. */
private fun Modifier.addressTap(
    onAddress: ((AddressRole, String) -> Unit)?,
    role: AddressRole,
    written: String,
    messageId: String?,
): Modifier =
    if (onAddress == null || written.isEmpty()) {
        this
    } else {
        clickable { onAddress(role, written) }.then(
            if (messageId != null) Modifier.testTag(ReaderTags.address(role, messageId)) else Modifier,
        )
    }

/** "to Lena, Jonas" with each name its own tap target; the names are drawn as the plain line draws them. */
private fun tappableAddresses(
    prefix: String,
    written: List<String>,
    onTap: (String) -> Unit,
): AnnotatedString =
    buildAnnotatedString {
        append(prefix)
        written.forEachIndexed { index, address ->
            if (index > 0) append(", ")
            // Drawn as the plain line draws it, like the sender above: a name, not a web link.
            withLink(LinkAnnotation.Clickable("address-$index", TextLinkStyles(SpanStyle())) { onTap(address) }) {
                append(MailFormat.senderName(address))
            }
        }
    }

/** Reply, Reply all and Forward under a message, or Edit draft under a draft: the same entries as the menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Answers(
    group: ActionGroup,
    messageId: String,
    onAnswer: (UiAction) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        group.actions.forEach { action ->
            OutlinedButton(
                onClick = { onAnswer(action) },
                modifier = Modifier.testTag(ReaderTags.answer(action, messageId)),
            ) {
                Text(action.title, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Banners(message: ReaderMessage) {
    if (message.isDraft) Banner(stringResource(R.string.reader_draft), error = false)
    if (message.isSpam == true) Banner(stringResource(R.string.reader_spam), error = true)
    if (message.isGlacier) {
        Banner(
            message.glacierOrigin?.let { stringResource(R.string.reader_glacier_from, it) }
                ?: stringResource(R.string.reader_glacier),
            error = false,
        )
    }
}

@Composable
private fun Banner(
    text: String,
    error: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (error) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (error) colors.onErrorContainer else colors.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun AttachmentRow(
    attachment: ReaderAttachment,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(ReaderTags.attachment(attachment.id)),
    ) {
        Text("📎 ", style = MaterialTheme.typography.bodyMedium)
        Text(
            attachment.filename,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            // The end of a name says what kind of file it is.
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            " · ${attachment.size}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun Body(
    message: ReaderMessage,
    fullBody: Boolean,
    web: MessageWebContext,
    onShowImages: () -> Unit,
    onShowFullBody: () -> Unit,
    scheme: MailScheme,
    fallbackNotice: Boolean,
    find: FindQuery?,
    onFindCount: (Int) -> Unit,
) {
    when (val body = message.body) {
        is ReaderBody.Html -> {
            if (message.hasBlockedImages) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        stringResource(R.string.reader_images_blocked),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onShowImages, modifier = Modifier.testTag(ReaderTags.showImages(message.id))) {
                        Text(stringResource(R.string.reader_show_images))
                    }
                }
            }
            if (fallbackNotice) {
                Text(
                    stringResource(R.string.reader_original_colours_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp).testTag(ReaderTags.fallback(message.id)),
                )
            }
            val page = remember(body, scheme) { ReaderDocument.page(body, scheme) }
            MessageWebView(
                page,
                remoteImages = message.imagesLoaded,
                context = web,
                find = find,
                onFindCount = onFindCount,
                modifier = Modifier.fillMaxWidth().testTag(ReaderTags.body(message.id)),
            )
        }
        is ReaderBody.Text -> {
            val shown = if (fullBody) remember(body.raw) { PlainText.prepare(body.raw, body.raw.length) } else body.body
            val matches =
                remember(shown.text, find?.query) { find?.let { TextFind.matches(shown.text, it.query) }.orEmpty() }
            LaunchedEffect(find?.query, matches.size) { if (find != null) onFindCount(matches.size) }
            val active = find?.let { matches.getOrNull(Math.floorMod(it.index, matches.size.coerceAtLeast(1))) }
            val reveal = remember { BringIntoViewRequester() }
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            LaunchedEffect(active, layout) {
                val range = active ?: return@LaunchedEffect
                val text = layout ?: return@LaunchedEffect
                if (range.first >= text.layoutInput.text.length) return@LaunchedEffect
                val box = text.getBoundingBox(range.first)
                reveal.bringIntoView(
                    Rect(
                        0f,
                        box.top - box.height * 3,
                        text.size.width.toFloat(),
                        box.bottom + box.height * 3,
                    ),
                )
            }
            SelectionContainer {
                Text(
                    linked(shown, matches, active),
                    style = MaterialTheme.typography.bodyMedium,
                    onTextLayout = { layout = it },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .bringIntoViewRequester(reveal)
                            .testTag(ReaderTags.body(message.id)),
                )
            }
            if (body.body.truncated && !fullBody) {
                Text(
                    stringResource(R.string.reader_truncated),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextButton(
                    onClick = onShowFullBody,
                    modifier = Modifier.padding(horizontal = 8.dp).testTag(ReaderTags.showAll(message.id)),
                ) {
                    Text(stringResource(R.string.reader_show_all))
                }
            }
        }
        ReaderBody.Empty ->
            Text(
                stringResource(R.string.reader_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
    }
}

/** Links and find matches drawn as spans over the same text: both are paint only, so the text measures the same with them. */
@Composable
private fun linked(
    body: PlainBody,
    matches: List<IntRange>,
    active: IntRange?,
): AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    val match = MaterialTheme.colorScheme.tertiaryContainer
    val current = Color(0xFFFFB020)
    return remember(body, color, matches, active) {
        buildAnnotatedString {
            var at = 0
            for (link in body.links) {
                append(body.text.substring(at, link.start))
                withLink(
                    LinkAnnotation.Url(
                        link.url,
                        TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline)),
                    ),
                ) {
                    append(body.text.substring(link.start, link.end))
                }
                at = link.end
            }
            append(body.text.substring(at))
            for (range in matches) {
                addStyle(SpanStyle(background = if (range == active) current else match), range.first, range.last + 1)
            }
        }
    }
}

/** What the reader needs to act on the opened message: the menu's entries, Undo and Retry. */
class ReaderActions(
    val notices: Flow<QueueNotice>,
    val groups: List<ActionGroup>,
    val onAction: (UiAction) -> Unit,
    val onUndo: (List<String>) -> Unit,
    val onRetryAction: (String) -> Unit,
    /** The answering entries under one message of the conversation, by its id. */
    val answers: (String) -> ActionGroup? = { null },
    val onAnswer: (UiAction, String) -> Unit = { _, _ -> },
) {
    companion object {
        val None = ReaderActions(emptyFlow(), emptyList(), {}, {}, {})
    }
}

/** The previous and next message of the list the reader pages through. */
class ReaderPaging(
    val hasNewer: Boolean,
    val hasOlder: Boolean,
    val onNewer: () -> Unit,
    val onOlder: () -> Unit,
)

/** The find bar while it is open. */
class FindBar(
    val query: String,
    val index: Int,
    val count: Int,
    val onQuery: (String) -> Unit,
    /** +1 to the next match, -1 to the previous one. */
    val onStep: (Int) -> Unit,
    val onClose: () -> Unit,
)

/** What the reader offers beyond the shared message actions. */
class ReaderTools(
    val paging: ReaderPaging? = null,
    /** Non-null while the find bar is open. */
    val find: FindBar? = null,
    val onFind: (() -> Unit)? = null,
    /** The scheme the switch shows the opened message in; null when its body has no second drawing. */
    val schemeTarget: MailScheme? = null,
    val onToggleScheme: () -> Unit = {},
    /** Opens a chat about the opened message for the intent chosen; null where the assistant cannot start one. */
    val onAssistant: ((ChatStarterIntent) -> Unit)? = null,
    /** Whether the assistant's Add to Contacts is offered: only where the contacts area is. */
    val offersContacts: Boolean = false,
    /** "New event from this mail": the quick sheet with the subject; null where the calendar area is not. */
    val onNewEvent: (() -> Unit)? = null,
) {
    val hasMenuEntries: Boolean get() =
        onFind != null ||
            schemeTarget != null ||
            onAssistant != null ||
            onNewEvent != null

    companion object {
        val None = ReaderTools()
    }
}

/** The active search in the opened message: [index] counts from the first match and wraps. */
data class FindQuery(
    val query: String,
    val index: Int,
)

/**
 * Per-message additions to a page: invitation cards, the scheme each adaptive body is drawn in (its own
 * choice in [schemes], else [themeScheme]) and the find highlight. [requested] is the form bodies were
 * asked for: an HTML body answered as written although adaptive was asked for says why it stays white.
 */
class PageExtras(
    val invitations: Map<String, InvitationCard> = emptyMap(),
    val invitationCallbacks: (String) -> InvitationCallbacks = { InvitationCallbacks() },
    val schemes: Map<String, MailScheme> = emptyMap(),
    val themeScheme: MailScheme = MailScheme.Light,
    val requested: BodyAppearance = BodyAppearance.Plain,
    /** Applied to the conversation's opened message only. */
    val find: FindQuery? = null,
    val onFindCount: (Int) -> Unit = {},
    /** A sender or recipient tapped in an expanded header; null where addresses lead nowhere. */
    val onAddress: ((ReaderMessage, AddressRole, String) -> Unit)? = null,
    /** How many mails the conversation has, under its subject; null for a single one. */
    val countLine: String? = null,
    /** An unfolded mail was in front of the person, by its id. */
    val onSeen: (String) -> Unit = {},
)
