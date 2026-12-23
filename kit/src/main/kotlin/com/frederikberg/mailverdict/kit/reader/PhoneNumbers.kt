package com.frederikberg.mailverdict.kit.reader

import org.jsoup.Jsoup
import java.net.URI

/**
 * Phone numbers inside message text, so a tap hands them to the dialer the way a `tel:` link does.
 * Deliberately narrow: a number must start the way a dialled number does (`+`, a leading `0`, or an
 * area code in brackets) and hold 7 to 15 digits, which leaves dates, times, prices and order numbers
 * that start with another digit alone.
 */
object PhoneNumbers {
    private val candidate = Regex("""(?<![\w+/.-])(?:\+|0|\(0?)[\d ()./-]{5,}\d(?![\w/])""")
    private val date = Regex("""^\d{1,4}[./-]\d{1,2}[./-]\d{1,4}$""")

    /** Each number as its character range and its `tel:` link. */
    fun find(text: String): List<LinkSpan> =
        candidate
            .findAll(text)
            .mapNotNull { match ->
                val value = match.value
                val digits = value.count(Char::isDigit)
                if (digits !in 7..15 || date.matches(value) || value.contains("  ")) return@mapNotNull null
                LinkSpan(match.range.first, match.range.last + 1, dialled(value))
            }.toList()

    /**
     * How [text] writes the number a `tel:` [url] dials ("+49 241 123456" for `tel:+49241123456`), so a menu
     * shows and keeps the number as the mail wrote it; null when [text] does not hold it.
     */
    fun writtenIn(
        text: String,
        url: String,
    ): String? {
        val wanted = dialled(number(url))
        return find(text).firstOrNull { it.url == wanted }?.let { text.substring(it.start, it.end) }
    }

    /** [writtenIn] over a message's body: its text, or the text its HTML shows. */
    fun writtenIn(
        body: ReaderBody,
        url: String,
    ): String? =
        when (body) {
            is ReaderBody.Text -> writtenIn(body.raw, url)
            is ReaderBody.Html -> writtenIn(Jsoup.parse(body.html).text(), url)
            ReaderBody.Empty -> null
        }

    /** The number of a `tel:` link as its link writes it, escapes read: `tel:+49%20241%20123456` is "+49 241 123456". */
    fun number(url: String): String =
        (runCatching { URI(url).schemeSpecificPart }.getOrNull() ?: url.substringAfter(':')).substringBefore(';')

    private fun dialled(written: String) = "tel:" + written.filter { it.isDigit() || it == '+' }
}
