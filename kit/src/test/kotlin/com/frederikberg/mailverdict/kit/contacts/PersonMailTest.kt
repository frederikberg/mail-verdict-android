package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
