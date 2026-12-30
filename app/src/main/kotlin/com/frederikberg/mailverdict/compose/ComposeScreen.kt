package com.frederikberg.mailverdict.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.contract.ContactSource
import com.frederikberg.mailverdict.kit.compose.ComposeAttachment
import com.frederikberg.mailverdict.kit.compose.ComposeDocument
import com.frederikberg.mailverdict.kit.compose.ComposeImageRef
import com.frederikberg.mailverdict.kit.compose.ComposeInlineImage
import com.frederikberg.mailverdict.kit.compose.ComposeOrigin
import com.frederikberg.mailverdict.kit.compose.ComposerPhase
import com.frederikberg.mailverdict.kit.compose.ComposerState
import com.frederikberg.mailverdict.kit.compose.ComposerStore
import com.frederikberg.mailverdict.kit.compose.KeptNotice
import com.frederikberg.mailverdict.kit.compose.RecipientField
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage
import com.frederikberg.mailverdict.kit.contacts.Connections
import com.frederikberg.mailverdict.kit.format.MailFormat
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.time.Instant

object ComposeTags {
    const val SEND_AGAIN = "compose-send-again"
    const val CLOSE = "compose-close"
    const val SEND = "compose-send"
    const val ATTACH = "compose-attach"
    const val MENU = "compose-menu"
    const val SAVE_DRAFT = "compose-save-draft"
    const val REMOVE_QUOTE = "compose-remove-quote"
    const val DISCARD = "compose-discard"
    const val FROM = "compose-from"
    const val CC_BCC = "compose-cc-bcc"
    const val SUBJECT = "compose-subject"
    const val BODY = "compose-body"
    const val QUOTE_TOGGLE = "compose-quote-toggle"
    const val SENDING = "compose-sending"
    const val KEPT = "compose-kept"
    const val GO_ON = "compose-go-on"
    const val START_ANEW = "compose-start-anew"
    const val KEEP_ON_PHONE = "compose-keep-on-phone"
    const val RETRY = "compose-retry"
    const val ERROR = "compose-error"
    const val CHIP_SHOW_PERSON = "compose-chip-show-person"
    const val CHIP_COPY = "compose-chip-copy"
    const val CHIP_CUT = "compose-chip-cut"
    const val CHIP_EDIT = "compose-chip-edit"
    const val CHIP_REMOVE = "compose-chip-remove"

    fun chipMove(target: RecipientField) = "compose-chip-move:${target.name}"

    fun field(field: RecipientField) = "compose-field:${field.name}"

    fun chip(
        field: RecipientField,
        address: String,
    ) = "compose-chip:${field.name}:$address"

    fun suggestion(email: String) = "compose-suggestion:$email"

    fun from(key: String) = "compose-from:$key"

    fun attachment(id: String) = "compose-attachment:$id"
}

/**
 * What the screen writes and reads back. The text fields stay authoritative while focused: every
 * change is written out at once, and the stored text is read in only when a revision says the store
 * replaced it.
 */
interface ComposeEditing {
    fun subject(): String

    fun document(): ComposeDocument

    fun inlineImage(contentId: String): ComposeInlineImage?

    fun addInlineImage(
        data: ByteArray,
        filename: String,
        contentType: String?,
    ): ComposeImageRef

    fun registerInlineImages(images: List<ComposeInlineImage>)

    fun recipientText(field: RecipientField): String

    fun onSubject(value: String)

    fun onDocument(document: ComposeDocument)

    fun onRecipientText(
        field: RecipientField,
        text: String,
    )

    fun onCommit(field: RecipientField)

    fun onPick(
        field: RecipientField,
        address: String,
        name: String,
    )

    fun onRemove(
        field: RecipientField,
        address: String,
    )

    fun onMove(
        from: RecipientField,
        to: RecipientField,
        address: String,
    )

    fun onEdit(
        field: RecipientField,
        address: String,
    )

    fun onShowCcBcc()

    fun onSelectFrom(key: String)

    fun onRemoveAttachment(id: String)

    fun onRemoveQuote()

    /** Goes on with the mail on offer. */
    fun onGoOnWithKept()

    fun onDismissKept()

    /** Leaves the text that came back on the phone and begins afresh. */
    fun onStartAnew()
}

/** The composer: From, recipients, subject, the body, the quoted original and the files, with Send and the rest of what a message can do. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposeScreen(
    state: ComposerState,
    editing: ComposeEditing,
    suggestions: List<ContactSearchHitOut>,
    focusRecipients: Boolean,
    onFocusRecipientField: (RecipientField?) -> Unit,
    onSend: () -> Unit,
    onSaveDraft: () -> Unit,
    onAttach: () -> Unit,
    onDiscard: () -> Unit,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    /** Where a recipient's Show contact leads; with the areas off a chip's menu is as it always was. */
    connections: Connections = Connections(areasOn = false),
    onOpenPage: (ConnectionPage) -> Unit = {},
) {
    val personOf: (String) -> ShowPerson? = { address ->
        connections.person(address)?.let { link -> ShowPerson(link.title) { onOpenPage(link.page) } }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag(ComposeTags.CLOSE)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.compose_close))
                    }
                },
                actions = {
                    if (state.phase == ComposerPhase.Editing) {
                        IconButton(onClick = onAttach, modifier = Modifier.testTag(ComposeTags.ATTACH)) {
                            Text("📎", style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = onSend, modifier = Modifier.testTag(ComposeTags.SEND)) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.compose_send),
                            )
                        }
                        Overflow(state, editing, onSaveDraft, onDiscard)
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            when (val phase = state.phase) {
                ComposerPhase.Loading ->
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.compose_loading), modifier = Modifier.padding(top = 12.dp))
                    }
                is ComposerPhase.LoadFailed ->
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(R.string.compose_load_failed, phase.message),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onRetry, modifier = Modifier.testTag(ComposeTags.RETRY)) {
                            Text(stringResource(R.string.compose_retry))
                        }
                    }
                ComposerPhase.Editing, ComposerPhase.Sending, ComposerPhase.Saving -> {
                    Form(state, editing, suggestions, focusRecipients, onFocusRecipientField, personOf)
                    when (phase) {
                        ComposerPhase.Sending -> OnItsWay(R.string.compose_sending)
                        ComposerPhase.Saving -> OnItsWay(R.string.compose_saving)
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun Overflow(
    state: ComposerState,
    editing: ComposeEditing,
    onSaveDraft: () -> Unit,
    onDiscard: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(ComposeTags.MENU)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.maillist_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.compose_save_draft)) },
                onClick = {
                    open = false
                    onSaveDraft()
                },
                modifier = Modifier.testTag(ComposeTags.SAVE_DRAFT),
            )
            if (state.quote != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.compose_remove_quote)) },
                    onClick = {
                        open = false
                        editing.onRemoveQuote()
                    },
                    modifier = Modifier.testTag(ComposeTags.REMOVE_QUOTE),
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.compose_discard), color = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    onDiscard()
                },
                modifier = Modifier.testTag(ComposeTags.DISCARD),
            )
        }
    }
}

@Composable
private fun Form(
    state: ComposerState,
    editing: ComposeEditing,
    suggestions: List<ContactSearchHitOut>,
    focusRecipients: Boolean,
    onFocusRecipientField: (RecipientField?) -> Unit,
    personOf: (String) -> ShowPerson?,
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf<RecipientField?>(null) }
    val body = remember(editing) { ComposeBodyEditor(editing) }
    var panelOpen by remember { mutableStateOf(false) }
    var editingLink by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(body.focused) { if (!body.focused) panelOpen = false }
    val fields = if (state.showsCcBcc) RecipientField.entries else listOf(RecipientField.To)
    val recipientFocus = remember { RecipientField.entries.associateWith { FocusRequester() } }
    val subjectFocus = remember { FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (state.unrestoredAttachments.isNotEmpty()) {
                Notice(
                    stringResource(R.string.compose_unrestored, state.unrestoredAttachments.joinToString(", ")),
                    error = true,
                )
            }
            state.kept?.let { KeptBanner(it, editing) }
            if (state.showsFromPicker) FromRow(state, editing)
            fields.forEach { field ->
                RecipientRow(
                    field = field,
                    state = state,
                    editing = editing,
                    personOf = personOf,
                    requestFocus = focusRecipients && field == RecipientField.To,
                    focus = recipientFocus.getValue(field),
                    onNext = {
                        val next = fields.getOrNull(fields.indexOf(field) + 1)
                        (next?.let(recipientFocus::getValue) ?: subjectFocus).requestFocus()
                    },
                    onFocus = { has ->
                        if (has) {
                            focused = field
                            onFocusRecipientField(field)
                        } else if (focused == field) {
                            focused = null
                            onFocusRecipientField(null)
                            editing.onCommit(field)
                        }
                    },
                    trailing = {
                        if (field == RecipientField.To && !state.showsCcBcc) {
                            TextButton(
                                onClick = editing::onShowCcBcc,
                                modifier = Modifier.testTag(ComposeTags.CC_BCC),
                            ) {
                                Text(stringResource(R.string.compose_cc_bcc))
                            }
                        }
                    },
                )
                state.recipientNotes[field]?.let { Notice(it, error = true) }
                if (field == focused &&
                    suggestions.isNotEmpty()
                ) {
                    Suggestions(suggestions) { editing.onPick(field, it.email, it.name) }
                }
                if (field == RecipientField.To) state.sendHint?.let { Notice(it, error = true) }
                HorizontalDivider()
            }
            if (state.mayHaveArrived && state.submitError != ComposerStore.MAY_HAVE_ARRIVED) {
                Notice(ComposerStore.MAY_HAVE_ARRIVED, error = true)
            }
            if (state.earlierSent) Notice(ComposerStore.EARLIER_SENT, error = false)
            SubjectRow(state, editing, subjectFocus, onNext = { body.showKeyboard(true) })
            HorizontalDivider()
            BodyField(state, editing, body, focus = !focusRecipients)
            state.quote?.let { quote -> QuoteCard(quote.attribution, state.quotePreview) }
            if (state.owesQuote) Notice(stringResource(R.string.compose_owed_quote), error = false)
            if (state.attachments.isNotEmpty()) Attachments(state.attachments, editing)
            Spacer(Modifier.height(24.dp))
        }
        // Outside the scroll and above the format bar, so it is read whatever part of the mail is on screen.
        state.submitError?.let {
            Surface(color = colors.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                    it,
                    color = colors.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag(ComposeTags.ERROR),
                )
            }
        }
        if (body.focused || panelOpen) {
            ComposeFormatBar(
                panelOpen = panelOpen,
                onTogglePanel = {
                    panelOpen = !panelOpen
                    body.showKeyboard(!panelOpen)
                },
                onLink = { editingLink = body.currentLink().orEmpty() },
                onHideKeyboard = {
                    panelOpen = false
                    body.dismiss()
                },
            )
        }
        if (panelOpen) ComposeFormatPanel(body.formatState, body::apply)
    }
    editingLink?.let { current ->
        ComposeLinkDialog(
            current = current.ifEmpty { null },
            onDone = {
                editingLink = null
                body.setLink(it)
            },
            onDismiss = { editingLink = null },
        )
    }
}

@Composable
private fun Notice(
    text: String,
    error: Boolean,
) {
    Text(
        text,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** What became of a mail begun earlier: it is on screen again, or on offer beside this one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeptBanner(
    kept: KeptNotice,
    editing: ComposeEditing,
) {
    val from = MailFormat.listDate(Instant.ofEpochMilli(kept.savedAtMs).toString())
    val noun =
        stringResource(
            when (kept.origin.kind) {
                ComposeOrigin.Kind.New -> R.string.compose_kept_message
                ComposeOrigin.Kind.Reply, ComposeOrigin.Kind.ReplyAll -> R.string.compose_kept_reply
                ComposeOrigin.Kind.Forward -> R.string.compose_kept_forward
                ComposeOrigin.Kind.Draft -> R.string.compose_kept_draft
            },
        )
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(ComposeTags.KEPT),
    ) {
        Column(Modifier.padding(start = 12.dp, top = 8.dp)) {
            val text = if (kept is KeptNotice.Back) R.string.compose_kept_back else R.string.compose_kept_offered
            Text(stringResource(text, noun, from), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                if (kept is KeptNotice.Back) {
                    TextButton(onClick = editing::onStartAnew, modifier = Modifier.testTag(ComposeTags.START_ANEW)) {
                        val anew =
                            if (kept.origin.kind == ComposeOrigin.Kind.Draft) {
                                R.string.compose_kept_saved_draft
                            } else {
                                R.string.compose_kept_anew
                            }
                        Text(stringResource(anew))
                    }
                    TextButton(onClick = editing::onDismissKept) { Text(stringResource(R.string.compose_ok)) }
                } else {
                    TextButton(onClick = editing::onDismissKept) { Text(stringResource(R.string.compose_kept_not_now)) }
                    TextButton(onClick = editing::onGoOnWithKept, modifier = Modifier.testTag(ComposeTags.GO_ON)) {
                        Text(stringResource(R.string.compose_kept_go_on))
                    }
                }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.width(labelWidth),
    )
}

@Composable
private fun FromRow(
    state: ComposerState,
    editing: ComposeEditing,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Label(stringResource(R.string.compose_from))
        Box(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { open = true }
                        .padding(
                            vertical = 10.dp,
                        ).testTag(ComposeTags.FROM),
            ) {
                Text(
                    state.selectedFrom?.label.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                state.fromOptions.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            open = false
                            editing.onSelectFrom(option.key)
                        },
                        modifier = Modifier.testTag(ComposeTags.from(option.key)),
                    )
                }
            }
        }
    }
    HorizontalDivider()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipientRow(
    field: RecipientField,
    state: ComposerState,
    editing: ComposeEditing,
    requestFocus: Boolean,
    focus: FocusRequester,
    /** Next pressed with nothing typed that could become a recipient. */
    onNext: () -> Unit,
    onFocus: (Boolean) -> Unit,
    trailing: @Composable () -> Unit,
    personOf: (String) -> ShowPerson?,
) {
    var value by remember(field) { mutableStateOf(TextFieldValue(editing.recipientText(field))) }
    LaunchedEffect(field, state.recipientRevision) {
        val stored = editing.recipientText(field)
        if (value.text != stored) value = TextFieldValue(stored, TextRange(stored.length))
    }
    val keyboard = LocalSoftwareKeyboardController.current
    if (requestFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Box(Modifier.leadsTo(focus, keyboard).padding(vertical = 12.dp)) { Label(field.label) }
        FlowRow(
            modifier = Modifier.weight(1f).leadsTo(focus, keyboard),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            state.recipients(field).forEach { address -> RecipientChip(field, address, editing, personOf(address)) }
            BasicTextField(
                value = value,
                onValueChange = {
                    value = it
                    editing.onRecipientText(field, it.text)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                    ),
                keyboardActions =
                    KeyboardActions(
                        onNext = { if (value.text.isBlank()) onNext() else editing.onCommit(field) },
                    ),
                modifier =
                    Modifier
                        .widthIn(min = 140.dp)
                        .padding(vertical = 12.dp)
                        .focusRequester(focus)
                        .onFocusChanged { onFocus(it.isFocused) }
                        .testTag(ComposeTags.field(field)),
            )
        }
        trailing()
    }
}

/** The empty part of a row and its label belong to the row's field: a tap there starts writing in it. */
@Composable
private fun Modifier.leadsTo(
    focus: FocusRequester,
    keyboard: SoftwareKeyboardController?,
): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
        focus.requestFocus()
        keyboard?.show()
    }

/** A chip's line to the person's page, named as the reader names it: "Show Lena Hofmann". */
private class ShowPerson(
    val title: String,
    val open: () -> Unit,
)

/** A recipient: a long press opens Copy, Cut, Edit, Move to the other fields and Remove, as the web's right-click menu does. */
@Composable
private fun RecipientChip(
    field: RecipientField,
    address: String,
    editing: ComposeEditing,
    /** The menu line to the person's page; null where it leads nowhere. */
    showPerson: ShowPerson?,
) {
    var open by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    Box(Modifier.pointerInput(Unit) { detectLongPress { open = true } }) {
        InputChip(
            selected = false,
            onClick = {},
            // Whole, on as many lines as it needs: the address decides who gets the mail.
            label = { Text(address, modifier = Modifier.padding(vertical = 4.dp)) },
            trailingIcon = {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.compose_remove, address),
                    modifier = Modifier.size(18.dp).clickable { editing.onRemove(field, address) },
                )
            },
            modifier = Modifier.widthIn(max = 280.dp).testTag(ComposeTags.chip(field, address)),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun item(
                tag: String,
                label: String,
                action: () -> Unit,
            ) = DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                    open = false
                    action()
                },
                modifier = Modifier.testTag(tag),
            )
            showPerson?.let { item(ComposeTags.CHIP_SHOW_PERSON, it.title, it.open) }
            item(ComposeTags.CHIP_COPY, stringResource(R.string.compose_chip_copy)) {
                clipboard.setText(AnnotatedString(address))
            }
            item(ComposeTags.CHIP_CUT, stringResource(R.string.compose_chip_cut)) {
                clipboard.setText(AnnotatedString(address))
                editing.onRemove(field, address)
            }
            item(ComposeTags.CHIP_EDIT, stringResource(R.string.compose_chip_edit)) { editing.onEdit(field, address) }
            RecipientField.entries.filter { it != field }.forEach { target ->
                item(ComposeTags.chipMove(target), stringResource(R.string.compose_chip_move, target.label)) {
                    editing.onMove(field, target, address)
                }
            }
            item(
                ComposeTags.CHIP_REMOVE,
                stringResource(R.string.compose_chip_remove),
            ) { editing.onRemove(field, address) }
        }
    }
}

/** Calls [onLongPress] when a finger stays down; it watches without consuming, so the chip's own taps still work. */
private suspend fun PointerInputScope.detectLongPress(onLongPress: () -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        try {
            withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation(PointerEventPass.Initial) }
        } catch (_: PointerEventTimeoutCancellationException) {
            onLongPress()
        }
    }
}

@Composable
private fun Suggestions(
    hits: List<ContactSearchHitOut>,
    onPick: (ContactSearchHitOut) -> Unit,
) {
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column {
            hits.forEach { hit ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(hit) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(ComposeTags.suggestion(hit.email)),
                ) {
                    Text(hit.name.ifBlank { hit.email }, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    if (hit.name.isNotBlank()) {
                        Text(
                            hit.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (hit.source == ContactSource.Recent) {
                        Text(
                            hit.lastExchangedAt?.let {
                                stringResource(
                                    R.string.compose_recent_since,
                                    MailFormat.listDate(it),
                                )
                            }
                                ?: stringResource(R.string.compose_recent),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectRow(
    state: ComposerState,
    editing: ComposeEditing,
    focus: FocusRequester,
    onNext: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(editing.subject())) }
    LaunchedEffect(state.textRevision) {
        val stored = editing.subject()
        if (value.text != stored) value = TextFieldValue(stored, TextRange(stored.length))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .leadsTo(focus, LocalSoftwareKeyboardController.current)
                .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Label(stringResource(R.string.compose_subject))
        BasicTextField(
            value = value,
            onValueChange = {
                value = it
                editing.onSubject(it.text)
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            modifier =
                Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp)
                    .focusRequester(focus)
                    .testTag(ComposeTags.SUBJECT),
        )
    }
}

/**
 * The body: a platform text field holding the formatting, which a Compose text field cannot carry
 * along with inline images. It reads the store's document only when a revision says the store
 * replaced it, and keeps its caret on screen inside the form's scroll.
 */
@Composable
private fun BodyField(
    state: ComposerState,
    editing: ComposeEditing,
    body: ComposeBodyEditor,
    focus: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val hint = stringResource(R.string.compose_body)
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.textRevision) {
        val stored = editing.document()
        if (body.view != null && body.document() != stored) body.load(stored)
    }
    body.onCaret = { caret ->
        scope.launch {
            requester.bringIntoView(
                Rect(
                    caret.left.toFloat(),
                    caret.top.toFloat() - CARET_MARGIN_PX,
                    caret.right.toFloat(),
                    caret.bottom.toFloat() + CARET_MARGIN_PX,
                ),
            )
        }
    }
    if (focus) LaunchedEffect(Unit) { body.view?.post { body.showKeyboard(true) } }
    AndroidView(
        factory = { context ->
            body
                .create(
                    context,
                    ComposeBodyColors(
                        text = colors.onSurface.toArgb(),
                        secondary = colors.onSurfaceVariant.toArgb(),
                        link = colors.primary.toArgb(),
                        codeBackground = colors.surfaceContainerHighest.toArgb(),
                    ),
                    hint,
                ).apply { tag = ComposeTags.BODY }
        },
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .bringIntoViewRequester(requester)
                .testTag(ComposeTags.BODY),
    )
}

@Composable
private fun QuoteCard(
    attribution: String,
    preview: String,
) {
    var shown by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                attribution,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { shown = !shown }, modifier = Modifier.testTag(ComposeTags.QUOTE_TOGGLE)) {
                Text(stringResource(if (shown) R.string.compose_hide_quote else R.string.compose_show_quote))
            }
            if (shown) {
                Text(
                    preview.take(QUOTE_PREVIEW_CHARS),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Attachments(
    attachments: List<ComposeAttachment>,
    editing: ComposeEditing,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        attachments.forEach { file ->
            InputChip(
                selected = false,
                onClick = {},
                label = {
                    // Cut in the middle: the end of a name says what kind of file it is.
                    Text(
                        "📎 ${file.filename} · ${MailFormat.size(file.sizeBytes.toLong())}",
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                },
                trailingIcon = {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.compose_remove, file.filename),
                        modifier = Modifier.size(18.dp).clickable { editing.onRemoveAttachment(file.id) },
                    )
                },
                modifier = Modifier.widthIn(max = 320.dp).testTag(ComposeTags.attachment(file.id)),
            )
        }
    }
}

/** Covers the form while a send or a save is on its way, so nothing is left to press twice; the form underneath comes back if it fails. */
@Composable
private fun OnItsWay(text: Int) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize().testTag(ComposeTags.SENDING)) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(text), modifier = Modifier.padding(start = 12.dp))
        }
    }
}

/** Room for the longest label, growing as its letters do. */
private val labelWidth: Dp
    @Composable get() = with(LocalDensity.current) { 14.sp.toDp() * 4 + 8.dp }
private const val CARET_MARGIN_PX = 48f
private const val QUOTE_PREVIEW_CHARS = 4_000
