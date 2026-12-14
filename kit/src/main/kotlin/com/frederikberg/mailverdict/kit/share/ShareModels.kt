package com.frederikberg.mailverdict.kit.share

import com.frederikberg.mailverdict.kit.orders.OrderUploadFile
import java.util.UUID
import kotlin.math.max
import kotlin.math.sqrt

/**
 * What the share screen may ask of the phone and the server before anything is sent.
 *
 * The byte limits mirror the server's configured defaults (`order_files.max_file_bytes`,
 * `outbox.max_attachment_bytes`, `outbox.max_attachments`). They exist so an obvious refusal is shown
 * before an upload, not to replace the server's answer, which stays the authority.
 */
object ShareLimits {
    /** One file, for an order or for a mail. */
    const val MAX_FILE_BYTES = 26_214_400L

    /**
     * Everything on one draft. Below the server's per-message cap because the multipart body is built
     * in memory, next to the files it carries.
     */
    const val MAX_DRAFT_BYTES = 33_554_432L
    const val MAX_DRAFT_FILES = 20

    /** Images going to Orders are fitted to this long edge: a ticket or an invoice stays readable and the upload small. */
    const val ORDERS_IMAGE_LONG_EDGE = 2_000

    /** An image converted for a mail is decoded at most this large; a full-size decode past it can exhaust the app's memory. */
    const val MAX_DECODED_PIXELS = 16_000_000L
}

/** One file ready to send. */
class ShareFile(
    val filename: String,
    val contentType: String,
    val data: ByteArray,
)

/** How an image is fitted for where it is going. */
enum class ShareFitPolicy { Orders, Draft }

/**
 * One shared item on its way out. [prepare] produces the bytes at send time, on a background thread,
 * so a batch of large files is never in memory at once; [id] makes a retry skip what an earlier
 * attempt already delivered.
 */
class ShareItem(
    val name: String,
    /** The size of the copy on the phone, for the checks before sending. Fitting an image only makes it smaller. */
    val sizeBytes: Long,
    val id: String = UUID.randomUUID().toString(),
    val prepare: (ShareFitPolicy) -> ShareFile,
)

/** What was shared, as far as it could be read; [refusal] says why something is missing, null when nothing is. */
class SharedFiles(
    val items: List<ShareItem>,
    val refusal: String?,
) {
    companion object {
        /** The note for items left out: too large to send, or not readable at all. */
        fun refusal(
            unreadable: List<String>,
            oversize: List<String>,
        ): String? {
            val parts = mutableListOf<String>()
            oversize.firstOrNull()?.let { first ->
                val rest = if (oversize.size > 1) " and ${oversize.size - 1} other file(s)" else ""
                parts += "$first$rest is larger than the server takes and was left out."
            }
            unreadable.firstOrNull()?.let { first ->
                val rest = if (unreadable.size > 1) " and ${unreadable.size - 1} other item(s)" else ""
                parts += "$first$rest could not be read."
            }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
        }
    }
}

/** Where shared files land. */
sealed interface ShareDestination {
    /** Each file goes to the orders pipeline, which reads it and places it on an entry. */
    data object Orders : ShareDestination

    /** One new draft in this account with every file attached. */
    data class Draft(
        val accountId: String,
        val accountName: String,
    ) : ShareDestination
}

/** A shared file larger than the server takes, found after preparing it. */
class ShareTooLarge(
    val name: String,
) : Exception("This file is larger than the server takes.")

/** Remembers that a send started and has not ended, so a send the process died in is reported by the next share. */
interface ShareAttemptMark {
    fun isShareAttemptSet(): Boolean

    fun setShareAttempt(inProgress: Boolean)
}

/** The account a draft was last saved in, so it is offered first next time. */
interface ShareAccountMemory {
    fun lastDraftAccount(): String?

    fun rememberDraftAccount(accountId: String)
}

/** What an image needs before it is sent. Pure, so the rules are tested without an image library. */
object ShareImagePlan {
    /** Re-encode as JPEG, scaled so the long edge is at most [maxLongEdge]; null keeps the size. */
    data class Plan(
        val maxLongEdge: Int?,
    )

    /**
     * Null means the bytes go out as they are.
     *
     * Orders reads only PNG and JPEG among images, so everything else is re-encoded, and an image larger
     * than the fit is scaled down. A mail keeps what the person shared except HEIC, which most recipients
     * cannot open; a converted one is scaled only as far as decoding it needs.
     */
    fun plan(
        contentType: String,
        filename: String,
        width: Int,
        height: Int,
        policy: ShareFitPolicy,
    ): Plan? {
        val type = contentType.lowercase()
        if (!type.startsWith("image/")) return null
        val longestEdge = max(width, height)
        return when (policy) {
            ShareFitPolicy.Orders -> {
                val convert = type != "image/png" && type != "image/jpeg"
                val scale = longestEdge > ShareLimits.ORDERS_IMAGE_LONG_EDGE
                if (!convert && !scale) null else Plan(if (scale) ShareLimits.ORDERS_IMAGE_LONG_EDGE else null)
            }
            ShareFitPolicy.Draft -> {
                if (!OrderUploadFile.needsJpegConversion(type, filename)) return null
                val pixels = width.toLong() * height
                if (pixels <= ShareLimits.MAX_DECODED_PIXELS) {
                    Plan(null)
                } else {
                    Plan((longestEdge * sqrt(ShareLimits.MAX_DECODED_PIXELS.toDouble() / pixels)).toInt())
                }
            }
        }
    }
}
