package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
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

class ContactEditorTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    /** The drafts a later launch finds: kept in memory, shared by every editor of one test. */
    private class MemoryDrafts : ContactDraftStore {
        val drafts = HashMap<String, ContactDraft>()
        var last: String? = null

        override suspend fun read(key: DraftKey) = drafts[key.name]

        override suspend fun write(
            key: DraftKey,
            draft: ContactDraft,
        ) {
            drafts[key.name] = draft
        }

        override suspend fun delete(key: DraftKey) {
            drafts.remove(key.name)
        }

        override suspend fun lastAddressbook() = last

        override suspend fun setLastAddressbook(id: String) {
            last = id
        }
    }

    private val drafts = MemoryDrafts()
    private val ada =
        contact("a", "Ada Lovelace", "ada@example.com", notes = "Engines")
            .copy(name = ContactNameIO(given = "Ada", family = "Lovelace"))
    private val source =
        FakeBookSource(listOf(ada)).apply {
            books =
                listOf(
                    AddressbookSummaryResponse("shared", "dav", "Nextcloud", "Team", readOnly = true, totalCount = 0),
                    AddressbookSummaryResponse(
                        "book",
                        "dav",
                        "Nextcloud",
                        "Contacts",
                        readOnly = false,
                        totalCount = 1,
                    ),
                )
        }
    private val store =
        ContactStore(source, MemoryCopy(), scope, nowMs = {
            1_000
        }).also { runBlocking { it.refresh().join() } }

    private fun editor(target: ContactFormTarget) = ContactEditor(target, store, drafts, scope, nowMs = { 7_000 })

    private suspend fun until(check: () -> Boolean) = withTimeout(5_000) { while (!check()) delay(5) }

    /** Copying to another address book never starts on the book the contact is in, even when it was the last one used. */
    @Test
    fun aCopyStartsInAnotherAddressBook() =
        runBlocking {
            source.books +=
                AddressbookSummaryResponse("work", "dav", "Nextcloud", "Work", readOnly = false, totalCount = 0)
            store.refresh().join()
            drafts.last = "book"

            val opened = editor(ContactFormTarget.New(copyOf = "a")).open()

            assertEquals("work", opened.form.addressbookId)
            assertEquals("Engines", opened.form.notes)
        }

    /** A contact gone from the server is said as a sentence, never as the server's bare "Not Found". */
    @Test
    fun aContactNoLongerOnTheServerIsSaidInWords() =
        runBlocking {
            val edit = editor(ContactFormTarget.Edit("a"))
            val opened = edit.open()
            source.refusals["a"] = ApiError.Detail("Not Found", 404)
            assertEquals(
                SaveOutcome.Refused("the contact is no longer on the server"),
                edit.save(opened.form.copy(company = "Analytical Engines")),
            )
        }

    @Test
    fun whatWasTypedForANewContactSurvivesARefusalAndIsGoneOnlyOnceSaved() =
        runBlocking {
            val tom = DraftKey.NewFor("tom@example.co.uk").name
            val first = editor(ContactFormTarget.New(email = "tom@example.co.uk", name = "Tom Webster"))
            val opened = first.open()
            assertEquals("book", opened.form.addressbookId)
            val typed = opened.form.copy(company = "Nordwind Hosting")
            first.keep(typed)
            until { drafts.drafts[tom]?.form == typed }

            source.refusals["new"] = ApiError.Detail("Address book is read-only", 400)
            assertEquals(SaveOutcome.Refused("Address book is read-only"), first.save(typed))
            source.refusals["new"] = ApiError.Transport("no route to host")
            assertEquals(SaveOutcome.Offline, first.save(typed))

            // The app was closed: the next form for Tom opens with what was typed.
            val second = editor(ContactFormTarget.New(email = "tom@example.co.uk", name = "Tom Webster"))
            val restored = second.open()
            assertEquals(typed, restored.form)
            assertEquals(7_000L, restored.restored?.savedAtMs)

            source.refusals.clear()
            val saved = second.save(restored.form)
            assertTrue(saved is SaveOutcome.Saved)
            assertNull(drafts.drafts[tom])
            assertEquals("book", drafts.last)
            assertNotNull(
                store.state.value.book
                    .contact((saved as SaveOutcome.Saved).contact.id),
            )
        }

    @Test
    fun anEditOpensWithItsDraftLaidOverTheContactAsItIsNow() =
        runBlocking {
            val first = editor(ContactFormTarget.Edit("a"))
            val opened = first.open()
            first.keep(opened.form.copy(title = "Countess"))
            until { drafts.drafts["edit-a"] != null }

            // Meanwhile another device changed the notes.
            store.update(
                "a",
                com.frederikberg.mailverdict.contract
                    .ContactUpdateRequest(notes = "Notes on the engine"),
            )
            val again = editor(ContactFormTarget.Edit("a")).open()

            assertEquals("Countess", again.form.title)
            assertEquals("Notes on the engine", again.form.notes)
            assertEquals(true, again.restored?.contactChangedSince)
        }

    /**
     * Add on one person while another's new contact waits half typed: the form is the one person's, and what
     * was typed for the other is still there for its own form.
     */
    @Test
    fun addingOnePersonNeitherOpensNorOverwritesAnotherOnesUnfinishedContact() =
        runBlocking {
            val anna = editor(ContactFormTarget.New())
            val annaTyped = anna.open().form.copy(given = "Anna", family = "Schmitz")
            anna.keep(annaTyped)
            until { drafts.drafts["new"]?.form == annaTyped }

            val tom = editor(ContactFormTarget.New(email = "Tom@Example.co.uk", name = "Tom Webster"))
            val opened = tom.open()
            assertNull(opened.restored)
            assertEquals("Webster", opened.form.family)
            tom.keep(opened.form.copy(company = "Nordwind Hosting"))
            until { drafts.drafts.size == 2 }

            assertEquals(annaTyped, editor(ContactFormTarget.New()).open().form)
            // The same address, however it is written, finds its own draft again.
            val again = editor(ContactFormTarget.New(email = "tom@example.co.uk")).open()
            assertEquals("Nordwind Hosting", again.form.company)
        }

    /**
     * Discard on the restored line is one tap from losing the very thing a draft is for: the draft stays until
     * the person types something new, so Undo can bring it back.
     */
    @Test
    fun aDiscardedDraftWaitsForItsUndoUntilThePersonTypesAgain() =
        runBlocking {
            val first = editor(ContactFormTarget.Edit("a"))
            val typed = first.open().form.copy(title = "Countess")
            first.keep(typed)
            until { drafts.drafts["edit-a"] != null }

            val second = editor(ContactFormTarget.Edit("a"))
            val opened = second.open()
            assertEquals("Countess", opened.form.title)
            second.discardRestored()
            second.keep(opened.base)
            // Long enough for a write the form launched to land: none may remove the draft.
            delay(300)
            assertEquals("Countess", drafts.drafts["edit-a"]?.form?.title)

            second.undoDiscard()
            second.keep(opened.form.copy(company = "Engines"))
            until { drafts.drafts["edit-a"]?.form?.company == "Engines" }
            second.discardRestored()
            second.keep(opened.base.copy(notes = "Something new"))
            until { drafts.drafts["edit-a"]?.form?.notes == "Something new" }
            assertFalse(ContactField.Title in drafts.drafts["edit-a"]?.changed.orEmpty())
        }

    /** Save on an edit that changes nothing asks nothing of the server, so it closes offline as well. */
    @Test
    fun anEditThatChangesNothingIsSavedWithoutTheServer() =
        runBlocking {
            source.refusals["a"] = ApiError.Transport("no route to host")
            val unchanged = editor(ContactFormTarget.Edit("a"))
            assertTrue(unchanged.save(unchanged.open().form) is SaveOutcome.Saved)

            val changed = editor(ContactFormTarget.Edit("a"))
            assertEquals(SaveOutcome.Offline, changed.save(changed.open().form.copy(title = "Countess")))
        }

    @Test
    fun aDraftOfAContactThatWasDeletedIsOfferedOnceAsANewContact() =
        runBlocking {
            val first = editor(ContactFormTarget.Edit("a"))
            first.keep(first.open().form.copy(title = "Countess"))
            until { drafts.drafts["edit-a"] != null }

            store.delete("a")
            val gone = editor(ContactFormTarget.Edit("a")).open()
            val asNew = editor(ContactFormTarget.New()).open()

            assertTrue(gone.gone)
            assertNull(drafts.drafts["edit-a"])
            assertEquals("Countess", asNew.form.title)
        }
}
