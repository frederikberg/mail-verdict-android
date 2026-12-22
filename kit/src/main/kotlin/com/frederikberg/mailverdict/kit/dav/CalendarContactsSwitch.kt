package com.frederikberg.mailverdict.kit.dav

/**
 * Whether the calendar and contacts areas are part of the app a person uses. They are built behind one
 * switch, off until the areas are complete enough to ship; the change that turns it on is the one that
 * makes them reachable, and with it off the app is the mail app alone.
 */
object CalendarContactsSwitch {
    /** The build's decision. */
    const val ON = false

    /**
     * The one answer to "does this app offer the two areas": the bar to a person with a calendar server, the
     * set-up row and page to a person without one. Today the build's switch alone decides; the server's own
     * answer (`features` of `GET /api/me` naming `calendar_contacts`) joins here as a second condition, so
     * every caller keeps asking this one function.
     */
    fun areasAreOffered(switchOn: Boolean = ON): Boolean = switchOn

    /** The areas show to a person they are [offered] to who has at least one calendar server. */
    fun areasAreReachable(
        offered: Boolean,
        hasCalendarServer: Boolean,
    ): Boolean = offered && hasCalendarServer
}
