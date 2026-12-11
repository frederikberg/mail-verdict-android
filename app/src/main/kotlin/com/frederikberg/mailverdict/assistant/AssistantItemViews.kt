package com.frederikberg.mailverdict.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ActivityItem
import com.frederikberg.mailverdict.contract.AssistantItem
import com.frederikberg.mailverdict.contract.AssistantRunState
import com.frederikberg.mailverdict.contract.AssistantTextItem
import com.frederikberg.mailverdict.contract.AttachmentInfo
import com.frederikberg.mailverdict.contract.ConfirmationItem
import com.frederikberg.mailverdict.contract.ConfirmationOutcome
import com.frederikberg.mailverdict.contract.ConfirmationState
import com.frederikberg.mailverdict.contract.ConnectionTestItem
import com.frederikberg.mailverdict.contract.ConnectionTestState
import com.frederikberg.mailverdict.contract.ConnectionTestStatus
import com.frederikberg.mailverdict.contract.DiffOp
import com.frederikberg.mailverdict.contract.FieldChange
import com.frederikberg.mailverdict.contract.ItemAction
import com.frederikberg.mailverdict.contract.ItemActionStyle
import com.frederikberg.mailverdict.contract.ItemAnswer
import com.frederikberg.mailverdict.contract.ItemWarning
import com.frederikberg.mailverdict.contract.ItemWarningLevel
import com.frederikberg.mailverdict.contract.NoticeItem
import com.frederikberg.mailverdict.contract.NoticeLevel
import com.frederikberg.mailverdict.contract.ReceiptIcon
import com.frederikberg.mailverdict.contract.ReceiptItem
import com.frederikberg.mailverdict.contract.ReceiptStatus
import com.frederikberg.mailverdict.contract.RuleProposalChange
import com.frederikberg.mailverdict.contract.RuleProposalItem
import com.frederikberg.mailverdict.contract.RuleProposalState
import com.frederikberg.mailverdict.contract.SecretRequestItem
import com.frederikberg.mailverdict.contract.SecretRequestState
import com.frederikberg.mailverdict.contract.SendIdentity
import com.frederikberg.mailverdict.contract.SendPreviewItem
import com.frederikberg.mailverdict.contract.SendPreviewState
import com.frederikberg.mailverdict.contract.SendRecipient
import com.frederikberg.mailverdict.contract.SummaryDividerItem
import com.frederikberg.mailverdict.contract.UnknownItem
import com.frederikberg.mailverdict.contract.UserMessageItem
import com.frederikberg.mailverdict.contract.WaitingItem
import com.frederikberg.mailverdict.kit.assistant.ReceiptLine
import com.frederikberg.mailverdict.kit.assistant.ReceiptLines
import com.frederikberg.mailverdict.kit.format.MailFormat
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the person can do to an item; [onDetails] is null unless technical details are switched on. */
class ItemCallbacks(
    val onAnswer: (item: WaitingItem, decision: String, rowIds: List<String>?, fromIdentityId: String?) -> Unit,
    val onUndo: (itemId: String, rowIds: List<String>?) -> Unit,
    val onSaveSecret: (name: String, value: String) -> Unit,
    val onUndoSend: (SendPreviewItem) -> Unit = {},
    val onDetails: ((itemId: String) -> Unit)? = null,
    val onOpenAttachment: (AttachmentInfo) -> Unit = {},
)

object AssistantItemTags {
    fun item(id: String) = "assistant-item:$id"

    fun action(
        itemId: String,
        actionId: String,
    ) = "assistant-action:$itemId:$actionId"

    fun row(id: String) = "assistant-row:$id"

    fun tick(rowId: String) = "assistant-tick:$rowId"

    fun undoSend(itemId: String) = "assistant-undo-send:$itemId"

    fun undo(rowId: String) = "assistant-undo:$rowId"

    fun unfold(rowId: String) = "assistant-unfold:$rowId"

    fun attachment(index: Int) = "assistant-attachment:$index"

    fun secretField(itemId: String) = "assistant-secret:$itemId"

    fun secretSave(itemId: String) = "assistant-secret-save:$itemId"

    fun details(itemId: String) = "assistant-details:$itemId"

    fun from(itemId: String) = "assistant-from:$itemId"
}

/** One item of the transcript, drawn by its kind; an unknown kind is its fallback line. */
@Composable
fun AssistantItemView(
    item: AssistantItem,
    busy: Boolean,
    actions: ChipActions,
    callbacks: ItemCallbacks,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag(AssistantItemTags.item(item.id)),
    ) {
        when (item) {
            is UserMessageItem -> UserMessage(item, actions, callbacks.onOpenAttachment)
            is AssistantTextItem -> AssistantText(item, actions)
            is ActivityItem -> Activity(item, actions)
            is ReceiptItem -> Receipt(item, busy, actions, callbacks)
            is ConfirmationItem -> Confirmation(item, busy, actions, callbacks)
            is SendPreviewItem -> SendPreview(item, busy, actions, callbacks)
            is RuleProposalItem -> RuleProposal(item, busy, actions, callbacks)
            is SecretRequestItem -> SecretRequest(item, busy, callbacks, actions)
            is ConnectionTestItem -> ConnectionTest(item, actions)
            is SummaryDividerItem -> SummaryDivider(item)
            is NoticeItem -> Notice(item, busy, callbacks)
            is UnknownItem -> Unknown(item)
        }
        val onDetails = callbacks.onDetails
        if (onDetails != null && item !is UserMessageItem && item !is UnknownItem) {
            TextButton(
                onClick = { onDetails(item.id) },
                modifier = Modifier.testTag(AssistantItemTags.details(item.id)),
            ) {
                Text(stringResource(R.string.assistant_details), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun UserMessage(
    item: UserMessageItem,
    actions: ChipActions,
    onOpenAttachment: (AttachmentInfo) -> Unit,
) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                ChipRow(item.chips, actions)
                item.attachments.forEachIndexed { index, attachment ->
                    // A file without an id was not kept by the server and opens nothing.
                    val opens = attachment.id != null
                    Text(
                        "📎 ${attachment.filename}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textDecoration = if (opens) TextDecoration.Underline else null,
                        modifier =
                            Modifier
                                .then(if (opens) Modifier.clickable { onOpenAttachment(attachment) } else Modifier)
                                .testTag(AssistantItemTags.attachment(index)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantText(
    item: AssistantTextItem,
    actions: ChipActions,
) {
    AssistantMarkdownText(item.text, item.chips, actions)
    if (item.streaming) {
        Text("…", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (item.sources.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 6.dp),
        ) {
            Text(
                stringResource(R.string.assistant_from_sources),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            item.sources.forEach { ChipView(it, actions) }
        }
    }
}

@Composable
private fun Activity(
    item: ActivityItem,
    actions: ChipActions,
) {
    var open by rememberSaveable(item.id) { mutableStateOf(false) }
    val canOpen = item.steps.isNotEmpty() && item.state != AssistantRunState.Running
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = if (canOpen) Modifier.clickable { open = !open } else Modifier,
    ) {
        if (item.state == AssistantRunState.Running) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        } else {
            Text(if (open) "▾" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            item.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (open || item.state == AssistantRunState.Running) {
        Column(Modifier.padding(start = 22.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item.steps.forEach { step ->
                val failed = step.state == AssistantRunState.Failed
                Text(
                    (if (failed) "✗ " else "") + step.sentence +
                        if (step.external) {
                            "  ↗ " +
                                stringResource(
                                    R.string.assistant_external_step,
                                )
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = quiet(failed),
                )
                step.error?.takeIf { failed }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                ChipRow(step.chips, actions)
            }
        }
    }
}

private fun receiptGlyph(icon: ReceiptIcon): String =
    when (icon) {
        ReceiptIcon.Move -> "📁"
        ReceiptIcon.Flag -> "⭐"
        ReceiptIcon.Tag -> "🏷️"
        ReceiptIcon.Read -> "✓"
        ReceiptIcon.Draft -> "📝"
        ReceiptIcon.Send -> "📤"
        ReceiptIcon.Folder -> "🗂️"
        ReceiptIcon.Event -> "📅"
        ReceiptIcon.Contact -> "👤"
        ReceiptIcon.Order -> "🎫"
        ReceiptIcon.Rule -> "⚙️"
        ReceiptIcon.Note -> "🗒️"
        ReceiptIcon.Account -> "📬"
        ReceiptIcon.Setting -> "🔧"
        ReceiptIcon.Spam -> "🚫"
        ReceiptIcon.Delete -> "🗑️"
        else -> "•"
    }

private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

private fun timeOf(iso: String?): String =
    MailFormat
        .parseInstant(iso)
        ?.atZone(ZoneId.systemDefault())
        ?.let(clock::format)
        .orEmpty()

/** A receipt line by line: one row on its own, or the rows of one call folded, unfolding on request. */
@Composable
private fun Receipt(
    item: ReceiptItem,
    busy: Boolean,
    actions: ChipActions,
    callbacks: ItemCallbacks,
) {
    val lines = remember(item.rows) { ReceiptLines.of(item.rows) }
    Card {
        lines.forEachIndexed { index, line ->
            if (index > 0) HorizontalDivider()
            ReceiptLineView(line, busy, actions) { rows -> callbacks.onUndo(item.id, rows) }
        }
    }
}

@Composable
private fun ReceiptLineView(
    line: ReceiptLine,
    busy: Boolean,
    actions: ChipActions,
    onUndo: (rowIds: List<String>) -> Unit,
) {
    val first = line.rows.first()
    var unfolded by rememberSaveable(first.id) { mutableStateOf(false) }
    val undone = line.rows.all { it.status == ReceiptStatus.Undone }
    val open = rememberBefore(line.rows.mapNotNull { MailFormat.parseInstant(it.undoUntil) }.minOrNull())
    val undoable = if (open) line.rows.filter { it.canUndo && it.status != ReceiptStatus.Undone } else emptyList()
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(vertical = 6.dp).testTag(AssistantItemTags.row(first.id)),
    ) {
        Text(receiptGlyph(first.icon))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                line.sentence,
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (first.status ==
                        ReceiptStatus.Failed
                    ) {
                        MaterialTheme.colorScheme.error
                    } else {
                        Color.Unspecified
                    },
                textDecoration = if (undone) TextDecoration.LineThrough else null,
            )
            first.error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (!line.isFolded) {
                ChipRow(first.chips, actions)
            } else if (unfolded) {
                line.rows.forEach { row ->
                    Text(row.sentence, style = MaterialTheme.typography.bodySmall)
                    ChipRow(row.chips, actions)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (undone) {
                        stringResource(R.string.assistant_undone) + " · " + timeOf(line.rows.last().at)
                    } else {
                        timeOf(line.rows.last().at)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (line.isFolded) {
                    Text(
                        if (unfolded) {
                            stringResource(R.string.assistant_receipt_fold)
                        } else {
                            stringResource(R.string.assistant_receipt_unfold, line.rows.size)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier =
                            Modifier.clickable { unfolded = !unfolded }.testTag(
                                AssistantItemTags.unfold(first.id),
                            ),
                    )
                }
            }
        }
        if (undoable.isNotEmpty()) {
            TextButton(
                onClick = { onUndo(undoable.map { it.id }) },
                enabled = !busy,
                modifier = Modifier.testTag(AssistantItemTags.undo(first.id)),
            ) {
                Text(
                    if (line.isFolded && undoable.size < line.rows.size) {
                        stringResource(R.string.assistant_undo_some, undoable.size)
                    } else {
                        stringResource(R.string.assistant_undo)
                    },
                )
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun CardTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun Warnings(warnings: List<ItemWarning>) {
    warnings.forEach { warning ->
        val danger = warning.level == ItemWarningLevel.Danger
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (danger) MaterialTheme.colorScheme.errorContainer else AssistantAmber.copy(alpha = 0.18f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                (if (danger) "⛔ " else "⚠️ ") + warning.text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (danger) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

/** The item's own buttons as the server lists them; [enabled] gates one, such as approving none of the ticked rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    item: WaitingItem,
    busy: Boolean,
    enabled: (ItemAction) -> Boolean = { true },
    onPress: (ItemAction) -> Unit,
) {
    if (item.actions.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item.actions.forEach { action ->
            val modifier = Modifier.testTag(AssistantItemTags.action(item.id, action.id))
            val isEnabled = !busy && enabled(action)
            when (action.style) {
                ItemActionStyle.Primary ->
                    Button(
                        onClick = { onPress(action) },
                        enabled = isEnabled,
                        modifier = modifier,
                    ) { Text(action.label) }
                ItemActionStyle.Destructive ->
                    Button(
                        onClick = { onPress(action) },
                        enabled = isEnabled,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        modifier = modifier,
                    ) { Text(action.label) }
                else ->
                    OutlinedButton(
                        onClick = { onPress(action) },
                        enabled = isEnabled,
                        modifier = modifier,
                    ) { Text(action.label) }
            }
        }
        if (busy) CircularProgressIndicator(Modifier.size(20.dp).align(Alignment.CenterVertically), strokeWidth = 2.dp)
    }
}

/** "Approved on Pixel · 14:02": the state in words, and who answered when. */
@Composable
private fun AnswerLine(
    state: String?,
    answer: ItemAnswer?,
) {
    if (state == null) return
    val time = timeOf(answer?.at)
    val device = answer?.device
    val text =
        when {
            device != null -> stringResource(R.string.assistant_answered_on, state, device, time)
            time.isNotEmpty() -> stringResource(R.string.assistant_answered, state, time)
            else -> state
        }
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun changeText(change: FieldChange): String =
    when {
        change.before == null -> stringResource(R.string.assistant_change_set, change.label, change.after.orEmpty())
        change.after == null -> stringResource(R.string.assistant_change_cleared, change.label, change.before.orEmpty())
        else ->
            stringResource(
                R.string.assistant_change_both,
                change.label,
                change.before.orEmpty(),
                change.after.orEmpty(),
            )
    }

@Composable
private fun More(count: Int) {
    Text(
        stringResource(R.string.assistant_more, count),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun Confirmation(
    item: ConfirmationItem,
    busy: Boolean,
    actions: ChipActions,
    callbacks: ItemCallbacks,
) {
    val open = item.state == ConfirmationState.Open
    var ticked by rememberSaveable(item.id) { mutableStateOf(item.rows.map { it.id }) }
    Card {
        CardTitle(item.title)
        Warnings(item.warnings)
        item.rows.forEach { row ->
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.testTag(AssistantItemTags.row(row.id)),
            ) {
                if (item.selectable && open) {
                    Checkbox(
                        checked = row.id in ticked,
                        onCheckedChange = { on -> ticked = if (on) ticked + row.id else ticked - row.id },
                        enabled = !busy,
                        modifier = Modifier.testTag(AssistantItemTags.tick(row.id)),
                    )
                }
                Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(row.sentence, style = MaterialTheme.typography.bodyMedium)
                    row.changes.forEach { Text(changeText(it), style = MaterialTheme.typography.bodySmall) }
                    ChipRow(row.chips, actions, totalCount = row.totalCount) { More(it) }
                    row.outcome?.let { outcome ->
                        Text(
                            listOfNotNull(outcomeWord(outcome), row.outcomeText).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color =
                                if (outcome == ConfirmationOutcome.Failed) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                }
            }
        }
        Actions(
            item,
            busy,
            enabled = { it.id != APPROVE_SELECTED || ticked.isNotEmpty() },
        ) { action ->
            callbacks.onAnswer(item, action.id, if (action.id == APPROVE_SELECTED) ticked else null, null)
        }
        AnswerLine(confirmationStateWord(item.state), item.answer)
    }
}

private const val APPROVE_SELECTED = "approve_selected"
private const val SEND = "send"

@Composable
private fun outcomeWord(outcome: ConfirmationOutcome): String? =
    when (outcome) {
        ConfirmationOutcome.Done -> stringResource(R.string.assistant_outcome_done)
        ConfirmationOutcome.Declined -> stringResource(R.string.assistant_outcome_declined)
        ConfirmationOutcome.Skipped -> stringResource(R.string.assistant_outcome_skipped)
        ConfirmationOutcome.Failed -> stringResource(R.string.assistant_outcome_failed)
        else -> null
    }

@Composable
private fun confirmationStateWord(state: ConfirmationState): String? =
    when (state) {
        ConfirmationState.Open -> null
        ConfirmationState.Approved -> stringResource(R.string.assistant_state_approved)
        ConfirmationState.PartlyApproved -> stringResource(R.string.assistant_state_partly_approved)
        ConfirmationState.Declined -> stringResource(R.string.assistant_state_declined)
        ConfirmationState.Expired -> stringResource(R.string.assistant_state_expired)
        else -> stringResource(R.string.assistant_state_answered)
    }

@Composable
private fun Recipients(
    label: String,
    recipients: List<SendRecipient>,
) {
    if (recipients.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            recipients.forEach { recipient ->
                val name = recipient.name?.takeIf { it.isNotBlank() }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (name != null) "$name <${recipient.address}>" else recipient.address,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (!recipient.known) {
                        Text(
                            stringResource(R.string.assistant_unknown_recipient),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier =
                                Modifier
                                    .background(AssistantAmber.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SendPreview(
    item: SendPreviewItem,
    busy: Boolean,
    actions: ChipActions,
    callbacks: ItemCallbacks,
) {
    val open = item.state == SendPreviewState.Open
    // An identity is keyed by its id, or by its address for the account's own address, which has none.
    var fromKey by rememberSaveable(item.id) { mutableStateOf(item.fromIdentity.key) }
    var fromMenu by remember { mutableStateOf(false) }
    val from = item.fromOptions.firstOrNull { it.key == fromKey } ?: item.fromIdentity
    Card {
        Warnings(item.warnings)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.assistant_from),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val fromText = listOfNotNull(from.name?.takeIf { it.isNotBlank() }, "<${from.address}>").joinToString(" ")
            if (open && item.fromOptions.size > 1) {
                Box {
                    Text(
                        "$fromText ▾",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { fromMenu = true }.testTag(AssistantItemTags.from(item.id)),
                    )
                    DropdownMenu(expanded = fromMenu, onDismissRequest = { fromMenu = false }) {
                        item.fromOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.address) },
                                onClick = {
                                    fromKey = option.key
                                    fromMenu = false
                                },
                            )
                        }
                    }
                }
            } else {
                Text(fromText, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Recipients(stringResource(R.string.assistant_to), item.to)
        Recipients(stringResource(R.string.assistant_cc), item.cc)
        Recipients(stringResource(R.string.assistant_bcc), item.bcc)
        item.inReplyTo?.let { chip ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.assistant_in_reply_to),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChipView(chip, actions)
            }
        }
        Text(item.subject, style = MaterialTheme.typography.titleSmall)
        HorizontalDivider()
        Text(item.bodyText, style = MaterialTheme.typography.bodyMedium)
        if (item.attachments.isNotEmpty()) {
            Text(
                stringResource(R.string.assistant_attached) + ": " +
                    item.attachments.joinToString(", ") { "${it.filename} (${MailFormat.size(it.sizeBytes)})" },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Actions(item, busy) { action ->
            val chosen = from.identityId.takeIf { action.id == SEND && from.key != item.fromIdentity.key }
            callbacks.onAnswer(item, action.id, null, chosen)
        }
        UndoSend(item, busy, callbacks)
        AnswerLine(
            when (item.state) {
                SendPreviewState.Open -> null
                SendPreviewState.Sent -> stringResource(R.string.assistant_state_sent)
                SendPreviewState.KeptAsDraft -> stringResource(R.string.assistant_state_kept)
                SendPreviewState.Editing -> stringResource(R.string.assistant_state_editing)
                SendPreviewState.Declined -> stringResource(R.string.assistant_state_declined)
                SendPreviewState.Expired -> stringResource(R.string.assistant_state_expired)
                SendPreviewState.Cancelled -> stringResource(R.string.assistant_state_cancelled)
                else -> stringResource(R.string.assistant_state_answered)
            },
            item.answer,
        )
    }
}

/** True while [until] is ahead, and always when there is none; turns false at that moment. */
@Composable
private fun rememberBefore(until: Instant?): Boolean {
    var before by remember(until) { mutableStateOf(until == null || Instant.now().isBefore(until)) }
    LaunchedEffect(until) {
        if (until == null) return@LaunchedEffect
        val left = Duration.between(Instant.now(), until).toMillis()
        if (left > 0) delay(left)
        before = false
    }
    return before
}

private val SendIdentity.key: String get() = identityId ?: address

/** The ordinary undo-send, offered while the sent mail's window is open and gone once it closes. */
@Composable
private fun UndoSend(
    item: SendPreviewItem,
    busy: Boolean,
    callbacks: ItemCallbacks,
) {
    val until = MailFormat.parseInstant(item.undoSendUntil) ?: return
    if (item.state != SendPreviewState.Sent || item.outboxId == null) return
    if (rememberBefore(until)) {
        TextButton(
            onClick = { callbacks.onUndoSend(item) },
            enabled = !busy,
            modifier = Modifier.testTag(AssistantItemTags.undoSend(item.id)),
        ) { Text(stringResource(R.string.assistant_undo_send)) }
    }
}

@Composable
private fun RuleProposal(
    item: RuleProposalItem,
    busy: Boolean,
    actions: ChipActions,
    callbacks: ItemCallbacks,
) {
    var details by rememberSaveable(item.id) { mutableStateOf(false) }
    Card {
        CardTitle(item.title)
        item.rules.forEach { rule ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${ruleChangeWord(rule.change)} · ${rule.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (rule.sentenceBefore != null && rule.sentenceAfter != null) {
                    Text(
                        rule.sentenceBefore.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = TextDecoration.LineThrough,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                (rule.sentenceAfter ?: rule.sentenceBefore)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        textDecoration = if (rule.sentenceAfter == null) TextDecoration.LineThrough else null,
                    )
                }
                if (details) DiffView(rule.diff)
            }
        }
        if (item.accounts.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.assistant_rule_applies_to),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChipRow(item.accounts, actions)
            }
        }
        item.test?.let { test ->
            Text(
                stringResource(R.string.assistant_rule_test, test.matchedAfter, test.sampleSize, test.matchedBefore),
                style = MaterialTheme.typography.bodySmall,
            )
            ChipRow(test.examples, actions)
            if (test.catchesOrigin == true) {
                Text(
                    "✓ " + stringResource(R.string.assistant_rule_catches_origin),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Warnings(item.warnings)
        Actions(item, busy) { callbacks.onAnswer(item, it.id, null, null) }
        if (item.rules.any { it.diff.isNotEmpty() }) {
            TextButton(onClick = { details = !details }) {
                Text(
                    stringResource(
                        if (details) R.string.assistant_rule_hide_details else R.string.assistant_rule_show_details,
                    ),
                )
            }
        }
        AnswerLine(
            when (item.state) {
                RuleProposalState.Open -> null
                RuleProposalState.Accepted -> stringResource(R.string.assistant_state_accepted)
                RuleProposalState.Declined -> stringResource(R.string.assistant_state_declined)
                RuleProposalState.Replaced -> stringResource(R.string.assistant_state_replaced)
                RuleProposalState.Stale -> stringResource(R.string.assistant_state_stale)
                RuleProposalState.Expired -> stringResource(R.string.assistant_state_expired)
                else -> stringResource(R.string.assistant_state_answered)
            },
            item.answer,
        )
    }
}

@Composable
private fun ruleChangeWord(change: RuleProposalChange): String =
    when (change) {
        RuleProposalChange.Added -> stringResource(R.string.assistant_rule_added)
        RuleProposalChange.Changed -> stringResource(R.string.assistant_rule_changed)
        RuleProposalChange.Moved -> stringResource(R.string.assistant_rule_moved)
        RuleProposalChange.Removed -> stringResource(R.string.assistant_rule_removed)
        else -> change.raw
    }

@Composable
private fun DiffView(rows: List<com.frederikberg.mailverdict.contract.DiffRow>) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
            .padding(6.dp),
    ) {
        rows.forEach { row ->
            if (row.op == DiffOp.Gap) {
                Text(
                    stringResource(R.string.assistant_rule_skipped_lines, row.skipped),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val (prefix, tint) =
                    when (row.op) {
                        DiffOp.Added -> "+ " to Color(0xFF2E7D32)
                        DiffOp.Removed -> "- " to MaterialTheme.colorScheme.error
                        else -> "  " to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                Text(
                    prefix + row.segments.joinToString("") { it.text },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = tint,
                )
            }
        }
    }
}

@Composable
private fun SecretRequest(
    item: SecretRequestItem,
    busy: Boolean,
    callbacks: ItemCallbacks,
    actions: ChipActions,
) {
    // Held only while typed: never saved into instance state, emptied once sent.
    var value by remember(item.id) { mutableStateOf("") }
    Card {
        Text(item.prompt, style = MaterialTheme.typography.bodyMedium)
        when (item.state) {
            SecretRequestState.Open -> {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(item.fieldLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag(AssistantItemTags.secretField(item.id)),
                )
                Text(
                    stringResource(R.string.assistant_key_stored),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            callbacks.onSaveSecret(item.secretName, value)
                            value = ""
                        },
                        enabled = !busy && value.isNotEmpty(),
                        modifier = Modifier.testTag(AssistantItemTags.secretSave(item.id)),
                    ) { Text(stringResource(R.string.assistant_save)) }
                    item.actions.forEach { action ->
                        OutlinedButton(
                            onClick = { callbacks.onAnswer(item, action.id, null, null) },
                            enabled = !busy,
                            modifier = Modifier.testTag(AssistantItemTags.action(item.id, action.id)),
                        ) { Text(action.label) }
                    }
                }
            }
            SecretRequestState.Filled ->
                Text(
                    "✓ " + stringResource(R.string.assistant_secret_saved),
                    style = MaterialTheme.typography.labelMedium,
                )
            else ->
                Text(
                    stringResource(R.string.assistant_secret_cancelled),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
        }
        item.helpUrl?.let { url ->
            TextButton(onClick = { actions.openLink(url) }) {
                Text(item.helpLabel ?: stringResource(R.string.assistant_help))
            }
        }
    }
}

@Composable
private fun ConnectionTest(
    item: ConnectionTestItem,
    actions: ChipActions,
) {
    Card {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item.state == ConnectionTestState.Running) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            }
            CardTitle(item.title)
        }
        item.rows.forEach { row ->
            val failed = row.status == ConnectionTestStatus.Failed
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when (row.status) {
                        ConnectionTestStatus.Ok -> "✓"
                        ConnectionTestStatus.Failed -> "✗"
                        ConnectionTestStatus.Pending -> "…"
                        else -> "–"
                    },
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    Text(
                        // A server name only helps when that half failed.
                        listOfNotNull(row.label, row.host?.takeIf { failed }).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        row.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = quiet(failed),
                    )
                }
            }
        }
        item.account?.let { ChipView(it, actions) }
        val synced = item.foldersSynced
        val total = item.foldersTotal
        if (synced != null && total != null && synced < total) {
            Text(
                stringResource(R.string.assistant_connection_folders, synced, total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun quiet(failed: Boolean): Color =
    if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun SummaryDivider(item: SummaryDividerItem) {
    var open by rememberSaveable(item.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HorizontalDivider(Modifier.weight(1f))
            Text(item.text, style = MaterialTheme.typography.labelMedium, color = quiet(false))
            HorizontalDivider(Modifier.weight(1f))
        }
        item.note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { open = !open }) {
            Text(stringResource(if (open) R.string.assistant_hide_summary else R.string.assistant_show_summary))
        }
        if (open) Text(item.summary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Notice(
    item: NoticeItem,
    busy: Boolean,
    callbacks: ItemCallbacks,
) {
    val color =
        when (item.level) {
            NoticeLevel.Error -> MaterialTheme.colorScheme.error
            NoticeLevel.Warning -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Text(
        (if (item.level == NoticeLevel.Warning) "⚠️ " else "") + item.text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.fillMaxWidth(),
    )
    if (item.actions.isNotEmpty()) {
        Actions(item, busy) { callbacks.onAnswer(item, it.id, null, null) }
    }
    if (item.answer != null) AnswerLine(stringResource(R.string.assistant_state_answered), item.answer)
}

@Composable
private fun Unknown(item: UnknownItem) {
    Text(
        item.fallbackText,
        style = MaterialTheme.typography.bodyMedium,
        fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
