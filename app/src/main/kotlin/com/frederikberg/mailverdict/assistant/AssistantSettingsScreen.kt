package com.frederikberg.mailverdict.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AssistantAllowance
import com.frederikberg.mailverdict.contract.AssistantKeyStatus
import com.frederikberg.mailverdict.kit.assistant.AssistantCost
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsState
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsStore
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.ui.SectionTitle
import com.frederikberg.mailverdict.ui.rememberLeaveQuestion
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object AssistantSettingsTags {
    const val ASK = "assistant-settings-ask"
    const val DETAILS = "assistant-settings-details"
    const val NOTES = "assistant-settings-notes"
    const val ASSISTANT_NOTES = "assistant-settings-assistant-notes"
    const val NOTES_SAVE = "assistant-settings-notes-save"
    const val NOTES_SAVE_TOP = "assistant-settings-notes-save-top"
    const val COST = "assistant-settings-cost"
    const val KEY_STATUS = "assistant-settings-key-status"
    const val KEY_EDIT = "assistant-settings-key-edit"
    const val KEY_FIELD = "assistant-settings-key-field"
    const val KEY_SAVE = "assistant-settings-key-save"
    const val KEY_ERROR = "assistant-settings-key-error"
    const val KEY_NOT_USED = "assistant-settings-key-not-used"
    const val KEY_REMOVE = "assistant-settings-key-remove"
    const val KEY_REMOVE_CONFIRM = "assistant-settings-key-remove-confirm"
}

/**
 * The person's assistant settings: the two switches, this month's allowance, and the notes the assistant
 * keeps, what the person wrote apart from what the assistant noted on its own.
 */
@Composable
fun AssistantSettingsRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
) {
    val store = remember(connection) { graph.assistantSettingsStore(connection) }
    val chats = remember(connection) { graph.assistantChatsStore(connection) }
    val state by store.state.collectAsState()
    val assistant =
        chats.state
            .collectAsState()
            .value.assistant
    var keyBusy by remember { mutableStateOf(false) }
    var keyError by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val saved = stringResource(R.string.assistant_settings_notes_saved)
    LaunchedEffect(store) {
        store.load()
        store.loadNotes()
    }
    LaunchedEffect(chats) { chats.refreshState() }

    fun report(outcome: WriteOutcome) {
        if (outcome is WriteOutcome.Failed) scope.launch { snackbar.showSnackbar(outcome.message) }
    }
    AssistantSettingsScreen(
        state = state,
        allowance = assistant?.allowance,
        ownKey = assistant?.ownKey,
        keyBusy = keyBusy,
        keyError = keyError,
        snackbar = snackbar,
        onBack = onBack,
        onSet = { key, on -> scope.launch { report(store.set(key, on)) } },
        onSaveKey = { key, onStored ->
            keyBusy = true
            keyError = null
            scope.launch {
                when (val outcome = store.saveOwnKey(key)) {
                    WriteOutcome.Done -> {
                        chats.refreshState()
                        onStored()
                    }
                    is WriteOutcome.Failed -> keyError = outcome.message
                }
                keyBusy = false
            }
        },
        onDismissKeyError = { keyError = null },
        onRemoveKey = {
            scope.launch {
                val outcome = store.removeOwnKey()
                if (outcome.isDone) chats.refreshState() else report(outcome)
            }
        },
        onSaveNotes = { body, assistantBody, onAnswer ->
            scope.launch {
                val outcome = store.saveNotes(body, assistantBody)
                onAnswer(outcome.isDone)
                if (outcome.isDone) {
                    snackbar.showSnackbar(saved)
                } else {
                    report(outcome)
                }
            }
        },
    )
}

private val resetDay = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSettingsScreen(
    state: AssistantSettingsState,
    allowance: AssistantAllowance?,
    ownKey: AssistantKeyStatus?,
    keyBusy: Boolean,
    keyError: String?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSet: (String, Boolean) -> Unit,
    /** Stores the key typed; [onStored] runs once the server kept it, which is when the field is put away. */
    onSaveKey: (key: String, onStored: () -> Unit) -> Unit,
    onDismissKeyError: () -> Unit,
    onRemoveKey: () -> Unit,
    /** Each part of the notes only when it was edited here (null keeps the server's). */
    onSaveNotes: (String?, String?, onAnswer: (saved: Boolean) -> Unit) -> Unit,
) {
    // Each field is the person's while they edit; a change from elsewhere replaces it only when nothing in it is unsaved.
    var notes by rememberSaveable { mutableStateOf<String?>(null) }
    var edited by rememberSaveable { mutableStateOf(false) }
    var noted by rememberSaveable { mutableStateOf<String?>(null) }
    var notedEdited by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.notes?.updatedAt, state.notes?.body, state.notes?.assistantBody) {
        if (!edited) notes = state.notes?.body
        if (!notedEdited) noted = state.notes?.assistantBody
    }

    fun saveNotes(onSaved: () -> Unit = {}) {
        val assistantPart = noted.takeIf { notedEdited }
        val personPart = notes.takeIf { edited }
        edited = false
        notedEdited = false
        onSaveNotes(personPart, assistantPart) { taken ->
            if (taken) {
                onSaved()
                return@onSaveNotes
            }
            // Refused: still unsaved, and the text is still here.
            if (personPart != null) edited = true
            if (assistantPart != null) notedEdited = true
        }
    }
    val leave = rememberLeaveQuestion(edited || notedEdited, onBack) { saveNotes(it) }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.assistant_settings)) },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                // The fields are longer than a screen, so what saves them is in sight wherever one writes.
                actions = {
                    if (edited || notedEdited) {
                        TextButton(
                            onClick = { saveNotes() },
                            modifier = Modifier.testTag(AssistantSettingsTags.NOTES_SAVE_TOP),
                        ) { Text(stringResource(R.string.assistant_save)) }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.values != null) {
                SwitchLine(
                    stringResource(R.string.assistant_ask_before_changes),
                    stringResource(R.string.assistant_ask_before_changes_help),
                    state.askBeforeChanges,
                    AssistantSettingsTags.ASK,
                ) { onSet(AssistantSettingsStore.ASK_BEFORE_CHANGES, it) }
                SwitchLine(
                    stringResource(R.string.assistant_settings_show_details),
                    stringResource(R.string.assistant_settings_show_details_help),
                    state.showTechnicalDetails,
                    AssistantSettingsTags.DETAILS,
                ) { onSet(AssistantSettingsStore.SHOW_TECHNICAL_DETAILS, it) }
            }
            state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            allowance?.let { Allowance(it, ownKey) }
            ownKey?.let { OwnKey(it, keyBusy, keyError, onSaveKey, onDismissKeyError, onRemoveKey) }
            SectionTitle(stringResource(R.string.assistant_settings_notes))
            Text(
                stringResource(R.string.assistant_settings_notes_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            notes?.let { current ->
                OutlinedTextField(
                    value = current,
                    onValueChange = {
                        notes = it
                        edited = true
                    },
                    label = { Text(stringResource(R.string.assistant_settings_notes_yours)) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp).testTag(AssistantSettingsTags.NOTES),
                )
                Text(
                    stringResource(R.string.assistant_settings_notes_assistant_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = noted.orEmpty(),
                    onValueChange = {
                        noted = it
                        notedEdited = true
                    },
                    label = { Text(stringResource(R.string.assistant_settings_notes_assistant)) },
                    placeholder = { Text(stringResource(R.string.assistant_settings_notes_assistant_empty)) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp)
                            .testTag(AssistantSettingsTags.ASSISTANT_NOTES),
                )
                Button(
                    onClick = { saveNotes() },
                    enabled = edited || notedEdited,
                    modifier = Modifier.align(Alignment.End).testTag(AssistantSettingsTags.NOTES_SAVE),
                ) { Text(stringResource(R.string.assistant_save)) }
            }
        }
    }
}

@Composable
private fun SwitchLine(
    title: String,
    help: String,
    checked: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun Allowance(
    allowance: AssistantAllowance,
    ownKey: AssistantKeyStatus?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(stringResource(R.string.assistant_settings_allowance))
        val ownKeyPays = ownKey?.let { it.configured && it.applies } == true
        if (ownKeyPays) {
            Text(
                stringResource(R.string.assistant_settings_allowance_own_key),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else if (!allowance.limited) {
            Text(
                stringResource(R.string.assistant_settings_allowance_unlimited),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            val used = allowance.usedFraction.coerceIn(0.0, 1.0)
            LinearProgressIndicator(progress = { used.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text(
                stringResource(
                    R.string.assistant_settings_allowance_text,
                    (used * 100).toInt(),
                    MailFormat
                        .parseInstant(
                            allowance.resetsAt,
                        )?.atZone(ZoneId.systemDefault())
                        ?.let(resetDay::format)
                        .orEmpty(),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        CostLine(if (ownKeyPays) ownKey?.usedEur else allowance.usedEur, ownKeyPays)
    }
}

/** What the month cost in euros, or why it is not known: a model used has no price on this server. */
@Composable
private fun CostLine(
    eur: Double?,
    onOwnKey: Boolean,
) {
    val where =
        stringResource(
            if (onOwnKey) R.string.assistant_settings_cost_own_key else R.string.assistant_settings_cost_server,
        )
    Text(
        if (eur == null) {
            stringResource(R.string.assistant_settings_cost_unknown, where)
        } else {
            stringResource(R.string.assistant_settings_cost, AssistantCost.euros(eur), where)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(AssistantSettingsTags.COST),
    )
}

/**
 * The person's own Anthropic key: whether one is stored and its last four characters, never the key. The
 * field holds what is typed until the server has accepted it; a refused key says so and stays to be fixed.
 */
@Composable
private fun OwnKey(
    status: AssistantKeyStatus,
    busy: Boolean,
    error: String?,
    onSave: (key: String, onStored: () -> Unit) -> Unit,
    onDismissError: () -> Unit,
    onRemove: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }
    var confirmingRemove by remember { mutableStateOf(false) }

    fun close() {
        editing = false
        value = ""
        onDismissError()
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(stringResource(R.string.assistant_settings_key))
        Text(
            stringResource(R.string.assistant_settings_key_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val hint = status.hint
        Text(
            when {
                !status.configured -> stringResource(R.string.assistant_settings_key_none)
                hint == null -> stringResource(R.string.assistant_settings_key_unreadable)
                else -> stringResource(R.string.assistant_settings_key_ending, hint)
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(AssistantSettingsTags.KEY_STATUS),
        )
        if (!status.applies) {
            Text(
                stringResource(R.string.assistant_settings_key_not_used),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag(AssistantSettingsTags.KEY_NOT_USED),
            )
        }
        if (editing) {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(stringResource(R.string.assistant_settings_key_field)) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().testTag(AssistantSettingsTags.KEY_FIELD),
            )
            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag(AssistantSettingsTags.KEY_ERROR),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSave(value.trim(), ::close) },
                    enabled = value.isNotBlank() && !busy,
                    modifier = Modifier.testTag(AssistantSettingsTags.KEY_SAVE),
                ) {
                    Text(
                        stringResource(if (busy) R.string.assistant_settings_key_checking else R.string.assistant_save),
                    )
                }
                TextButton(onClick = ::close, enabled = !busy) { Text(stringResource(R.string.assistant_cancel)) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status.applies) {
                    OutlinedButton(
                        onClick = { editing = true },
                        modifier = Modifier.testTag(AssistantSettingsTags.KEY_EDIT),
                    ) {
                        Text(
                            stringResource(
                                if (status.configured) {
                                    R.string.assistant_settings_key_replace
                                } else {
                                    R.string.assistant_settings_key_add
                                },
                            ),
                        )
                    }
                }
                if (status.configured) {
                    TextButton(
                        onClick = { confirmingRemove = true },
                        modifier = Modifier.testTag(AssistantSettingsTags.KEY_REMOVE),
                    ) { Text(stringResource(R.string.assistant_secret_remove)) }
                }
            }
        }
    }
    if (confirmingRemove) {
        AlertDialog(
            onDismissRequest = { confirmingRemove = false },
            title = { Text(stringResource(R.string.assistant_settings_key_remove_title)) },
            text = { Text(stringResource(R.string.assistant_settings_key_remove_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingRemove = false
                        onRemove()
                    },
                    modifier = Modifier.testTag(AssistantSettingsTags.KEY_REMOVE_CONFIRM),
                ) {
                    Text(
                        stringResource(R.string.assistant_settings_key_remove_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingRemove = false }) { Text(stringResource(R.string.assistant_cancel)) }
            },
        )
    }
}
