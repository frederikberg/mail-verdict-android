package com.frederikberg.mailverdict.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.ai.AiAnswer
import com.frederikberg.mailverdict.contract.AgentKeyResponse
import com.frederikberg.mailverdict.contract.MailKeyStanding
import com.frederikberg.mailverdict.contract.ParkedMailbox
import com.frederikberg.mailverdict.contract.PersonDevice
import com.frederikberg.mailverdict.contract.WaitingDevice
import com.frederikberg.mailverdict.kit.ai.AiProviderWords
import com.frederikberg.mailverdict.kit.ai.AiProvidersState
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.unlock.SecurityState
import com.frederikberg.mailverdict.kit.unlock.SecurityWords
import com.frederikberg.mailverdict.kit.unlock.shownName
import com.frederikberg.mailverdict.ui.NavigationRow
import com.frederikberg.mailverdict.ui.SectionTitle
import com.frederikberg.mailverdict.ui.StatusChip

object SecurityTags {
    const val PAGE = "security-page"
    const val WAYS_BACK = "security-ways-back"
    const val CHECK_KEY = "security-check-key"
    const val NEW_KEY = "security-new-key"
    const val OPERATOR = "security-operator"
    const val CHANGE_LOCKS = "security-change-locks"
    const val CONFIRM = "security-confirm"
    const val REMOVE = "security-remove"
    const val REMOVE_LOST = "security-remove-lost"
    const val RENAME_FIELD = "security-rename-field"
    const val RENAME_SAVE = "security-rename-save"
    const val DONE = "security-done"

    fun device(id: String) = "security-device:$id"

    fun options(id: String) = "security-options:$id"

    fun waiting(id: String) = "security-waiting:$id"

    fun aiProvider(address: String) = "security-ai:$address"
}

class SecurityCallbacks(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onCheckKey: () -> Unit = {},
    val onNewKey: () -> Unit = {},
    val onLetIn: (WaitingDevice) -> Unit = {},
    val onRename: (PersonDevice, String) -> Unit = { _, _ -> },
    val onRemove: (PersonDevice) -> Unit = {},
    val onRemoveLost: (PersonDevice) -> Unit = {},
    val onChangeLocks: () -> Unit = {},
    val onRemoveAgent: (AgentKeyResponse) -> Unit = {},
    val onOpenEarlier: (ParkedMailbox) -> Unit = {},
    val onOpenOperatorView: () -> Unit = {},
    val onAiAnswer: AiAnswer = { _, _ -> },
)

/** The ways back in, the devices, the Mail Key, agents, and what happened after the server restarted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(
    state: SecurityState,
    waiting: List<WaitingDevice>,
    callbacks: SecurityCallbacks,
    ai: AiProvidersState = AiProvidersState(),
) {
    Scaffold(topBar = { BackBar(stringResource(R.string.security_title), callbacks.onBack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.hasLoaded -> Page(state, waiting, callbacks, ai)
                state.loadError != null ->
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Problem(state.loadError)
                        TextButton(onClick = callbacks.onRetry) { Text(stringResource(R.string.setup_try_again)) }
                    }
                else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            // Over the page rather than in it, so a page does not jump while something is done.
            if (state.isBusy && state.hasLoaded) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackBar(
    title: String,
    onBack: () -> Unit,
) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        },
    )
}

@Composable
private fun Page(
    state: SecurityState,
    waiting: List<WaitingDevice>,
    callbacks: SecurityCallbacks,
    ai: AiProvidersState,
) {
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var replacing by rememberSaveable { mutableStateOf(false) }
    var changingLocks by rememberSaveable { mutableStateOf(false) }
    var removingAgent by rememberSaveable { mutableStateOf<String?>(null) }
    val enabled = !state.isBusy
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(SecurityTags.PAGE),
    ) {
        Section(R.string.security_ways_back) {
            Text(
                SecurityWords.waysBack(state.unlock),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp).testTag(SecurityTags.WAYS_BACK),
            )
            HorizontalDivider()
            ValueRow(stringResource(R.string.mail_key_label), SecurityWords.mailKey(state.unlock))
            if (state.unlock?.waysIn?.mailKey == MailKeyStanding.Unproven) {
                HorizontalDivider()
                ActionRow(
                    stringResource(R.string.security_check_key),
                    RowIcon.Drawable(R.drawable.ic_security_key),
                    callbacks.onCheckKey,
                    Modifier.testTag(SecurityTags.CHECK_KEY),
                    enabled,
                )
            }
            HorizontalDivider()
            ActionRow(
                stringResource(R.string.security_new_key),
                RowIcon.Drawable(R.drawable.ic_calendar_repeat),
                { replacing = true },
                Modifier.testTag(SecurityTags.NEW_KEY),
                enabled,
            )
        }
        Problem(state.problem)
        Section(R.string.security_devices, stringResource(R.string.security_devices_text)) {
            waiting.forEach { device ->
                WaitingRow(device) { callbacks.onLetIn(device) }
                HorizontalDivider()
            }
            state.devices.forEachIndexed { index, device ->
                if (index > 0) HorizontalDivider()
                DeviceRow(device, enabled, onRename = { renaming = device.id }, onRemove = { removing = device.id })
            }
        }
        if (state.agentKeys.isNotEmpty()) {
            Section(R.string.security_agent_keys, stringResource(R.string.security_agent_text)) {
                state.agentKeys.forEachIndexed { index, key ->
                    if (index > 0) HorizontalDivider()
                    AgentRow(key, enabled) { removingAgent = key.id }
                }
            }
        }
        AiProvidersSection(ai, callbacks.onAiAnswer)
        Section(R.string.operator_title) {
            NavigationRow(
                stringResource(R.string.operator_row_text),
                null,
                callbacks.onOpenOperatorView,
                Modifier.testTag(SecurityTags.OPERATOR),
            )
        }
        Section(R.string.security_restarts, stringResource(R.string.security_restarts_text)) {
            if (state.restarts.isEmpty()) Line(stringResource(R.string.security_restarts_none))
            state.restarts.take(RESTARTS_SHOWN).forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider()
                Line(SecurityWords.unlockedBy(entry, state.devices))
            }
        }
        Section(R.string.security_locks, stringResource(R.string.security_locks_text)) {
            ActionRow(
                stringResource(R.string.security_locks),
                RowIcon.Vector(Icons.Default.Lock),
                { changingLocks = true },
                Modifier.testTag(SecurityTags.CHANGE_LOCKS),
                enabled,
            )
            state.notice?.let { Line(it) }
        }
        val parked = state.unlock?.parked.orEmpty()
        if (parked.isNotEmpty()) {
            Section(R.string.security_earlier, stringResource(R.string.security_earlier_text)) {
                parked.forEachIndexed { index, mailbox ->
                    if (index > 0) HorizontalDivider()
                    NavigationRow(
                        stringResource(R.string.security_earlier_row, MailFormat.day(mailbox.parkedAt)),
                        null,
                        { callbacks.onOpenEarlier(mailbox) },
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    state.devices.firstOrNull { it.id == renaming }?.let { device ->
        RenameDialog(device, onDismiss = { renaming = null }) {
            renaming = null
            callbacks.onRename(device, it)
        }
    }
    state.devices.firstOrNull { it.id == removing }?.let { device ->
        RemoveDialog(
            device,
            onDismiss = { removing = null },
            onRemove = {
                removing = null
                callbacks.onRemove(device)
            },
            onRemoveLost = {
                removing = null
                callbacks.onRemoveLost(device)
            },
        )
    }
    state.agentKeys.firstOrNull { it.id == removingAgent }?.let { key ->
        Question(
            R.string.security_agent_remove_title,
            R.string.security_agent_remove_text,
            R.string.security_remove,
            destructive = true,
            onDismiss = { removingAgent = null },
        ) { callbacks.onRemoveAgent(key) }
    }
    if (replacing) {
        Question(
            R.string.security_new_key_confirm,
            R.string.security_new_key_text,
            R.string.security_new_key,
            onDismiss = { replacing = false },
            onConfirm = callbacks.onNewKey,
        )
    }
    if (changingLocks) {
        Question(
            R.string.security_locks_confirm,
            R.string.security_locks_confirm_text,
            R.string.security_locks,
            onDismiss = { changingLocks = false },
            onConfirm = callbacks.onChangeLocks,
        )
    }
}

@Composable
private fun Question(
    title: Int,
    text: Int,
    confirm: Int,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(text)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                modifier = Modifier.testTag(SecurityTags.CONFIRM),
            ) {
                Text(
                    stringResource(confirm),
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Section(
    title: Int,
    note: String? = null,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
        SectionTitle(stringResource(title))
        Card { content() }
        note?.let { Note(it) }
    }
}

@Composable
private fun ValueRow(
    label: String,
    value: String,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WaitingRow(
    device: WaitingDevice,
    onLetIn: () -> Unit,
) {
    val name = device.shownName
    NavigationRow(
        name,
        stringResource(R.string.security_wants_in),
        onLetIn,
        Modifier.testTag(SecurityTags.waiting(device.id)),
    )
}

@Composable
private fun DeviceRow(
    device: PersonDevice,
    enabled: Boolean,
    onRename: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
                .testTag(SecurityTags.device(device.id)),
    ) {
        Icon(
            painterResource(
                if (device.kind == "phone") R.drawable.ic_security_phone else R.drawable.ic_security_laptop,
            ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    device.shownName,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (device.current) StatusChip(stringResource(R.string.security_this_phone), error = false)
            }
            Text(
                SecurityWords.activity(device),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(
                onClick = { menu = true },
                enabled = enabled,
                modifier = Modifier.testTag(SecurityTags.options(device.id)),
            ) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.security_device_options, device.shownName),
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (device.setUp) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.security_rename)) },
                        onClick = {
                            menu = false
                            onRename()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.security_remove), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menu = false
                        onRemove()
                    },
                )
            }
        }
    }
}

@Composable
private fun AgentRow(
    key: AgentKeyResponse,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(key.label ?: stringResource(R.string.security_agent), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (key.canUnlock) R.string.security_agent_unlocks else R.string.security_agent_waits),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onRemove, enabled = enabled) {
            Text(stringResource(R.string.security_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun RenameDialog(
    device: PersonDevice,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable(device.id) { mutableStateOf(device.label.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_NAME) },
                singleLine = true,
                label = { Text(stringResource(R.string.security_name)) },
                modifier = Modifier.fillMaxWidth().imePadding().testTag(SecurityTags.RENAME_FIELD),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag(SecurityTags.RENAME_SAVE),
            ) { Text(stringResource(R.string.security_rename)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The question tells a device the person still has from a lost one: only that one is worth new locks for everything. */
@Composable
private fun RemoveDialog(
    device: PersonDevice,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onRemoveLost: () -> Unit,
) {
    val mayBeLost = device.setUp && !device.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_remove_title, device.shownName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        if (device.current) R.string.security_remove_this_text else R.string.security_remove_text,
                    ),
                )
                if (mayBeLost) Text(stringResource(R.string.security_remove_lost_text))
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onRemove, modifier = Modifier.testTag(SecurityTags.REMOVE)) {
                    Text(
                        stringResource(if (mayBeLost) R.string.security_remove_have else R.string.security_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (mayBeLost) {
                    TextButton(onClick = onRemoveLost, modifier = Modifier.testTag(SecurityTags.REMOVE_LOST)) {
                        Text(stringResource(R.string.security_remove_lost), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** The saved Mail Key filled in once, which makes it count. */
@Composable
fun CheckMailKeyScreen(
    account: String,
    typing: MailKeyTyping,
    filling: MailKeyFilling,
    state: SecurityState,
    onCheck: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(topBar = { BackBar(stringResource(R.string.security_check_key), onBack) }) { padding ->
        FormColumn(Modifier.padding(padding)) {
            Text(stringResource(R.string.security_check_key_text), style = MaterialTheme.typography.bodyLarge)
            MailKeyField(account, typing, filling, state.problem, !state.isBusy, onCheck)
            MainButton(
                stringResource(R.string.mail_key_check),
                onCheck,
                Modifier.testTag(SecurityTags.DONE),
                enabled = typing.text.isNotBlank(),
                busy = state.isBusy,
            )
            Note(stringResource(R.string.security_check_key_lost))
        }
    }
}

/** A new Mail Key, kept like the first one. The one before it opens nothing any more, so there is no way out until this one is [kept]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewMailKeyScreen(
    mailKey: com.frederikberg.mailverdict.kit.unlock.MailKey,
    keeping: MailKeyKeeping,
    kept: Boolean,
    proof: @Composable () -> Unit = {},
    onDone: () -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.security_new_key_title)) }) },
    ) { padding ->
        FormColumn(Modifier.padding(padding)) {
            Text(stringResource(R.string.mail_key_intro), style = MaterialTheme.typography.bodyLarge)
            Note(stringResource(R.string.security_new_key_intro))
            MailKeyCard(mailKey, keeping)
            proof()
            MainButton(
                stringResource(R.string.let_in_done),
                onDone,
                Modifier.testTag(SecurityTags.DONE),
                enabled = kept,
            )
            if (!kept) Note(stringResource(R.string.mail_key_continue_hint))
        }
    }
}

@Composable
private fun FormColumn(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
    ) { content() }
}

private const val RESTARTS_SHOWN = 10
private const val MAX_NAME = 200

/** Where the person's mail goes for AI features, and the switch for each. Nothing on a server without any. */
@Composable
private fun AiProvidersSection(
    ai: AiProvidersState,
    onAnswer: AiAnswer,
) {
    if (ai.providers.isEmpty()) return
    Section(R.string.ai_section, stringResource(R.string.ai_section_text)) {
        ai.providers.forEachIndexed { index, provider ->
            if (index > 0) HorizontalDivider()
            val label = AiProviderWords.label(provider)
            val uses = if (provider.agreed == null) R.string.ai_unanswered else R.string.ai_uses
            val description = stringResource(R.string.ai_switch_label, label)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = provider.agreed == true,
                            enabled = !ai.isAnswering,
                            role = Role.Switch,
                        ) { onAnswer(listOf(provider), it) }
                        .semantics { contentDescription = description }
                        .testTag(SecurityTags.aiProvider(provider.address))
                        .padding(16.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (provider.name == null) label else "$label (${provider.address})",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        stringResource(uses, AiProviderWords.purposes(provider)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = provider.agreed == true, onCheckedChange = null, enabled = !ai.isAnswering)
            }
        }
    }
    ai.problem?.let { Problem(it) }
}
