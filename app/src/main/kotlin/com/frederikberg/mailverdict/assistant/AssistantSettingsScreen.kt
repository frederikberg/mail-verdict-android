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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AssistantAllowance
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsState
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsStore
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.ui.SectionTitle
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
    val allowance =
        chats.state
            .collectAsState()
            .value.assistant
            ?.allowance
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
        allowance = allowance,
        snackbar = snackbar,
        onBack = onBack,
        onSet = { key, on -> scope.launch { report(store.set(key, on)) } },
        onSaveNotes = { body, assistantBody ->
            scope.launch {
                val outcome = store.saveNotes(body, assistantBody)
                if (outcome.isDone) snackbar.showSnackbar(saved) else report(outcome)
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
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSet: (String, Boolean) -> Unit,
    /** Each part of the notes only when it was edited here (null keeps the server's). */
    onSaveNotes: (String?, String?) -> Unit,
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
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.assistant_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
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
            allowance?.let { Allowance(it) }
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
                    onClick = {
                        val assistantPart = noted.takeIf { notedEdited }
                        val personPart = current.takeIf { edited }
                        edited = false
                        notedEdited = false
                        onSaveNotes(personPart, assistantPart)
                    },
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
private fun Allowance(allowance: AssistantAllowance) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(stringResource(R.string.assistant_settings_allowance))
        if (!allowance.limited) {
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
    }
}
