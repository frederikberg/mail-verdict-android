package com.frederikberg.mailverdict.contacts

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.PersonEvents
import com.frederikberg.mailverdict.kit.contacts.PersonMail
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
class PersonScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    /**
     * The actions `PersonRoute` wires, and only those, so a picture shows the page a person meets: "New event
     * with" waits for the calendar's quick sheet and stays left out.
     */
    private val callbacks =
        PersonCallbacks(
            onBack = { events += "back" },
            onMail = { events += "mail:$it" },
            onCall = { events += "call:$it" },
            onMessage = { events += "message:$it" },
            onDirections = { events += "directions:$it" },
            onWebsite = { events += "web:$it" },
            onCopy = { events += "copy:$it" },
            onShare = { events += "share" },
            onGroup = { events += "group:$it" },
            onEdit = { events += "edit" },
            onAddToContacts = { events += "add" },
            onAddToAContact = { events += "add-to" },
            onCopyToMyBook = { events += "copy-to-book" },
            onDelete = { events += "delete" },
            onAddToGroup = { events += "add-to-group:$it" },
            groups = listOf("Book club", "Climbing", "Family", "Work"),
            onOpenMail = { events += "open-mail:${it.id}" },
            onAllMail = { events += "all-mail:$it" },
            onOpenEvent = { events += "event:${it.objectId}" },
        )

    private fun show(
        person: Person,
        mail: PersonMail? = null,
        deleted: Boolean = false,
        actions: PersonCallbacks = callbacks,
        personEvents: PersonEvents? = null,
    ) {
        compose.setContent {
            MailVerdictTheme {
                PersonScreen(person, deleted, mail, ContactsTestData.TODAY, SnackbarHostState(), actions, personEvents)
            }
        }
    }

    private val lena = Person.Contact(ContactsTestData.lena, addressbook = ContactsTestData.books.first())

    @Test
    fun aContactsPageLeadsToMailCallMessageAndMaps() {
        show(lena, ContactsTestData.lenaMail)
        compose.onNodeWithTag(PersonTags.BAR_NAME).assertDoesNotExist()

        compose.onNodeWithText("Product designer · Studio Kaltwasser").assertIsDisplayed()
        compose.onNodeWithText("turns 35 in 80 days").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k2-3.png")

        compose.onNodeWithTag(PersonTags.action("mail")).performClick()
        compose.onNodeWithTag(PersonTags.action("call")).performClick()
        compose.onNodeWithTag(PersonTags.message("+49 171 555 0142")).performClick()
        compose.onNodeWithTag(PersonTags.line("lena@studio-kaltwasser.example.org")).performTouchInput { longClick() }
        assertEquals(
            listOf(
                "mail:lena.hofmann@example.com",
                "call:+49 171 555 0142",
                "message:+49 171 555 0142",
                "copy:lena@studio-kaltwasser.example.org",
            ),
            events,
        )
    }

    @Test
    fun furtherDownAreNotesGroupsMailAndEventsAndEachOpens() {
        show(lena, ContactsTestData.lenaMail, personEvents = ContactsTestData.lenaEvents)

        compose.onNodeWithTag(PersonTags.event("e2")).performScrollTo()
        compose.onNodeWithText("17 mails").assertIsDisplayed()
        // Scrolled past the header, the bar says whose page this is.
        compose.onNodeWithTag(PersonTags.BAR_NAME).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k2-3-scrolled.png")

        // "New event with" waits for the quick sheet: left out, not a greyed row.
        compose.onNodeWithTag(PersonTags.NEW_EVENT).assertDoesNotExist()
        compose.onNodeWithText("Events with Lena").assertIsDisplayed()
        compose.onNodeWithText("Tomorrow, 12:30 · Pizzeria Roma").assertIsDisplayed()
        compose.onNodeWithText("In address book “Contacts” on Nextcloud").assertExists()
        compose.onNodeWithTag(PersonTags.mail("m2")).performClick()
        compose.onNodeWithTag(PersonTags.allMail("lena@studio-kaltwasser.example.org")).performClick()
        compose.onNodeWithTag(PersonTags.event("e1")).performClick()
        compose.onNodeWithTag(PersonTags.group("Climbing")).performScrollTo().performClick()
        assertEquals(
            listOf(
                "open-mail:m2",
                "all-mail:lena@studio-kaltwasser.example.org",
                "event:e1",
                "group:${ContactFilter.Category("Climbing")}",
            ),
            events,
        )
    }

    /**
     * The search takes one address, so "All mail" is a line per address the mail was found under, each naming
     * it and opening it: one line called "all" would open one address's mail alone. Under "Mail with Lena" each
     * line is its address alone, with its count under it, so an address is never squeezed beside a count.
     */
    @Test
    fun eachAddressWithMailHasItsOwnAllMailLine() {
        show(lena, ContactsTestData.lenaMail)
        compose.onNodeWithTag(PersonTags.allMail("lena.hofmann@example.com")).performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithTag(PersonTags.allMail("lena@studio-kaltwasser.example.org"))
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("All mail with", substring = true).assertDoesNotExist()
        val line = hasAnyAncestor(hasTestTag(PersonTags.allMail("lena.hofmann@example.com")))
        val address =
            compose
                .onNode(hasText("lena.hofmann@example.com") and line, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val count =
            compose.onNode(hasText("30 mails") and line, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$address / $count", count.top >= address.bottom)
        compose.onNodeWithTag(PersonTags.allMail("lena.hofmann@example.com")).performClick()
        assertEquals(listOf("all-mail:lena.hofmann@example.com"), events)
    }

    @Test
    fun aSingleAllMailLineNamesThePerson() {
        show(Person.Address("tom.webster@example.co.uk", "Tom Webster"), ContactsTestData.tomMail)
        compose.onNodeWithText("All mail with Tom").performScrollTo().assertIsDisplayed()
    }

    /** At the largest text a line's count goes under its words, which beside it would squeeze into a column. */
    @Test
    fun atTheLargestTextTheCountOfAnAllMailLineIsUnderItsWords() {
        compose.setContent {
            ContactsLook(large = true) {
                PersonScreen(
                    Person.Address("tom.webster@example.co.uk", "Tom Webster"),
                    false,
                    ContactsTestData.tomMail,
                    ContactsTestData.TODAY,
                    SnackbarHostState(),
                    callbacks,
                )
            }
        }
        compose.onNodeWithText("All mail with Tom").performScrollTo()
        // The row merges its words for TalkBack; each line is measured on its own.
        val words =
            compose
                .onNodeWithText(
                    "All mail with Tom",
                    useUnmergedTree = true,
                ).fetchSemanticsNode()
                .boundsInRoot
        val count = compose.onNodeWithText("6 mails", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$words / $count", count.top >= words.bottom)
    }

    /** Without events the section is left out, never "None". */
    @Test
    fun theEventsSectionIsLeftOutWithoutEvents() {
        show(lena, ContactsTestData.lenaMail, personEvents = PersonEvents.Loaded(emptyList()))
        compose.onNodeWithText("Events with", substring = true).assertDoesNotExist()
    }

    @Test
    fun aFailedReadOfTheEventsSaysSo() {
        show(lena, ContactsTestData.lenaMail, personEvents = PersonEvents.Failed)
        compose.onNodeWithTag(PersonTags.EVENTS_FAILED).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Events with Lena could not be loaded.").assertIsDisplayed()
    }

    /** Over the composer the page shows and hands off, but starts no second message: Mail is left out, not greyed. */
    @Test
    fun overTheComposerMailIsLeftOutAndAnAddressOnlyCopies() {
        show(
            lena,
            actions =
                PersonCallbacks(
                    onBack = {},
                    onMail = { events += "mail:$it" },
                    onCall = {},
                    onMessage = {},
                    onDirections = {},
                    onWebsite = {},
                    onCopy = { events += "copy:$it" },
                    onShare = {},
                    onGroup = {},
                    canMail = false,
                ),
        )
        compose.onNodeWithTag(PersonTags.action("mail")).assertDoesNotExist()
        compose.onNodeWithTag(PersonTags.action("call")).assertIsEnabled()
        compose.onNodeWithTag(PersonTags.line("lena.hofmann@example.com")).performClick()
        compose.onNodeWithTag(PersonTags.line("lena.hofmann@example.com")).performTouchInput { longClick() }
        assertEquals(listOf("copy:lena.hofmann@example.com"), events)
    }

    /** Notes and the birthday have nothing a tap could do: a tap shows nothing, a long press copies. */
    @Test
    fun aCardWithoutATapActionTakesNoTap() {
        show(lena)
        compose.onNodeWithTag(PersonTags.NOTES).performScrollTo().assertHasNoClickAction()
        compose.onNodeWithTag(PersonTags.BIRTHDAY).assertHasNoClickAction()
        compose.onNodeWithTag(PersonTags.NOTES).performTouchInput { longClick() }
        assertEquals(listOf("copy:${ContactsTestData.lena.notes}"), events)
    }

    @Test
    fun theMenuPutsTheContactInAGroup() {
        show(lena)
        compose.onNodeWithTag(PersonTags.MORE).performClick()
        compose.onNodeWithTag(PersonTags.ADD_TO_GROUP).performClick()
        compose.onNodeWithTag(ContactsTags.groupChoice("Family")).performClick()
        assertEquals(listOf("add-to-group:Family"), events)
    }

    /** A fax number is called, never messaged. */
    @Test
    fun aFaxHasNoMessageBubble() {
        show(Person.Contact(ContactsTestData.maximiliane))
        compose.onNodeWithTag(PersonTags.message("+49 228 555 0115")).assertExists()
        compose.onNodeWithTag(PersonTags.message("+49 228 555 0116")).assertDoesNotExist()
    }

    @Test
    fun aLongPressOnAButtonListsEveryNumber() {
        show(lena)
        compose.onNodeWithTag(PersonTags.action("call")).performTouchInput { longClick() }
        compose.onNodeWithTag(PersonTags.choice("+49 241 555 0100")).performClick()
        assertEquals(listOf("call:+49 241 555 0100"), events)
    }

    @Test
    fun someoneWhoIsNoContactHasMailOnlyAndAWayIntoTheBook() {
        show(Person.Address("tom.webster@example.co.uk", "Tom Webster"), ContactsTestData.tomMail)

        compose.onNodeWithTag(PersonTags.NOT_A_CONTACT).assertIsDisplayed()
        compose.onNodeWithTag(PersonTags.action("mail")).assertIsEnabled()
        compose.onNodeWithTag(PersonTags.action("call")).assertIsNotEnabled()
        compose.onNodeWithTag(PersonTags.action("message")).assertIsNotEnabled()
        compose.onNodeWithTag(PersonTags.action("directions")).assertIsNotEnabled()
        compose.onNodeWithText("New event with Tom").assertDoesNotExist()
        compose.onNodeWithText("None", substring = true).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k2-4.png")

        compose.onNodeWithTag(PersonTags.ADD_TO_CONTACTS).performClick()
        assertEquals(listOf("add"), events)
    }

    @Test
    fun aReadOnlyContactSaysWhereItLivesAndOffersNoEdit() {
        show(Person.Contact(ContactsTestData.grace))

        compose.onNodeWithTag(PersonTags.READ_ONLY).assertIsDisplayed()
        compose.onNodeWithTag(PersonTags.EDIT).assertDoesNotExist()
        compose.onNodeWithTag(PersonTags.action("call")).assertIsEnabled()
        compose.onNodeWithTag(PersonTags.action("message")).assertIsEnabled()
        compose.onNodeWithTag(PersonTags.action("directions")).assertIsNotEnabled()
        compose.onNodeWithTag(PersonTags.COPY_TO_MY_BOOK).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k4-3.png")
    }

    private val bare =
        PersonCallbacks(
            onBack = {},
            onMail = {},
            onCall = {},
            onMessage = {},
            onDirections = {},
            onWebsite = {},
            onCopy = {},
            onShare = {},
            onGroup = {},
        )

    @Test
    fun aReadOnlyContactWithoutCopyingBuiltOffersNoCopyButton() {
        show(Person.Contact(ContactsTestData.grace), actions = bare)
        compose.onNodeWithTag(PersonTags.COPY_TO_MY_BOOK).assertDoesNotExist()
    }

    @Test
    fun whatIsNotBuiltYetIsLeftOutRatherThanDead() {
        show(lena, ContactsTestData.lenaMail, actions = bare)
        compose.onNodeWithTag(PersonTags.EDIT).assertDoesNotExist()
        compose.onNodeWithTag(PersonTags.allMail("lena.hofmann@example.com")).performScrollTo().assertHasNoClickAction()
        compose.onNodeWithTag(PersonTags.mail("m1")).assertHasNoClickAction()
        compose.onNodeWithTag(PersonTags.line("+49 171 555 0142")).assertHasClickAction()
    }

    @Test
    fun aContactDeletedWhileOpenSaysSo() {
        show(lena, deleted = true)
        compose.onNodeWithTag(PersonTags.DELETED).assertIsDisplayed()
        compose.onNodeWithTag(PersonTags.EDIT).assertDoesNotExist()
    }
}
