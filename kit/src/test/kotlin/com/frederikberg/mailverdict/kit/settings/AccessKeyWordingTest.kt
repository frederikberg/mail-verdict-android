package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.contract.AccessKeyResponse
import com.frederikberg.mailverdict.contract.AccessMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class AccessKeyWordingTest {
    private fun key(
        access: AccessMode = AccessMode.Scoped,
        scopes: List<String> = emptyList(),
        label: String? = null,
        signInId: String? = "s1",
        revokedAt: String? = null,
        calendarWriteIds: List<String>? = null,
        addressbookWriteIds: List<String>? = null,
        lastSeenAt: String? = "2026-11-19T18:30:00+00:00",
        lastRefusalAt: String? = null,
    ) = AccessKeyResponse(
        subject = "agent-1",
        label = label,
        userId = "u1",
        userDisplayName = "Alex",
        access = access,
        scopes = scopes,
        calendarWriteIds = calendarWriteIds,
        addressbookWriteIds = addressbookWriteIds,
        createdAt = "2026-10-01T08:00:00+00:00",
        signInId = signInId,
        lastSeenAt = lastSeenAt,
        revokedAt = revokedAt,
        lastRefusalAt = lastRefusalAt,
    )

    @Test
    fun aKeyIsNamedByItsLabelAndElseBySubject() {
        assertEquals("Calendar assistant", AccessKeyWording.displayName(key(label = " Calendar assistant ")))
        assertEquals("agent-1", AccessKeyWording.displayName(key(label = "  ")))
        assertEquals("agent-1", AccessKeyWording.displayName(key()))
    }

    @Test
    fun onlyAKeyThatSignedInAndWasNotEndedCanBeSignedOut() {
        assertEquals(AccessKeyState.Active, AccessKeyWording.state(key()))
        assertEquals(AccessKeyState.Unused, AccessKeyWording.state(key(signInId = null)))
        assertEquals(AccessKeyState.SignedOut, AccessKeyWording.state(key(revokedAt = "2026-11-20T08:00:00+00:00")))
        assertTrue(AccessKeyWording.canSignOut(key()))
        assertFalse(AccessKeyWording.canSignOut(key(signInId = null)))
        assertFalse(AccessKeyWording.canSignOut(key(revokedAt = "2026-11-20T08:00:00+00:00")))
    }

    @Test
    fun aFullAccessKeyHasNoGrantLines() {
        assertEquals(emptyList<String>(), AccessKeyWording.grantLines(key(AccessMode.Full, listOf("calendar:read"))))
    }

    @Test
    fun aWriteScopeAlsoReadsAndALimitSaysWhereItWritesOrCountsWhatItCannotName() {
        val names = mapOf("c1" to "Work", "c2" to "Home")

        assertEquals(
            listOf("Calendars: can read and change, in every calendar", "Contacts: can read"),
            AccessKeyWording.grantLines(key(scopes = listOf("calendar:write", "calendar:read", "contacts:read"))),
        )
        assertEquals(
            listOf("Calendars: can read and change, only in Work, Home"),
            AccessKeyWording.grantLines(
                key(scopes = listOf("calendar:write"), calendarWriteIds = listOf("c1", "c2")),
                names,
            ),
        )
        assertEquals(
            listOf("Contacts: can read and change, only in 2 address books not listed here"),
            AccessKeyWording.grantLines(
                key(scopes = listOf("contacts:write"), addressbookWriteIds = listOf("b1", "b2")),
                names,
            ),
        )
        assertEquals(emptyList<String>(), AccessKeyWording.grantLines(key()))
    }

    @Test
    fun theActivityLineSaysWhenItWasLastUsedEndedOrTurnedAway() {
        val utc = ZoneId.of("UTC")

        assertTrue(AccessKeyWording.activityLine(key(), utc).startsWith("last used "))
        assertEquals("not used yet", AccessKeyWording.activityLine(key(signInId = null), utc))
        assertTrue(
            AccessKeyWording.activityLine(key(revokedAt = "2026-11-20T08:00:00+00:00"), utc).startsWith("signed out "),
        )
        assertTrue(
            AccessKeyWording
                .activityLine(
                    key(lastRefusalAt = "2026-11-18T10:00:00+00:00"),
                    utc,
                ).contains(" · last turned away "),
        )
    }
}
