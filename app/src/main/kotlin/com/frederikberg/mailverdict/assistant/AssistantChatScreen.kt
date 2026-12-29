package com.frederikberg.mailverdict.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.ai.AiProvidersUi
import com.frederikberg.mailverdict.ai.AssistantAiNotice
import com.frederikberg.mailverdict.contract.ChatSecret
import com.frederikberg.mailverdict.contract.ChatSecretState
import com.frederikberg.mailverdict.kit.assistant.AssistantChatState
import com.frederikberg.mailverdict.kit.assistant.AssistantChatStore

object AssistantChatTags {
    const val LIST = "assistant-chat-list"
    const val HINT = "assistant-chat-hint"
    const val FIELD = "assistant-chat-field"
    const val SEND = "assistant-chat-send"
    const val STOP = "assistant-chat-stop"
    const val KEY = "assistant-chat-key"
    const val ASK = "assistant-chat-ask"
    const val MENU = "assistant-chat-menu"
    const val LATEST = "assistant-chat-latest"
    const val DECLINES = "assistant-chat-declines"
    const val KEY_NAME = "assistant-key-name"
    const val KEY_VALUE = "assistant-key-value"
    const val KEY_SAVE = "assistant-key-save"
    const val ATTACH = "assistant-chat-attach"

    fun file(index: Int) = "assistant-chat-file:$index"

    fun secret(name: String) = "assistant-secret-row:$name"

    fun refused(name: String) = "assistant-secret-refused:$name"

    fun example(index: Int) = "assistant-example:$index"

    fun removeSecret(name: String) = "assistant-secret-remove:$name"
}

class AssistantChatCallbacks(
    val onBack: () -> Unit,
    val onText: (String) -> Unit,
    val onSend: () -> Unit,
    val onStop: () -> Unit,
    val onLoadOlder: () -> Unit,
    val onAskBeforeChanges: (Boolean) -> Unit,
    val onRename: (String) -> Unit,
    val onCompact: () -> Unit,
    val onDelete: () -> Unit,
    val onKey: (name: String, value: String) -> Unit,
    /** Forgets a stored value, offered for a secret no account has used yet. */
    val onRemoveKey: (name: String) -> Unit = {},
    /** Null where files cannot go with the next message. */
    val onAttach: (() -> Unit)? = null,
    val onRemoveFile: (id: String) -> Unit = {},
)

/**
 * One chat: the transcript, "Ask before changes" as one slim line under the title, and the message field
 * at the bottom with Send, or Stop while the assistant works. The transcript follows its newest item while
 * the reader is at the end, and stops following the moment they scroll up; only scrolling back to the end
 * hands it back.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantChatScreen(
    state: AssistantChatState,
    title: String,
    text: String,
    askBeforeChanges: Boolean?,
    snackbar: SnackbarHostState,
    chipActions: ChipActions,
    itemCallbacks: ItemCallbacks,
    callbacks: AssistantChatCallbacks,
    showExamples: Boolean = true,
    /** What the first message will carry along (the mail, the account), shown while the chat does not exist yet. */
    hint: String? = null,
    /** Puts the keyboard up in the message field once, when the screen opens. */
    focusComposer: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    ai: AiProvidersUi? = null,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    // The key dialog, open with the name it starts on ("" for a new one), or closed (null).
    var keyName by rememberSaveable { mutableStateOf<String?>(null) }
    val exists = state.chat != null

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = callbacks.onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                            )
                        }
                    },
                    actions = {
                        if (exists && !state.isDeleted) {
                            Box {
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.testTag(AssistantChatTags.MENU),
                                ) {
                                    Icon(
                                        Icons.Default.MoreVert,
                                        contentDescription = stringResource(R.string.assistant_menu),
                                    )
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.assistant_rename)) },
                                        onClick = {
                                            menuOpen = false
                                            renaming = title
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.assistant_compact)) },
                                        onClick = {
                                            menuOpen = false
                                            callbacks.onCompact()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.assistant_delete)) },
                                        onClick = {
                                            menuOpen = false
                                            confirmingDelete = true
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                AskBeforeChangesLine(askBeforeChanges, callbacks.onAskBeforeChanges)
                HorizontalDivider()
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Transcript(state, listState, chipActions, itemCallbacks, callbacks.onLoadOlder)
                if (state.isLoadingOlder) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                if (state.isLoading) CircularProgressIndicator(Modifier.align(Alignment.Center))
                if (state.isDeleted) {
                    Text(
                        stringResource(R.string.assistant_chat_deleted),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                }
                if (!exists && text.isEmpty() && showExamples) {
                    Examples(callbacks.onText, Modifier.align(Alignment.BottomStart))
                }
                if (!exists && text.isEmpty() && hint != null) {
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.BottomStart).padding(16.dp).testTag(AssistantChatTags.HINT),
                    )
                }
            }
            if (!state.isDeleted) {
                if (state.isWaiting) {
                    Text(
                        stringResource(R.string.assistant_declines_waiting),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier
                                .padding(
                                    horizontal = 16.dp,
                                    vertical = 2.dp,
                                ).testTag(AssistantChatTags.DECLINES),
                    )
                }
                state.chat
                    ?.secrets
                    .orEmpty()
                    .filter { it.state == ChatSecretState.Refused }
                    .forEach { secret ->
                        Text(
                            "🔑 " + stringResource(R.string.assistant_secret_refused_line, secret.name),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { keyName = secret.name }
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .testTag(AssistantChatTags.refused(secret.name)),
                        )
                    }
                ai?.let { AssistantAiNotice(it) }
                Composer(state, text, exists, callbacks, focusComposer, onKey = { keyName = "" })
            }
        }
    }

    renaming?.let { current ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.assistant_rename_title)) },
            text = {
                OutlinedTextField(value = current, onValueChange = { renaming = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renaming = null
                        callbacks.onRename(current.trim())
                    },
                    enabled = current.isNotBlank(),
                ) { Text(stringResource(R.string.assistant_save)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { renaming = null },
                ) { Text(stringResource(R.string.assistant_cancel)) }
            },
        )
    }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(R.string.assistant_delete_title)) },
            text = { Text(stringResource(R.string.assistant_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDelete = false
                    callbacks.onDelete()
                }) { Text(stringResource(R.string.assistant_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text(stringResource(R.string.assistant_cancel)) }
            },
        )
    }
    keyName?.let { initial ->
        KeyDialog(
            state.chat?.secrets.orEmpty(),
            initial,
            onDismiss = { keyName = null },
            onSave = callbacks.onKey,
            onRemove = callbacks.onRemoveKey,
        )
    }
}

@Composable
private fun AskBeforeChangesLine(
    value: Boolean?,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (value != null) Modifier.clickable { onChange(!value) } else Modifier)
                .padding(horizontal = 16.dp, vertical = 2.dp),
    ) {
        Text(
            stringResource(R.string.assistant_ask_before_changes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = value == true,
            onCheckedChange = if (value != null) onChange else null,
            enabled = value != null,
            modifier = Modifier.testTag(AssistantChatTags.ASK),
        )
    }
}

@Composable
private fun Transcript(
    state: AssistantChatState,
    listState: LazyListState,
    chipActions: ChipActions,
    itemCallbacks: ItemCallbacks,
    onLoadOlder: () -> Unit,
) {
    val items = state.items
    var following by rememberSaveable { mutableStateOf(true) }
    var readerScrolling by remember { mutableStateOf(false) }

    // Only the reader's own gesture moves the latch: a drag, and the fling it ends in.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) readerScrolling = true
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }.collect { (moving, atEndNot) ->
            if (readerScrolling) following = !atEndNot
            if (!moving) readerScrolling = false
        }
    }
    // Follow the newest item, a growing answer included, while the latch is on.
    val last = items.lastOrNull()
    LaunchedEffect(items.size, last?.id, last?.version) {
        if (following && items.isNotEmpty()) {
            listState.scrollToItem(items.lastIndex)
            listState.scrollBy(TO_THE_END)
        }
    }
    // Earlier pages load a few screens before the reader reaches the top.
    LaunchedEffect(listState, state.hasOlder) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { first ->
            if (first < OLDER_THRESHOLD && state.hasOlder) onLoadOlder()
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag(AssistantChatTags.LIST),
        ) {
            items(items, key = { it.id }, contentType = { it::class.simpleName }) { item ->
                AssistantItemView(
                    item,
                    busy = item.id in state.busyItems,
                    actions = chipActions,
                    callbacks = itemCallbacks,
                )
            }
        }
        if (!following && items.isNotEmpty()) {
            SmallFloatingActionButton(
                onClick = {
                    following = true
                    readerScrolling = false
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).testTag(AssistantChatTags.LATEST),
            ) {
                Text(
                    "↓ " + stringResource(R.string.assistant_jump_latest),
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }
    }
    // Jumping back to the newest item is one immediate write, and hands following back.
    LaunchedEffect(following) {
        if (following && items.isNotEmpty()) {
            listState.scrollToItem(items.lastIndex)
            listState.scrollBy(TO_THE_END)
        }
    }
}

private const val OLDER_THRESHOLD = 5

/** What became of a secret, in words; a refused one says what to do about it. */
@Composable
private fun secretStateWords(secret: ChatSecret): String =
    when (secret.state) {
        ChatSecretState.Set -> stringResource(R.string.assistant_secret_state_set)
        ChatSecretState.Used ->
            secret.usedFor?.let { stringResource(R.string.assistant_secret_state_used_for, it) }
                ?: stringResource(R.string.assistant_secret_state_used)
        ChatSecretState.Expired -> stringResource(R.string.assistant_secret_state_expired)
        ChatSecretState.Removed -> stringResource(R.string.assistant_secret_state_removed)
        ChatSecretState.Refused -> stringResource(R.string.assistant_secret_state_refused)
        else -> secret.state.raw
    }

/** Further than any transcript's last item is tall: a scroll by it lands at the end and stops there. */
private const val TO_THE_END = 1_000_000f

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Examples(
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val examples =
        listOf(
            stringResource(R.string.assistant_example_1),
            stringResource(R.string.assistant_example_2),
            stringResource(R.string.assistant_example_3),
            stringResource(R.string.assistant_example_4),
            stringResource(R.string.assistant_example_5),
        )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.padding(12.dp),
    ) {
        examples.forEachIndexed { index, example ->
            SuggestionChip(
                onClick = { onPick(example) },
                label = { Text(example) },
                modifier = Modifier.testTag(AssistantChatTags.example(index)),
            )
        }
    }
}

@Composable
private fun Composer(
    state: AssistantChatState,
    text: String,
    exists: Boolean,
    callbacks: AssistantChatCallbacks,
    focusOnStart: Boolean,
    onKey: () -> Unit,
) {
    val attachLabel = stringResource(R.string.assistant_attach)
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Saved, so a rotation or a return to the screen does not put the keyboard up a second time.
    var wantsKeyboard by rememberSaveable { mutableStateOf(focusOnStart) }
    LaunchedEffect(wantsKeyboard) {
        if (wantsKeyboard) {
            field.requestFocus()
            keyboard?.show()
            wantsKeyboard = false
        }
    }
    if (state.files.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        ) {
            state.files.forEachIndexed { index, file ->
                val removeLabel = stringResource(R.string.assistant_attach_remove, file.filename)
                InputChip(
                    selected = false,
                    onClick = { callbacks.onRemoveFile(file.id) },
                    enabled = !state.isSending,
                    label = { Text("📎 " + file.filename, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        Text("✕", modifier = Modifier.semantics { contentDescription = removeLabel })
                    },
                    modifier = Modifier.testTag(AssistantChatTags.file(index)),
                )
            }
        }
    }
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(8.dp),
    ) {
        if (exists) {
            IconButton(onClick = onKey, modifier = Modifier.testTag(AssistantChatTags.KEY)) {
                Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.assistant_key_button))
            }
        }
        callbacks.onAttach?.let { attach ->
            IconButton(
                onClick = attach,
                enabled = !state.isSending && state.files.size < AssistantChatStore.MAX_FILES,
                modifier = Modifier.testTag(AssistantChatTags.ATTACH),
            ) {
                Text(
                    "📎",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { contentDescription = attachLabel },
                )
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = callbacks.onText,
            placeholder = { Text(stringResource(R.string.assistant_message_label)) },
            maxLines = 6,
            enabled = !state.isSending,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.weight(1f).focusRequester(field).testTag(AssistantChatTags.FIELD),
        )
        if (state.isRunning && text.isBlank()) {
            OutlinedButton(onClick = callbacks.onStop, modifier = Modifier.testTag(AssistantChatTags.STOP)) {
                Text(stringResource(R.string.assistant_stop))
            }
        } else if (state.isSending) {
            CircularProgressIndicator(Modifier.padding(12.dp))
        } else {
            IconButton(
                onClick = callbacks.onSend,
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag(AssistantChatTags.SEND),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.assistant_send))
            }
        }
    }
}

/**
 * The chat's passwords and keys by name and what became of each, never a value, and another one for the
 * assistant to use: a name the person picks (or a listed one's, which replaces it), and a value held only
 * while typed.
 */
@Composable
private fun KeyDialog(
    secrets: List<ChatSecret>,
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.assistant_key_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SecretRows(secrets, onPick = { name = it }, onRemove = onRemove)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.assistant_key_name)) },
                    singleLine = true,
                    modifier = Modifier.testTag(AssistantChatTags.KEY_NAME),
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(stringResource(R.string.assistant_key_value)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.testTag(AssistantChatTags.KEY_VALUE),
                )
                Text(stringResource(R.string.assistant_key_hint), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(name.trim(), value)
                    value = ""
                    onDismiss()
                },
                enabled = name.isNotBlank() && value.isNotEmpty(),
                modifier = Modifier.testTag(AssistantChatTags.KEY_SAVE),
            ) { Text(stringResource(R.string.assistant_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.assistant_cancel)) } },
    )
}

/** One row per secret of the chat: what became of it, tapping picks its name, and a stored value can be removed. */
@Composable
internal fun SecretRows(
    secrets: List<ChatSecret>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    secrets.forEach { secret ->
        val tone =
            if (secret.state == ChatSecretState.Refused) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onPick(secret.name) }
                .testTag(AssistantChatTags.secret(secret.name)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("🔑 " + secret.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                    secretStateWords(secret),
                    style = MaterialTheme.typography.bodySmall,
                    color = tone,
                )
            }
            // A value no account has taken yet can be forgotten; a used one is the account's own copy.
            if (secret.state == ChatSecretState.Set) {
                TextButton(
                    onClick = { onRemove(secret.name) },
                    modifier = Modifier.testTag(AssistantChatTags.removeSecret(secret.name)),
                ) { Text(stringResource(R.string.assistant_secret_remove)) }
            }
        }
    }
}
