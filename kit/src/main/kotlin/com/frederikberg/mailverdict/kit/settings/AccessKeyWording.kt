package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.contract.AccessKeyResponse
import com.frederikberg.mailverdict.contract.AccessMode
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.ZoneId

/** Whether an access key still works. */
enum class AccessKeyState {
    Active,

    /** Attached but never used, so it has no sign-in to end yet. */
    Unused,
    SignedOut,
}

/** How an access key reads in a list: its name, whether it still works, and what it may do in plain words. */
object AccessKeyWording {
    /** What a scoped key can never reach, which is everything its grant lines do not name. */
    const val SCOPED_EXCLUDES = "Mail, settings and every other part of the account are closed to it."

    const val FULL_ACCESS_NOTE = "Everything you may do, mail and settings included."

    const val NOTHING_GRANTED = "Nothing: it can do nothing but ask who it is."

    /** What ending a key does, said to whoever is about to. */
    const val SIGN_OUT_CONSEQUENCE =
        "This access key stops working for good. A replacement is attached again on the web."

    /** Its label, else the subject it signs in as. */
    fun displayName(key: AccessKeyResponse): String = key.label?.trim()?.takeIf { it.isNotEmpty() } ?: key.subject

    fun state(key: AccessKeyResponse): AccessKeyState =
        when {
            key.revokedAt != null -> AccessKeyState.SignedOut
            key.signInId == null -> AccessKeyState.Unused
            else -> AccessKeyState.Active
        }

    /** Only a key that has signed in has a sign-in to end. */
    fun canSignOut(key: AccessKeyResponse): Boolean = state(key) == AccessKeyState.Active

    /** When it was last used, ended or turned away, as the row's small print. */
    fun activityLine(
        key: AccessKeyResponse,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val parts =
            mutableListOf(
                when (state(key)) {
                    AccessKeyState.SignedOut -> "signed out ${MailFormat.fullDate(key.revokedAt, zone)}"
                    AccessKeyState.Unused -> "not used yet"
                    AccessKeyState.Active -> "last used ${MailFormat.fullDate(key.lastSeenAt, zone)}"
                },
            )
        key.lastRefusalAt?.let { parts += "last turned away ${MailFormat.fullDate(it, zone)}" }
        return parts.joinToString(" · ")
    }

    /**
     * One line per resource a scoped key holds ("Calendars: can read and change, only in Work"), none for a
     * full-access key. [calendarNames] names the calendars a write limit points at; one missing from it is
     * counted, never dropped. Address books are only ever counted, as the app does not list them.
     */
    fun grantLines(
        key: AccessKeyResponse,
        calendarNames: Map<String, String> = emptyMap(),
    ): List<String> {
        if (key.access != AccessMode.Scoped) return emptyList()
        return Resource.entries.mapNotNull { resource ->
            val level = resource.level(key.scopes) ?: return@mapNotNull null
            val limit = if (resource == Resource.Calendar) key.calendarWriteIds else key.addressbookWriteIds
            val names = if (resource == Resource.Calendar) calendarNames else emptyMap()
            "${resource.title}: ${level.words}" + if (level == Level.Write) resource.limitWords(limit, names) else ""
        }
    }

    private enum class Level(
        val words: String,
    ) {
        Read("can read"),
        Write("can read and change"),
    }

    private enum class Resource(
        val title: String,
        private val prefix: String,
        private val one: String,
    ) {
        Calendar("Calendars", "calendar", "calendar"),
        Contacts("Contacts", "contacts", "address book"),
        ;

        /** A write scope also reads. */
        fun level(scopes: List<String>): Level? =
            when {
                "$prefix:write" in scopes -> Level.Write
                "$prefix:read" in scopes -> Level.Read
                else -> null
            }

        fun limitWords(
            limit: List<String>?,
            names: Map<String, String>,
        ): String {
            if (limit == null) return ", in every $one"
            val parts = limit.mapNotNull { names[it] }.toMutableList()
            when (val unnamed = limit.size - parts.size) {
                0 -> Unit
                1 -> parts += "one $one not listed here"
                else -> parts += "$unnamed ${one}s not listed here"
            }
            return ", only in ${parts.joinToString(", ")}"
        }
    }
}
