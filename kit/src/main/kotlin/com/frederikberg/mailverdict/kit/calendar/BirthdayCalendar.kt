package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.contacts.ContactBirthday
import com.frederikberg.mailverdict.kit.contacts.ContactNames
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * One contact's birthday in one year, as the phone's own Birthdays calendar draws it: an all-day entry marked Free
 * that cannot be edited and opens the person's page. [event] is the entry in the shape every calendar view draws.
 */
data class BirthdayEntry(
    val contactId: String,
    val day: LocalDate,
    /** "Clara Neumann's birthday": the whole name, so two Claras in the address book stay apart. */
    val title: String,
    /** "turns 34", only when the year of birth is known. */
    val age: String?,
) {
    val key: EventKey get() = EventKey(BirthdayCalendar.KEY_PREFIX + contactId.lowercase(), "${day.year}")

    val event: EventInstanceOut
        get() =
            EventInstanceOut(
                objectId = key.objectId,
                recurrenceId = key.recurrenceId,
                calendarId = BirthdayCalendar.ID,
                uid = "${key.objectId}@${day.year}",
                summary = title,
                dtstart = day.atStartOfDay().atOffset(ZoneOffset.UTC).toString(),
                dtend =
                    day
                        .plusDays(1)
                        .atStartOfDay()
                        .atOffset(ZoneOffset.UTC)
                        .toString(),
                allDay = true,
                status = "confirmed",
                sequence = 0,
                isRecurring = false,
                isException = false,
                pending = false,
                readOnly = true,
                transparency = "transparent",
            )
}

/**
 * The calendar the phone draws from the birthdays in its copy of the contacts, on any server: it is no server
 * calendar, so it is shown or hidden on this phone only and never reminds. The iPhone kit's `MVBirthdayCalendar`.
 */
object BirthdayCalendar {
    const val NAME = "Birthdays"
    const val COLOR = "#db2777"

    /** The calendar id its entries carry; no server calendar has it. */
    const val ID = "phone:birthdays"
    const val KEY_PREFIX = "birthday:"

    /**
     * Every birthday of [contacts] on a day of [years]. A year of birth that is not known (`--MM-DD`, or 1604, which
     * Apple's address book writes for "no year") gives no age; 29 February falls on 28 February in a year without
     * one; nothing is drawn before the year of birth.
     */
    fun entries(
        contacts: List<ContactResponse>,
        years: IntRange,
    ): List<BirthdayEntry> =
        contacts.flatMap { contact ->
            val birthday = ContactBirthday.parse(contact.birthday) ?: return@flatMap emptyList()
            val name = ContactNames.withoutTitles(ContactNames.shown(contact))
            val title = if (name.isEmpty()) "Birthday" else "$name’s birthday"
            years.mapNotNull { year ->
                val born = birthday.year
                if (born != null && year < born) return@mapNotNull null
                val age = born?.let { year - it }?.takeIf { it > 0 }?.let { "turns $it" }
                // MonthDay.atYear puts 29 February on the 28th in a year without it.
                BirthdayEntry(contact.id, birthday.monthDay.atYear(year), title, age)
            }
        }

    /** The contact a birthday's key names; null for any other event's key. */
    fun contactId(key: EventKey): String? = key.objectId.takeIf { it.startsWith(KEY_PREFIX) }?.removePrefix(KEY_PREFIX)
}
