package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import kotlin.math.abs

/**
 * The colour a calendar is drawn with, the same as the web's: an override wins, then the server's own
 * colour, then a palette colour derived from the calendar's id so an uncoloured calendar keeps one.
 */
object CalendarColor {
    internal val palette =
        listOf(
            "#3b82f6",
            "#22c55e",
            "#f97316",
            "#a855f7",
            "#ec4899",
            "#14b8a6",
            "#eab308",
            "#ef4444",
            "#6366f1",
            "#84cc16",
            "#06b6d4",
            "#f43f5e",
        )

    /** The twelve colours a person picks a calendar's colour from, the web's palette. */
    val choices: List<String> get() = palette

    /** The value comes from a CalDAV server, so only a hex colour is ever used. */
    private val hex = Regex("^#(?:[0-9a-fA-F]{3,4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

    /** `#rrggbb`-style text; see [argb] for a drawable value. */
    fun resolve(calendar: CalendarResponse): String =
        listOfNotNull(calendar.colorOverride, calendar.color).firstOrNull { hex.matches(it) }
            ?: paletteColor(calendar.id)

    /** djb2 over the id as the API serves it, wrapped to 32 bits as the web does, so every client agrees. */
    internal fun paletteColor(calendarId: String): String {
        // The phone's own Birthdays is no server calendar, and has a colour of its own.
        if (calendarId == BirthdayCalendar.ID) return BirthdayCalendar.COLOR
        var hash = 5381
        for (unit in calendarId.lowercase()) hash = hash * 33 + unit.code
        return palette[(abs(hash.toLong()) % palette.size).toInt()]
    }

    /** A resolved colour as an opaque ARGB int; the short forms are expanded, any alpha is dropped. */
    fun argb(color: String): Int {
        val digits = color.removePrefix("#")
        val rgb =
            when (digits.length) {
                3, 4 -> digits.take(3).map { "$it$it" }.joinToString("")
                else -> digits.take(6)
            }
        return (0xFF000000 or rgb.toLong(16)).toInt()
    }
}
