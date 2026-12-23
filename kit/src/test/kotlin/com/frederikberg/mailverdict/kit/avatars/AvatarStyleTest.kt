package com.frederikberg.mailverdict.kit.avatars

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarStyleTest {
    /** Values the web client's hash produces for the same strings; a sender must look the same on every client. */
    @Test
    fun aSenderGetsTheColourTheWebClientGivesIt() {
        assertEquals(0x3B82F6, AvatarStyle.color("ada@example.com"))
        assertEquals(0x6366F1, AvatarStyle.color("grace@example.com"))
        // Overflows 32 bits while hashing.
        assertEquals(0xEAB308, AvatarStyle.color("a-very-long-address-that-overflows-32-bits@example.org"))
        // Characters outside ASCII and outside the BMP hash by UTF-16 code unit.
        assertEquals(0xEF4444, AvatarStyle.color("Ünïcode ✉ name"))
    }

    @Test
    fun initialsAreTheFirstAndLastWordsOrTheFirstTwoLetters() {
        assertEquals("AL", AvatarStyle.initials("Ada Lovelace"))
        assertEquals("AB", AvatarStyle.initials("  ada   king  byron "))
        assertEquals("GR", AvatarStyle.initials("grace"))
        assertEquals("X", AvatarStyle.initials("x"))
        assertEquals("", AvatarStyle.initials("   "))
        assertEquals("😀B", AvatarStyle.initials("😀 Bob"))
        assertEquals("😀😀", AvatarStyle.initials("😀😀😀"))
    }

    /**
     * Initials read on their pale fill for every colour of the palette, on light and dark grounds alike, the
     * hardest ones included: a light page and its greyer cards, a black page and its dark grey cards.
     */
    @Test
    fun initialsReadOnTheirFillForEveryColourInLightAndDark() {
        val light = listOf(0xFFFFFF, 0xF2F2F7, 0xE6E0E9)
        val dark = listOf(0x000000, 0x1C1C1E, 0x2C2C2E, 0x36343B)
        for (grounds in listOf(light, dark)) {
            for (hue in AvatarStyle.palette) {
                val ink = AvatarStyle.ink(hue, grounds)
                for (ground in grounds) {
                    val fill = AvatarStyle.mix(hue, ground, AvatarStyle.FILL_SHARE)
                    val ratio = AvatarStyle.contrast(ink, fill)
                    assertTrue("${"%06X".format(hue)} on ${"%06X".format(ground)}: $ratio", ratio >= 4.5)
                }
            }
        }
        // The yellow that read at 1.6:1 on cream turns dark; on a dark page initials turn light.
        assertTrue(AvatarStyle.luminance(AvatarStyle.ink(0xEAB308, light)) < AvatarStyle.luminance(0xEAB308))
        assertTrue(AvatarStyle.luminance(AvatarStyle.ink(0x3B82F6, dark)) > AvatarStyle.luminance(0x3B82F6))
    }
}
