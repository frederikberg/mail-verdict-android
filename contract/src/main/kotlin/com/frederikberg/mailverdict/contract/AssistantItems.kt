package com.frederikberg.mailverdict.contract

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * A pointer at one real thing, labelled by the server from that thing. [missing] is true when the thing
 * is gone: drawn greyed, opening nothing. Which of the other fields are set depends on [kind].
 */
@Serializable
data class Chip(
    val kind: ChipKind,
    val id: String,
    val label: String,
    val detail: String? = null,
    val missing: Boolean = false,
    @SerialName("account_id") val accountId: String? = null,
    @SerialName("folder_id") val folderId: String? = null,
    val date: String? = null,
    @SerialName("collection_id") val collectionId: String? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    @SerialName("starts_at") val startsAt: String? = null,
    @SerialName("ends_at") val endsAt: String? = null,
    @SerialName("all_day") val allDay: Boolean? = null,
    val color: String? = null,
    val address: String? = null,
    val dav: Boolean = false,
    val url: String? = null,
)

/** A button of an item that waits for the person; pressing it answers with [id]. */
@Serializable
data class ItemAction(
    val id: String,
    val label: String,
    val style: ItemActionStyle = ItemActionStyle.Secondary,
)

/** Who answered a waiting item, and how; [device] is the sign-in's label, or null when it has none. */
@Serializable
data class ItemAnswer(
    val decision: String,
    val at: String,
    val device: String? = null,
)

/** Something to see before saying yes, worked out by the server; [text] is what to show. */
@Serializable
data class ItemWarning(
    val code: ItemWarningCode = ItemWarningCode.Other,
    val level: ItemWarningLevel = ItemWarningLevel.Caution,
    val text: String,
    @SerialName("stage_id") val stageId: String? = null,
)

/** One field an edit changes; [before] null for a field set for the first time, [after] null for one cleared. */
@Serializable
data class FieldChange(
    val label: String,
    val before: String? = null,
    val after: String? = null,
)

/** One change waiting for a yes; [chips] are the first of [totalCount] things it touches. */
@Serializable
data class ConfirmationRow(
    val id: String,
    val sentence: String,
    val chips: List<Chip> = emptyList(),
    @SerialName("total_count") val totalCount: Int = 1,
    val changes: List<FieldChange> = emptyList(),
    val outcome: ConfirmationOutcome? = null,
    @SerialName("outcome_text") val outcomeText: String? = null,
)

/**
 * One change that was made, or could not be; [canUndo] says whether undo would take it back right now, and
 * [undoUntil] when that ends where it ends at a known time (a send's undo window). Rows sharing a [callId]
 * came from one call of the assistant's ("move these 25 mails").
 */
@Serializable
data class ReceiptRow(
    val id: String,
    val icon: ReceiptIcon = ReceiptIcon.Other,
    val sentence: String,
    val chips: List<Chip> = emptyList(),
    val status: ReceiptStatus,
    val error: String? = null,
    @SerialName("can_undo") val canUndo: Boolean = false,
    @SerialName("undo_until") val undoUntil: String? = null,
    val at: String,
    @SerialName("call_id") val callId: String? = null,
)

/**
 * One thing the assistant looked at; [external] marks a step that sent something off the server, and
 * [error] says why a failed step failed.
 */
@Serializable
data class ActivityStep(
    val id: String,
    val sentence: String,
    val chips: List<Chip> = emptyList(),
    val state: AssistantRunState,
    val external: Boolean = false,
    val error: String? = null,
)

/** One half of a sign-in test; [text] is always what to show. */
@Serializable
data class ConnectionTestRow(
    val id: ConnectionTestHalf,
    val label: String,
    val status: ConnectionTestStatus,
    val text: String,
    val host: String? = null,
    val reason: ConnectionTestFailure? = null,
)

/** Part of a diff line; [changed] marks characters that differ from the line it replaces. */
@Serializable
data class DiffSegment(
    val text: String,
    val changed: Boolean,
)

/** One row of a line diff; a gap stands for [skipped] unchanged lines. */
@Serializable
data class DiffRow(
    val op: DiffOp,
    val segments: List<DiffSegment>,
    val skipped: Int = 0,
)

/** One rule a proposal adds, changes, moves or removes, in words and as JSON for a details view. */
@Serializable
data class RuleProposalRule(
    @SerialName("stage_id") val stageId: String,
    val name: String,
    val change: RuleProposalChange,
    @SerialName("sentence_before") val sentenceBefore: String? = null,
    @SerialName("sentence_after") val sentenceAfter: String? = null,
    @SerialName("text_before") val textBefore: String? = null,
    @SerialName("text_after") val textAfter: String? = null,
    val diff: List<DiffRow> = emptyList(),
)

/** What the touched rules catch among the person's newest mails, before and after. */
@Serializable
data class RuleProposalTest(
    @SerialName("sample_size") val sampleSize: Int,
    @SerialName("matched_before") val matchedBefore: Int,
    @SerialName("matched_after") val matchedAfter: Int,
    val examples: List<Chip> = emptyList(),
    @SerialName("catches_origin") val catchesOrigin: Boolean? = null,
)

/** An address mail can be sent from; [identityId] is null for the account's own address. */
@Serializable
data class SendIdentity(
    @SerialName("identity_id") val identityId: String? = null,
    @SerialName("account_id") val accountId: String,
    val address: String,
    val name: String? = null,
)

/** A recipient of a mail about to be sent; [known] is false for an address the person never wrote to. */
@Serializable
data class SendRecipient(
    val address: String,
    val name: String? = null,
    val known: Boolean = true,
)

/** A file of a chat message, or of a mail about to be sent; [id] is set only for a chat attachment. */
@Serializable
data class AttachmentInfo(
    val id: String? = null,
    val filename: String,
    @SerialName("content_type") val contentType: String,
    @SerialName("size_bytes") val sizeBytes: Long,
)

/**
 * One entry of a chat's transcript. The kinds are a closed set the server discriminates on `kind`; a kind
 * this app does not know decodes to [UnknownItem] and is drawn as its [fallbackText]. Every sentence
 * except an [AssistantTextItem]'s is written by the server and drawn as given.
 */
@Serializable(with = AssistantItemSerializer::class)
sealed interface AssistantItem {
    val id: String
    val chatId: String
    val seq: Int
    val version: Int
    val runId: String?
    val createdAt: String
    val updatedAt: String
    val fallbackText: String
}

/** An item that waits for the person lists its own buttons. */
sealed interface WaitingItem : AssistantItem {
    val actions: List<ItemAction>
}

/** Chooses each item's model from its `kind`. */
object AssistantItemSerializer : JsonContentPolymorphicSerializer<AssistantItem>(AssistantItem::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<AssistantItem> =
        when (((element as? JsonObject)?.get("kind") as? JsonPrimitive)?.contentOrNull) {
            "user_message" -> UserMessageItem.serializer()
            "assistant_text" -> AssistantTextItem.serializer()
            "activity" -> ActivityItem.serializer()
            "receipt" -> ReceiptItem.serializer()
            "confirmation" -> ConfirmationItem.serializer()
            "send_preview" -> SendPreviewItem.serializer()
            "rule_proposal" -> RuleProposalItem.serializer()
            "secret_request" -> SecretRequestItem.serializer()
            "connection_test" -> ConnectionTestItem.serializer()
            "summary_divider" -> SummaryDividerItem.serializer()
            "notice" -> NoticeItem.serializer()
            else -> UnknownItem.serializer()
        }
}

/** What the person wrote; [chips] is what the chat was opened on, on its first message only. */
@Serializable
data class UserMessageItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "user_message",
    val text: String,
    val attachments: List<AttachmentInfo> = emptyList(),
    val chips: List<Chip> = emptyList(),
) : AssistantItem

/**
 * The assistant's own words: restricted Markdown in which `[[chip:N]]` stands for `chips[N]`; [sources]
 * is what the answer drew on. While [streaming] the text grows, each update carrying all of it.
 */
@Serializable
data class AssistantTextItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "assistant_text",
    val text: String,
    val chips: List<Chip> = emptyList(),
    val sources: List<Chip> = emptyList(),
    val streaming: Boolean = false,
) : AssistantItem

/** What the assistant is looking at: one line while running, folded into one line with [steps] afterwards. */
@Serializable
data class ActivityItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "activity",
    val state: AssistantRunState,
    val summary: String,
    val steps: List<ActivityStep> = emptyList(),
) : AssistantItem

/** Changes the assistant made, one row each, never folded into a count. */
@Serializable
data class ReceiptItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "receipt",
    val rows: List<ReceiptRow>,
) : AssistantItem

/** Changes made only after a yes; with [selectable] each row has a tick box. [actions] is empty once answered. */
@Serializable
data class ConfirmationItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "confirmation",
    val state: ConfirmationState,
    val title: String,
    val rows: List<ConfirmationRow>,
    val selectable: Boolean = false,
    val warnings: List<ItemWarning> = emptyList(),
    override val actions: List<ItemAction> = emptyList(),
    val answer: ItemAnswer? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
) : WaitingItem

/** A mail the assistant wants to send, shown whole before anything leaves; it exists as a draft. */
@Serializable
data class SendPreviewItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "send_preview",
    val state: SendPreviewState,
    @SerialName("account_id") val accountId: String,
    @SerialName("draft_message_id") val draftMessageId: String? = null,
    @SerialName("from_identity") val fromIdentity: SendIdentity,
    @SerialName("from_options") val fromOptions: List<SendIdentity> = emptyList(),
    val to: List<SendRecipient>,
    val cc: List<SendRecipient> = emptyList(),
    val bcc: List<SendRecipient> = emptyList(),
    val subject: String,
    @SerialName("body_text") val bodyText: String,
    val attachments: List<AttachmentInfo> = emptyList(),
    @SerialName("in_reply_to") val inReplyTo: Chip? = null,
    val warnings: List<ItemWarning> = emptyList(),
    override val actions: List<ItemAction> = emptyList(),
    val answer: ItemAnswer? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("outbox_id") val outboxId: String? = null,
    @SerialName("undo_send_until") val undoSendUntil: String? = null,
) : WaitingItem

/** A change to the person's rules, which exists only after `accept`; every warning is shown above the buttons. */
@Serializable
data class RuleProposalItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "rule_proposal",
    val state: RuleProposalState,
    val title: String,
    val rules: List<RuleProposalRule>,
    val accounts: List<Chip> = emptyList(),
    val test: RuleProposalTest? = null,
    val warnings: List<ItemWarning> = emptyList(),
    override val actions: List<ItemAction> = emptyList(),
    val answer: ItemAnswer? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
) : WaitingItem

/** The assistant needs a value only the person has, typed into a masked field and saved as the secret [secretName]. */
@Serializable
data class SecretRequestItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "secret_request",
    val state: SecretRequestState,
    val prompt: String,
    @SerialName("field_label") val fieldLabel: String,
    @SerialName("secret_name") val secretName: String,
    @SerialName("help_url") val helpUrl: String? = null,
    @SerialName("help_label") val helpLabel: String? = null,
    override val actions: List<ItemAction> = emptyList(),
) : WaitingItem

/** A sign-in test of an account being set up; on `passed`, [account] is the account that now exists. */
@Serializable
data class ConnectionTestItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "connection_test",
    val state: ConnectionTestState,
    val title: String,
    val rows: List<ConnectionTestRow>,
    val account: Chip? = null,
    @SerialName("folders_synced") val foldersSynced: Int? = null,
    @SerialName("folders_total") val foldersTotal: Int? = null,
) : AssistantItem

/** Everything above was summarised for the assistant; the person's view stays complete. */
@Serializable
data class SummaryDividerItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "summary_divider",
    val text: String,
    val note: String? = null,
    val summary: String,
) : AssistantItem

/** A line from the app itself; [actions] is set where it asks something and emptied once answered. */
@Serializable
data class NoticeItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String = "notice",
    val code: NoticeCode = NoticeCode.Other,
    val level: NoticeLevel = NoticeLevel.Info,
    val text: String,
    override val actions: List<ItemAction> = emptyList(),
    val answer: ItemAnswer? = null,
) : WaitingItem

/** An item of a kind this app does not know, drawn as its [fallbackText]. */
@Serializable
data class UnknownItem(
    override val id: String,
    @SerialName("chat_id") override val chatId: String,
    override val seq: Int,
    override val version: Int,
    @SerialName("run_id") override val runId: String? = null,
    @SerialName("created_at") override val createdAt: String,
    @SerialName("updated_at") override val updatedAt: String,
    @SerialName("fallback_text") override val fallbackText: String,
    val kind: String,
) : AssistantItem
