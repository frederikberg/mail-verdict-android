package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactStoreTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    private fun store(
        source: ContactBookSource,
        copy: ContactCopy,
    ) = ContactStore(source, copy, scope, nowMs = { 1_000 })

    private fun ids(store: ContactStore) =
        store.state.value.book.contacts
            .map { it.id }
            .toSet()

    @Test
    fun aReadPagesThroughTheWholeBookCountingAgainstItsTotalAndTheNextLaunchOpensFromTheCopy() =
        runBlocking {
            val book = people(450)
            val source = FakeBookSource(book)
            val copy = MemoryCopy()
            val first = store(source, copy)
            val totals = mutableListOf<Int?>()
            source.afterPage = {
                totals +=
                    first.state.value.reading
                        ?.total
            }

            first.refresh().join()

            assertEquals(3, source.cursorsAsked.size)
            assertEquals(listOf(null, 450, 450), totals)
            assertEquals(book.map { it.id }.toSet(), ids(first))
            assertEquals(1_000L, first.state.value.completeAtMs)
            assertEquals(450, copy.saved?.contacts?.size)
            assertNull(copy.saved?.progress)

            // A server that answers nothing: the second launch shows the book from the copy alone.
            val silent = FakeBookSource(emptyList()).apply { failAt = 0 }
            val second = store(silent, copy)
            second.start()
            withTimeout(5_000) { second.state.first { it.opened } }
            assertEquals(450, second.state.value.book.size)
        }

    @Test
    fun anInterruptedReadGoesOnFromItsLastPageKeepingItsTotalAndRemovesNothing() =
        runBlocking {
            val book = people(450)
            val copy = MemoryCopy()
            val broken = FakeBookSource(book).apply { failAt = 200 }
            val first = store(broken, copy)

            first.refresh().join()

            assertTrue(first.state.value.unreachable)
            assertEquals(200, first.state.value.book.size)
            assertEquals(cursorOf(book[199]), copy.saved?.progress?.cursor)
            assertEquals(450, copy.saved?.progress?.total)
            assertNull(first.state.value.completeAtMs)

            val healed = FakeBookSource(book)
            val second = store(healed, copy)
            val totals = mutableListOf<Int?>()
            healed.afterPage = {
                totals +=
                    second.state.value.reading
                        ?.total
            }
            second.refresh().join()

            assertEquals(listOf(cursorOf(book[199]), cursorOf(book[399])), healed.cursorsAsked)
            assertEquals(listOf(450, 450), totals)
            assertEquals(book.map { it.id }.toSet(), ids(second))
            assertNull(copy.saved?.progress)
        }

    @Test
    fun aRefreshAfterACompleteReadAsksOnlyWhatChangedSinceItsToken() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com")
            val ben = contact("b", "Ben Fischer", "ben@example.com")
            val source = FakeBookSource(listOf(ada, ben))
            source.lastMailed = listOf("b", "a")
            val copy = MemoryCopy()
            store(source, copy).refresh().join()
            val token = copy.saved?.syncToken
            assertNotNull(token)

            val clara = contact("c", "Clara Neumann", "clara@example.com")
            source.contacts = listOf(ada.copy(summary = "Ada King"), clara)
            source.lastMailed = listOf("c")
            source.cursorsAsked.clear()
            // A later launch: the copy, then one question.
            val later = store(source, copy)
            later.refresh().join()

            assertTrue(source.cursorsAsked.isEmpty())
            assertEquals(listOf(token), source.tokensAsked.takeLast(1))
            assertEquals(setOf("a", "c"), ids(later))
            assertEquals(
                "Ada King",
                later.state.value.book
                    .contact("a")
                    ?.summary,
            )
            assertEquals(
                listOf("c"),
                later.state.value.recent
                    .map { it.id },
            )
            assertEquals(
                setOf("a", "c"),
                copy.saved
                    ?.contacts
                    ?.map { it.id }
                    ?.toSet(),
            )
            assertTrue(copy.saved?.syncToken != token)
        }

    @Test
    fun aTokenTheServerNoLongerAcceptsReadsTheWholeBookAgain() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com")
            val ben = contact("b", "Ben Fischer", "ben@example.com")
            val source = FakeBookSource(listOf(ada, ben))
            val copy = MemoryCopy()
            store(source, copy).refresh().join()

            source.contacts = listOf(ada)
            source.expired = true
            source.cursorsAsked.clear()
            val later = store(source, copy)
            later.refresh().join()

            assertEquals(listOf<String?>(null), source.cursorsAsked)
            assertEquals(setOf("a"), ids(later))
            assertEquals(
                setOf("a"),
                copy.saved
                    ?.contacts
                    ?.map { it.id }
                    ?.toSet(),
            )
            assertFalse(later.state.value.unreachable)
        }

    @Test
    fun aContactRenamedBehindTheReadIsKeptAndOneDeletedDuringItIsRemoved() =
        runBlocking {
            val book = people(450)
            val copy = MemoryCopy(SavedContacts(book, completeAtMs = 1))
            val source = FakeBookSource(book)
            source.afterPage = { pages ->
                if (pages == 1) {
                    // Between the first and second page: the last contact is renamed to sort first, another is deleted.
                    source.contacts =
                        source.contacts
                            .filterNot { it.id == book[300].id }
                            .map { if (it.id == book[449].id) it.copy(summary = "Aaron First") else it }
                }
            }
            val store = store(source, copy)

            store.refresh().join()

            assertEquals(book.map { it.id }.toSet() - book[300].id, ids(store))
            assertEquals(
                "Aaron First",
                store.state.value.book
                    .contact(book[449].id)
                    ?.summary,
            )
            assertEquals(1, source.tokensAsked.size)
        }

    @Test
    fun aSavedContactIsInTheBookAndTheCopyBeforeAnyLiveEvent() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com")
            val source = FakeBookSource(listOf(ada))
            val copy = MemoryCopy()
            val store = store(source, copy)
            store.refresh().join()

            store.update("a", ContactUpdateRequest(notes = "Met at the conference"))
            store.delete("a")
            val made =
                store.create(
                    ContactCreateRequest("book", name = ContactNameIO(given = "Ben", family = "Fischer")),
                )

            assertEquals(setOf(made.id), ids(store))
            assertEquals(
                setOf(made.id),
                copy.saved
                    ?.contacts
                    ?.map { it.id }
                    ?.toSet(),
            )
        }

    /**
     * The address book left the server (a refused sign-in reads as none) and came back, with a changes feed that
     * names none of its contacts: the next refresh reads the book whole and the contacts are back.
     */
    @Test
    fun contactsComeBackWithTheirAddressBookWhateverTheChangesFeedSays() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com")
            val book =
                AddressbookSummaryResponse("book", "dav", "Nextcloud", "Contacts", readOnly = false, totalCount = 1)
            val source = FakeBookSource(listOf(ada))
            source.books = listOf(book)
            val store = store(source, MemoryCopy())
            store.refresh().join()
            assertEquals(setOf("a"), ids(store))

            source.contacts = emptyList()
            source.books = emptyList()
            store.refresh().join()
            assertEquals(emptySet<String>(), ids(store))

            source.contacts = listOf(ada)
            source.books = listOf(book)
            source.feedMissesRevived = true
            store.refresh().join()
            assertEquals(setOf("a"), ids(store))
        }

    /** Address books changing under a held book (one more, one gone) read it whole too. */
    @Test
    fun aChangedSetOfAddressBooksReadsTheBookWhole() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com")
            val ben = contact("b", "Ben Fischer", "ben@example.com")
            val home = AddressbookSummaryResponse("home", "dav", "Nextcloud", "Home", readOnly = false, totalCount = 1)
            val work = AddressbookSummaryResponse("work", "dav", "Nextcloud", "Work", readOnly = false, totalCount = 1)
            val source = FakeBookSource(listOf(ada))
            source.books = listOf(home)
            val store = store(source, MemoryCopy())
            store.refresh().join()

            source.contacts = listOf(ada, ben)
            source.books = listOf(home, work)
            source.feedMissesRevived = true
            store.refresh().join()
            assertEquals(setOf("a", "b"), ids(store))
        }

    @Test
    fun aLiveChangeAndALiveRemovalReachTheListAndTheCopy() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com")
            val ben = contact("b", "Ben Fischer", "ben@example.com")
            val source = FakeBookSource(listOf(ada, ben))
            val copy = MemoryCopy()
            val events = MutableSharedFlow<List<LiveEvent>>(extraBufferCapacity = 8)
            val store = store(source, copy)
            store.follow(events, emptyFlow())
            store.refresh().join()

            source.contacts = listOf(ada.copy(summary = "Ada King"), ben)
            events.emit(listOf(LiveEvent(LiveInvalidation.ContactChanged("a", "book", "update"), 0)))
            withTimeout(5_000) { store.state.first { it.book.contact("a")?.summary == "Ada King" } }

            events.emit(listOf(LiveEvent(LiveInvalidation.ContactChanged("b", "book", "delete"), 0)))
            withTimeout(5_000) { store.state.first { it.book.contact("b") == null } }

            // The copy is written right after the list is published, under the store's lock: wait for that write.
            withTimeout(5_000) { while (copy.saved?.contacts?.size != 1) delay(10) }
            assertEquals(listOf("Ada King"), copy.saved?.contacts?.map { it.summary })
            assertEquals(listOf<String?>(null), source.cursorsAsked)
        }

    @Test
    fun aGroupLeftWithoutMembersTakesTheListBackToAll() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com", categories = listOf("Climbing"))
            val source = FakeBookSource(listOf(ada))
            val events = MutableSharedFlow<List<LiveEvent>>(extraBufferCapacity = 8)
            val store = store(source, MemoryCopy())
            store.follow(events, emptyFlow())
            store.refresh().join()
            store.setFilter(ContactFilter.Category("Climbing"))

            source.contacts = listOf(ada.copy(categories = emptyList()))
            events.emit(listOf(LiveEvent(LiveInvalidation.ContactChanged("a", "book", "update"), 0)))
            val state =
                withTimeout(5_000) {
                    store.state.first {
                        it.book
                            .contact("a")
                            ?.categories
                            ?.isEmpty() == true
                    }
                }

            assertEquals(ContactFilter.All, state.filter)
            assertNotNull(state.book.rows(state.filter).singleOrNull { it is ContactListItem.Row })
        }
}
