package com.frederikberg.mailverdict.assistant

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.ai.rememberAiProviders
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.contract.SendPreviewItem
import com.frederikberg.mailverdict.kit.api.getContact
import com.frederikberg.mailverdict.kit.api.getEvent
import com.frederikberg.mailverdict.kit.assistant.AssistantRefusal
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsStore
import com.frederikberg.mailverdict.kit.assistant.ChipTarget
import com.frederikberg.mailverdict.kit.assistant.openingText
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage
import com.frederikberg.mailverdict.kit.contacts.Connections
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.push.OnScreenChat
import com.frederikberg.mailverdict.kit.reader.PlaceResolution
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.mailArea
import com.frederikberg.mailverdict.orders.rememberFilePicker
import com.frederikberg.mailverdict.ui.openDownloadedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

/** Where the chat screen hands off to the rest of the app. */
class AssistantChatNavigation(
    val onBack: () -> Unit,
    val onOpenMessage: (messageId: String) -> Unit,
    val onOpenFolder: (accountId: String, folderId: String, name: String) -> Unit,
    val onOpenAccount: (accountId: String) -> Unit,
    val onOpenRules: () -> Unit,
    val onCompose: (ComposeIntent) -> Unit,
    /** A new chat now exists: the screen is swapped for the chat's own, so Back and a restart find it by its id. */
    val onCreated: (chatId: String) -> Unit,
    /** Null where there is no screen for orders: an order chip is then drawn as its label. */
    val onOpenOrder: ((orderId: String) -> Unit)? = null,
    /** Where an event, contact or calendar server chip leads; with the areas off each keeps its own sheet or label. */
    val connections: Connections = Connections(areasOn = false),
    val onOpenPage: (ConnectionPage) -> Unit = {},
)

/** One chat wired to its store, the person's assistant settings, and the sheets a chip opens. */
@Composable
fun AssistantChatRoute(
    graph: AppGraph,
    connection: Connection,
    chatId: String?,
    draftKey: String,
    starter: ChatStarter,
    navigation: AssistantChatNavigation,
    focusComposer: Boolean = false,
) {
    val store =
        remember(connection, chatId, draftKey) { graph.assistantChatStore(connection, chatId, draftKey, starter) }
    val settings = remember(connection) { graph.assistantSettingsStore(connection) }
    val chats = remember(connection) { graph.assistantChatsStore(connection) }
    val limits =
        chats.state
            .collectAsState()
            .value.assistant
    val context = LocalContext.current
    val state by store.state.collectAsState()
    val settingsState by settings.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    var text by rememberSaveable(draftKey, chatId) { mutableStateOf("") }
    // One id per message: a retry after a lost answer is recognised by the server as the same message.
    var clientId by rememberSaveable(draftKey, chatId) { mutableStateOf(UUID.randomUUID().toString()) }
    var sheet by remember { mutableStateOf<AssistantSheet?>(null) }
    var link by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(store) { if (chatId != null) store.load() }
    // Pushes about this chat stay quiet while it is on screen.
    val shownChatId = state.chat?.id ?: chatId
    if (shownChatId != null) {
        LifecycleResumeEffect(shownChatId) {
            OnScreenChat.show(shownChatId)
            onPauseOrDispose { OnScreenChat.hide(shownChatId) }
        }
    }
    LaunchedEffect(settings) { settings.load() }
    // The kinds and size of file the server takes, for the picker and for refusing a file when picked.
    LaunchedEffect(chats) { if (chats.state.value.assistant == null) chats.refreshState() }
    LaunchedEffect(state.chat?.id) {
        val created = state.chat?.id
        if (chatId == null && created != null) navigation.onCreated(created)
    }

    fun report(outcome: WriteOutcome) {
        if (outcome is WriteOutcome.Failed) scope.launch { snackbar.showSnackbar(outcome.message) }
    }

    fun tell(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    // A mail starter that asks for something specific sends it as the first message, so the assistant begins at
    // once. Marked done only once the answer is in: an interrupted attempt repeats under the same client id.
    var opened by rememberSaveable(draftKey) { mutableStateOf(false) }
    LaunchedEffect(store) {
        val opening = starter.openingText
        if (chatId == null && opening != null && !opened) {
            val outcome = store.send(opening, clientId)
            opened = true
            if (outcome.isDone) {
                clientId = UUID.randomUUID().toString()
            } else {
                text = opening
                report(outcome)
            }
        }
    }

    val pickFiles =
        rememberFilePicker(
            limits?.attachmentContentTypes.orEmpty(),
            onPicked = { file -> store.attach(file, chats.state.value.assistant)?.let(::tell) },
            onFailure = ::tell,
        )
    val couldNotOpen = stringResource(R.string.assistant_attachment_failed)

    val chipActions =
        remember(navigation) {
            ChipActions(
                canOpen = { it !is ChipTarget.Order || navigation.onOpenOrder != null },
                onOpen = { target ->
                    when (target) {
                        is ChipTarget.Message ->
                            scope.launch {
                                // A mail deleted since the chip was drawn says so instead of opening nothing.
                                when (val place = graph.mailArea(connection).resolver.resolve(target.messageId)) {
                                    is PlaceResolution.Found -> navigation.onOpenMessage(target.messageId)
                                    is PlaceResolution.NotFound -> tell(place.message)
                                }
                            }
                        is ChipTarget.Folder -> navigation.onOpenFolder(target.accountId, target.folderId, target.name)
                        is ChipTarget.Account -> navigation.onOpenAccount(target.accountId)
                        is ChipTarget.Order -> navigation.onOpenOrder?.invoke(target.orderId)
                        is ChipTarget.Link -> link = target.url
                        is ChipTarget.Rule -> navigation.onOpenRules()
                        is ChipTarget.Event -> {
                            val chip = target.chip
                            sheet = AssistantSheet.Event(chip)
                            scope.launch {
                                val loaded =
                                    try {
                                        val event = connection.api.getEvent(chip.id, chip.recurrenceId)
                                        AssistantSheet.Event(chip, event = event)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: ApiError) {
                                        AssistantSheet.Event(chip, error = AssistantRefusal.message(e))
                                    }
                                if ((sheet as? AssistantSheet.Event)?.chip == chip) sheet = loaded
                            }
                        }
                        is ChipTarget.Contact -> {
                            sheet = AssistantSheet.Contact(target.contactId)
                            scope.launch {
                                val loaded =
                                    try {
                                        AssistantSheet.Contact(
                                            target.contactId,
                                            contact = connection.api.getContact(target.contactId),
                                        )
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: ApiError) {
                                        AssistantSheet.Contact(target.contactId, error = AssistantRefusal.message(e))
                                    }
                                if ((sheet as? AssistantSheet.Contact)?.contactId == target.contactId) sheet = loaded
                            }
                        }
                        is ChipTarget.Page -> navigation.onOpenPage(target.page)
                        ChipTarget.None -> Unit
                    }
                },
                page = navigation.connections::page,
            )
        }

    val itemCallbacks =
        ItemCallbacks(
            onAnswer = { item, decision, rowIds, fromIdentityId ->
                scope.launch {
                    val outcome = store.answer(item.id, decision, rowIds, fromIdentityId)
                    report(outcome)
                    // Edit hands the draft to the composer; the assistant sends nothing.
                    val draft = (item as? SendPreviewItem)?.draftMessageId
                    if (outcome.isDone && decision == EDIT && draft != null) {
                        navigation.onCompose(ComposeIntent(ComposeIntent.Kind.Draft(draft)))
                    }
                }
            },
            onUndo = { itemId, rowIds -> scope.launch { report(store.undo(itemId, rowIds)) } },
            onSaveSecret = { name, value -> scope.launch { report(store.setSecret(name, value)) } },
            onUndoSend = { item -> scope.launch { report(store.undoSend(item)) } },
            onOpenAttachment = { attachment ->
                val id = attachment.id
                if (id != null) {
                    scope.launch {
                        try {
                            val raw = store.attachment(id)
                            openDownloadedFile(
                                context,
                                graph.mailCacheRoot,
                                "assistant-$id",
                                attachment.filename,
                                attachment.contentType,
                                raw.data,
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiError) {
                            tell(couldNotOpen.format(attachment.filename, e.userMessage))
                        }
                    }
                }
            },
            onDetails =
                if (settingsState.showTechnicalDetails) {
                    { itemId ->
                        sheet = AssistantSheet.Details(itemId)
                        scope.launch {
                            val result = store.details(itemId)
                            if ((sheet as? AssistantSheet.Details)?.itemId == itemId) {
                                sheet =
                                    AssistantSheet.Details(
                                        itemId,
                                        details = result.getOrNull(),
                                        error = result.exceptionOrNull()?.message,
                                    )
                            }
                        }
                    }
                } else {
                    null
                },
        )

    AssistantChatScreen(
        state = state,
        ai = rememberAiProviders(graph, connection),
        title = state.chat?.title ?: stringResource(R.string.assistant_new_chat),
        text = text,
        askBeforeChanges = settingsState.values?.let { settingsState.askBeforeChanges },
        snackbar = snackbar,
        chipActions = chipActions,
        itemCallbacks = itemCallbacks,
        showExamples = starter.kind == ChatStarterKind.Blank,
        focusComposer = focusComposer,
        hint =
            when (starter.kind) {
                ChatStarterKind.Mail -> stringResource(R.string.assistant_hint_mail)
                ChatStarterKind.FixAccount -> stringResource(R.string.assistant_hint_fix_account)
                ChatStarterKind.SetupDav -> stringResource(R.string.assistant_hint_setup_dav)
                else -> null
            },
        callbacks =
            AssistantChatCallbacks(
                onBack = navigation.onBack,
                onText = { text = it },
                onSend = {
                    val message = text.trim()
                    if (message.isNotEmpty()) {
                        scope.launch {
                            val outcome = store.send(message, clientId)
                            if (outcome.isDone) {
                                // Emptied only once the server took it: a refused message stays to be sent again.
                                text = ""
                                clientId = UUID.randomUUID().toString()
                            }
                            report(outcome)
                        }
                    }
                },
                onStop = { scope.launch { report(store.stop()) } },
                onLoadOlder = { scope.launch { store.loadOlder() } },
                onAskBeforeChanges = { on ->
                    scope.launch { report(settings.set(AssistantSettingsStore.ASK_BEFORE_CHANGES, on)) }
                },
                onRename = { title -> scope.launch { report(store.rename(title)) } },
                onCompact = { scope.launch { report(store.compact()) } },
                onDelete = {
                    scope.launch {
                        val outcome = store.delete()
                        report(outcome)
                        if (outcome.isDone) navigation.onBack()
                    }
                },
                onKey = { name, value -> scope.launch { report(store.setSecret(name, value)) } },
                onRemoveKey = { name -> scope.launch { report(store.removeSecret(name)) } },
                // A setup chat not opened yet would start the moment it exists, before its first message.
                onAttach = pickFiles.takeIf { state.chat != null || starter.kind !in SETUP_KINDS },
                onRemoveFile = store::removeFile,
            ),
    )

    sheet?.let { AssistantSheetView(it, onDismiss = { sheet = null }) }
    link?.let { url ->
        LinkConfirmDialog(
            url,
            onOpen = {
                link = null
                uriHandler.openUri(url)
            },
            onDismiss = { link = null },
        )
    }
}

private const val EDIT = "edit"

private val SETUP_KINDS = setOf(ChatStarterKind.SetupMail, ChatStarterKind.SetupDav, ChatStarterKind.FixAccount)
