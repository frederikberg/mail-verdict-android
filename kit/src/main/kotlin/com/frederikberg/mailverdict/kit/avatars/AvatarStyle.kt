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

    /** How much of the hue an avatar's pale fill takes over the ground it sits on. */
    const val FILL_SHARE = 0.2f

    /** The least contrast of initials against their fill: what ordinary text needs. */
    const val INK_CONTRAST = 4.5

    /**
     * The initials' colour for the hue [rgb] on its pale fill, read on each of [grounds] (`0xRRGGBB`): the hue moved
     * toward black on light grounds, toward white on dark ones, five per cent at a time, until it reads at
     * [INK_CONTRAST] on every one of those fills. The hue itself stays recognisable as long as it can.
     */
    fun ink(
        rgb: Int,
        grounds: List<Int>,
    ): Int {
        val dark = grounds.map(::luminance).average() < 0.5
        val target = if (dark) 0xFFFFFF else 0x000000
        val fills = grounds.map { mix(rgb, it, FILL_SHARE) }
        for (step in 0..20) {
            val candidate = mix(target, rgb, step * 0.05f)
            if (fills.all { contrast(candidate, it) >= INK_CONTRAST }) return candidate
        }
        return target
    }

    /** [a] over [b] at [share] of [a]. */
    fun mix(
        a: Int,
        b: Int,
        share: Float,
    ): Int {
        fun channel(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return Math.round(x * share + y * (1 - share)).coerceIn(0, 255)
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** WCAG relative luminance of `0xRRGGBB`. */
    fun luminance(rgb: Int): Double {
        fun linear(shift: Int): Double {
            val c = ((rgb shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
    }

    /** WCAG contrast ratio of two `0xRRGGBB` colours. */
    fun contrast(
        a: Int,
        b: Int,
    ): Double {
        val (light, dark) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (light + 0.05) / (dark + 0.05)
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
