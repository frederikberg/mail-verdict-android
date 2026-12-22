package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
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
    fun aReadPagesThroughTheWholeBookAndTheNextLaunchOpensFromTheCopy() =
        runBlocking {
            val book = people(450)
            val source = FakeBookSource(book)
            val copy = MemoryCopy()
            val first = store(source, copy)

            first.refresh().join()

            assertEquals(listOf(null, "200", "400"), source.cursorsAsked)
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
    fun anInterruptedReadGoesOnFromItsLastPageAndRemovesNothing() =
        runBlocking {
            val book = people(450)
            val copy = MemoryCopy()
            val broken = FakeBookSource(book).apply { failAt = 200 }
            val first = store(broken, copy)

            first.refresh().join()

            assertTrue(first.state.value.unreachable)
            assertEquals(200, first.state.value.book.size)
            assertEquals("200", copy.saved?.progress?.cursor)
            assertNull(first.state.value.completeAtMs)

            val healed = FakeBookSource(book)
            val second = store(healed, copy)
            second.refresh().join()

            assertEquals(listOf("200", "400"), healed.cursorsAsked)
            assertEquals(book.map { it.id }.toSet(), ids(second))
            assertTrue(healed.contactsAsked.isEmpty())
            assertNull(copy.saved?.progress)
        }

    @Test
    fun aContactTheReadMissesIsRemovedOnlyOnceTheServerSaysItIsGone() =
        runBlocking {
            val ada = contact("a", "Ada Lovelace", "ada@example.com")
            val ben = contact("b", "Ben Fischer", "ben@example.com")
            val clara = contact("c", "Clara Neumann", "clara@example.com")
            val dmitri = contact("d", "Dmitri Volkov", "dmitri@example.org")
            val copy = MemoryCopy(SavedContacts(listOf(ada, ben, clara, dmitri), completeAtMs = 1))
            // Ben was deleted; Clara was skipped by the pages shifting under the read, but still exists.
            val source = FakeBookSource(listOf(ada, dmitri))
            source.single = { id -> if (id == clara.id) clara else null }
            val store = store(source, copy)

            store.refresh().join()

            assertEquals(setOf("a", "c", "d"), ids(store))
            assertEquals(setOf("b", "c"), source.contactsAsked.toSet())
            assertEquals(
                setOf("a", "c", "d"),
                copy.saved
                    ?.contacts
                    ?.map { it.id }
                    ?.toSet(),
            )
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

            assertEquals(listOf("Ada King"), copy.saved?.contacts?.map { it.summary })
            assertEquals(listOf(null), source.cursorsAsked)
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
