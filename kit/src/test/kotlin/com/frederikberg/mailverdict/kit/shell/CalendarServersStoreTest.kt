package com.frederikberg.mailverdict.kit.shell

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.DavAccountResponse
import com.frederikberg.mailverdict.contract.DavAccountState
import com.frederikberg.mailverdict.contract.DavCollectionKind
import com.frederikberg.mailverdict.contract.DavCollectionSummary
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarServersStoreTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    private val now = 1_800_000_000_000L

    private fun server(
        id: String,
        name: String,
        state: DavAccountState = DavAccountState.Active,
        error: String? = null,
        synced: Boolean = true,
        active: Boolean = true,
    ) = DavAccountResponse(
        id = id,
        name = name,
        discoveryUrl = "https://dav.example.org/",
        username = "alex",
        isActive = active,
        state = state,
        stateError = error,
        lastPolledAt = "2027-01-15T07:58:00+00:00",
        collections =
            listOf(
                DavCollectionSummary("c1", DavCollectionKind.Calendar, "Personal", null, synced, 10),
                DavCollectionSummary("c2", DavCollectionKind.Calendar, "Work", null, synced, 10),
                DavCollectionSummary("b1", DavCollectionKind.Addressbook, "Contacts", null, synced, 10),
            ),
        createdAt = "2026-01-01T00:00:00+00:00",
        updatedAt = "2026-01-01T00:00:00+00:00",
    )

    private class FakeBackend(
        var servers: List<DavAccountResponse>,
    ) : CalendarServersBackend {
        var reads = 0
        var refusePassword: ApiError? = null
        val passwords = mutableListOf<Pair<String, String>>()

        override suspend fun list(): List<DavAccountResponse> {
            reads++
            return servers
        }

        override suspend fun sync(id: String) = Unit

        override suspend fun changePassword(
            id: String,
            password: String,
        ): DavAccountResponse {
            refusePassword?.let { throw it }
            passwords += id to password
            return servers.first { it.id == id }.copy(state = DavAccountState.Syncing, stateError = null)
        }
    }

    @Test
    fun aRowSaysTheServersStateInWordsAndOffersTheOneRepairThePhoneCanMake() {
        // 1_800_000_000_000 ms is 2027-01-15T08:00:00Z, two minutes after the poll.
        val healthy = CalendarServerRow.of(server("a", "Nextcloud"), now)
        assertEquals(CalendarServerRow.Status.Healthy, healthy.status)
        assertEquals("2 calendars, 1 address book · synced 2 min ago", healthy.detail)
        assertEquals(CalendarServerRow.Action.SyncNow, healthy.action)
        // Synced, and the server lists nothing: no "yet", which would promise something is on its way.
        val emptied = CalendarServerRow.of(server("a", "Nextcloud").copy(collections = emptyList()), now)
        assertEquals("No calendars or address books found · synced 2 min ago", emptied.detail)
        assertEquals("listing nothing is no all-well", CalendarServerRow.Status.Empty, emptied.status)

        val refused = CalendarServerRow.of(server("b", "Climbing club", DavAccountState.Error, "401 Unauthorized"), now)
        assertEquals(CalendarServerRow.Status.Retrying, refused.status)
        assertEquals("The server refused the sign-in.", refused.detail)
        assertEquals(CalendarServerRow.Action.ChangePassword, refused.action)

        val down = CalendarServerRow.of(server("e", "Home", DavAccountState.Error, "fetch failed"), now)
        assertEquals(CalendarServerRow.Status.Retrying, down.status)
        assertEquals("The server cannot be reached. It is tried again by itself.", down.detail)
        assertEquals(CalendarServerRow.Action.SyncNow, down.action)

        val never = CalendarServerRow.of(server("c", "Office", DavAccountState.Error, " ", synced = false), now)
        assertEquals(CalendarServerRow.Status.Failing, never.status)
        assertEquals("Could not connect.", never.detail)
        assertEquals("an unexplained error is no password problem", CalendarServerRow.Action.SyncNow, never.action)

        val paused = CalendarServerRow.of(server("d", "Old", active = false), now)
        assertEquals(CalendarServerRow.Status.Paused, paused.status)
        assertNull(paused.action)
    }

    @Test
    fun onlyAnErrorThatSaysTheSignInWasRefusedIsAPasswordProblem() {
        val cases =
            mapOf(
                "401 Unauthorized" to CalendarServerRow.Problem.SignInRefused,
                "PROPFIND returned 403" to CalendarServerRow.Problem.SignInRefused,
                "Forbidden" to CalendarServerRow.Problem.SignInRefused,
                "Authentication failed for alex" to CalendarServerRow.Problem.SignInRefused,
                "fetch failed" to CalendarServerRow.Problem.Unreachable,
                "connect ECONNREFUSED 10.0.0.4:443" to CalendarServerRow.Problem.Unreachable,
                "getaddrinfo ENOTFOUND dav.example.org" to CalendarServerRow.Problem.Unreachable,
                "The operation timed out" to CalendarServerRow.Problem.Unreachable,
                // What a refused sign-in reads as when the server's text carries no status.
                "Could not discover current-user-principal" to CalendarServerRow.Problem.AccountNotFound,
                "Request failed with 4011 items pending" to CalendarServerRow.Problem.Unknown,
                "500 Internal Server Error" to CalendarServerRow.Problem.Unknown,
            )
        cases.forEach { (error, expected) -> assertEquals(error, expected, CalendarServerRow.problem(error)) }
        assertEquals(CalendarServerRow.Problem.Unknown, CalendarServerRow.problem(null))
    }

    /** The server's own kind wins over the phone's reading of the words; the words decide only for an older server. */
    @Test
    fun theServersKindDecidesWhenTheAnswerCarriesOneAndTheWordsOnlyWithout() {
        fun row(
            json: String,
        ) = CalendarServerRow.of(ContractJson.decodeFromString(DavAccountResponse.serializer(), json), now)

        fun answer(
            error: String,
            problem: String?,
        ) = """{"id":"b","name":"Climbing club","discovery_url":"https://dav.example.org/","username":"alex",""" +
            """"is_active":true,"state":"error","state_error":"$error",""" +
            (problem?.let { """"state_problem":"$it",""" } ?: "") +
            """"last_polled_at":null,"collections":[],"created_at":"2026-01-01T00:00:00+00:00",""" +
            """"updated_at":"2026-01-01T00:00:00+00:00"}"""

        // Words the phone would read as a refused sign-in, which the server says is an outage: Sync now.
        val down = row(answer("PROPFIND returned 403 from the proxy", "unreachable"))
        assertEquals(
            "The server cannot be reached. It is tried again by itself. It never connected so far.",
            down.detail,
        )
        assertEquals(CalendarServerRow.Action.SyncNow, down.action)
        // Words the phone would read as an outage, which the server says is a refused sign-in: Change password.
        val refused = row(answer("fetch failed", "sign_in_refused"))
        assertEquals(CalendarServerRow.Action.ChangePassword, refused.action)
        assertEquals(CalendarServerRow.Action.ChangePassword, row(answer("no principal", "account_not_found")).action)
        // A kind added by a newer server is an unknown error: its words, Sync now, never a guessed password problem.
        val newer = row(answer("401 Unauthorized", "certificate_expired"))
        assertEquals("401 Unauthorized", newer.detail)
        assertEquals(CalendarServerRow.Action.SyncNow, newer.action)
        // An older server sends no kind: the phone reads the words.
        assertEquals(CalendarServerRow.Action.ChangePassword, row(answer("401 Unauthorized", null)).action)
        assertEquals(CalendarServerRow.Action.SyncNow, row(answer("fetch failed", null)).action)
    }

    @Test
    fun theServersAreReadAgainWhenTheStreamSaysAServerChangedAndTheLastOneGoneLeavesNone() =
        runBlocking {
            val backend = FakeBackend(listOf(server("a", "Nextcloud")))
            val store = CalendarServersStore(backend, scope) { now }
            val events = MutableSharedFlow<List<LiveEvent>>(extraBufferCapacity = 4)
            store.follow(events, MutableSharedFlow())
            // An event emitted before the store listens is lost, so the test waits until it does.
            withTimeout(5_000) { events.subscriptionCount.first { it > 0 } }
            store.load()
            assertEquals(true, store.state.value.hasCalendarServer)

            backend.servers = emptyList()
            events.emit(listOf(LiveEvent(LiveInvalidation.MailDeleted("m", "a", "f"), 0)))
            events.emit(listOf(LiveEvent(LiveInvalidation.CalendarServersChanged("a"), 0)))
            withTimeout(5_000) { store.state.first { it.hasCalendarServer == false } }
            assertEquals("mail events read nothing", 2, backend.reads)
        }

    @Test
    fun aRefusedPasswordIsSaidWithTheServersWordsAndATakenOneUpdatesTheRow() =
        runBlocking {
            val backend = FakeBackend(listOf(server("b", "Climbing club", DavAccountState.Error, "401 Unauthorized")))
            val store = CalendarServersStore(backend, scope) { now }
            store.load()

            assertEquals("Enter the new password.", store.changePassword("b", ""))
            backend.refusePassword = ApiError.Detail("Sign-in refused by the server", 400)
            assertEquals(
                "The password was not changed: Sign-in refused by the server",
                store.changePassword("b", "hunter2"),
            )
            assertEquals(
                DavAccountState.Error,
                store.state.value.servers!!
                    .single()
                    .state,
            )

            backend.refusePassword = null
            assertNull(store.changePassword("b", "correct horse"))
            assertEquals(listOf("b" to "correct horse"), backend.passwords)
            assertEquals(CalendarServerRow.Status.Syncing, store.rows().single().status)
            assertNull("nothing is left on its way", store.state.value.working)
        }
}
