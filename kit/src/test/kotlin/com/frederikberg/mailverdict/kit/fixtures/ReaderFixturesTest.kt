package com.frederikberg.mailverdict.kit.fixtures

import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.calendar.ApiInvitationBackend
import com.frederikberg.mailverdict.kit.calendar.InvitationCard
import com.frederikberg.mailverdict.kit.calendar.InvitationStore
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Fixture mode is what the screenshots and the emulator pass show: its canned invitations must decode through the real client. */
class ReaderFixturesTest {
    private val api =
        ApiClient(
            RequestFactory("http://fixture.invalid", "Test phone") { AuthMode.None },
            OkHttpClient.Builder().addInterceptor(FixtureInterceptor(Fixtures.routes)).build(),
        )

    @Test
    fun bothInvitationsLoadAndTheAddedOneCanBeAnswered() =
        runBlocking {
            val backend = ApiInvitationBackend(api)
            val unlinked = InvitationStore(ReaderFixtures.UNLINKED_ID, backend).also { it.load() }
            assertNotNull(
                InvitationCard
                    .from(
                        unlinked.model.value!!,
                        java.time.ZoneOffset.UTC,
                        clock24 = true,
                    ).sections
                    .firstOrNull {
                        it is InvitationCard.Section.AddToCalendar
                    },
            )

            val imported = InvitationStore(ReaderFixtures.IMPORTED_ID, backend).also { it.load() }
            assertNotNull(imported.model.value!!.replyIdentity)
            assertNull(imported.respond(Reply.Accepted))
        }
}
