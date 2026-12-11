package com.frederikberg.mailverdict.kit.avatars

import kotlin.math.abs

/**
 * What an avatar without a photo shows: one or two initials on a colour the same sender always lands
 * on. The palette and the hash are the web UI's and the iPhone app's, so a sender looks the same on
 * every client.
 */
object AvatarStyle {
    /** `0xRRGGBB` values: blue, green, orange, purple, pink, teal, yellow, red, indigo, lime, cyan, rose. */
    val palette: List<Int> =
        listOf(
            0x3B82F6,
            0x22C55E,
            0xF97316,
            0xA855F7,
            0xEC4899,
            0x14B8A6,
            0xEAB308,
            0xEF4444,
            0x6366F1,
            0x84CC16,
            0x06B6D4,
            0xF43F5E,
        )

    /** The colour for [identity]: an address where there is one (a display name alone can collide across senders), the name otherwise. */
    fun color(identity: String): Int = palette[(abs(djb2(identity).toLong()) % palette.size).toInt()]

    /** The first and last word's first letters of a multi-word name, the first two letters otherwise; upper-cased. */
    fun initials(name: String): String {
        val trimmed = name.trim()
        val words = trimmed.split(' ').filter { it.isNotEmpty() }
        return if (words.size >= 2) {
            (words.first().leadingLetters(1) + words.last().leadingLetters(1)).uppercase()
        } else {
            trimmed.leadingLetters(2).uppercase()
        }
    }

    /** UTF-16 code units, wrapping at 32 bits, exactly as the web client computes it. */
    private fun djb2(value: String): Int {
        var hash = 5381
        for (unit in value) hash = hash * 33 + unit.code
        return hash
    }

    /** The first [count] characters, counting a character outside the BMP (an emoji) as one. */
    private fun String.leadingLetters(count: Int): String =
        substring(0, offsetByCodePoints(0, minOf(count, codePointCount(0, length))))
}
