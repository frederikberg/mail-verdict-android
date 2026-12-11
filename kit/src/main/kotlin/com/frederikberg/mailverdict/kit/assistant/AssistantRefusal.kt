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

    fun message(error: ApiError): String =
        when ((error as? ApiError.Detail)?.detail) {
            RUN_ACTIVE -> "The assistant is still working on this chat. Stop it first, or wait until it is done."
            ALREADY_ANSWERED -> "This was already answered, perhaps on another device."
            ALLOWANCE_EXHAUSTED -> "This month's assistant allowance is used up."
            UNAVAILABLE -> "The assistant cannot answer right now. Try again later."
            DISABLED -> "The assistant is switched off for you."
            else ->
                when (error.statusCode) {
                    501 -> "This server does not offer the assistant yet."
                    else -> error.userMessage
                }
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
