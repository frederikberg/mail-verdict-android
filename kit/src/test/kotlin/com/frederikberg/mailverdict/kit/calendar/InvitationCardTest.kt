package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.IdentityResponse
import com.frederikberg.mailverdict.contract.InvitationMethod
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.InvitationStatus
import com.frederikberg.mailverdict.contract.OwnReplyOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.calendar.InvitationCard.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** Fixtures shared by the calendar tests. */
internal object CalendarFixtures {
    const val CALENDAR = "cal-1"
    const val IDENTITY = "id-1"
    const val MESSAGE = "msg-1"
    const val OBJECT = "obj-1"

    fun invitation(
        status: InvitationStatus,
        method: InvitationMethod = InvitationMethod.Request,
        ownAddress: String? = "me@example.org",
        calendarId: String? = null,
        objectId: String? = OBJECT,
    ) = InvitationResponse(
        messageId = MESSAGE,
        method = method,
        status = status,
        uid = "u",
        summary = "Kickoff",
        dtstart = "2024-01-01T09:00:00+00:00",
        dtend = "2024-01-01T10:30:00+00:00",
        allDay = false,
        organizer = EventOrganizerOut("org@example.org"),
        ownAddress = ownAddress,
        sequence = 2,
        calendarId = calendarId,
        objectId = objectId,
        fromAddr = "spoof@lookalike.example",
    )

    fun calendar(
        identity: String?,
        color: String = "#22c55e",
        readOnly: Boolean = false,
    ) = CalendarResponse(
        id = CALENDAR,
        davAccountId = "dav",
        davAccountName = "a",
        displayName = "Personal",
        color = color,
        isVisible = true,
        isEnabled = true,
        readOnly = readOnly,
        identityId = identity,
        intake = "none",
        holdsEvents = true,
        initialSyncDone = true,
        totalCount = 0,
    )

    fun event(
        partstat: Partstat?,
        ownReply: OwnReplyOut? = null,
        organizer: EventOrganizerOut? = EventOrganizerOut("org@example.org", "Olga"),
        recurring: Boolean = false,
    ) = EventInstanceOut(
        objectId = OBJECT,
        calendarId = CALENDAR,
        uid = "u",
        summary = "Kickoff",
        dtstart = "2024-01-01T09:00:00+00:00",
        dtend = "2024-01-01T10:30:00+00:00",
        allDay = false,
        status = "confirmed",
        sequence = 0,
        organizer = organizer,
        partstat = partstat,
        isRecurring = recurring,
        isException = false,
        pending = false,
        ownReply = ownReply,
        readOnly = false,
        transparency = "opaque",
    )

    val identity =
        IdentityResponse(IDENTITY, "acc", "me@example.org", isDefault = true, createdAt = "2024-01-01T00:00:00Z")

    fun imported(hasIdentity: Boolean = true) =
        InvitationCardModel(
            invitation = invitation(InvitationStatus.Imported, calendarId = CALENDAR),
            calendars = listOf(calendar(if (hasIdentity) IDENTITY else null)),
            identities = listOf(identity),
            event = event(Partstat.NeedsAction),
        )
}

class InvitationCardTest {
    private fun card(model: InvitationCardModel) =
        InvitationCard.from(model, ZoneOffset.UTC, clock24 = true, now = Instant.parse("2024-01-03T12:00:00Z"))

    private inline fun <reified T : Section> InvitationCard.section(): T? = sections.filterIsInstance<T>().firstOrNull()

    private fun lines(card: InvitationCard) = card.sections.filterIsInstance<Section.Line>().map { it.text }

    @Test
    fun aForwardedInvitationOffersAddingButNoAnswer() {
        val card =
            card(
                InvitationCardModel(
                    CalendarFixtures.invitation(InvitationStatus.Unlinked, ownAddress = null),
                    calendars = listOf(CalendarFixtures.calendar(null)),
                ),
            )
        assertTrue("You were not invited directly, so a reply cannot be sent." in lines(card))
        assertNull(card.section<Section.Answers>())
        assertTrue(card.section<Section.AddToCalendar>()!!.button.enabled)
    }

    @Test
    fun aDirectInvitationCanBeAnsweredBeforeItIsInACalendar() {
        val card =
            card(
                InvitationCardModel(
                    CalendarFixtures.invitation(InvitationStatus.Unlinked),
                    calendars = listOf(CalendarFixtures.calendar(null)),
                ),
            )
        assertTrue(card.section<Section.Answers>()!!.buttons.all { (_, button) -> button.enabled })
        assertTrue(card.section<Section.AddToCalendar>()!!.button.enabled)
    }

    @Test
    fun addingNeedsACalendarThatCanBeWritten() {
        val card =
            card(
                InvitationCardModel(
                    CalendarFixtures.invitation(InvitationStatus.Unlinked),
                    calendars = listOf(CalendarFixtures.calendar(null, readOnly = true)),
                ),
            )
        assertFalse(card.section<Section.AddToCalendar>()!!.button.enabled)
    }

    @Test
    fun retryIsOnlyPressableWithTheInvitationsOwnCalendar() {
        val without = card(InvitationCardModel(CalendarFixtures.invitation(InvitationStatus.Failed)))
        assertFalse(without.section<Section.Retry>()!!.button.enabled)
        val with =
            card(
                InvitationCardModel(
                    CalendarFixtures.invitation(InvitationStatus.Failed, calendarId = CalendarFixtures.CALENDAR),
                ),
            )
        assertTrue(with.section<Section.Retry>()!!.button.enabled)
    }

    @Test
    fun answeringIsDisabledWithoutAnIdentityToAnswerFrom() {
        val without = card(CalendarFixtures.imported(hasIdentity = false)).section<Section.Answers>()!!
        assertTrue(without.buttons.none { it.second.enabled })
        assertTrue("This calendar has no identity to reply from." in without.notes)
        val with = card(CalendarFixtures.imported()).section<Section.Answers>()!!
        assertTrue(with.buttons.all { it.second.enabled })
    }

    @Test
    fun answeringIsDisabledInAReadOnlyCalendarAndTheCardSaysSo() {
        val model = CalendarFixtures.imported()
        val readOnly =
            model.copy(
                calendars = listOf(CalendarFixtures.calendar(CalendarFixtures.IDENTITY, readOnly = true)),
            )

        val answers = card(readOnly).section<Section.Answers>()!!

        assertTrue(answers.buttons.none { it.second.enabled })
        assertTrue(InvitationCard.READ_ONLY_NOTE in answers.notes)
        assertTrue(card(model).section<Section.Answers>()!!.buttons.all { it.second.enabled })
    }

    @Test
    fun theEventsOwnFlagDecidesWhenTheCalendarListLacksItsCalendar() {
        val model = CalendarFixtures.imported().copy(calendars = emptyList())
        assertFalse(model.copy(event = CalendarFixtures.event(Partstat.NeedsAction)).isReadOnly)
        assertTrue(model.copy(event = CalendarFixtures.event(Partstat.NeedsAction).copy(readOnly = true)).isReadOnly)
    }

    @Test
    fun theTappedAnswerShowsFilledBeforeTheServerAnswers() {
        val answers =
            card(CalendarFixtures.imported().copy(optimisticPartstat = Partstat.Tentative)).section<Section.Answers>()!!
        assertEquals(listOf(Reply.Tentative), answers.buttons.filter { it.second.prominent }.map { it.first })
    }

    @Test
    fun whileARequestRunsOnlyEventDetailsStaysPressable() {
        val card = card(CalendarFixtures.imported().copy(busy = CardBusy.Responding(Reply.Accepted)))
        val answers = card.section<Section.Answers>()!!
        assertTrue(answers.buttons.none { it.second.enabled })
        assertTrue(
            answers.buttons
                .first { it.first == Reply.Accepted }
                .second.busy,
        )
        assertFalse(answers.noteEnabled)
        assertNotNull(card.section<Section.Details>())
    }

    @Test
    fun aReviewCardNamesTheClaimedAndTheActualSender() {
        val review =
            card(
                InvitationCardModel(
                    CalendarFixtures.invitation(InvitationStatus.PendingReview, method = InvitationMethod.Cancel),
                ),
            ).section<Section.Review>()!!
        assertEquals("Confirm Cancellation", review.confirm.label)
        assertTrue(review.destructive)
        assertEquals("org@example.org", review.claimedSender)
        assertEquals("spoof@lookalike.example", review.actualSender)
    }

    @Test
    fun aReplyThatCouldNotBeDeliveredOffersSendAgain() {
        val dead = OwnReplyOut(Partstat.Accepted, "o", "dead", "mailbox full", "2024-01-01T00:00:00Z")
        val model = CalendarFixtures.imported().copy(event = CalendarFixtures.event(Partstat.Accepted, dead))
        val answers = card(model).section<Section.Answers>()!!
        assertEquals(
            "You accepted, but the organizer has not been told. The reply could not be sent: mailbox full",
            answers.dead!!.first,
        )
        assertEquals("Send Again", answers.dead!!.second.label)
    }

    @Test
    fun anAnswerRecordedAfterTheLastReplyWasNotSent() {
        val sent = OwnReplyOut(Partstat.Accepted, "o", "sent", null, "2024-01-01T00:00:00Z")
        val model = CalendarFixtures.imported().copy(event = CalendarFixtures.event(Partstat.Declined, sent))
        val answers = card(model).section<Section.Answers>()!!
        assertTrue("Not sent to the organizer" in answers.notes)
        assertFalse("Reply sent" in answers.notes)
    }

    @Test
    fun theHeaderAndStatusReadLikeTheWeb() {
        val card =
            card(
                CalendarFixtures.imported().copy(
                    invitation =
                        CalendarFixtures.invitation(
                            InvitationStatus.Updated,
                            calendarId = CalendarFixtures.CALENDAR,
                        ),
                ),
            )
        assertEquals("Mon 1 Jan · 09:00 – 10:30", card.time)
        val twelve =
            InvitationCard.from(
                InvitationCardModel(CalendarFixtures.invitation(InvitationStatus.Updated)),
                ZoneOffset.UTC,
                clock24 = false,
                now = Instant.parse("2024-01-03T12:00:00Z"),
            )
        assertEquals("the phone's own clock, as on the event's page", "Mon 1 Jan · 9:00 AM – 10:30 AM", twelve.time)
        assertEquals("Invitation from org@example.org", card.organizer)
        assertEquals(Section.InCalendar("Updated in", "Personal", " (version 2)"), card.section<Section.InCalendar>())
        assertEquals("#22c55e", card.barColor)
        assertEquals(
            "Mon 1 Jan · all-day",
            InvitationCard.eventTime(
                "2024-01-01T00:00:00Z",
                "2024-01-02T00:00:00Z",
                allDay = true,
                CalendarClock(ZoneOffset.UTC, clock24 = true),
                Instant.parse("2024-01-03T12:00:00Z"),
            ),
        )
    }

    @Test
    fun aCancelledEventIsSaidInRedWithoutACalendarColour() {
        val card = card(InvitationCardModel(CalendarFixtures.invitation(InvitationStatus.Cancelled)))
        assertTrue(card.cancelled)
        assertNull(card.barColor)
        assertEquals(
            InvitationCard.Tone.Danger,
            card.sections
                .filterIsInstance<Section.Line>()
                .single()
                .tone,
        )
    }

    @Test
    fun theConfirmationSaysWhoIsToldFromWhereWithTheNote() {
        val model =
            CalendarFixtures.imported().copy(
                event = CalendarFixtures.event(Partstat.NeedsAction, recurring = true),
            )
        val confirmation = model.confirmation(Reply.Declined, comment = "  Travelling  ")!!
        assertEquals("Decline “Kickoff”?", confirmation.title)
        assertEquals("Declined: Kickoff", confirmation.subject)
        assertEquals("me@example.org has declined the invitation.\n\nTravelling", confirmation.text)
        assertEquals(
            "Your answer is mailed to Olga <org@example.org> from me@example.org, and answers every occurrence of the series.",
            confirmation.routing,
        )
    }

    @Test
    fun anEventWithoutAnOrganizerIsAnsweredWithoutAConfirmation() {
        val model =
            CalendarFixtures.imported().copy(
                event = CalendarFixtures.event(Partstat.NeedsAction, organizer = null),
            )
        assertNull(model.confirmation(Reply.Accepted))
    }
}
