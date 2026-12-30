package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.InvitationStatus
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class InvitationStoreTest {
    private class Backend(
        var invitation: InvitationResponse =
            CalendarFixtures.invitation(InvitationStatus.Imported, calendarId = CalendarFixtures.CALENDAR),
        var event: EventInstanceOut = CalendarFixtures.event(Partstat.NeedsAction),
    ) : InvitationBackend {
        val responses = mutableListOf<RespondRequest>()
        val imports = mutableListOf<ImportInvitationRequest>()
        var importsToCalendar = false
        var failInvitation = false
        var calendarReadOnly = false
        var failRespond: Exception? = null
        var respondGate: CompletableDeferred<Unit>? = null

        override suspend fun invitation(messageId: String): InvitationResponse {
            if (failInvitation) throw ApiError.Http(404, "Not Found")
            return invitation
        }

        override suspend fun calendars() =
            listOf(CalendarFixtures.calendar(CalendarFixtures.IDENTITY, readOnly = calendarReadOnly))

        override suspend fun identities() = listOf(CalendarFixtures.identity)

        override suspend fun event(objectId: String) = event

        override suspend fun import(
            messageId: String,
            request: ImportInvitationRequest,
        ): InvitationResponse {
            imports += request
            if (importsToCalendar) {
                invitation = CalendarFixtures.invitation(InvitationStatus.Imported, calendarId = request.calendarId)
            }
            return invitation
        }

        override suspend fun respond(
            objectId: String,
            request: RespondRequest,
        ): EventInstanceOut {
            respondGate?.await()
            responses += request
            failRespond?.let { throw it }
            event = event.copy(partstat = request.partstat)
            return event
        }
    }

    /** Accept on an invitation in no calendar yet: the event goes in first, then the answer goes out from there. */
    @Test
    fun anAnswerPutsTheEventIntoTheCalendarOnTheWay() =
        runBlocking {
            val backend =
                Backend(invitation = CalendarFixtures.invitation(InvitationStatus.Unlinked)).apply {
                    importsToCalendar = true
                }
            val store = InvitationStore(CalendarFixtures.MESSAGE, backend)
            store.load()
            store.setComment("Gladly")
            assertNull(store.addAndRespond(CalendarFixtures.CALENDAR, Reply.Accepted, sendReply = true))
            assertEquals(CalendarFixtures.CALENDAR, backend.imports.single().calendarId)
            assertEquals(Partstat.Accepted, backend.responses.single().partstat)
            assertEquals("Gladly", backend.responses.single().comment)
        }

    @Test
    fun aMessageWhoseInvitationCannotBeReadShowsNoCard() =
        runBlocking {
            val store = InvitationStore(CalendarFixtures.MESSAGE, Backend().apply { failInvitation = true })
            store.load()
            assertNull(store.model.value)
        }

    @Test
    fun answeringWithoutMailingTheOrganizerSendsThatChoiceAndTheNote() =
        runBlocking {
            val backend = Backend()
            val store = InvitationStore(CalendarFixtures.MESSAGE, backend)
            store.load()
            store.setComment("  See you  ")
            assertNull(store.respond(Reply.Declined, sendReply = false))

            val sent = backend.responses.single()
            assertEquals(Partstat.Declined, sent.partstat)
            assertFalse(sent.sendReply)
            assertEquals("See you", sent.comment)
            assertEquals(CalendarFixtures.IDENTITY, sent.identityId)
            val model = store.model.value!!
            assertEquals(Partstat.Declined, model.displayedPartstat)
            assertEquals("", model.comment)
            assertNull(model.busy)
        }

    @Test
    fun anAnswerInAReadOnlyCalendarIsNotSentAndSaysWhy() =
        runBlocking {
            val backend = Backend().apply { calendarReadOnly = true }
            val store = InvitationStore(CalendarFixtures.MESSAGE, backend)
            store.load()

            assertEquals(InvitationCard.READ_ONLY_NOTE, store.respond(Reply.Accepted))

            assertEquals(emptyList<RespondRequest>(), backend.responses)
            assertNull(store.model.value!!.busy)
        }

    @Test
    fun aSecondAnswerWhileTheFirstIsInFlightIsNotSent() =
        runBlocking {
            val backend = Backend().apply { respondGate = CompletableDeferred() }
            val store = InvitationStore(CalendarFixtures.MESSAGE, backend)
            store.load()
            val first = async { store.respond(Reply.Accepted) }
            while (store.model.value?.busy == null) yield()
            assertEquals(Partstat.Accepted, store.model.value!!.displayedPartstat)
            assertNull(store.respond(Reply.Declined))
            backend.respondGate!!.complete(Unit)
            first.await()
            assertEquals(listOf(Partstat.Accepted), backend.responses.map { it.partstat })
        }

    @Test
    fun aRefusedAnswerIsReportedAndTheCardShowsWhatTheServerHolds() =
        runBlocking {
            val backend = Backend().apply { failRespond = ApiError.Detail("Calendar is read-only", 403) }
            val store = InvitationStore(CalendarFixtures.MESSAGE, backend)
            store.load()
            assertEquals("Calendar is read-only", store.respond(Reply.Accepted))
            val model = store.model.value!!
            assertEquals(Partstat.NeedsAction, model.displayedPartstat)
            assertNull(model.busy)
        }

    @Test
    fun addingWithAlwaysUseLinksTheOrganizerUnlessTheInvitationWasForwarded() =
        runBlocking {
            val backend = Backend(invitation = CalendarFixtures.invitation(InvitationStatus.Unlinked))
            val store = InvitationStore(CalendarFixtures.MESSAGE, backend)
            store.load()
            store.toggleAlwaysUse()
            store.add(CalendarFixtures.CALENDAR)
            backend.invitation = CalendarFixtures.invitation(InvitationStatus.Unlinked, ownAddress = null)
            store.load()
            store.add(CalendarFixtures.CALENDAR)
            assertEquals(
                listOf(
                    ImportInvitationRequest(CalendarFixtures.CALENDAR, link = true),
                    ImportInvitationRequest(CalendarFixtures.CALENDAR),
                ),
                backend.imports,
            )
        }

    @Test
    fun onlyACalendarAttachmentCarriesAnInvitation() {
        fun part(type: String?) =
            com.frederikberg.mailverdict.contract
                .AttachmentSummary("a", contentType = type)
        assertEquals(
            true,
            InvitationStore.carriesInvitation(listOf(part("application/pdf"), part("text/calendar; method=REQUEST"))),
        )
        assertEquals(false, InvitationStore.carriesInvitation(listOf(part("application/pdf"), part(null))))
    }
}
