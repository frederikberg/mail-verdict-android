package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactSelectionTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    private val ben = contact("b", "Ben Fischer", "ben@example.com")
    private val clara = contact("c", "Clara Neumann", "clara@example.com", categories = listOf("Climbing"))
    private val felix = contact("f", "Felix Brandt", "felix@example.net")

    @Test
    fun theDeleteQuestionNamesWhoItRemovesAndThatItIsOnEveryDevice() {
        val question = ContactSelection.deleteQuestion(listOf(ben, clara, felix))

        assertEquals("Delete 3 contacts?", question.title)
        assertEquals(
            "Ben Fischer, Clara Neumann, Felix Brandt. This removes them from your address book on every device.",
            question.text,
        )
        val many = (1..7).map { contact("p$it", "Person $it", "p$it@example.com") }
        assertEquals(
            "Person 1, Person 2, Person 3, Person 4, Person 5 and 2 more. " +
                "This removes them from your address book on every device.",
            ContactSelection.deleteQuestion(many).text,
        )
    }

    @Test
    fun aDeleteThatFailsForOneSaysHowManyWentAndWhoStayedWithTheServersReason() =
        runBlocking {
            val source = FakeBookSource(listOf(ben, clara, felix))
            source.refusals["f"] = ApiError.Detail("Address book is read-only", 400)
            val store = ContactStore(source, MemoryCopy(), scope)
            store.refresh().join()

            val outcome = ContactSelection.delete(store, listOf(ben, clara, felix))

            assertEquals(
                "Deleted 2 of 3; Felix Brandt could not be deleted: Address book is read-only",
                ContactSelection.deleteOutcome(outcome),
            )
            assertEquals(
                setOf("f"),
                store.state.value.book.contacts
                    .map { it.id }
                    .toSet(),
            )
        }

    @Test
    fun addingToAGroupSkipsWhoIsInItAndNamesWhatCouldNotBeChanged() =
        runBlocking {
            val locked = contact("g", "Grace Hopper", "grace@example.com").copy(readOnly = true)
            val source = FakeBookSource(listOf(ben, clara, locked))
            val store = ContactStore(source, MemoryCopy(), scope)
            store.refresh().join()

            val outcome =
                ContactSelection.addToGroup(
                    store,
                    listOf(ben, clara, locked),
                    "Climbing",
                    "Its address book is read-only",
                )

            assertEquals(
                "Added 2 of 3 to Climbing; Grace Hopper could not be changed: Its address book is read-only",
                ContactSelection.groupOutcome("Climbing", outcome),
            )
            assertEquals(
                listOf("Climbing"),
                store.state.value.book
                    .contact("b")
                    ?.categories,
            )
            assertEquals(
                listOf("Climbing"),
                store.state.value.book
                    .contact("c")
                    ?.categories,
            )
        }

    /** Undo takes the group off only those the action put in it: Clara was in Climbing before and stays. */
    @Test
    fun undoingAGroupAddLeavesWhoWasAlreadyInIt() =
        runBlocking {
            val store = ContactStore(FakeBookSource(listOf(ben, clara, felix)), MemoryCopy(), scope)
            store.refresh().join()

            val added = ContactSelection.addToGroup(store, listOf(ben, clara, felix), "Climbing", "read-only")
            // Meanwhile Ben was put in another group too: the Undo keeps that.
            store.update("b", ContactUpdateRequest(categories = listOf("Climbing", "Work")))
            val undone = ContactSelection.removeFromGroup(store, added.changed, "Climbing")

            val book = store.state.value.book
            assertEquals(listOf("Work"), book.contact("b")?.categories)
            assertEquals(listOf("Climbing"), book.contact("c")?.categories)
            assertEquals(emptyList<String>(), book.contact("f")?.categories)
            assertEquals("Took 2 contacts out of Climbing", ContactSelection.ungroupOutcome("Climbing", undone))
        }
}
