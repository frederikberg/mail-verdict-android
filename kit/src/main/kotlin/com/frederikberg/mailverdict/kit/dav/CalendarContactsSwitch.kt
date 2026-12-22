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
     * The areas show only when the switch is on, the server carries every route they read and write, and the
     * person has a calendar server. Without a server the app stays as it is, plus a way to set one up.
     */
    fun shows(
        switchOn: Boolean,
        serverReady: Boolean,
        hasCalendarServer: Boolean,
    ): Boolean = switchOn && serverReady && hasCalendarServer
}
