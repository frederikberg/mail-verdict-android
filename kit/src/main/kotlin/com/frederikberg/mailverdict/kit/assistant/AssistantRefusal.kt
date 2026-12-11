package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.CancellationException

/**
 * The assistant routes refuse with a short `detail` code; this is what the person reads for each. A
 * code the app does not know falls back to the server's own message.
 */
object AssistantRefusal {
    const val RUN_ACTIVE = "run_active"
    const val ALREADY_ANSWERED = "already_answered"
    const val ALLOWANCE_EXHAUSTED = "allowance_exhausted"
    const val UNAVAILABLE = "assistant_unavailable"
    const val DISABLED = "assistant_disabled"
    const val NO_ENCRYPTION_KEY = "no_encryption_key"
    const val TOO_MANY_ATTACHMENTS = "too_many_attachments"

    fun message(error: ApiError): String =
        when ((error as? ApiError.Detail)?.detail) {
            RUN_ACTIVE -> "The assistant is still working on this chat. Stop it first, or wait until it is done."
            ALREADY_ANSWERED -> "This was already answered, perhaps on another device."
            ALLOWANCE_EXHAUSTED -> "The assistant's allowance is used up for now."
            NO_ENCRYPTION_KEY -> "This server cannot keep passwords yet, so the assistant cannot add accounts."
            UNAVAILABLE -> "The assistant cannot answer right now. Try again later."
            DISABLED -> "The assistant is switched off for you."
            TOO_MANY_ATTACHMENTS -> "This chat holds as many files as it can take. Start a new chat for more."
            else ->
                when (error.statusCode) {
                    501 -> "This server does not offer the assistant yet."
                    else -> error.userMessage
                }
        }

    /** The words for a refused setup chat: its allowance is a small free one per day, not the month's. */
    fun setupMessage(error: ApiError): String =
        if ((error as? ApiError.Detail)?.detail == ALLOWANCE_EXHAUSTED) {
            "Today's free setup runs are used up. Try again tomorrow, or add the account with the form."
        } else {
            message(error)
        }

    /** Runs [block] and words a refusal for the person; cancellation is never swallowed. */
    suspend inline fun outcome(block: () -> Unit): WriteOutcome =
        try {
            block()
            WriteOutcome.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            WriteOutcome.Failed(message(e), e.statusCode)
        }
}
