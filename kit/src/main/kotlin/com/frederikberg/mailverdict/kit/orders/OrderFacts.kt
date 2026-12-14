package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderFactKind
import com.frederikberg.mailverdict.contract.OrderFactOut
import com.frederikberg.mailverdict.contract.OrderMailOut
import java.net.URI
import java.net.URISyntaxException

/**
 * What opens when the fact is tapped: the server-built tracking page of a tracking number, or the value
 * of a link. Only ever an http or https address with a host, so a value that merely looks like a link,
 * or one that would hand something to another app, opens nothing.
 */
val OrderFactOut.linkUrl: String?
    get() {
        val candidate =
            when (kind) {
                OrderFactKind.TrackingNumber -> trackingUrl
                OrderFactKind.Link -> value
                else -> null
            }?.trim() ?: return null
        val uri =
            try {
                URI(candidate)
            } catch (_: URISyntaxException) {
                return null
            }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return null
        if (uri.host.isNullOrEmpty()) return null
        return candidate
    }

/** The model's label, or the kind's plain name when it left it out. */
val OrderFactOut.displayLabel: String
    get() = label.trim().ifEmpty { defaultLabel(kind) }

/** What copying the fact puts on the clipboard: the value, or the printable payload of a code with an empty value. */
val OrderFactOut.copyText: String?
    get() = value.ifEmpty { null } ?: code?.payloadText?.ifEmpty { null }

/** Numbers a person reads out or types, set in a monospaced face. */
val OrderFactOut.isIdentifier: Boolean
    get() =
        kind in
            setOf(
                OrderFactKind.OrderNumber,
                OrderFactKind.BookingCode,
                OrderFactKind.TicketNumber,
                OrderFactKind.InvoiceNumber,
                OrderFactKind.TrackingNumber,
            )

/** A mail the reader can open: one that is gone keeps only its snapshot in the order. */
val OrderMailOut.isOpenable: Boolean get() = messageId != null && !isGone

/** The facts that carry a scannable code, in display order. */
val OrderDetail.codeFacts: List<OrderFactOut> get() = facts.filter { it.code != null }

/** Everything but the codes, which draw as thumbnails of their own. */
val OrderDetail.detailFacts: List<OrderFactOut> get() = facts.filter { it.code == null }

private fun defaultLabel(kind: OrderFactKind): String =
    when (kind) {
        OrderFactKind.OrderNumber -> "Order"
        OrderFactKind.BookingCode -> "Booking"
        OrderFactKind.TicketNumber -> "Ticket"
        OrderFactKind.InvoiceNumber -> "Invoice"
        OrderFactKind.TrackingNumber -> "Tracking"
        OrderFactKind.Date -> "Date"
        OrderFactKind.Time -> "Time"
        OrderFactKind.Amount -> "Amount"
        OrderFactKind.Place -> "Place"
        OrderFactKind.Seat -> "Seat"
        OrderFactKind.Person -> "Person"
        OrderFactKind.Code -> "Code"
        OrderFactKind.Link -> "Link"
        else -> "Detail"
    }

/** "2 mails · 1 file": the order's mails, and the files added by hand when there are any. */
fun orderCountText(
    mailCount: Int,
    fileCount: Int,
): String {
    val mails = "$mailCount mail${if (mailCount == 1) "" else "s"}"
    return if (fileCount > 0) "$mails · $fileCount file${if (fileCount == 1) "" else "s"}" else mails
}

/**
 * The tile an order's `icon` value draws as: an emoji and the hue (degrees) of its tint. The table
 * matches the web's; a value this app does not know shows as a receipt, the server's own fallback.
 */
data class OrderIcon(
    val emoji: String,
    val hue: Float,
) {
    companion object {
        fun of(icon: String): OrderIcon =
            when (icon) {
                "package" -> OrderIcon("📦", 30f)
                "ticket" -> OrderIcon("🎫", 280f)
                "train" -> OrderIcon("🚆", 0f)
                "plane" -> OrderIcon("✈️", 210f)
                "bus" -> OrderIcon("🚌", 130f)
                "car" -> OrderIcon("🚗", 175f)
                "bed" -> OrderIcon("🛏️", 245f)
                "food" -> OrderIcon("🍽️", 35f)
                "download" -> OrderIcon("⬇️", 190f)
                "wrench" -> OrderIcon("🔧", 220f)
                else -> OrderIcon("🧾", 220f)
            }
    }
}
