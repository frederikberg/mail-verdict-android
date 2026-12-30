package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.contract.OutboxResponse
import com.frederikberg.mailverdict.contract.RepeatedSend
import com.frederikberg.mailverdict.kit.api.OutboxCreateResult
import com.frederikberg.mailverdict.kit.net.ApiError

/**
 * An answer to Send or Save Draft that is no success. A request whose answer was lost is made again under the same
 * key, and the server then answers with the message the first one made; in each of these cases the text in hand is
 * in no other place.
 */
sealed interface Unaccepted {
    data class GivenUp(
        val row: OutboxResponse,
    ) : Unaccepted

    /** Taken back on another device before it went out. */
    data object TakenBack : Unaccepted

    /** The first one holds an earlier version; [wentOut] while it is sent, false while it is on its way. */
    data class Changed(
        val wentOut: Boolean,
    ) : Unaccepted
}

/** Null where the server has what the request carries. The order of the questions is the contract's. */
val OutboxCreateResult.unaccepted: Unaccepted?
    get() =
        when (this) {
            is OutboxCreateResult.Sent ->
                when {
                    row.status == GIVEN_UP -> Unaccepted.GivenUp(row)
                    row.repeated == RepeatedSend.Different -> Unaccepted.Changed(row.status == SENT)
                    else -> null
                }
            is OutboxCreateResult.Pending ->
                when {
                    send.cancelledAt != null -> Unaccepted.TakenBack
                    send.repeated == RepeatedSend.Different -> Unaccepted.Changed(wentOut = false)
                    else -> null
                }
        }

/** The refusal a key gets once the server has emptied the message it had taken back. */
val ApiError.isTakenBack: Boolean
    get() = this is ApiError.Detail && statusCode == CONFLICT && detail.startsWith("This message was taken back")

private const val GIVEN_UP = "dead"
private const val SENT = "sent"
private const val CONFLICT = 409
