package com.frederikberg.mailverdict.kit.reader

/** Find in Message over a plain-text body: every place the query occurs, ignoring case, in reading order. */
object TextFind {
    fun matches(
        text: String,
        query: String,
    ): List<IntRange> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        val found = mutableListOf<IntRange>()
        var at = text.indexOf(needle, ignoreCase = true)
        while (at >= 0) {
            found += at until at + needle.length
            at = text.indexOf(needle, at + needle.length, ignoreCase = true)
        }
        return found
    }

    /** "3 of 7", "No matches", or nothing before anything was typed. */
    fun label(
        query: String,
        current: Int,
        count: Int,
    ): String? =
        when {
            query.isBlank() -> null
            count == 0 -> "No matches"
            else -> "${current + 1} of $count"
        }
}
