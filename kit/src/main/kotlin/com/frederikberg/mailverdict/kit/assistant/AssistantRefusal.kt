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
    const val KEY_REFUSED = "key_refused"
    const val OWN_KEY_NOT_USED = "own_key_not_used"
    const val RATE_LIMITED = "rate_limited"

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

    /** The words for a refused attempt to store the person's own key: it says that nothing was stored. */
    fun keyMessage(error: ApiError): String =
        when ((error as? ApiError.Detail)?.detail) {
            KEY_REFUSED ->
                "Anthropic refused this key" +
                    (error.providerSaid?.let { ": $it" } ?: "") +
                    ". Nothing was stored."
            OWN_KEY_NOT_USED -> "This server's assistant does not use a personal key. Nothing was stored."
            RATE_LIMITED -> "Too many key checks just now. Wait a minute and try again. Nothing was stored."
            NO_ENCRYPTION_KEY ->
                "This server cannot store keys: it has no encryption key. Your administrator can set one."
            else -> message(error)
        }

    /** Runs [block] and words a refusal for the person ([words] says how); cancellation is never swallowed. */
    suspend inline fun outcome(
        words: (ApiError) -> String = ::message,
        block: () -> Unit,
    ): WriteOutcome =
        try {
            block()
            WriteOutcome.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            WriteOutcome.Failed(words(e), e.statusCode)
        }
}
