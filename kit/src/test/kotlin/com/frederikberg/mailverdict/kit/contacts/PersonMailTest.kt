package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.SearchResult
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/**
 * "Mail with Lena" through the real client, on the canned answers fixture mode and the pictures show: the
 * server's search takes one address at a time, as fixture mode answers it.
 */
class PersonMailTest {
    private val api =
        ApiClient(
            RequestFactory("http://fixture.invalid", "Test phone") { AuthMode.None },
            OkHttpClient.Builder().addInterceptor(FixtureInterceptor(Fixtures.routes)).build(),
        )

    /**
     * The newest conversations come from every address, and "All mail" is a line per address with mail, each
     * with that address's own count: one line called "all" would open one address's mail alone, and the counts
     * added up would count a mail to both twice. A new mail goes out from the account of the newest one.
     */
    @Test
    fun mailWithAPersonCoversEveryAddressAndEachAllMailLineCountsItsOwn() =
        runBlocking {
            val mail =
                PersonMailLookup.of(
                    api,
                    listOf("lena@example.com", "Lena.Hofmann@work.example", "old@example.org"),
                )

            assertEquals(
                listOf("Climbing on Saturday?", "Moodboard for the shop", "Re: Book club: next date"),
                mail.latest.map { it.subject },
            )
            assertEquals(
                listOf(PersonAllMail("lena@example.com", 30), PersonAllMail("lena.hofmann@work.example", 17)),
                mail.allMail,
            )
            assertEquals(false, mail.allMailNamesThePerson)
            assertEquals("lena.hofmann@work.example", mail.foundUnder[mail.latest[1].id])
            assertEquals(Fixtures.PRIVATE_ACCOUNT, mail.lastAccountId)
        }

    /** Someone else's page shows none of it: the search answers for the address it is asked about. */
    @Test
    fun anotherPersonsSearchFindsNoneOfLenasMail() =
        runBlocking {
            val mail = PersonMailLookup.of(api, listOf("ben@example.com"))
            assertTrue(mail.latest.isEmpty())
            assertTrue(mail.allMail.isEmpty())
        }

    private fun result(
        id: String,
        from: String,
        snippet: String,
        receivedAt: String = "2026-12-23T18:24:00Z",
    ) = SearchResult(
        id = id,
        accountId = "a",
        folderId = "f",
        threadId = id,
        subject = "s",
        fromAddr = from,
        receivedAt = receivedAt,
        snippet = snippet,
        mirroredAt = receivedAt,
        hasAttachments = false,
    )

    /**
     * A mail row says which way the mail went, by the person's name: a sender in its header form is still the
     * person, and a snippet that is only the matched address header is left out rather than printed raw.
     */
    @Test
    fun aMailRowSaysWhichWayItWentByNameNeverInTheHeadersForm() {
        val invitation =
            result(
                "m1",
                "\"Dana Whitfield\" <Dana.Whitfield@example.org>",
                "\"Dana Whitfield\" <dana.whitfield@example.org>",
            )
        val accepted = result("m2", "alice@test.local", "alice@test.local dana.whitfield@example.org")
        val hello = result("m3", "dana.whitfield@example.org", "Hi **Alice**, see you")
        val mail = PersonMail(listOf(invitation, accepted, hello), emptyList())
        assertEquals(
            listOf("from Dana", "to Dana", "from Dana · Hi Alice, see you"),
            mail.latest.map { mail.line(it, "Dana", listOf("dana.whitfield@example.org")) },
        )
    }

    /** Today's mail says its time on the phone's own clock, as the page's events do; older mail its day. */
    @Test
    fun aMailRowsTimeFollowsThePhonesClock() {
        val mail = PersonMail(emptyList(), emptyList())
        val now = Instant.parse("2026-12-23T20:00:00Z")
        val today = result("m1", "a@example.org", "")
        assertEquals("6:24 PM", mail.date(today, now, CalendarClock(ZoneOffset.UTC, clock24 = false)))
        assertEquals("18:24", mail.date(today, now, CalendarClock(ZoneOffset.UTC, clock24 = true)))
        val before = result("m2", "a@example.org", "", receivedAt = "2026-12-22T18:24:00Z")
        assertEquals("Yesterday", mail.date(before, now, CalendarClock(ZoneOffset.UTC, clock24 = false)))
    }
}
