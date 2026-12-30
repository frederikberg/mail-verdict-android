package com.frederikberg.mailverdict.kit.alerts

private val MAIL_SERVER_WORDS =
    mapOf(
        "sign_in_refused" to "the mail server refused the password",
        "host_unreachable" to "the mail server could not be reached",
        "tls_failed" to "no secure connection to the mail server was possible",
        "timeout" to "the mail server did not answer in time",
        "too_large" to "it is too large for the mail server",
        "not_found" to "what it was about is no longer on the mail server",
        "conflict" to "it was changed on the mail server meanwhile",
        "internal" to "something went wrong on this server",
    )

/**
 * Why the mail server did not do something, as the web says it. Only a refusal is quoted: that is a sentence of the
 * mail server's own, the rest names the server's parts.
 */
fun mailServerProblem(
    errorClass: String?,
    error: String?,
): String? = MAIL_SERVER_WORDS[errorClass] ?: error
