package com.frederikberg.mailverdict.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.DeviceApprovalRequest
import com.frederikberg.mailverdict.contract.ParkedMailbox
import com.frederikberg.mailverdict.contract.StartOverSummary
import com.frederikberg.mailverdict.kit.ai.AiProviderWords
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.unlock.DeviceSetupState
import com.frederikberg.mailverdict.kit.unlock.MailKey
import com.frederikberg.mailverdict.kit.unlock.MailKeyKept
import com.frederikberg.mailverdict.kit.unlock.SecurityWords
import com.frederikberg.mailverdict.kit.unlock.SetupStep
import com.frederikberg.mailverdict.ui.SectionTitle
import kotlinx.coroutines.delay

object DeviceSetupTags {
    const val USE_AI = "device-setup-use-ai"
    const val CONTINUE = "device-setup-continue"
    const val KEEP_KEY = "device-setup-keep-key"
    const val CONFIRM_SIGN_OUT = "device-setup-confirm-sign-out"
    const val APPROVE = "device-setup-approve"
    const val USE_KEY = "device-setup-use-key"
    const val NEITHER = "device-setup-neither"
    const val SET_UP_HERE = "device-setup-set-up-here"
    const val DIGITS = "device-setup-digits"
    const val REPLACES = "device-setup-replaces"
    const val RETRY = "device-setup-retry"
    const val START_OVER = "device-setup-start-over"
    const val CONFIRM_START_OVER = "device-setup-confirm-start-over"
    const val SIGN_OUT = "device-setup-sign-out"
}

class DeviceSetupCallbacks(
    val onSignOut: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onCheck: () -> Unit = {},
    val onContinue: () -> Unit = {},
    val onKeepEarlierKey: () -> Unit = {},
    val onUseAi: (Boolean) -> Unit = {},
    val onSetUpHere: () -> Unit = {},
    val onAskAnotherDevice: () -> Unit = {},
    val onStopWaiting: () -> Unit = {},
    val onUseMailKey: () -> Unit = {},
    val onEnter: () -> Unit = {},
    val onChooseAgain: () -> Unit = {},
    val onNothingLeft: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onReopen: () -> Unit = {},
    val onLeaveEarlier: () -> Unit = {},
)

/** Between the sign-in and the mailbox: one plain screen per step. A phone that has its way in sees nothing of it but a moment's pause. */
@Composable
fun DeviceSetupScreen(
    state: DeviceSetupState,
    typing: MailKeyTyping,
    keeping: MailKeyKeeping,
    filling: MailKeyFilling,
    callbacks: DeviceSetupCallbacks,
) {
    when (val step = state.step) {
        SetupStep.Checking, SetupStep.Done -> Checking()
        is SetupStep.Failed ->
            Page(stringResource(R.string.setup_not_connected), callbacks.onSignOut) {
                Text(step.sentence, style = MaterialTheme.typography.bodyLarge)
                MainButton(
                    stringResource(R.string.setup_try_again),
                    callbacks.onRetry,
                    Modifier.testTag(DeviceSetupTags.RETRY),
                )
            }
        is SetupStep.ShowingMailKey -> ShownMailKey(step.mailKey, state, typing, keeping, filling, callbacks)
        SetupStep.MailKeyNotReplaced ->
            Page(stringResource(R.string.mail_key_title), onSignOut = null) {
                Text(stringResource(R.string.mail_key_not_replaced), style = MaterialTheme.typography.bodyLarge)
                Problem(state.problem)
                MainButton(stringResource(R.string.setup_try_again), callbacks.onRetry, busy = state.isBusy)
                TextButton(
                    onClick = callbacks.onKeepEarlierKey,
                    enabled = !state.isBusy,
                    modifier = Modifier.testTag(DeviceSetupTags.KEEP_KEY),
                ) { Text(stringResource(R.string.mail_key_keep)) }
            }
        SetupStep.Choosing -> Choice(state, callbacks)
        SetupStep.Unfinished -> Unfinished(state, callbacks)
        is SetupStep.Waiting -> Waiting(step.request, callbacks)
        is SetupStep.NotLetIn -> NotLetIn(step.expired, state, callbacks)
        is SetupStep.EnteringMailKey -> Entry(step.earlier, state, typing, filling, callbacks)
        is SetupStep.NothingLeft -> NothingLeft(step.summary, state, callbacks)
        is SetupStep.Reopening -> Reopening(step.parked, state, callbacks)
    }
}

/** With the Mail Key on show there is one way on, and it is not out: [onSignOut] is null then. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(
    title: String,
    onSignOut: (() -> Unit)?,
    /** One step back, which the system's Back takes as well; null where there is none and Back leaves the app. */
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var leaving by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = onBack != null) { onBack?.invoke() }
    if (leaving && onSignOut != null) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.settings_sign_out_title)) },
            text = { Text(stringResource(R.string.settings_sign_out_lost)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        leaving = false
                        onSignOut()
                    },
                    modifier = Modifier.testTag(DeviceSetupTags.CONFIRM_SIGN_OUT),
                ) { Text(stringResource(R.string.setup_sign_out)) }
            },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                actions = {
                    if (onSignOut != null) {
                        TextButton(
                            onClick = { leaving = true },
                            modifier = Modifier.testTag(DeviceSetupTags.SIGN_OUT),
                        ) {
                            Text(stringResource(R.string.setup_sign_out))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier =
                    Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                content()
            }
        }
    }
}

/** Blank for a moment, since most of the time there is nothing to see here. */
@Composable
private fun Checking() {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SLOW_MS)
        slow = true
    }
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            if (slow) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.setup_checking), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun ShownMailKey(
    mailKey: MailKey,
    state: DeviceSetupState,
    typing: MailKeyTyping,
    keeping: MailKeyKeeping,
    filling: MailKeyFilling,
    callbacks: DeviceSetupCallbacks,
) {
    Page(stringResource(R.string.mail_key_title), onSignOut = null) {
        Text(stringResource(R.string.mail_key_intro), style = MaterialTheme.typography.bodyLarge)
        if (state.replacesShownKey) {
            Text(
                stringResource(R.string.mail_key_replaces_shown),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag(DeviceSetupTags.REPLACES),
            )
        }
        MailKeyCard(mailKey, keeping)
        MailKeyProof(
            state.account.orEmpty(),
            mailKey,
            state.kept == MailKeyKept.Proven,
            typing,
            filling,
            state.problem,
            !state.isBusy,
            callbacks.onCheck,
        )
        if (state.providers.isNotEmpty()) UseAiSwitch(state, callbacks.onUseAi)
        MainButton(
            stringResource(R.string.setup_continue),
            callbacks.onContinue,
            Modifier.testTag(DeviceSetupTags.CONTINUE),
            enabled = state.canContinue,
        )
        if (state.kept == null) Note(stringResource(R.string.mail_key_continue_hint))
    }
}

/** One switch for every AI provider in use, on until the person turns it off; stored with Continue. */
@Composable
private fun UseAiSwitch(
    state: DeviceSetupState,
    onUseAi: (Boolean) -> Unit,
) {
    Card {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = state.useAi,
                        enabled = !state.isBusy,
                        role = Role.Switch,
                        onValueChange = onUseAi,
                    ).testTag(DeviceSetupTags.USE_AI)
                    .padding(16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.ai_setup_switch, AiProviderWords.uses(state.providers)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.ai_setup_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = state.useAi, onCheckedChange = null, enabled = !state.isBusy)
        }
    }
}

@Composable
private fun Choice(
    state: DeviceSetupState,
    callbacks: DeviceSetupCallbacks,
) {
    Page(stringResource(R.string.setup_new_title), callbacks.onSignOut) {
        Text(stringResource(R.string.setup_new_text), style = MaterialTheme.typography.bodyLarge)
        Card {
            ActionRow(
                stringResource(R.string.setup_approve),
                RowIcon.Drawable(R.drawable.ic_security_phone),
                callbacks.onAskAnotherDevice,
                Modifier.testTag(DeviceSetupTags.APPROVE),
                enabled = !state.isBusy,
            )
            HorizontalDivider()
            ActionRow(
                stringResource(R.string.setup_use_key),
                RowIcon.Drawable(R.drawable.ic_security_key),
                callbacks.onUseMailKey,
                Modifier.testTag(DeviceSetupTags.USE_KEY),
                enabled = !state.isBusy,
            )
        }
        if (state.isBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Problem(state.problem)
        Card {
            ActionRow(
                stringResource(R.string.setup_neither),
                icon = null,
                onClick = callbacks.onNothingLeft,
                modifier = Modifier.testTag(DeviceSetupTags.NEITHER),
                enabled = !state.isBusy,
            )
        }
    }
}

/** Nobody else is there to answer: the device that began the set-up never finished it. */
@Composable
private fun Unfinished(
    state: DeviceSetupState,
    callbacks: DeviceSetupCallbacks,
) {
    Page(stringResource(R.string.setup_unfinished_title), callbacks.onSignOut) {
        Text(stringResource(R.string.setup_unfinished_text), style = MaterialTheme.typography.bodyLarge)
        Note(stringResource(R.string.setup_unfinished_note))
        Problem(state.problem)
        MainButton(
            stringResource(R.string.setup_unfinished_button),
            callbacks.onSetUpHere,
            Modifier.testTag(DeviceSetupTags.SET_UP_HERE),
            busy = state.isBusy,
        )
    }
}

@Composable
private fun Waiting(
    request: DeviceApprovalRequest,
    callbacks: DeviceSetupCallbacks,
) {
    val spoken = request.digits.toList().joinToString(" ")
    val until = MailFormat.parseInstant(request.expiresAt)?.let(MailFormat::moment)
    Page(stringResource(R.string.setup_waiting_title), callbacks.onSignOut, callbacks.onStopWaiting) {
        Text(stringResource(R.string.setup_waiting_text), style = MaterialTheme.typography.bodyLarge)
        Text(
            request.digits,
            fontSize = 96.sp,
            lineHeight = 112.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp)
                    .testTag(DeviceSetupTags.DIGITS)
                    .semantics { contentDescription = spoken },
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            if (until != null) Note(stringResource(R.string.setup_waiting_until, until))
        }
        SideButton(stringResource(R.string.cancel), callbacks.onStopWaiting)
    }
}

@Composable
private fun NotLetIn(
    expired: Boolean,
    state: DeviceSetupState,
    callbacks: DeviceSetupCallbacks,
) {
    Page(
        stringResource(if (expired) R.string.setup_expired_title else R.string.setup_refused_title),
        callbacks.onSignOut,
        callbacks.onChooseAgain,
    ) {
        Text(
            stringResource(if (expired) R.string.setup_expired_text else R.string.setup_refused_text),
            style = MaterialTheme.typography.bodyLarge,
        )
        Problem(state.problem)
        MainButton(stringResource(R.string.setup_ask_again), callbacks.onAskAnotherDevice, busy = state.isBusy)
        SideButton(stringResource(R.string.setup_other_ways), callbacks.onChooseAgain, !state.isBusy)
    }
}

@Composable
private fun Entry(
    earlier: ParkedMailbox?,
    state: DeviceSetupState,
    typing: MailKeyTyping,
    filling: MailKeyFilling,
    callbacks: DeviceSetupCallbacks,
) {
    val title = if (earlier == null) R.string.mail_key_title else R.string.mail_key_earlier_title
    // From a mailbox in use there is no choice to go back to: the phone finds out again where it stands.
    val back = if (earlier == null) callbacks.onChooseAgain else callbacks.onRetry
    Page(stringResource(title), callbacks.onSignOut.takeIf { earlier == null }, back) {
        Text(
            stringResource(if (earlier == null) R.string.mail_key_enter_hint else R.string.mail_key_enter_earlier),
            style = MaterialTheme.typography.bodyLarge,
        )
        MailKeyField(
            state.account.orEmpty(),
            typing,
            filling,
            state.problem,
            !state.isBusy,
            callbacks.onEnter,
            label = if (earlier == null) R.string.mail_key_label else R.string.mail_key_earlier_label,
        )
        MainButton(
            stringResource(if (earlier == null) R.string.setup_continue else R.string.security_earlier_bring),
            callbacks.onEnter,
            Modifier.testTag(DeviceSetupTags.CONTINUE),
            enabled = typing.text.isNotBlank(),
            busy = state.isBusy,
        )
        SideButton(
            stringResource(if (earlier == null) R.string.setup_other_ways else R.string.cancel),
            back,
            !state.isBusy,
        )
    }
}

/** What stays and what is set aside, in numbers, before the one button. */
@Composable
private fun NothingLeft(
    summary: StartOverSummary,
    state: DeviceSetupState,
    callbacks: DeviceSetupCallbacks,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val setAside = SecurityWords.setAside(summary)
    Page(stringResource(R.string.setup_over_title), callbacks.onSignOut, callbacks.onChooseAgain) {
        Text(stringResource(R.string.setup_over_text), style = MaterialTheme.typography.bodyLarge)
        SecurityWords.comesBack(summary)?.let {
            SectionTitle(stringResource(R.string.setup_over_back))
            Card { Line(it) }
        }
        if (setAside.isNotEmpty()) {
            SectionTitle(stringResource(R.string.setup_over_only_here))
            Card {
                setAside.forEachIndexed { index, line ->
                    if (index > 0) HorizontalDivider()
                    Line(line)
                }
            }
        }
        Note(stringResource(R.string.setup_over_aside))
        Problem(state.problem)
        Card {
            ActionRow(
                stringResource(R.string.setup_over_button),
                icon = null,
                onClick = { asking = true },
                modifier = Modifier.testTag(DeviceSetupTags.START_OVER),
                enabled = !state.isBusy,
                destructive = true,
            )
            HorizontalDivider()
            ActionRow(stringResource(R.string.setup_go_back), null, callbacks.onChooseAgain, enabled = !state.isBusy)
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.setup_over_confirm_title)) },
            text = { Text(stringResource(R.string.setup_over_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        callbacks.onStartOver()
                    },
                    modifier = Modifier.testTag(DeviceSetupTags.CONFIRM_START_OVER),
                ) { Text(stringResource(R.string.setup_over_button), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Reopening(
    parked: ParkedMailbox,
    state: DeviceSetupState,
    callbacks: DeviceSetupCallbacks,
) {
    Page(stringResource(R.string.setup_earlier_title), callbacks.onSignOut) {
        Text(
            stringResource(R.string.setup_earlier_text, MailFormat.day(parked.parkedAt)),
            style = MaterialTheme.typography.bodyLarge,
        )
        MainButton(stringResource(R.string.setup_earlier_bring), callbacks.onReopen, busy = state.isBusy)
        SideButton(stringResource(R.string.setup_earlier_leave), callbacks.onLeaveEarlier, !state.isBusy)
        Problem(state.problem)
        Note(stringResource(R.string.setup_earlier_note))
    }
}

/** One line of a [Card] that says something and does nothing. */
@Composable
internal fun Line(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

/** Unlocking takes two short requests; only a wait longer than this is worth words. */
private const val SLOW_MS = 800L
