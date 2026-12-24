package com.frederikberg.mailverdict.contacts

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.height
import com.frederikberg.mailverdict.kit.contacts.ContactBook
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactReading
import com.frederikberg.mailverdict.kit.contacts.ContactsOffline
import com.frederikberg.mailverdict.kit.contacts.ContactsState
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ContactsScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private val callbacks =
        ContactsCallbacks(
            onOpen = { events += "open:${it.id}" },
            onOpenAddress = { email, _ -> events += "address:$email" },
            onQuery = { events += "query:$it" },
            onFilter = { events += "filter:$it" },
            onRefresh = { events += "refresh" },
            onPlace = { _, _, _ -> },
            onNew = { events += "new" },
            onAddCorrespondent = { events += "add:${it.email}" },
        )

    private val selection =
        SelectionCallbacks(
            onToggle = { events += "toggle:${it.id}" },
            onSelectAll = { events += "all" },
            onDone = { events += "done" },
            onMail = { events += "mail" },
            onAddToGroup = { events += "group:$it" },
            onDelete = { events += "delete" },
        )

    private fun show(
        state: ContactsState,
        query: String = "",
        results: ContactSearchResults = ContactSearchResults(),
        offline: OfflineNotice? = null,
        dark: Boolean = false,
        selected: Set<String>? = null,
        group: GroupList? = null,
        recent: List<com.frederikberg.mailverdict.contract.ContactResponse> = emptyList(),
    ) {
        compose.setContent {
            MailVerdictTheme(darkTheme = dark) {
                ContactsScreen(
                    state,
                    query,
                    results,
                    recent = recent,
                    today = ContactsTestData.TODAY,
                    offline = offline,
                    place = null,
                    callbacks =
                        ContactsCallbacks(
                            callbacks.onOpen,
                            callbacks.onOpenAddress,
                            callbacks.onQuery,
                            callbacks.onFilter,
                            callbacks.onRefresh,
                            callbacks.onPlace,
                            callbacks.onNew,
                            callbacks.onAddCorrespondent,
                            onSelect = { events += "select" },
                            selection = selection,
                            onMailShown = { events += "mail-shown" },
                        ),
                    selected = selected,
                    group = group,
                )
            }
        }
    }

    @Test
    fun theListShowsSectionsBirthdaysAndGroupChips() {
        show(ContactsTestData.loaded)

        compose.onNodeWithText("318").assertIsDisplayed()
        // The first group chip after All: its name with the group's size.
        val first = ContactsTestData.book.chips().first { it.filter != ContactFilter.All }
        compose.onNodeWithText("${first.label} ${first.count}").assertIsDisplayed()
        compose.onNodeWithText("today").assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.header("A")).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k1-2.png")

        compose.onNodeWithTag(ContactsTags.row("ben")).performClick()
        compose.onNodeWithTag(ContactsTags.chip(first.label)).performClick()
        assertEquals(listOf("open:ben", "filter:${first.filter}"), events)
    }

    @Test
    fun theListInDark() {
        show(ContactsTestData.loaded, dark = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k1-2-dark.png")
    }

    /**
     * What filters the list is in sight: the chosen chip, far to the right of the row, is scrolled into view, and
     * the title counts what the list holds, not the whole book.
     */
    @Test
    fun aFilteredListShowsOnlyItsGroupAndWhatFiltersIt() {
        val climbing = ContactFilter.Category("Climbing")
        show(ContactsTestData.loaded.copy(filter = climbing))

        compose.onNodeWithTag(ContactsTags.row("lena")).assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.row("ada")).assertDoesNotExist()
        val members =
            ContactsTestData.book
                .chips()
                .first { it.filter == climbing }
                .count
        compose.onNodeWithText("$members of 318").assertIsDisplayed()
        val chip = compose.onNodeWithTag(ContactsTags.chip("Climbing")).fetchSemanticsNode().boundsInRoot
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        assertTrue("$chip in $width", chip.left >= 0f && chip.right <= width)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k1-2-climbing.png")
    }

    @Test
    fun draggingTheThumbNamesTheLetterUnderIt() {
        show(ContactsTestData.loaded)
        compose.onNodeWithTag(ContactsTags.LIST).performTouchInput { swipeUp() }
        compose.waitForIdle()
        val thumb = compose.onNodeWithTag(ContactsTags.FAST_SCROLL_THUMB)
        thumb.performTouchInput {
            down(center)
            moveBy(
                androidx.compose.ui.geometry
                    .Offset(0f, 300f),
            )
            moveBy(
                androidx.compose.ui.geometry
                    .Offset(0f, 300f),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag(ContactsTags.FAST_SCROLL_BUBBLE).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k1-2-fast-scroll.png")
        thumb.performTouchInput { up() }
    }

    @Test
    fun aSearchFindsEveryFieldThenPeopleFromTheMail() {
        val results = ContactSearchResults(ContactsTestData.book.search("web"), ContactsTestData.fromMail)
        show(ContactsTestData.loaded, query = "web", results = results)

        compose.onNodeWithText("Contacts · 3").assertIsDisplayed()
        compose.onNodeWithText("From your mail, not in Contacts · 2").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k1-3.png")

        compose.onNodeWithTag(ContactsTags.add("tom.webster@example.co.uk")).performClick()
        compose.onNodeWithTag(ContactsTags.correspondent("tom.webster@example.co.uk")).performClick()
        assertEquals(listOf("add:tom.webster@example.co.uk", "address:tom.webster@example.co.uk"), events)
    }

    @Test
    fun anEmptyAddressBookSaysWhereItLooked() {
        show(
            ContactsState(
                book = ContactBook.of(emptyList(), addressbooks = ContactsTestData.books),
                opened = true,
                completeAtMs = 1,
            ),
        )

        compose.onNodeWithText("No contacts yet").assertIsDisplayed()
        compose.onNodeWithText("Your address book “Contacts” on Nextcloud", substring = true).assertIsDisplayed()
        // One way to add, the one the words point at; no floating button beside it.
        compose.onNodeWithText("Add a contact").assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.NEW).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k4-4.png")
    }

    /**
     * The server lists no address book at all (as when it stops letting MailVerdict in): the list is missing, not
     * empty, and Add, which would be refused, is not offered.
     */
    @Test
    fun noAddressBookAtAllSaysSoAndOffersNoAdd() {
        show(ContactsState(book = ContactBook.of(emptyList()), opened = true, completeAtMs = 1))
        compose.onNodeWithText("No address book found").assertIsDisplayed()
        compose.onNodeWithText("Your calendar server lists no address book", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Add a contact").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k4-no-book.png")
    }

    @Test
    fun theFirstReadWithNothingOnThePhoneShowsItIsWorking() {
        show(ContactsState(opened = true, reading = ContactReading(0, null)))
        compose.onNodeWithTag(ContactsTags.FIRST_LOAD).assertIsDisplayed()
        compose.onNodeWithText("Fetching contacts").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-first-load.png")
    }

    @Test
    fun theFirstReadShowsRowsAsPagesArriveAndHowFarItGot() {
        val partial = ContactBook.of(ContactsTestData.everyone.take(200), addressbooks = ContactsTestData.books)
        show(ContactsState(book = partial, opened = true, reading = ContactReading(200, null)))
        compose.onNodeWithText("Fetching contacts… 200 so far").assertIsDisplayed()
        // Counts that climb as pages arrive would read as the book's and the groups' sizes.
        compose.onNodeWithText("200").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-first-load-pages.png")
    }

    @Test
    fun offlineTheSavedListShowsWithTheCapsule() {
        show(
            ContactsTestData.loaded.copy(unreachable = true),
            offline = ContactsOffline.notice(Reachability.Offline, unreachable = true, listFrom = "11:02"),
        )
        compose.onNodeWithTag(ContactsTags.OFFLINE).assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.row("ada")).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-offline.png")
    }

    @Test
    fun aFailedRefreshKeepsTheListAndOffersRetry() {
        show(ContactsTestData.loaded.copy(refreshError = "The server answered 500."))
        compose.onNodeWithTag(ContactsTags.row("ada")).assertIsDisplayed()
        compose.onNodeWithText("Could not refresh. Showing the list from", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.RETRY).performClick()
        assertEquals(listOf("refresh"), events)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-refresh-failed.png")
    }

    /** Until the mail has answered, "no contact holds" is not known yet: the list says it is still looking. */
    @Test
    fun aSearchWithNothingOnThePhoneWaitsForTheMailBeforeSayingNothingWasFound() {
        show(ContactsTestData.loaded, query = "nordwind", results = ContactSearchResults(mailPending = true))
        compose.onNodeWithText("Looking through your mail…").assertIsDisplayed()
        compose.onNodeWithText("No contact holds", substring = true).assertDoesNotExist()
    }

    @Test
    fun aGroupOpenedFromAPersonIsAListOfItsOwnWithBack() {
        show(
            ContactsTestData.loaded.copy(filter = ContactFilter.Category("Climbing")),
            group = GroupList("Climbing") { events += "back" },
        )
        compose.onNodeWithText("Climbing").assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.SEARCH).assertDoesNotExist()
        compose.onNodeWithTag(ContactsTags.chip("Family")).assertDoesNotExist()
        compose.onNodeWithTag(ContactsTags.row("lena")).assertIsDisplayed()
        // Ten people need no letter headings; the main list keeps them.
        compose.onNodeWithTag(ContactsTags.header("L")).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-group.png")
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), events)
    }

    @Test
    fun aRowHasOneHeightWhateverItHolds() {
        show(ContactsTestData.loaded)
        val plain = compose.onNodeWithTag(ContactsTags.row("anna")).getUnclippedBoundsInRoot().height
        val withPill = compose.onNodeWithTag(ContactsTags.row("clara")).getUnclippedBoundsInRoot().height
        assertTrue(plain.value > 0)
        assertEquals(plain, withPill)
    }

    @Test
    fun k1dot4SelectingSeveralTakesTheBarAwayAndOffersMailAddToGroupAndDelete() {
        show(ContactsTestData.loaded, selected = setOf("ben", "clara", "felix"))

        compose.onNodeWithText("3 selected").assertIsDisplayed()
        compose.onNodeWithText("Mail 3").assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.NEW).assertDoesNotExist()
        compose.onNodeWithTag(ContactsTags.SEARCH).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k1-4.png")

        compose.onNodeWithTag(ContactsTags.row("ada")).performClick()
        compose.onNodeWithTag(ContactsTags.SELECTED_DELETE).performClick()
        compose
            .onNodeWithText(
                "Ben Fischer, Clara Neumann, Felix Brandt. This removes them from your address book on every device.",
            ).assertIsDisplayed()
        compose.onNodeWithTag(ContactsTags.DELETE_CONFIRM).performClick()
        assertEquals(listOf("toggle:ada", "delete"), events)
    }

    @Test
    fun theFacesOfThoseLastMailedWithSitAboveTheList() {
        val recent = with(ContactsTestData) { listOf(lena, sofia, everyone.first { it.id == "clara" }, maximiliane) }
        show(ContactsTestData.loaded, recent = recent)
        compose.onNodeWithText("Recently in your mail").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k1-1-recent.png")
    }

    /** A selection outlives a change of chip; the title says how many of the selected the list does not show. */
    @Test
    fun selectedContactsTheListDoesNotShowAreCounted() {
        show(
            ContactsTestData.loaded.copy(filter = ContactFilter.Category("Climbing")),
            selected = setOf("lena", "ben", "ada"),
        )
        compose.onNodeWithText("3 selected, 2 not shown").assertIsDisplayed()
    }

    /** A group is mailed from its own page in one tap, to every member with an address. */
    @Test
    fun aGroupsListMailsEveryoneInIt() {
        val state = ContactsTestData.loaded.copy(filter = ContactFilter.Category("Climbing"))
        show(state, group = GroupList("Climbing") {})
        val members =
            state.book.rows(state.filter).count {
                it is com.frederikberg.mailverdict.kit.contacts.ContactListItem.Row
            }
        compose.onNodeWithText("Mail all $members").performClick()
        assertEquals(listOf("mail-shown"), events)
    }

    @Test
    fun aLongPressStartsASelectionWithThatContact() {
        show(ContactsTestData.loaded)
        compose.onNodeWithTag(ContactsTags.row("ben")).performTouchInput { longClick() }
        assertEquals(listOf("toggle:ben"), events)
    }
}
