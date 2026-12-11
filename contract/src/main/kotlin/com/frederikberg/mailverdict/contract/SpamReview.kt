package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One message the classifier calls spam that nobody has ruled on yet, with the verdict that put it there. */
@Serializable
data class SpamReviewItem(
    @SerialName("message_id") val messageId: String,
    @SerialName("account_id") val accountId: String,
    @SerialName("folder_id") val folderId: String,
    /** Whether the message already sits in the Junk folder. */
    @SerialName("is_junk") val isJunk: Boolean,
    val subject: String? = null,
    @SerialName("from_addr") val fromAddr: String? = null,
    /** The SMTP envelope sender (Return-Path), which can differ from [fromAddr]. */
    @SerialName("envelope_sender") val envelopeSender: String? = null,
    @SerialName("received_at") val receivedAt: String? = null,
    val snippet: String? = null,
    @SerialName("verdict_id") val verdictId: String,
    @SerialName("model_used") val modelUsed: String? = null,
    val reasoning: String? = null,
    @SerialName("verdict_created_at") val verdictCreatedAt: String,
)

/** `GET /verdicts/spam-review`: one page, newest verdict first; [nextCursor] is the `before` of the next page. */
@Serializable
data class SpamReviewListResponse(
    val items: List<SpamReviewItem>,
    @SerialName("has_more") val hasMore: Boolean,
    @SerialName("next_cursor") val nextCursor: String? = null,
)
