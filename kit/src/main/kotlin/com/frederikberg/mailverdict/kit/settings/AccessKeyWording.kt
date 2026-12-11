package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.contract.AccessKeyResponse
import com.frederikberg.mailverdict.contract.AccessMode
import com.frederikberg.mailverdict.kit.format.MailFormat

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
    const val SIGN_OUT_CONSEQUENCE = "This access key stops working for good. A replacement is attached again on the web."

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
    fun activityLine(key: AccessKeyResponse): String {
        val parts =
            mutableListOf(
                when (state(key)) {
                    AccessKeyState.SignedOut -> "signed out ${MailFormat.fullDate(key.revokedAt)}"
                    AccessKeyState.Unused -> "not used yet"
                    AccessKeyState.Active -> "last used ${MailFormat.fullDate(key.lastSeenAt)}"
                },
            )
        key.lastRefusalAt?.let { parts += "last turned away ${MailFormat.fullDate(it)}" }
        return parts.joinToString(" · ")
    }

    /**
     * One line per resource a scoped key holds ("Calendars: can read and change, only in 2 calendars not
     * listed here"), none for a full-access key. A write limit is counted, never dropped, since the app
     * does not list the person's calendars.
     */
    fun grantLines(key: AccessKeyResponse): List<String> {
        if (key.access != AccessMode.Scoped) return emptyList()
        return Resource.entries.mapNotNull { resource ->
            val level = resource.level(key.scopes) ?: return@mapNotNull null
            val limit = if (resource == Resource.Calendar) key.calendarWriteIds else key.addressbookWriteIds
            "${resource.title}: ${level.words}" + if (level == Level.Write) resource.limitWords(limit) else ""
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

        fun limitWords(limit: List<String>?): String =
            when {
                limit == null -> ", in every $one"
                limit.size == 1 -> ", only in one $one not listed here"
                else -> ", only in ${limit.size} ${one}s not listed here"
            }
    }
}
