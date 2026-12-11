package com.frederikberg.mailverdict.kit.avatars

import org.junit.Assert.assertEquals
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
}
