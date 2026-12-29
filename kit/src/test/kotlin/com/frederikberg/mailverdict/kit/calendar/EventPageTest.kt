@file:OptIn(ExperimentalCoroutinesApi::class)

package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventAttendeeOut
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.EventOverlapOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.HeldChange
import com.frederikberg.mailverdict.contract.OwnReplyOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * What an event's page offers the person by their part in the event (organizer, guest, a read-only
 * calendar, an event still on the phone) and its state, and how the page follows the server while it is
 * open. The cases are the iPhone kit's (`CalendarEventPageTests`), so the two phones draw one page alike.
 */
class EventPageTest {
    private val sam = "sam@example.com"

    /** Monday 21 December 2026, 14:02 in Berlin. */
    private val now = local("2026-12-21T14:02")
    private val clock = CalendarClock(BERLIN, clock24 = true)

    private fun local(text: String): Instant = LocalDateTime.parse(text).atZone(BERLIN).toInstant()

    private fun event(
        summary: String = "Planning",
        start: String = "2026-12-21T15:30",
        end: String = "2026-12-21T16:30",
        tz: String? = "Europe/Berlin",
        location: String? = null,
        description: String? = null,
        status: String = "confirmed",
        rrule: String? = null,
        recurrence: String? = null,
        organizer: EventOrganizerOut? = null,
        attendees: List<EventAttendeeOut> = emptyList(),
        partstat: Partstat? = null,
        isException: Boolean = false,
        syncError: String? = null,
        ownReply: OwnReplyOut? = null,
        sourceMessageId: String? = null,
        readOnly: Boolean = false,
        reminders: List<EventReminder> = emptyList(),
        url: String? = null,
        overlaps: List<EventOverlapOut>? = null,
    ) = EventInstanceOut(
        objectId = "e77",
        recurrenceId = recurrence,
        calendarId = "work",
        uid = "77@example.com",
        summary = summary,
        dtstart = local(start).toString(),
        dtend = local(end).toString(),
        tz = tz,
        allDay = false,
        location = location,
        description = description,
        status = status,
        sequence = 0,
        rrule = rrule,
        organizer = organizer,
        attendees = attendees,
        partstat = partstat,
        isRecurring = rrule != null,
        isException = isException,
        pending = false,
        syncError = syncError,
        ownReply = ownReply,
        sourceMessageId = sourceMessageId,
        readOnly = readOnly,
        reminders = reminders,
        transparency = "opaque",
        url = url,
        overlaps = overlaps,
    )

    private fun guest(
        email: String,
        partstat: Partstat,
        name: String? = null,
    ) = EventAttendeeOut(email, name, partstat, "req-participant")

    private fun calendar(
        readOnly: Boolean = false,
        notifyReminders: Boolean? = true,
    ): CalendarResponse =
        calendar("work", color = "#2563eb").copy(
            displayName = "Work",
            readOnly = readOnly,
            notifyReminders = notifyReminders,
        )

    private fun page(
        event: EventInstanceOut,
        calendar: CalendarResponse? = null,
        now: Instant = this.now,
        showsDeclined: Boolean = false,
        offlineSince: Instant? = null,
        obstacle: ReminderObstacle? = null,
    ) = EventPage.build(
        EventPageInput(
            subject = EventPageSubject.Event(event),
            calendar = calendar ?: calendar(readOnly = event.readOnly),
            ownAddress = sam,
            now = now,
            clock = clock,
            showsDeclined = showsDeclined,
            offlineCopySavedAt = offlineSince,
            reminderObstacle = obstacle,
        ),
    )

    private fun enabledMenu(page: EventPage) = page.menu.filter { it.isEnabled }.map { it.kind }

    // Who the person is

    @Test
    fun anOwnMeetingMailsTheGuestsAndOffersNoAnswer() {
        val mine =
            page(
                event(
                    organizer = EventOrganizerOut(sam, "Sam Berger"),
                    attendees =
                        listOf(
                            guest(sam, Partstat.Accepted, "Sam Berger"),
                            guest("mira@example.com", Partstat.Accepted, "Mira Klein"),
                            guest("ben@example.com", Partstat.Tentative),
                            guest("ada@example.org", Partstat.NeedsAction),
                        ),
                    partstat = Partstat.Accepted,
                    sourceMessageId = "m1",
                ),
            )

        assertNull(mine.answerBar)
        assertNull(mine.invitedBy)
        assertTrue(
            mine.actions.contains(
                EventPage.Action.MailGuests(
                    listOf("mira@example.com", "ben@example.com", "ada@example.org"),
                    "Planning",
                ),
            ),
        )
        assertEquals("You", mine.organizedBy?.subtitle)
        assertNull(mine.organizedBy?.answer)
        // The count line heads exactly the rows under it: the invited, the organizer apart.
        assertEquals(
            listOf("mira@example.com", "ben@example.com", "ada@example.org"),
            mine.guests.map { it.email },
        )
        assertEquals("3 guests · 1 accepted, 1 tentative, 1 no answer", mine.guestsLine)
        assertTrue("the person's own event can be edited", mine.canEdit)
        assertEquals(
            listOf(
                EventPage.MenuEntry.Kind.Duplicate,
                EventPage.MenuEntry.Kind.ShowInCalendar,
                EventPage.MenuEntry.Kind.ShareAsText,
                EventPage.MenuEntry.Kind.Delete,
            ),
            enabledMenu(mine),
        )
        assertTrue("nothing is listed that does not act", mine.menu.all { it.isEnabled })
    }

    @Test
    fun anInvitationAnswersAsTheCalendarsAddressAndNamesWhoInvited() {
        val invitation =
            page(
                event(
                    location = "Room Oslo",
                    description = "Join: https://meet.google.com/abc-defg-hij",
                    rrule = "FREQ=MONTHLY",
                    recurrence = "20261221T143000Z",
                    organizer = EventOrganizerOut("mira@example.com", "Mira Klein"),
                    attendees =
                        listOf(
                            guest("mira@example.com", Partstat.Accepted, "Mira Klein"),
                            guest(sam, Partstat.NeedsAction),
                        ),
                    partstat = Partstat.NeedsAction,
                    sourceMessageId = "m1",
                ),
            )

        val bar = invitation.answerBar!!
        assertEquals(sam, bar.address)
        assertNull(bar.current)
        assertEquals("Mira Klein", invitation.invitedBy?.name)
        assertEquals("the organizer is not listed twice", listOf(sam), invitation.guests.map { it.email })
        assertEquals("1 guest · 1 no answer", invitation.guestsLine)
        assertFalse(invitation.actions.any { it is EventPage.Action.MailGuests })
        assertEquals(
            EventPage.Action.Join("https://meet.google.com/abc-defg-hij", "Join Google Meet"),
            invitation.actions.first(),
        )
        assertTrue(invitation.actions.contains(EventPage.Action.SourceMail("m1", "Invitation mail")))
        assertEquals(listOf("No reminder yet"), invitation.reminders?.lines)
        // A guest's own side: which calendar, Busy or Free.
        assertEquals(
            listOf(
                EventPage.MenuEntry.Kind.MoveToCalendar,
                EventPage.MenuEntry.Kind.ShowAsFree,
                EventPage.MenuEntry.Kind.ShowInCalendar,
                EventPage.MenuEntry.Kind.ShareAsText,
            ),
            enabledMenu(invitation),
        )
    }

    @Test
    fun anAnsweredInvitationShowsItsAnswerAndAnUnsentOneSaysSo() {
        val answered =
            page(
                event(
                    organizer = EventOrganizerOut("mira@example.com", null),
                    attendees = listOf(guest(sam, Partstat.Tentative)),
                    partstat = Partstat.Tentative,
                    ownReply = OwnReplyOut(Partstat.Tentative, "o1", "dead", "refused", "2026-12-21T10:00:00Z"),
                ),
            )
        assertEquals(Partstat.Tentative, answered.answerBar?.current)
        // Under the answer bar its own line says the reply was not sent, with Send again.
        assertEquals(emptyList<EventPage.StatusLine.Kind>(), answered.statusLines.map { it.kind })
    }

    @Test
    fun aCancelledEventInAReadOnlyCalendarOffersNothingThatChangesIt() {
        val cancelled =
            page(
                event(
                    start = "2026-12-24T16:00",
                    end = "2026-12-24T16:30",
                    tz = "Europe/Lisbon",
                    location = "https://zoom.us/j/1",
                    status = "cancelled",
                    organizer = EventOrganizerOut("ada@example.org", "Ada Lovelace"),
                    attendees = listOf(guest("ada@example.org", Partstat.Accepted)),
                    partstat = Partstat.Accepted,
                    readOnly = true,
                ),
            )

        assertEquals(
            "the card says read-only; once is enough",
            listOf(EventPage.StatusLine.Kind.Cancelled),
            cancelled.statusLines.map { it.kind },
        )
        assertEquals("Cancelled by Ada Lovelace.", cancelled.statusLines.first().lead)
        assertEquals("It stays in this read-only calendar, crossed out.", cancelled.statusLines.first().text)
        assertNull(cancelled.answerBar)
        assertTrue("no meeting to join on a cancelled event", cancelled.actions.isEmpty())
        assertNull(cancelled.pill)
        assertTrue(cancelled.struck)
        assertEquals(true, cancelled.calendar?.readOnly)
        assertEquals("15:00 – 15:30 in Lisbon", cancelled.otherZone)
        assertEquals(
            listOf(EventPage.MenuEntry.Kind.ShowInCalendar, EventPage.MenuEntry.Kind.ShareAsText),
            cancelled.menu.map { it.kind },
        )
    }

    /** A time stored in UTC is how the server or another client keeps it, not a place: no second line for it. */
    @Test
    fun anEventStoredInUtcHasNoSecondTimeLine() {
        for (zone in listOf("UTC", "Etc/UTC", "GMT", "Z")) {
            assertNull(zone, page(event(start = "2026-12-24T16:00", end = "2026-12-24T16:30", tz = zone)).otherZone)
        }
        assertTrue(EventPage.zoneNamesAPlace("Europe/Lisbon"))
        assertFalse(EventPage.zoneNamesAPlace("Etc/GMT"))
    }

    /** The person's own guest row without a name says "You" over the address, never the address twice. */
    @Test
    fun theOwnGuestRowWithoutANameSaysYouOverTheAddress() {
        val invited =
            page(
                event(
                    organizer = EventOrganizerOut("dana@example.org", "Dana Whitfield"),
                    attendees = listOf(guest(sam, Partstat.Accepted)),
                    partstat = Partstat.Accepted,
                ),
            )
        val own = invited.guests.first { it.isSelf }
        assertEquals("You", own.name)
        assertEquals(sam, own.subtitle)
        assertEquals(sam, own.avatarName)
    }

    @Test
    fun aCancelledInvitationInAWritableCalendarCanLaterBeRemoved() {
        val cancelled =
            page(
                event(
                    status = "cancelled",
                    organizer = EventOrganizerOut("ada@example.org", null),
                    attendees = listOf(guest(sam, Partstat.Accepted)),
                    partstat = Partstat.Accepted,
                ),
            )
        assertEquals("It stays in your calendar, crossed out, until you remove it.", cancelled.statusLines.first().text)
        assertNull("nothing to answer on a cancelled event", cancelled.answerBar)
        // Remove from calendar has no write of its own yet: left out, not greyed.
        assertTrue(cancelled.menu.none { it.kind == EventPage.MenuEntry.Kind.RemoveFromCalendar })
        assertFalse("someone else's event is not the person's to edit", cancelled.canEdit)
    }

    // Status lines

    @Test
    fun aChangeOrCancellationByMailWaitingToBeAppliedSaysSoUntilTheEventIsCancelled() {
        val ada = EventOrganizerOut("ada@example.org", "Ada Lovelace")

        fun held(
            kind: HeldChange?,
            status: String = "confirmed",
        ) = page(event(organizer = ada, partstat = Partstat.Accepted, status = status).copy(heldChange = kind))
            .statusLines
            .firstOrNull { it.kind == EventPage.StatusLine.Kind.HeldByMail }

        val change = held(HeldChange.Change)
        assertEquals("Ada Lovelace changed this by mail.", change?.lead)
        assertEquals("The change is not applied yet; this is the event as it was.", change?.text)
        val cancellation = held(HeldChange.Cancellation)
        assertEquals("Ada Lovelace cancelled this by mail.", cancellation?.lead)
        assertEquals("The cancellation is not applied yet, and the event does not remind.", cancellation?.text)
        assertNull("nothing held, nothing said", held(null))
        assertNull("once cancelled, the event says so itself", held(HeldChange.Cancellation, status = "cancelled"))
    }

    @Test
    fun statusLinesKeepTheCatalogueOrderWhateverCombinationApplies() {
        val troubled =
            page(
                event(
                    status = "cancelled",
                    organizer = EventOrganizerOut("ben@example.com", "Ben"),
                    attendees = listOf(guest(sam, Partstat.Declined)),
                    partstat = Partstat.Declined,
                    isException = true,
                    syncError = "kept another version",
                    ownReply = OwnReplyOut(Partstat.Declined, "o1", "dead", updatedAt = "2026-12-21T10:00:00Z"),
                    readOnly = true,
                ),
                offlineSince = local("2026-12-21T13:48"),
            )

        assertEquals(
            listOf(
                EventPage.StatusLine.Kind.Offline,
                EventPage.StatusLine.Kind.Cancelled,
                EventPage.StatusLine.Kind.ChangeNotKept,
                EventPage.StatusLine.Kind.AnswerNotSent,
                EventPage.StatusLine.Kind.Declined,
            ),
            troubled.statusLines.map { it.kind },
        )
        assertEquals("the page says it in the List's words", "Offline · saved 13:48", troubled.statusLines.first().lead)
    }

    /** What the server found an undecided invitation overlaps, named once, between the answer not sent and the decline. */
    @Test
    fun anUndecidedInvitationSaysWhatItOverlaps() {
        val dentist =
            EventOverlapOut(
                "d1",
                null,
                "Dentist",
                local("2026-12-21T15:00").toString(),
                local("2026-12-21T15:45").toString(),
                "work",
            )
        val invitation =
            page(
                event(
                    organizer = EventOrganizerOut("mira@example.com", "Mira Klein"),
                    attendees = listOf(guest(sam, Partstat.NeedsAction)),
                    partstat = Partstat.NeedsAction,
                    overlaps = listOf(dentist),
                ),
            )
        val line = invitation.statusLines.single()
        assertEquals(EventPage.StatusLine.Kind.Overlap, line.kind)
        assertEquals("Overlaps Dentist, 15:00 – 15:45 in Work.", line.lead)
        assertEquals(listOf("Dentist"), line.emphasized)
        assertTrue(
            EventPage.StatusLine.Kind.AnswerNotSent < EventPage.StatusLine.Kind.Overlap &&
                EventPage.StatusLine.Kind.Overlap < EventPage.StatusLine.Kind.Declined,
        )
    }

    @Test
    fun decliningSaysTheEventIsHiddenOnlyWhileDeclinedEventsAre() {
        val declined = event(organizer = EventOrganizerOut("ben@example.com", null), partstat = Partstat.Declined)
        assertEquals(EventPage.StatusAction.ShowDeclined, page(declined).statusLines.first().action)
        // Shown, the same line takes it back.
        assertEquals(
            EventPage.StatusAction.HideDeclined,
            page(declined, showsDeclined = true).statusLines.first().action,
        )
    }

    @Test
    fun anEventWaitingOnThePhoneAndOneTheServerRefused() {
        fun queued(refusal: String?): EventPage {
            val request =
                createRequest("Call the landlord", "2026-12-21T20:30:00", "2026-12-21T21:00:00", uid = "u1")
                    .copy(calendarId = "personal")
            return EventPage.build(
                EventPageInput(
                    EventPageSubject.Queued(QueuedCreate(request, 0, refusal)),
                    null,
                    ownAddress = null,
                    now = now,
                    clock = clock,
                ),
            )
        }
        assertEquals(listOf(EventPage.StatusLine.Kind.OnThisPhoneOnly), queued(null).statusLines.map { it.kind })
        assertNull(queued(null).statusLines.first().action)
        val refused = queued("Work (shared) is read-only")
        assertEquals(listOf(EventPage.StatusLine.Kind.CouldNotBeSaved), refused.statusLines.map { it.kind })
        assertEquals(EventPage.StatusAction.EditQueued("u1"), refused.statusLines.first().action)
        assertEquals(EventPage.StatusAction.DiscardQueued("u1"), refused.statusLines.first().secondAction)
        // The reason stands as its own sentence, so a calendar's name keeps its capital.
        assertEquals("Could not be saved.", refused.statusLines.first().lead)
        assertTrue(
            refused.statusLines
                .first()
                .text!!
                .startsWith("Work (shared) is read-only. "),
        )
        assertNull(refused.answerBar)
    }

    // Where the person decides

    private val mira = EventOrganizerOut("mira@example.com", "Mira Klein")

    @Test
    fun theOrganizerCarriesNoAnswerAndIsNotCountedAmongTheGuests() {
        val invitation =
            page(
                event(
                    organizer = mira,
                    attendees =
                        listOf(
                            guest("mira@example.com", Partstat.Accepted, "Mira Klein"),
                            guest("ben@example.com", Partstat.NeedsAction),
                            guest(sam, Partstat.NeedsAction, "Sam Berger"),
                        ),
                    partstat = Partstat.NeedsAction,
                ),
            )
        assertNull("the first answer on an invitation is never the organizer's", invitation.invitedBy?.answer)
        assertEquals("the person's own row comes first", sam, invitation.guests.first().email)
        assertEquals("2 guests · 2 no answer", invitation.guestsLine)
    }

    @Test
    fun anAnswerIsForTheSeriesUnlessThePageShowsAnOccurrenceThatDiffers() {
        fun occurrence(isException: Boolean) =
            event(
                organizer = mira,
                attendees = listOf(guest(sam, Partstat.NeedsAction)),
                partstat = Partstat.NeedsAction,
                rrule = "FREQ=MONTHLY",
                recurrence = "20261221T143000Z",
                isException = isException,
            )
        assertTrue(page(occurrence(false)).answersWholeSeriesFirst)
        assertFalse(page(occurrence(true)).answersWholeSeriesFirst)
    }

    @Test
    fun directionsAndATappablePlaceOnlyWhereThereIsSomewhereToGo() {
        fun routes(location: String): Boolean {
            val built = page(event(location = location))
            // The button and the row agree: both, or neither.
            assertEquals(location, built.actions.any { it is EventPage.Action.Directions }, built.place?.routes == true)
            return built.place?.routes == true
        }
        assertTrue(routes("Praxis Dr. Weber\nTheaterstr. 12, Aachen"))
        assertTrue(routes("Theaterstr. 12, Aachen"))
        // A venue: one line, no house number, a town after the comma.
        assertTrue(routes("Haus Overbach, Jülich"))
        // Rooms, however written, have nowhere to route to.
        assertFalse(routes("Room Kopenhagen, 3rd floor"))
        assertFalse(routes("Room Oslo"))
        assertFalse(routes("Meeting room 4"))
        assertFalse(routes("Raum 2.14, 2. OG"))
        // The place itself is still shown, and copied on a long press.
        assertEquals("Room Oslo", page(event(location = "Room Oslo")).place?.title)
    }

    /**
     * The reminder of an invitation is chosen in the reply confirmation, as the line says: no Add or Change
     * beside it, so nothing the person adds is later called "from the invitation". A declined event offers no
     * reminder to add.
     */
    @Test
    fun anInvitationOffersNoReminderButtonUntilItIsAnswered() {
        val unanswered =
            page(
                event(
                    organizer = mira,
                    attendees = listOf(guest(sam, Partstat.NeedsAction)),
                    partstat = Partstat.NeedsAction,
                ),
            )
        assertEquals(listOf("No reminder yet"), unanswered.reminders?.lines)
        assertEquals("You choose one when you answer", unanswered.reminders?.note)
        assertNull(unanswered.reminders?.changeTitle)

        val accepted =
            page(
                event(
                    organizer = mira,
                    attendees = listOf(guest(sam, Partstat.Accepted)),
                    partstat = Partstat.Accepted,
                ),
            )
        assertEquals("Add", accepted.reminders?.changeTitle)

        val declined =
            page(
                event(
                    organizer = mira,
                    attendees = listOf(guest(sam, Partstat.Declined)),
                    partstat = Partstat.Declined,
                ),
            )
        assertNull(declined.reminders)
    }

    @Test
    fun theAnswerBarNamesWhoIsToldAndAsWhom() {
        val bar =
            page(
                event(
                    organizer = mira,
                    attendees = listOf(guest(sam, Partstat.NeedsAction)),
                    partstat = Partstat.NeedsAction,
                ),
            ).answerBar
        assertEquals("Answer Mira Klein as sam@example.com", bar?.header)
        val answered =
            page(
                event(
                    organizer = mira,
                    attendees = listOf(guest(sam, Partstat.Accepted)),
                    partstat = Partstat.Accepted,
                ),
            ).answerBar
        assertEquals("Change your answer to Mira Klein", answered?.header)
    }

    /** The person's own row says what became of their reply, as the line under the bar does. */
    @Test
    fun theOwnRowCarriesTheReplysState() {
        val built =
            page(
                event(
                    organizer = mira,
                    attendees = listOf(guest("ben@example.com", Partstat.Accepted), guest(sam, Partstat.Accepted)),
                    partstat = Partstat.Accepted,
                ),
            )
        val notSent =
            AnswerStatus.make(
                event(
                    organizer = mira,
                    partstat = Partstat.Accepted,
                    ownReply = OwnReplyOut(Partstat.Accepted, "o1", "dead", updatedAt = "2026-12-21T10:00:00Z"),
                ),
                sending = false,
                silent = false,
                offline = false,
                ownAddress = sam,
                now = now,
                clock = clock,
            )
        val marked = built.withReply(notSent).guests
        assertEquals(sam, marked.first().email)
        assertEquals("not sent", marked.first().replyNote)
        assertTrue(marked.first().replyNoteWarns)
        assertNull("only the person's own row", marked.last().replyNote)
    }

    @Test
    fun anInvitationNoAddressAnswersForSaysWhyItCannotBeAnswered() {
        val unlinked =
            EventPage.build(
                EventPageInput(
                    subject =
                        EventPageSubject.Event(
                            event(
                                organizer = mira,
                                attendees = listOf(guest(sam, Partstat.NeedsAction)),
                                partstat = Partstat.NeedsAction,
                            ),
                        ),
                    calendar = calendar(),
                    ownAddress = null,
                    now = now,
                    clock = clock,
                ),
            )
        assertNull(unlinked.answerBar)
        assertTrue(unlinked.statusLines.any { it.kind == EventPage.StatusLine.Kind.CannotAnswer })
        assertNull("no \"you choose one when you answer\" where nobody can", unlinked.reminders?.note)
    }

    @Test
    fun joinIsTheFilledButtonOnlyUntilTheMeetingIsOver() {
        val link = "Join: https://zoom.us/j/123"
        assertTrue(page(event(description = link)).joinIsProminent)
        assertFalse(page(event(end = "2026-12-21T13:00", description = link)).joinIsProminent)
    }

    /**
     * Declined, not told and not kept are one card about one answer, headed by the worst; the line under the
     * bar then adds nothing. One fact alone keeps its own line.
     */
    @Test
    fun twoFactsAboutOneAnswerAreOneCard() {
        val troubled =
            event(
                organizer = mira,
                attendees = listOf(guest(sam, Partstat.Declined)),
                partstat = Partstat.Declined,
                syncError = "kept another version",
                ownReply = OwnReplyOut(Partstat.Declined, "o1", "dead", updatedAt = "2026-12-21T10:00:00Z"),
            )
        val built = page(troubled)
        assertTrue(built.answerBar != null)
        val cards =
            built.statusLines.filter {
                it.kind in
                    setOf(
                        EventPage.StatusLine.Kind.ChangeNotKept,
                        EventPage.StatusLine.Kind.AnswerNotSent,
                        EventPage.StatusLine.Kind.Declined,
                    )
            }
        // One card for what waits; whether declined events show is a grey line of its own.
        assertEquals(2, cards.size)
        val card = cards.single { it.isAnswerCard }
        assertEquals("You declined, but Mira Klein has not been told.", card.lead)
        assertEquals(EventPage.StatusAction.SendAgain, card.action)
        assertTrue(card.text!!.contains("Your last change was not kept either"))
        assertFalse("not said twice", card.text!!.contains("The reply was not sent."))
        assertEquals(
            EventPage.StatusAction.ShowDeclined,
            cards.single { it.kind == EventPage.StatusLine.Kind.Declined }.action,
        )
        val status =
            AnswerStatus.make(
                troubled,
                sending = false,
                silent = false,
                offline = false,
                ownAddress = sam,
                now = now,
                clock = clock,
            )
        assertTrue(status != null)
        assertNull("the card says it; the line under the bar does not repeat it", built.barStatus(status))

        // Offline, Send again cannot go: the card says when it can, and offers none.
        val offline = page(troubled, offlineSince = local("2026-12-21T13:48"))
        val offlineCard = offline.statusLines.single { it.isAnswerCard }
        assertTrue(offlineCard.text!!.contains("Send it again once you are online."))
        assertNull(offlineCard.action)

        val onlyDeclined =
            page(
                event(
                    organizer = mira,
                    attendees = listOf(guest(sam, Partstat.Declined)),
                    partstat = Partstat.Declined,
                ),
            )
        assertEquals(
            "You declined.",
            onlyDeclined.statusLines.single { it.kind == EventPage.StatusLine.Kind.Declined }.lead,
        )
        assertFalse(onlyDeclined.statusLines.any { it.isAnswerCard })
    }

    @Test
    fun aGuestIsNotToldAnOccurrenceDiffers() {
        val differing =
            event(
                organizer = mira,
                attendees = listOf(guest(sam, Partstat.Accepted)),
                partstat = Partstat.Accepted,
                rrule = "FREQ=WEEKLY",
                recurrence = "20261221T143000Z",
                isException = true,
            )
        assertFalse(page(differing).statusLines.any { it.kind == EventPage.StatusLine.Kind.Exception })
    }

    // When

    @Test
    fun theUrgencyPillFollowsTheClock() {
        fun pill(
            start: String,
            end: String,
        ) = page(event(start = start, end = end)).pill

        assertEquals(
            EventPage.Pill(CalendarRelativeText.pill(TodayMarks.Mark.Running(28))!!, EventPage.Pill.Tone.Now),
            pill("2026-12-21T13:30", "2026-12-21T14:30"),
        )
        assertEquals(
            EventPage.Pill(CalendarRelativeText.pill(TodayMarks.Mark.Next(88))!!, EventPage.Pill.Tone.Soon),
            pill("2026-12-21T15:30", "2026-12-21T16:30"),
        )
        assertEquals("ended 1 h 32 min ago", pill("2026-12-21T11:00", "2026-12-21T12:30")?.text)
        assertEquals(
            EventPage.Pill(CalendarRelativeText.dayHeader(2), EventPage.Pill.Tone.Plain),
            pill("2026-12-23T08:12", "2026-12-23T10:47"),
        )
    }

    @Test
    fun whenNamesTodayAndKeepsAllDayEndsExclusive() {
        assertEquals(
            "Today · 15:30 – 16:30",
            EventPage.time(local("2026-12-21T15:30"), local("2026-12-21T16:30"), false, now, clock),
        )
        // All-day 24 to 26 December: the server's end is midnight of the 27th, which is not a day of it.
        assertEquals(
            "Thu 24 – Sat 26 Dec",
            EventPage.time(
                Instant.parse("2026-12-24T00:00:00Z"),
                Instant.parse("2026-12-27T00:00:00Z"),
                true,
                now,
                clock,
            ),
        )
        assertEquals(
            "Fri 25 Dec · 22:30 – Sat 26 Dec · 06:00",
            EventPage.time(local("2026-12-25T22:30"), local("2026-12-26T06:00"), false, now, clock),
        )
        // Ending at midnight is still the one day.
        assertEquals(
            "Tue 22 Dec · 20:00 – 00:00",
            EventPage.time(local("2026-12-22T20:00"), local("2026-12-23T00:00"), false, now, clock),
        )
    }

    // Reminders

    @Test
    fun whatKeepsAReminderFromShowingIsSaidUnderTheReminders() {
        val reminded =
            event(reminders = listOf(EventReminder(offsetMinutes = -60), EventReminder(offsetMinutes = -1440)))
        assertNull(page(reminded).reminders?.obstacle)

        val calendarOff = page(reminded, calendar = calendar(notifyReminders = false)).reminders?.obstacle
        assertEquals("Reminders are off for the Work calendar.", calendarOff?.lead)
        assertEquals(false, calendarOff?.isWarning)

        // The phone's own reason comes before the calendar's.
        val denied =
            page(reminded, calendar = calendar(notifyReminders = false), obstacle = ReminderObstacle.NotificationsOff)
        assertEquals(true, denied.reminders?.obstacle?.isWarning)
        assertEquals(EventPage.TurnOn.SystemSettings, denied.reminders?.obstacle?.turnOn)
        // Each line's Turn on turns on what its sentence names; the calendar's own switch on the server.
        assertEquals(EventPage.TurnOn.Calendar, calendarOff?.turnOn)
        assertEquals(
            EventPage.TurnOn.ThisPhone,
            page(reminded, obstacle = ReminderObstacle.OffOnThisPhone).reminders?.obstacle?.turnOn,
        )
        // Without push the page says reminders may come late and why, with Details to the phone's settings.
        val noPush = page(reminded, obstacle = ReminderObstacle.NoPush).reminders?.obstacle
        assertEquals("Reminders may come late on this phone:", noPush?.lead)
        assertEquals("the server cannot reach it.", noPush?.text)
        assertEquals(EventPage.TurnOn.PushSettings, noPush?.turnOn)
        // The quick sheet and the reply confirmation leave that line out: nothing can be done there.
        assertNull(EventPage.reminderLine(ReminderObstacle.NoPush, null, 1, inSheet = true))
        assertNotNull(EventPage.reminderLine(ReminderObstacle.NotificationsOff, null, 1, inSheet = true))

        // Late alarms on Android are a grey fact about timing, and the calendar's own switch outranks it.
        val late = page(reminded, obstacle = ReminderObstacle.LateWithoutConnection).reminders?.obstacle
        assertEquals("Reminders may be some minutes late without a connection.", late?.lead)
        assertEquals(false, late?.isWarning)
        assertEquals(
            "Reminders are off for the Work calendar.",
            page(
                reminded,
                calendar = calendar(notifyReminders = false),
                obstacle = ReminderObstacle.LateWithoutConnection,
            ).reminders
                ?.obstacle
                ?.lead,
        )

        // A declined event reminds of nothing, so nothing is said about it.
        val declined =
            event(
                organizer = EventOrganizerOut("ben@example.com", null),
                partstat = Partstat.Declined,
                reminders = listOf(EventReminder(offsetMinutes = -15)),
            )
        assertNull(page(declined, obstacle = ReminderObstacle.NotificationsOff).reminders?.obstacle)
    }

    @Test
    fun remindersReadInWords() {
        val today = LocalDate.of(2026, 12, 21)
        assertEquals("10 min after the start", EventPage.reminderText(EventReminder(offsetMinutes = 10), clock, today))
        assertEquals(
            "At 20 Dec, 18:00",
            EventPage.reminderText(EventReminder(at = local("2026-12-20T18:00").toString()), clock, today),
        )
    }

    // Hand-offs

    @Test
    fun onlyAWebLinkIsOpenedAndItNamesItsSite() {
        assertEquals(
            EventPage.Action.OpenLink("https://www.ns.nl/en/journeyplanner", "Open in ns.nl"),
            EventPage.openLink("https://www.ns.nl/en/journeyplanner"),
        )
        assertNull(EventPage.openLink("javascript:alert(1)"))
        assertNull(EventPage.openLink("file:///etc/passwd"))
    }

    /** The List calls a place that is only a link a video call; the page must reach that link, whatever the service. */
    @Test
    fun aPlaceThatIsOnlyALinkOfAnUnnamedServiceIsJoined() {
        val call = page(event(location = "https://meet.example.com/mira"))
        assertEquals(EventPage.Action.Join("https://meet.example.com/mira", "Join video call"), call.actions.first())
        assertNull(call.place)
    }

    @Test
    fun aPlaceThatIsOnlyALinkIsAMeetingNotADirection() {
        assertNull(EventPage.place("https://zoom.us/j/123"))
        val place = EventPage.place("Aachen Hbf\nBahnhofplatz 2a, 52064 Aachen")
        assertEquals("Aachen Hbf", place?.title)
        assertEquals("Bahnhofplatz 2a, 52064 Aachen", place?.detail)
        assertEquals("geo:0,0?q=Aachen%20Hbf%2C%20Bahnhofplatz%202a%2C%2052064%20Aachen", place?.mapsUri)
    }

    @Test
    fun notesMakeLinksAddressesAndNumbersTappableButNotDatesOrTimes() {
        val text =
            "Mockups: https://docs.example.com/a. Questions to ada@example.org or +49 30 2970 1234. " +
                "Meet 24.12.2026 at 09:00, room 2026-12-24."
        val parts = EventNotes.parts(text)
        assertEquals(
            listOf("https://docs.example.com/a", "mailto:ada@example.org", "tel:+493029701234"),
            parts.filterIsInstance<EventNotes.Part.Link>().map { it.url },
        )
        assertEquals(
            "nothing of the notes is lost or doubled",
            text,
            parts.joinToString("") {
                when (it) {
                    is EventNotes.Part.Text -> it.text
                    is EventNotes.Part.Link -> it.text
                }
            },
        )
    }

    // The page while it is open

    private val live = MutableSharedFlow<List<LiveEvent>>()
    private val reachability = MutableStateFlow<Reachability>(Reachability.Online)
    private val backend = FakeCalendarBackend()
    private val dec = YearMonth.of(2026, 12)

    private suspend fun TestScope.openStore(vararg events: EventInstanceOut): CalendarStore {
        backend.events[dec] = events.toList()
        backend.calendars = listOf(calendar())
        val store =
            CalendarStore(backend, MemoryCalendarCopy(), backgroundScope, {
                BERLIN
            }, { LocalDate.of(2026, 12, 21) }, { now.toEpochMilli() })
        store.follow(live, reachability)
        runCurrent()
        store.open()
        return store
    }

    private fun TestScope.page(
        key: EventKey,
        store: CalendarStore,
    ) = EventPageStore(key, store, backend, backgroundScope, { BERLIN }, { now.toEpochMilli() })

    private suspend fun EventPageStore.phaseNow(): EventPageStore.Phase = phase.first()

    private fun EventPageStore.Phase.title(): String? =
        (this as? EventPageStore.Phase.Shown)?.let { EventPage.build(it.input(now, clock)).title }

    @Test
    fun thePageOpensAtOnceFromTheListAndBringsTheServersNewerCopyToTheListToo() =
        runTest {
            val original = event(summary = "Planning")
            val store = openStore(original)
            val page = page(EventKey.of(original), store)
            assertEquals("drawn before the server answered", "Planning", page.phaseNow().title())

            backend.single[EventKey.of(original)] = original.copy(summary = "Planning, moved room")
            page.refresh()

            assertEquals("Planning, moved room", page.phaseNow().title())
            assertEquals(
                "Planning, moved room",
                store.state.value
                    .event(EventKey.of(original))
                    ?.summary,
            )
            assertTrue(
                CalendarListModel
                    .of(store.state.value, now, BERLIN, LocalDate.of(2026, 12, 21))
                    .rows
                    .any { it is CalendarRow.Event && it.event.summary == "Planning, moved room" },
            )
        }

    @Test
    fun anEventDeletedWhileOpenSaysSoAndLeavesTheList() =
        runTest {
            val original = event()
            val store = openStore(original)
            backend.single[EventKey.of(original)] = original
            val page = page(EventKey.of(original), store)
            page.refresh()
            assertTrue(page.phaseNow() is EventPageStore.Phase.Shown)

            backend.single.clear()
            page.refresh()

            assertEquals(EventPageStore.Phase.Deleted, page.phaseNow())
            assertNull(store.state.value.event(EventKey.of(original)))
        }

    /** A read of the List that no longer holds the event makes the page ask the server: gone or only moved. */
    @Test
    fun anEventThatLeavesTheListIsAskedForAgain() =
        runTest {
            val original = event()
            val store = openStore(original)
            val page = page(EventKey.of(original), store)
            backend.single[EventKey.of(original)] = original
            page.follow()
            runCurrent()

            backend.single.clear()
            backend.events[dec] = emptyList()
            store.refresh()
            runCurrent()

            assertEquals(EventPageStore.Phase.Deleted, page.phaseNow())
        }

    @Test
    fun offlineTheSavedCopyShowsWithItsTimeAndWithoutOneThePageSaysWhy() =
        runTest {
            val original = event()
            val store = openStore(original)
            backend.readFailure = ApiError.Transport("offline")
            val page = page(EventKey.of(original), store)
            page.refresh()
            val shown = page.phaseNow() as EventPageStore.Phase.Shown
            assertEquals(
                EventPage.StatusLine.Kind.Offline,
                EventPage
                    .build(shown.input(now, clock))
                    .statusLines
                    .first()
                    .kind,
            )

            val missing = page(EventKey("e404", null), store)
            assertEquals(EventPageStore.Phase.Loading, missing.phaseNow())
            missing.refresh()
            assertEquals(EventPageStore.Phase.Unavailable(EventPageStore.Failure.Unreachable), missing.phaseNow())
        }

    @Test
    fun anEventWaitingOnThePhoneIsFollowedToTheServersCopyOnceAccepted() =
        runTest {
            val store = openStore()
            backend.createFailure = ApiError.Transport("offline")
            val entry = store.enqueue(createRequest("Call the landlord", "2026-12-21T20:30:00", "2026-12-21T21:00:00"))
            runCurrent()
            val page = page(entry.key, store)
            val waiting = page.phaseNow() as EventPageStore.Phase.Shown
            assertEquals(
                listOf(EventPage.StatusLine.Kind.OnThisPhoneOnly),
                EventPage.build(waiting.input(now, clock)).statusLines.map { it.kind },
            )

            backend.createFailure = null
            store.drain()

            val saved = page.phaseNow() as EventPageStore.Phase.Shown
            val built = EventPage.build(saved.input(now, clock))
            assertEquals("Call the landlord", built.title)
            assertTrue(built.statusLines.isEmpty())
        }
}
