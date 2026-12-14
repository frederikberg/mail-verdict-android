package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.PushChannel
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.net.URI

/**
 * What the server sends with every Web Push: the notification's text, where tapping it leads, and the
 * alert id as its tag. A `read-sync` message has no text: its [type] says so and [resolved] names the
 * alerts whose notifications to withdraw.
 */
@Serializable
data class PushPayload(
    val title: String? = null,
    val body: String? = null,
    val url: String? = null,
    val tag: String? = null,
    val type: String? = null,
    val resolved: List<String> = emptyList(),
) {
    val isReadSync: Boolean get() = type == TYPE_READ_SYNC

    /** The message a mail alert's link names (`/?message=<id>`); null for any other alert. */
    val messageId: String? get() = messageIdOf(url)

    /** New mail is the mail channel; every other kind of alert is the system one, as in the server's own split. */
    val channel: PushChannel get() = if (messageId != null) PushChannel.Mail else PushChannel.System

    /** The assistant chat an `assistant_waiting` alert's link names (`/assistant?chat=<id>`); null for any other alert. */
    val chatId: String? get() = chatIdOf(url)

    val target: PushTarget
        get() =
            messageId?.let { PushTarget.Message(it) }
                ?: chatId?.let { PushTarget.Chat(it) }
                ?: PushTarget.Alerts

    /** A read-sync withdraws what it names and raises nothing; any other message is shown. */
    fun deliverTo(
        shown: ShownNotifications,
        show: (PushPayload) -> Unit,
    ) {
        if (isReadSync) resolved.forEach(shown::cancel) else show(this)
    }

    companion object {
        const val TYPE_READ_SYNC = "read-sync"

        /** Anything that is not the expected JSON still shows as a notification, as a bare title. */
        fun parse(content: ByteArray): PushPayload =
            try {
                ContractJson.decodeFromString(serializer(), content.decodeToString())
            } catch (_: SerializationException) {
                PushPayload()
            } catch (_: IllegalArgumentException) {
                PushPayload()
            }

        fun messageIdOf(url: String?): String? = queryValue(url, "message")

        fun chatIdOf(url: String?): String? = if (pathOf(url) == ASSISTANT_PATH) queryValue(url, "chat") else null

        private const val ASSISTANT_PATH = "/assistant"

        private fun pathOf(url: String?): String? =
            try {
                URI(url ?: return null).path
            } catch (_: java.net.URISyntaxException) {
                null
            }

        private fun queryValue(
            url: String?,
            name: String,
        ): String? {
            val query =
                try {
                    URI(url ?: return null).rawQuery
                } catch (_: java.net.URISyntaxException) {
                    return null
                } ?: return null
            return query
                .split('&')
                .map { it.substringBefore('=') to it.substringAfter('=', "") }
                .firstOrNull { it.first == name }
                ?.second
                ?.takeIf { it.isNotEmpty() }
        }
    }
}

/** Where tapping a notification leads. */
sealed interface PushTarget {
    data class Message(
        val messageId: String,
    ) : PushTarget

    /** A chat of the assistant that waits for the person's answer. */
    data class Chat(
        val chatId: String,
    ) : PushTarget

    /** An alert that names no message: the alerts list shows it with its context. */
    data object Alerts : PushTarget
}
