package com.frederikberg.mailverdict.kit.reader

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
                LinkSpan(match.range.first, match.range.last + 1, "tel:" + value.filter { it.isDigit() || it == '+' })
            }.toList()
}
