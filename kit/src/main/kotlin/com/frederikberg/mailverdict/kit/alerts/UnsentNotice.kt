package com.frederikberg.mailverdict.kit.alerts

import com.frederikberg.mailverdict.contract.NotificationResponse
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A message to send or a draft to save that the server still holds as it was written. */
val NotificationResponse.opensAgain: Boolean get() = (action == "send" || action == "draft") && outboxId != null

/**
 * What is said above the mail about messages that were not sent, or may have been: the bell's own entries where nobody
 * overlooks them, whichever account is open. Put away here, in the bell or on another device, they are gone everywhere.
 * The words are the web's.
 */
data class UnsentNotice(
    val kind: Kind,
    val text: String,
    val entries: List<NotificationResponse>,
    /** Whether an account's settings may be what is wrong. */
    val pointsToAccounts: Boolean,
) {
    enum class Kind { Failed, Unsure }

    companion object {
        /** The server looked at this one message and refused it: the account's settings have nothing to do with it. */
        private const val ABOUT_THE_MESSAGE = "server_refused"

        /** A mail that may have been sent all the same is never called unsent: sending it again would send it twice. */
        fun of(
            notifications: List<NotificationResponse>,
            /** The messages this phone already holds, or has sent or saved since: nobody is told of them twice. */
            handled: Set<String> = emptySet(),
        ): List<UnsentNotice> {
            val sends = notifications.filter { it.opensAgain && it.acknowledgedAt == null && it.outboxId !in handled }
            val (failed, unsure) = sends.partition { it.headline == null }
            return listOfNotNull(
                failed.firstOrNull()?.let { first ->
                    UnsentNotice(
                        Kind.Failed,
                        if (failed.size == 1) {
                            whatHappened(first)
                        } else {
                            "${failed.size} messages were not sent or saved. The bell lists them, with the reason."
                        },
                        failed,
                        failed.any { it.errorClass != ABOUT_THE_MESSAGE },
                    )
                },
                unsure.firstOrNull()?.let { first ->
                    UnsentNotice(
                        Kind.Unsure,
                        if (unsure.size == 1) {
                            "${named(first)} may have been sent. Check with the recipient before sending it again."
                        } else {
                            "${unsure.size} messages may have been sent. The bell lists them. Check with the " +
                                "recipients before sending them again."
                        },
                        unsure,
                        pointsToAccounts = false,
                    )
                },
            )
        }

        /** `“Lunch” to anna@example.org`, or "A message" where neither is known. */
        private fun named(notification: NotificationResponse): String {
            val titled = notification.subject?.ifEmpty { null }?.let { "“$it”" }
            if (notification.action == "draft") return titled?.let { "The draft $it" } ?: "A draft"
            val to =
                (notification.detail?.get("to") as? JsonArray)
                    .orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            val what = titled ?: "A message"
            return if (to.isEmpty()) what else "$what to ${to.joinToString(", ")}"
        }

        private fun whatHappened(notification: NotificationResponse): String {
            val failed = if (notification.action == "draft") "was not saved" else "was not sent"
            val why = mailServerProblem(notification.errorClass, notification.error)?.trim()?.ifEmpty { null }
            val end = if (why != null && why.last() in ".!?") "" else "."
            return "${named(notification)} $failed${why?.let { ": $it" }.orEmpty()}$end"
        }
    }
}
