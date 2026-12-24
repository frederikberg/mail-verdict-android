package com.frederikberg.mailverdict.kit.dav

/**
 * Whether the calendar and contacts areas are part of the app a person uses. They are built behind one
 * switch, off until the areas are complete enough to ship; the change that turns it on is the one that
 * makes them reachable, and with it off the app is the mail app alone.
 */
object CalendarContactsSwitch {
    /** The build's decision. */
    const val ON = false

    /** What `GET /api/me` lists in `features` when the server carries every route the two areas call. */
    const val SERVER_FEATURE = "calendar_contacts"

    /**
     * The one answer to "does this app offer the two areas": the bar to a person with a calendar server, the
     * set-up row and page to a person without one. Both the build's switch and the server must say so: a server
     * that lists [SERVER_FEATURE] in [serverFeatures]; an older one, which lists nothing, keeps the mail app as it is.
     */
    fun areasAreOffered(
        serverFeatures: Collection<String>,
        switchOn: Boolean = ON,
    ): Boolean = switchOn && SERVER_FEATURE in serverFeatures

    /** The areas show to a person they are [offered] to who has at least one calendar server. */
    fun areasAreReachable(
        offered: Boolean,
        hasCalendarServer: Boolean,
    ): Boolean = offered && hasCalendarServer
}
