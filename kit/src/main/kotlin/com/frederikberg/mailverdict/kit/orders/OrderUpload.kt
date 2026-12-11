package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderFileState
import com.frederikberg.mailverdict.contract.OrderFileStatus
import com.frederikberg.mailverdict.kit.api.getOrderFileStatus
import com.frederikberg.mailverdict.kit.api.uploadOrderFile
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** A file ready to send: what the person picked, after [OrderUploadFile.prepared] named and typed it. */
class OrderUploadFile(
    val filename: String,
    val contentType: String,
    val data: ByteArray,
) {
    companion object {
        /**
         * The server stores HEIC but cannot read it, so a phone photo in that format is sent as JPEG:
         * true when [contentType] or the extension of [filename] says HEIC or HEIF.
         */
        fun needsJpegConversion(
            contentType: String?,
            filename: String,
        ): Boolean {
            val type = contentType?.lowercase().orEmpty()
            if (type == "image/heic" || type == "image/heif" || type == "image/heic-sequence") return true
            val extension = filename.substringAfterLast('.', "").lowercase()
            return extension == "heic" || extension == "heif"
        }

        /** `IMG_0001.HEIC` becomes `IMG_0001.jpg`. */
        fun jpegFilename(filename: String): String {
            val base = if ('.' in filename) filename.substringBeforeLast('.') else filename
            return base.ifBlank { "image" } + ".jpg"
        }

        /** A file with a name and a type even when the picker gave neither. */
        fun prepared(
            filename: String?,
            contentType: String?,
            data: ByteArray,
        ) = OrderUploadFile(
            filename?.takeIf { it.isNotBlank() } ?: "document",
            contentType?.takeIf { it.isNotBlank() } ?: "application/octet-stream",
            data,
        )
    }
}

/** How adding one file ended. */
sealed interface OrderUploadOutcome {
    /** Read and placed: in [orderId], which may be an order the server created for it. */
    data class Attached(
        val fileId: String,
        val orderId: String?,
    ) : OrderUploadOutcome

    /** Refused, or the server could not read it; [message] is in words for the person. */
    data class Failed(
        val message: String,
    ) : OrderUploadOutcome

    /** Sent and stored, but not placed yet when the app stopped asking: it appears once the server has read it. */
    data class StillReading(
        val fileId: String,
    ) : OrderUploadOutcome
}

/**
 * Adds a file to the orders: sends it (`POST /orders/files`), then asks where it went
 * (`GET /orders/files/{id}`) every [pollIntervalMs] until it is placed, has failed, or [maxPolls] asks
 * have passed. Usable from anywhere that has an [ApiClient]: the orders screens, a share target.
 */
class OrderUpload(
    private val api: ApiClient,
    private val pollIntervalMs: Long = 2_000,
    private val maxPolls: Int = 45,
) {
    /**
     * Adds [file] to [orderId], or lets the server choose the order when it is null. [onSent] runs once
     * the server has the file, before it is read; it does not run when sending fails.
     */
    suspend fun upload(
        file: OrderUploadFile,
        orderId: String? = null,
        onSent: (OrderFileStatus) -> Unit = {},
    ): OrderUploadOutcome {
        var status =
            try {
                api.uploadOrderFile(file.data, file.filename, file.contentType, orderId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                return OrderUploadOutcome.Failed(e.userMessage)
            }
        onSent(status)
        var polls = 0
        while (status.status == OrderFileState.Pending && polls < maxPolls) {
            delay(pollIntervalMs)
            polls++
            status =
                try {
                    api.getOrderFileStatus(status.fileId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: ApiError) {
                    // The file is stored; not being able to ask now does not undo that.
                    return OrderUploadOutcome.StillReading(status.fileId)
                }
        }
        return when (status.status) {
            OrderFileState.Attached -> OrderUploadOutcome.Attached(status.fileId, status.orderId)
            OrderFileState.Failed -> OrderUploadOutcome.Failed(status.lastError ?: "The file could not be read.")
            else -> OrderUploadOutcome.StillReading(status.fileId)
        }
    }
}
