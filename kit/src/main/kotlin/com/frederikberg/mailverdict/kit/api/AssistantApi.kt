package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.AssistantItem
import com.frederikberg.mailverdict.contract.AssistantKeyStatus
import com.frederikberg.mailverdict.contract.AssistantKeyUpdate
import com.frederikberg.mailverdict.contract.AssistantNotes
import com.frederikberg.mailverdict.contract.AssistantNotesUpdate
import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.AttachmentInfo
import com.frederikberg.mailverdict.contract.ChatCreateRequest
import com.frederikberg.mailverdict.contract.ChatDetail
import com.frederikberg.mailverdict.contract.ChatList
import com.frederikberg.mailverdict.contract.ChatSecret
import com.frederikberg.mailverdict.contract.ChatSummary
import com.frederikberg.mailverdict.contract.ChatUpdateRequest
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ItemAnswerRequest
import com.frederikberg.mailverdict.contract.ItemDetails
import com.frederikberg.mailverdict.contract.ItemUndoRequest
import com.frederikberg.mailverdict.contract.ItemsPage
import com.frederikberg.mailverdict.contract.MessageAccepted
import com.frederikberg.mailverdict.contract.MessageCreateRequest
import com.frederikberg.mailverdict.contract.SecretSetRequest
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.FormFile
import com.frederikberg.mailverdict.kit.net.MultipartForm
import com.frederikberg.mailverdict.kit.net.RawBody
import com.frederikberg.mailverdict.kit.net.sendForm
import java.net.URLEncoder

/** Whether the assistant can answer the caller, their allowance, and how many chats wait for them. */
suspend fun ApiClient.getAssistantState(): AssistantState = send(AssistantState.serializer(), "/assistant")

/** The caller's chats, newest activity first. */
suspend fun ApiClient.listAssistantChats(
    cursor: String? = null,
    limit: Int? = null,
): ChatList = send(ChatList.serializer(), "/assistant/chats", query = query("cursor" to cursor, "limit" to limit))

/** Opens a chat; with text the assistant starts at once, and secrets are stored before it does. */
suspend fun ApiClient.createAssistantChat(request: ChatCreateRequest): ChatDetail =
    send(
        ChatDetail.serializer(),
        "/assistant/chats",
        method = "POST",
        body = encode(ChatCreateRequest.serializer(), request),
    )

suspend fun ApiClient.getAssistantChat(chatId: String): ChatDetail =
    send(ChatDetail.serializer(), "/assistant/chats/$chatId")

suspend fun ApiClient.renameAssistantChat(
    chatId: String,
    title: String,
): ChatSummary =
    send(
        ChatSummary.serializer(),
        "/assistant/chats/$chatId",
        method = "PATCH",
        body = encode(ChatUpdateRequest.serializer(), ChatUpdateRequest(title)),
    )

suspend fun ApiClient.deleteAssistantChat(chatId: String) = sendNoContent("/assistant/chats/$chatId", "DELETE")

/**
 * A chat's items in transcript order: the newest page with neither parameter, older ones with
 * [beforeSeq], and everything added or changed after [sinceVersion] when catching up.
 */
suspend fun ApiClient.listAssistantItems(
    chatId: String,
    sinceVersion: Int? = null,
    beforeSeq: Int? = null,
    limit: Int? = null,
): ItemsPage =
    send(
        ItemsPage.serializer(),
        "/assistant/chats/$chatId/items",
        query = query("since_version" to sinceVersion, "before_seq" to beforeSeq, "limit" to limit),
    )

/** Says something; a refused message is not stored, so the caller keeps the text. */
suspend fun ApiClient.sendAssistantMessage(
    chatId: String,
    request: MessageCreateRequest,
): MessageAccepted =
    send(
        MessageAccepted.serializer(),
        "/assistant/chats/$chatId/messages",
        method = "POST",
        body = encode(MessageCreateRequest.serializer(), request),
    )

/** Uploads an image or a PDF for a later message of the chat to name in its `attachment_ids`. */
suspend fun ApiClient.uploadAssistantAttachment(
    chatId: String,
    filename: String,
    contentType: String,
    data: ByteArray,
): AttachmentInfo =
    sendForm(
        AttachmentInfo.serializer(),
        "/assistant/chats/$chatId/attachments",
        MultipartForm.build(fields = emptyList(), files = listOf(FormFile("file", filename, contentType, data))),
    )

/** The bytes of a file a message of the chat carries. */
suspend fun ApiClient.getAssistantAttachment(
    chatId: String,
    attachmentId: String,
): RawBody = sendRaw("/assistant/chats/$chatId/attachments/$attachmentId")

/** Ends the run; what was changed stays, as receipts. */
suspend fun ApiClient.stopAssistantChat(chatId: String): ChatSummary =
    send(ChatSummary.serializer(), "/assistant/chats/$chatId/stop", method = "POST")

/** Summarises earlier messages for the assistant now; the transcript is never shortened. */
suspend fun ApiClient.compactAssistantChat(chatId: String): ChatSummary =
    send(ChatSummary.serializer(), "/assistant/chats/$chatId/compact", method = "POST")

/** Presses a button of a waiting item; the first answer from any device wins. */
suspend fun ApiClient.answerAssistantItem(
    chatId: String,
    itemId: String,
    request: ItemAnswerRequest,
): AssistantItem =
    send(
        AssistantItem.serializer(),
        "/assistant/chats/$chatId/items/$itemId/answer",
        method = "POST",
        body = encode(ItemAnswerRequest.serializer(), request),
    )

/** Takes back rows of a receipt. */
suspend fun ApiClient.undoAssistantReceipt(
    chatId: String,
    itemId: String,
    request: ItemUndoRequest,
): AssistantItem =
    send(
        AssistantItem.serializer(),
        "/assistant/chats/$chatId/items/$itemId/undo",
        method = "POST",
        body = encode(ItemUndoRequest.serializer(), request),
    )

/** The calls, model and tokens behind one item. */
suspend fun ApiClient.getAssistantItemDetails(
    chatId: String,
    itemId: String,
): ItemDetails = send(ItemDetails.serializer(), "/assistant/chats/$chatId/items/$itemId/details")

/** Stores a value typed into a key field under [name]; nothing ever reads it back. */
suspend fun ApiClient.setAssistantSecret(
    chatId: String,
    name: String,
    value: String,
): ChatSecret =
    send(
        ChatSecret.serializer(),
        "/assistant/chats/$chatId/secrets/${URLEncoder.encode(name, Charsets.UTF_8).replace("+", "%20")}",
        method = "PUT",
        body = encode(SecretSetRequest.serializer(), SecretSetRequest(value)),
    )

/** Forgets a chat secret's value; the secret then reads `removed`. An account already using it keeps its own copy. */
suspend fun ApiClient.deleteAssistantSecret(
    chatId: String,
    name: String,
) = sendNoContent(
    "/assistant/chats/$chatId/secrets/${URLEncoder.encode(name, Charsets.UTF_8).replace("+", "%20")}",
    "DELETE",
)

/** Stores the person's own Anthropic key after the provider accepted it; their chats are billed to it from then on. */
suspend fun ApiClient.putAssistantKey(key: String): AssistantKeyStatus =
    send(
        AssistantKeyStatus.serializer(),
        "/me/assistant-key",
        method = "PUT",
        body = encode(AssistantKeyUpdate.serializer(), AssistantKeyUpdate(key)),
    )

/** Removes the person's own key: their chats go back to the server's key and the monthly allowance. */
suspend fun ApiClient.deleteAssistantKey(): AssistantKeyStatus =
    send(AssistantKeyStatus.serializer(), "/me/assistant-key", method = "DELETE")

suspend fun ApiClient.getAssistantNotes(): AssistantNotes = send(AssistantNotes.serializer(), "/assistant/notes")

/** Replaces the person's part unless [body] is null and the assistant's unless [assistantBody] is null. */
suspend fun ApiClient.updateAssistantNotes(
    body: String? = null,
    assistantBody: String? = null,
): AssistantNotes =
    send(
        AssistantNotes.serializer(),
        "/assistant/notes",
        method = "PUT",
        body = encode(AssistantNotesUpdate.serializer(), AssistantNotesUpdate(body, assistantBody)),
    )

/** One contact, for the read-only sheet a contact chip opens. */
suspend fun ApiClient.getContact(contactId: String): ContactResponse =
    send(ContactResponse.serializer(), "/contacts/$contactId")
