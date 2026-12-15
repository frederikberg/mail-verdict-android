package com.frederikberg.mailverdict.contract

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * How much of this month's allowance the person has used; [limited] false means there is none to run out of
 * (no limit is set, or their own key pays). [usedEur] is what the chats counted against the allowance cost this
 * month, for display only; null where a model used has no price.
 */
@Serializable
data class AssistantAllowance(
    val exhausted: Boolean,
    val limited: Boolean,
    @SerialName("resets_at") val resetsAt: String,
    @SerialName("used_fraction") val usedFraction: Double,
    @SerialName("used_eur") val usedEur: Double? = null,
)

/**
 * The person's own Anthropic key, never the key itself: whether one is stored and its last four characters
 * ([hint] is null when it is stored but can no longer be read). [usedEur] is what chats billed to it cost this
 * month, null where a model used has no price. [applies] false means the server's assistant runs on another
 * provider than Anthropic: a stored key is kept but not used, the allowance applies, and none can be added.
 */
@Serializable
data class AssistantKeyStatus(
    val configured: Boolean,
    val applies: Boolean,
    val hint: String? = null,
    @SerialName("used_eur") val usedEur: Double? = null,
)

/** `PUT /me/assistant-key`: the key travels only in this request. */
@Serializable
data class AssistantKeyUpdate(
    val key: String,
) {
    override fun toString(): String = "AssistantKeyUpdate(key=…)"
}

/** Why accounts cannot be added through the assistant although it answers; [text] is the notice to show. */
@Serializable
data class AssistantSetupUnavailable(
    val reason: String,
    val text: String,
)

/**
 * `GET /assistant`: what the app needs before it shows the assistant at all. [provider] names the company
 * the person's words and mail go to, for the notice shown before the first chat; [providerNoticePending]
 * is the server's answer to whether that notice is due (the person has not acknowledged this provider), always false
 * while [provider] is null.
 */
@Serializable
data class AssistantState(
    val allowance: AssistantAllowance,
    @SerialName("attachment_content_types") val attachmentContentTypes: List<String>,
    val available: Boolean,
    @SerialName("max_attachment_bytes") val maxAttachmentBytes: Long,
    @SerialName("own_key") val ownKey: AssistantKeyStatus,
    val provider: String? = null,
    @SerialName("provider_notice_pending") val providerNoticePending: Boolean,
    @SerialName("setup_unavailable") val setupUnavailable: AssistantSetupUnavailable? = null,
    @SerialName("unavailable_reason") val unavailableReason: AssistantUnavailableReason? = null,
    @SerialName("waiting_chats") val waitingChats: Int,
    @SerialName("web_lookup") val webLookup: Boolean,
)

/** Where a chat was opened from, and on what. The server turns it into the assistant's instruction; the app sends none. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ChatStarter(
    @EncodeDefault val kind: ChatStarterKind = ChatStarterKind.Blank,
    @SerialName("message_id") val messageId: String? = null,
    val intent: ChatStarterIntent? = null,
    val email: String? = null,
    val url: String? = null,
    val username: String? = null,
    @SerialName("account_id") val accountId: String? = null,
    @SerialName("dav_account_id") val davAccountId: String? = null,
)

/** A chat as its row in the list; [version] is its item change counter. */
@Serializable
data class ChatSummary(
    val id: String,
    val title: String,
    @SerialName("title_is_auto") val titleIsAuto: Boolean,
    val preview: String,
    @SerialName("starter_kind") val starterKind: ChatStarterKind,
    val status: ChatStatus,
    @SerialName("waiting_item_id") val waitingItemId: String? = null,
    val version: Int,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

/** A secret of a chat: its name and what became of it, never its value. */
@Serializable
data class ChatSecret(
    val name: String,
    val state: ChatSecretState,
    @SerialName("used_for") val usedFor: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("expires_at") val expiresAt: String,
)

/**
 * A chat with what its screen needs beyond the items. [origin] is the chip of what it was opened on;
 * [contextTokens] of [compactAtTokens] is how full the assistant's view of the chat is.
 */
@Serializable
data class ChatDetail(
    val id: String,
    val title: String,
    @SerialName("title_is_auto") val titleIsAuto: Boolean,
    val preview: String,
    val starter: ChatStarter,
    @SerialName("starter_kind") val starterKind: ChatStarterKind,
    val status: ChatStatus,
    @SerialName("waiting_item_id") val waitingItemId: String? = null,
    val version: Int,
    val origin: Chip? = null,
    val secrets: List<ChatSecret> = emptyList(),
    @SerialName("context_tokens") val contextTokens: Int? = null,
    @SerialName("compact_at_tokens") val compactAtTokens: Int,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

/** A page of chats, newest activity first; [nextCursor] is null on the last page. */
@Serializable
data class ChatList(
    val chats: List<ChatSummary>,
    @SerialName("next_cursor") val nextCursor: String? = null,
)

/**
 * A chat's items in transcript order. [version] is the chat's change counter at the time of the read:
 * reading again with `since_version` set to it returns exactly what changed afterwards.
 */
@Serializable
data class ItemsPage(
    val items: List<AssistantItem>,
    val version: Int,
    @SerialName("has_more") val hasMore: Boolean = false,
)

/** A value typed into a key field: travels only in the request that stores it. */
@Serializable
data class SecretInput(
    val name: String,
    val value: String,
) {
    override fun toString(): String = "SecretInput(name=$name)"
}

/** `POST /assistant/chats`. [clientId] makes a repeat of the same attempt answer with the chat the first one made. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ChatCreateRequest(
    @EncodeDefault val starter: ChatStarter = ChatStarter(),
    val text: String? = null,
    val secrets: List<SecretInput> = emptyList(),
    val timezone: String? = null,
    @SerialName("client_id") val clientId: String? = null,
)

/** Renames a chat. */
@Serializable
data class ChatUpdateRequest(
    val title: String,
)

/** Says something in a chat; an open confirmation, send preview or rule proposal is declined by it. */
@Serializable
data class MessageCreateRequest(
    val text: String,
    @SerialName("attachment_ids") val attachmentIds: List<String> = emptyList(),
    val timezone: String? = null,
    @SerialName("client_id") val clientId: String? = null,
)

/** The message as its item, and the chat now working on it. */
@Serializable
data class MessageAccepted(
    val chat: ChatSummary,
    val item: UserMessageItem,
)

/** Presses a button of a waiting item: [decision] is the action's id. */
@Serializable
data class ItemAnswerRequest(
    val decision: String,
    @SerialName("row_ids") val rowIds: List<String>? = null,
    @SerialName("from_identity_id") val fromIdentityId: String? = null,
)

/** Takes back rows of a receipt; every row that can be when [rowIds] is null. */
@Serializable
data class ItemUndoRequest(
    @SerialName("row_ids") val rowIds: List<String>? = null,
)

/** The value for a named secret of a chat. */
@Serializable
data class SecretSetRequest(
    val value: String,
) {
    override fun toString(): String = "SecretSetRequest(value=…)"
}

/**
 * What the assistant keeps in mind about the person, as plain text they can edit: [body] is what they wrote
 * themselves, [assistantBody] what the assistant wrote down on its own, one line each.
 */
@Serializable
data class AssistantNotes(
    val body: String,
    @SerialName("assistant_body") val assistantBody: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** Replaces the notes; a null [body] or [assistantBody] is left out of the request and keeps what is stored. */
@Serializable
data class AssistantNotesUpdate(
    val body: String? = null,
    @SerialName("assistant_body") val assistantBody: String? = null,
)

/** One call behind an item, for the technical details view; [result] is shortened by the server. */
@Serializable
data class ToolCallDetail(
    val tool: String,
    val arguments: Map<String, JsonElement>,
    val result: String,
    @SerialName("is_error") val isError: Boolean = false,
    @SerialName("started_at") val startedAt: String,
    @SerialName("duration_ms") val durationMs: Int? = null,
)

/** What "Show technical details" adds to one item: the model, the tokens of that step and the calls. */
@Serializable
data class ItemDetails(
    @SerialName("item_id") val itemId: String,
    val model: String? = null,
    @SerialName("input_tokens") val inputTokens: Int? = null,
    @SerialName("output_tokens") val outputTokens: Int? = null,
    val calls: List<ToolCallDetail> = emptyList(),
)

/** `assistant.chat`: a chat was opened or its row changed. */
@Serializable
data class AssistantChatEvent(
    val chat: ChatSummary,
)

/** `assistant.chat_deleted`. */
@Serializable
data class AssistantChatDeletedEvent(
    @SerialName("chat_id") val chatId: String,
)

/** `assistant.item`: an item arrives whole; the app keeps whichever copy has the higher version. */
@Serializable
data class AssistantItemEvent(
    @SerialName("chat_id") val chatId: String,
    val item: AssistantItem,
)

/** `assistant.secrets`: a chat's secrets, by name and state. */
@Serializable
data class AssistantSecretsEvent(
    @SerialName("chat_id") val chatId: String,
    val secrets: List<ChatSecret>,
)

/** `assistant.notes`: the caller's notes changed. */
@Serializable
data class AssistantNotesEvent(
    @SerialName("updated_at") val updatedAt: String,
)
