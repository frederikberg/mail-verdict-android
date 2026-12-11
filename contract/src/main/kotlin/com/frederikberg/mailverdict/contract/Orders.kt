package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What an entry is: somewhere to be on a date (`ticket`), goods or a one-off service (`order`), or anything else. */
@Serializable
@JvmInline
value class OrderKind(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Ticket = OrderKind("ticket")
        val Order = OrderKind("order")
        val Other = OrderKind("other")
        val known: Set<String> = setOf(Ticket.raw, Order.raw, Other.raw)
    }
}

/** What a key fact is; a kind this app does not know reads like `other`. */
@Serializable
@JvmInline
value class OrderFactKind(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val OrderNumber = OrderFactKind("order_number")
        val BookingCode = OrderFactKind("booking_code")
        val TicketNumber = OrderFactKind("ticket_number")
        val InvoiceNumber = OrderFactKind("invoice_number")
        val TrackingNumber = OrderFactKind("tracking_number")
        val Date = OrderFactKind("date")
        val Time = OrderFactKind("time")
        val Amount = OrderFactKind("amount")
        val Place = OrderFactKind("place")
        val Seat = OrderFactKind("seat")
        val Person = OrderFactKind("person")
        val Code = OrderFactKind("code")
        val Link = OrderFactKind("link")
        val Other = OrderFactKind("other")
        val known: Set<String> =
            setOf(
                OrderNumber,
                BookingCode,
                TicketNumber,
                InvoiceNumber,
                TrackingNumber,
                Date,
                Time,
                Amount,
                Place,
                Seat,
                Person,
                Code,
                Link,
                Other,
            ).map { it.raw }.toSet()
    }
}

/** Where an order's mail is: still in the mailbox, in the glacier, or gone (a snapshot that cannot be opened). */
@Serializable
@JvmInline
value class OrderMailLocation(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Mailbox = OrderMailLocation("mailbox")
        val Glacier = OrderMailLocation("glacier")
        val Gone = OrderMailLocation("gone")
        val known: Set<String> = setOf(Mailbox.raw, Glacier.raw, Gone.raw)
    }
}

/** Whether a document is an attachment of one of the order's mails or a file added by hand. */
@Serializable
@JvmInline
value class OrderDocumentSource(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Mail = OrderDocumentSource("mail")
        val File = OrderDocumentSource("file")
        val known: Set<String> = setOf(Mail.raw, File.raw)
    }
}

/** Where an added file stands: `pending` until the orders queue placed it, then `attached` or `failed`. */
@Serializable
@JvmInline
value class OrderFileState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Pending = OrderFileState("pending")
        val Attached = OrderFileState("attached")
        val Failed = OrderFileState("failed")
        val known: Set<String> = setOf(Pending.raw, Attached.raw, Failed.raw)
    }
}

/** One row of the orders list: everything a screen draws without opening the order. Day fields are `YYYY-MM-DD`. */
@Serializable
data class OrderListItem(
    val id: String,
    val merchant: String,
    val subject: String,
    val status: String,
    val title: String,
    @SerialName("is_open") val isOpen: Boolean,
    val icon: String,
    @SerialName("summary_preview") val summaryPreview: String,
    @SerialName("first_mail_at") val firstMailAt: String? = null,
    @SerialName("last_mail_at") val lastMailAt: String? = null,
    @SerialName("mail_count") val mailCount: Int,
    @SerialName("account_ids") val accountIds: List<String> = emptyList(),
    @SerialName("text_stale") val textStale: Boolean = false,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    /** A sealed order takes no further mail. */
    @SerialName("is_sealed") val isSealed: Boolean = false,
    /** Who decided [isOpen]: `ai`, `user` or `auto`. */
    @SerialName("open_set_by") val openSetBy: String = "ai",
    @SerialName("expected_until") val expectedUntil: String? = null,
    val kind: OrderKind = OrderKind.Order,
    @SerialName("kind_set_by") val kindSetBy: String = "ai",
    @SerialName("event_start") val eventStart: String? = null,
    @SerialName("event_end") val eventEnd: String? = null,
    /** The day the entry sits on in the ticket timeline, decided by the server. */
    @SerialName("timeline_date") val timelineDate: String? = null,
    @SerialName("first_activity_at") val firstActivityAt: String? = null,
    @SerialName("last_activity_at") val lastActivityAt: String? = null,
    /** Files a person added by hand; mails are [mailCount]. */
    @SerialName("file_count") val fileCount: Int = 0,
)

@Serializable
data class OrderListResponse(
    val items: List<OrderListItem>,
    @SerialName("has_more") val hasMore: Boolean,
    @SerialName("next_cursor") val nextCursor: String? = null,
)

/** A scannable code of a fact, drawn by the server; [imageUrl] is a server path with the `/api` prefix. */
@Serializable
data class OrderCodeOut(
    val format: String,
    /** The printable payload, or null for a binary one. */
    @SerialName("payload_text") val payloadText: String? = null,
    @SerialName("image_url") val imageUrl: String,
    val page: Int? = null,
)

/** One typed key fact of an order, in display order. */
@Serializable
data class OrderFactOut(
    val id: String,
    val kind: OrderFactKind = OrderFactKind.Other,
    val label: String,
    val value: String,
    val carrier: String? = null,
    /** Built by the server for a tracking number with a known carrier. */
    @SerialName("tracking_url") val trackingUrl: String? = null,
    val code: OrderCodeOut? = null,
    @SerialName("document_id") val documentId: String? = null,
)

/** One mail of an order; a `gone` one has no [messageId] and shows as a snapshot taken when it was attached. */
@Serializable
data class OrderMailOut(
    /** The mail's own row in the order, which detaching names; never the message id. */
    val key: String,
    @SerialName("account_id") val accountId: String,
    @SerialName("message_id") val messageId: String? = null,
    @SerialName("thread_id") val threadId: String? = null,
    val location: OrderMailLocation = OrderMailLocation.Mailbox,
    @SerialName("folder_id") val folderId: String? = null,
    @SerialName("is_seen") val isSeen: Boolean? = null,
    val subject: String,
    @SerialName("from_addr") val fromAddr: String,
    @SerialName("received_at") val receivedAt: String,
    @SerialName("attached_by") val attachedBy: String,
) {
    val isGone: Boolean get() = location == OrderMailLocation.Gone
}

/** A readable attachment of one of the order's mails, or a file added by hand. */
@Serializable
data class OrderDocumentOut(
    val id: String,
    val source: OrderDocumentSource = OrderDocumentSource.Mail,
    @SerialName("message_id") val messageId: String? = null,
    @SerialName("attachment_id") val attachmentId: String? = null,
    @SerialName("file_id") val fileId: String? = null,
    val filename: String,
    @SerialName("content_type") val contentType: String,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("received_at") val receivedAt: String,
    @SerialName("page_count") val pageCount: Int? = null,
    val method: String = "none",
    @SerialName("barcode_count") val barcodeCount: Int = 0,
    /** A server path with the `/api` prefix; null when the mail it belongs to is gone. */
    @SerialName("download_url") val downloadUrl: String? = null,
) {
    val isFile: Boolean get() = source == OrderDocumentSource.File
}

@Serializable
data class OrderFileStatus(
    @SerialName("file_id") val fileId: String,
    @SerialName("order_id") val orderId: String? = null,
    val status: OrderFileState,
    @SerialName("last_error") val lastError: String? = null,
)

@Serializable
data class OrderDetail(
    val id: String,
    val merchant: String,
    val subject: String,
    val status: String,
    val title: String,
    @SerialName("is_open") val isOpen: Boolean,
    val icon: String,
    @SerialName("summary_preview") val summaryPreview: String,
    @SerialName("first_mail_at") val firstMailAt: String? = null,
    @SerialName("last_mail_at") val lastMailAt: String? = null,
    @SerialName("mail_count") val mailCount: Int,
    @SerialName("account_ids") val accountIds: List<String> = emptyList(),
    @SerialName("text_stale") val textStale: Boolean = false,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    @SerialName("is_sealed") val isSealed: Boolean = false,
    @SerialName("open_set_by") val openSetBy: String = "ai",
    @SerialName("expected_until") val expectedUntil: String? = null,
    val kind: OrderKind = OrderKind.Order,
    @SerialName("kind_set_by") val kindSetBy: String = "ai",
    @SerialName("event_start") val eventStart: String? = null,
    @SerialName("event_end") val eventEnd: String? = null,
    @SerialName("timeline_date") val timelineDate: String? = null,
    @SerialName("first_activity_at") val firstActivityAt: String? = null,
    @SerialName("last_activity_at") val lastActivityAt: String? = null,
    @SerialName("file_count") val fileCount: Int = 0,
    val summary: String,
    /** Key facts in the server's display order. */
    val facts: List<OrderFactOut> = emptyList(),
    /** Oldest first, the server's order. */
    val mails: List<OrderMailOut> = emptyList(),
    /** Every readable attachment and every added file, newest first. */
    val documents: List<OrderDocumentOut> = emptyList(),
) {
    /** The list row this detail stands for, so a list can adopt a detail read without a second request. */
    val listItem: OrderListItem
        get() =
            OrderListItem(
                id = id,
                merchant = merchant,
                subject = subject,
                status = status,
                title = title,
                isOpen = isOpen,
                icon = icon,
                summaryPreview = summaryPreview,
                firstMailAt = firstMailAt,
                lastMailAt = lastMailAt,
                mailCount = mailCount,
                accountIds = accountIds,
                textStale = textStale,
                updatedAt = updatedAt,
                isFavorite = isFavorite,
                isSealed = isSealed,
                openSetBy = openSetBy,
                expectedUntil = expectedUntil,
                kind = kind,
                kindSetBy = kindSetBy,
                eventStart = eventStart,
                eventEnd = eventEnd,
                timelineDate = timelineDate,
                firstActivityAt = firstActivityAt,
                lastActivityAt = lastActivityAt,
                fileCount = fileCount,
            )
}

/** A person's change to an order's flags; a null field is not sent and stays as it is. */
@Serializable
data class OrderUpdateRequest(
    @SerialName("is_favorite") val isFavorite: Boolean? = null,
    /** Recorded as the person's decision, which the automatic closing leaves alone. */
    @SerialName("is_open") val isOpen: Boolean? = null,
    @SerialName("is_sealed") val isSealed: Boolean? = null,
    /** A person's choice of kind, which the model's rewrites leave alone from then on. */
    val kind: OrderKind? = null,
)

@Serializable
data class OrderDetachRequest(
    @SerialName("move_to") val moveTo: String? = null,
)

@Serializable
data class OrderCatchUpRequest(
    @SerialName("account_id") val accountId: String,
    val days: Int,
    @SerialName("dry_run") val dryRun: Boolean = false,
)

@Serializable
data class OrderCatchUpResponse(
    val considered: Int,
    val passed: Int,
    val queued: Int,
)
