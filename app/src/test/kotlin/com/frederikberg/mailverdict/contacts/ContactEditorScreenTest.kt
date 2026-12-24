package com.frederikberg.mailverdict.contacts

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.kit.contacts.ContactForm
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ContactEditorScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()
    private val zone = ZoneOffset.UTC

    /** Lena as she is stored, with her name in parts and her address in its five fields. */
    private val lena =
        ContactsTestData.lena.copy(
            name = ContactNameIO(given = "Lena", family = "Hofmann"),
            addresses =
                listOf(
                    com.frederikberg.mailverdict.contract.ContactAddressIO(
                        "Lothringerstraße 61, Aachen, 52070, Germany",
                        "home",
                        street = "Lothringerstraße 61",
                        postalCode = "52070",
                        city = "Aachen",
                        region = "",
                        country = "Germany",
                    ),
                ),
        )

    private val groups = listOf("Book club", "Climbing", "Family", "Work")

    /** The pictures use the 24-hour clock of the design's region; the form follows the phone's setting. */
    @Before
    fun clock() {
        Settings.System.putString(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.System.TIME_12_24,
            "24",
        )
    }

    private fun view(
        form: ContactForm = ContactForm.of(lena),
        isNew: Boolean = false,
        dirty: Boolean = false,
        restored: RestoredNotice? = null,
        problem: String? = null,
        discarded: Boolean = false,
    ) = ContactEditorView(
        form = form,
        isNew = isNew,
        dirty = dirty,
        identity = form.emails.firstOrNull()?.value ?: "x",
        photo = null,
        newPhoto = null,
        knownGroups = groups,
        addressbooks = ContactsTestData.books,
        restored = restored,
        problem = problem,
        discarded = discarded,
    )

    /** The screen holding its form the way the route does, so typing reaches the fields. */
    private fun show(
        start: ContactEditorView,
        dark: Boolean = false,
        restoration: StateRestorationTester? = null,
    ): () -> ContactForm {
        var form by mutableStateOf(start.form)
        val setContent: (@Composable () -> Unit) -> Unit = restoration?.let { it::setContent } ?: compose::setContent
        setContent {
            MailVerdictTheme(darkTheme = dark) {
                ContactEditorScreen(
                    view = start.copy(form = form, dirty = start.dirty || form != start.form),
                    today = ContactsTestData.TODAY,
                    zone = zone,
                    callbacks =
                        ContactEditorCallbacks(
                            onChange = { form = it },
                            onSave = { events += "save" },
                            onClose = { events += "close" },
                            onDiscardRestored = { events += "discard-restored" },
                            onPhoto = { events += "photo:$it" },
                            onDelete = if (start.isNew) null else ({ events += "delete" }),
                            onUndoDiscard = { events += "undo-discard" },
                        ),
                )
            }
        }
        return { form }
    }

    @Test
    fun k3dot1TheEditOfAContactShowsEachFieldUnderItsLabel() {
        show(view())

        compose.onNodeWithText("Edit contact").assertIsDisplayed()
        compose.onNodeWithText("First name").assertIsDisplayed()
        compose.onNodeWithText("Hofmann").assertIsDisplayed()
        compose.onNodeWithTag(ContactEditorTags.SAVE).assertIsEnabled()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-1.png")
    }

    /** Apple's cards keep an unknown year as 1604: the form shows the day without a year, and a change writes none. */
    @Test
    fun aBirthdayStoredInTheYear1604HasNoYear() {
        val form = show(view(form = ContactForm.of(lena).copy(birthday = "1604-03-12")))

        compose.onNodeWithTag(ContactEditorTags.BIRTHDAY).performScrollTo().assertTextEquals("12 March")
        compose.onNodeWithTag(ContactEditorTags.BIRTHDAY).performClick()
        compose.onNodeWithTag(ContactEditorTags.YEAR_UNKNOWN).assertIsOn()
        compose.onNodeWithTag("contact-form-birthday-day").performScrollTo().performClick()
        // The day's list opens on the day it holds, not on its first entry.
        compose.onNodeWithText("1").assertIsNotDisplayed()
        compose.onNodeWithText("3").performScrollTo().performClick()

        assertEquals("--03-03", form().birthday)
    }

    /**
     * "Year unknown" switched on and off again gives the stored year back, exactly as it was stored, so a look
     * at the switch never writes a made-up year to every device.
     */
    @Test
    fun yearUnknownOnAndOffAgainKeepsTheStoredYear() {
        val form = show(view(form = ContactForm.of(lena).copy(birthday = "19920312")))

        compose.onNodeWithTag(ContactEditorTags.BIRTHDAY).performScrollTo().performClick()
        compose.onNodeWithTag(ContactEditorTags.YEAR_UNKNOWN).performScrollTo().performClick()
        assertEquals("--03-12", form().birthday)
        compose.onNodeWithTag(ContactEditorTags.YEAR_UNKNOWN).performClick()

        assertEquals("19920312", form().birthday)
        compose.onNodeWithTag(ContactEditorTags.BIRTHDAY).assertTextEquals("12 March 1992")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun k3dot2ALabelIsPickedFromAShortMenuAndKeepsTheOthersEntries() {
        val form = show(view())

        compose.onNodeWithTag(ContactEditorTags.label("phone", 0)).performClick()
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/contacts-k3-2.png")
        compose.onNodeWithTag(ContactEditorTags.choice("home")).performClick()

        assertEquals(listOf("home", "work"), form().phones.map { it.type })
    }

    @Test
    fun k3dot5AnAddressIsFiveLabelledFields() {
        show(view())
        compose.onNodeWithTag(ContactEditorTags.add("website")).performScrollTo()
        compose.onNodeWithText("Postal code").assertExists()
        // An empty part shows its own name where the value goes.
        compose.onNodeWithText("Region").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-5.png")
    }

    @Test
    fun k3dot3TheEndOfTheFormHasTheBirthdayPickersGroupsNotesAndDelete() {
        show(view())
        compose.onNodeWithTag(ContactEditorTags.BIRTHDAY).performScrollTo().performClick()
        compose.onNodeWithTag(ContactEditorTags.DELETE).performScrollTo()
        compose.onNodeWithText("Year unknown").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-3.png")

        compose.onNodeWithTag(ContactEditorTags.DELETE).performClick()
        assertEquals(listOf("delete"), events)
    }

    @Test
    fun k3dot4ANewContactFromAMailIsFilledInAndHasNoDelete() {
        val form = show(view(ContactForm.forNew("tom.webster@example.co.uk", "Tom Webster", "book"), isNew = true))

        compose.onNodeWithText("New contact").assertIsDisplayed()
        compose.onNodeWithText("Add photo").assertIsDisplayed()
        compose.onNodeWithText("Webster").assertIsDisplayed()
        compose.onNodeWithTag(ContactEditorTags.DELETE).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-4.png")

        compose.onNodeWithTag(ContactEditorTags.COMPANY).performTextInput("Nordwind")
        assertEquals("Nordwind", form().company)
    }

    @Test
    fun aRestoredDraftSaysWhenItWasTypedAndThatTheContactChangedSince() {
        val typed = LocalDateTime.of(2026, 12, 15, 13, 52).toInstant(zone).toEpochMilli()
        show(
            view(
                ContactForm.of(lena).copy(title = "Lead designer"),
                dirty = true,
                restored = RestoredNotice(typed, true),
            ),
        )

        compose
            .onNodeWithText(
                "Restored what you had typed on Tue 15 Dec, 13:52. " +
                    "The contact changed since; your changes are laid over it.",
            ).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-restored.png")

        compose.onNodeWithTag(ContactEditorTags.RESTORED_DISCARD).performClick()
        assertEquals(listOf("discard-restored"), events)
    }

    @Test
    fun aRefusedSaveKeepsTheFormAndSaysWhatBecameOfIt() {
        show(
            view(problem = "Not saved in “Contacts”: Address book is read-only. What you typed is kept.", dirty = true),
        )

        compose.onNodeWithTag(ContactEditorTags.PROBLEM).assertIsDisplayed()
        compose.onNodeWithText("Lena").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-refused.png")
    }

    /** A slip onto the red minus costs one tap: the line stays in its place, struck through, until Undo. */
    @Test
    fun aRemovedLineStaysInPlaceWithUndoAndComesBackWithWhatItHeld() {
        val form = show(view())

        compose.onNodeWithTag(ContactEditorTags.remove("phone", 0)).performClick()
        assertEquals(listOf("+49 241 555 0100"), form().phones.map { it.value })
        compose.onNodeWithTag(ContactEditorTags.removed("phone")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Removed mobile +49 171 555 0142").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-removed.png")

        compose.onNodeWithTag(ContactEditorTags.removed("phone") + "-undo").performClick()
        assertEquals(listOf("+49 171 555 0142", "+49 241 555 0100"), form().phones.map { it.value })
        assertEquals(listOf("cell", "work"), form().phones.map { it.type })
        compose.onNodeWithTag(ContactEditorTags.removed("phone")).assertDoesNotExist()
    }

    /** The struck-through line and its Undo outlast a rotation, as the form's text does. */
    @Test
    fun aRemovedLineKeepsItsUndoThroughARotation() {
        val restoration = StateRestorationTester(compose)
        val form = show(view(), restoration = restoration)

        compose.onNodeWithTag(ContactEditorTags.remove("phone", 0)).performClick()
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithContentDescription("Removed mobile +49 171 555 0142").assertExists()
        compose.onNodeWithTag(ContactEditorTags.removed("phone") + "-undo").performClick()
        assertEquals(listOf("+49 171 555 0142", "+49 241 555 0100"), form().phones.map { it.value })
    }

    /** "Add phone" puts the cursor in the new line, so the number is typed at once. */
    @Test
    fun anAddedLineTakesTheCursor() {
        show(view())

        compose.onNodeWithTag(ContactEditorTags.add("phone")).performScrollTo().performClick()
        compose.onNodeWithTag(ContactEditorTags.value("phone", 2)).assertIsFocused()
    }

    @Test
    fun aDiscardedDraftCanBeBroughtBack() {
        show(view(discarded = true, dirty = false))

        compose.onNodeWithText("Discarded what you had typed.").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-discarded.png")
        compose.onNodeWithTag(ContactEditorTags.DISCARDED_UNDO).performClick()
        assertEquals(listOf("undo-discard"), events)
    }

    /** Why Save is off is said under the bar, so it is in view however far down the person typed. */
    @Test
    fun theReasonSaveIsOffStaysInViewAtTheEndOfTheForm() {
        show(view(ContactForm(notes = "Met at the fair"), isNew = true))
        compose.onNodeWithTag(ContactEditorTags.NOTES).performScrollTo()
        compose
            .onNodeWithText(
                "A contact needs a name, a company, a mail address or a phone number before it can be saved.",
            ).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-save-off-scrolled.png")
    }

    @Test
    fun aSaveThatDidNotGoThroughIsSaidUnderTheBar() {
        show(view(problem = "Not saved: the server cannot be reached.", dirty = true))
        compose.onNodeWithTag(ContactEditorTags.DELETE).performScrollTo()
        compose.onNodeWithTag(ContactEditorTags.PROBLEM).assertIsDisplayed()
    }

    @Test
    fun saveStaysOffWithItsReasonUntilTheFormHoldsSomethingAContactIsKnownBy() {
        show(view(ContactForm(notes = "Met at the fair"), isNew = true))
        compose.onNodeWithTag(ContactEditorTags.SAVE).assertIsNotEnabled()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-save-off.png")
    }

    /** The first letter takes the reason away, and the fields stay where they were: nothing above them moves. */
    @Test
    fun theFirstLetterTypedMovesNoField() {
        show(view(ContactForm(), isNew = true))
        compose.onNodeWithTag(ContactEditorTags.SAVE_REASON).assertIsDisplayed()
        val before = compose.onNodeWithTag(ContactEditorTags.FAMILY).getBoundsInRoot()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-new-before-typing.png")
        compose.onNodeWithTag(ContactEditorTags.GIVEN).performTextInput("N")
        compose.onNodeWithTag(ContactEditorTags.SAVE_REASON).assertDoesNotExist()
        compose.onNodeWithTag(ContactEditorTags.SAVE).assertIsEnabled()
        assertEquals(before, compose.onNodeWithTag(ContactEditorTags.FAMILY).getBoundsInRoot())
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-new-after-typing.png")
    }

    /** Words in a phone line ("Lead designer" typed into the wrong field) keep Save off, said under that line. */
    @Test
    fun aPhoneLineWithoutADigitIsRefusedAtTheLine() {
        val form = show(view())
        compose.onNodeWithTag(ContactEditorTags.value("phone", 0)).performTextReplacement("Lead designer")
        compose.onNodeWithTag(ContactEditorTags.refused("phone", 0)).assertIsDisplayed()
        compose.onNodeWithText("A phone number needs at least one digit.").assertIsDisplayed()
        compose.onNodeWithTag(ContactEditorTags.SAVE).assertIsNotEnabled()
        compose.onNodeWithTag(ContactEditorTags.SAVE_REASON).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-phone-without-digit.png")
        compose.onNodeWithTag(ContactEditorTags.value("phone", 0)).performTextReplacement("0171 555 FLOWERS")
        compose.onNodeWithTag(ContactEditorTags.refused("phone", 0)).assertDoesNotExist()
        compose.onNodeWithTag(ContactEditorTags.SAVE).assertIsEnabled()
        assertEquals("0171 555 FLOWERS", form().phones[0].value)
    }

    /** Someone who called from an unknown number is saved by the number alone. */
    @Test
    fun aNumberAloneCanBeSaved() {
        show(
            view(
                ContactForm(
                    phones =
                        listOf(
                            com.frederikberg.mailverdict.kit.contacts
                                .LabelledValue("0171 555", "cell"),
                        ),
                ),
                isNew = true,
            ),
        )
        compose.onNodeWithTag(ContactEditorTags.SAVE_REASON).assertDoesNotExist()
        compose.onNodeWithTag(ContactEditorTags.SAVE).assertIsEnabled().performClick()
        assertEquals(listOf("save"), events)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-k3-number-only.png")
    }

    /** Back pressed while a field holds the cursor asks at once, as it does with no field in focus. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun backWithAFieldInFocusAsksAtOnce() {
        show(view(dirty = true))
        compose.onNodeWithTag(ContactEditorTags.TITLE).performClick()
        compose.onNodeWithTag(ContactEditorTags.TITLE).assertIsFocused()
        compose.onNodeWithTag(ContactEditorTags.TITLE).performKeyInput { pressKey(Key.Back) }
        compose.onNodeWithTag(ContactEditorTags.DISCARD).assertIsDisplayed()
    }

    @Test
    fun closingAFormWithChangesAsksFirst() {
        show(view())
        compose.onNodeWithTag(ContactEditorTags.TITLE).performTextInput(" ")
        compose.onNodeWithTag(ContactEditorTags.CLOSE).performClick()

        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        compose.onNodeWithTag(ContactEditorTags.KEEP_EDITING).performClick()
        assertTrue(events.isEmpty())

        compose.onNodeWithTag(ContactEditorTags.CLOSE).performClick()
        compose.onNodeWithTag(ContactEditorTags.DISCARD).performClick()
        assertEquals(listOf("close"), events)
    }

    /**
     * A label or group typed in place is part of the form from its first letter: closing asks before it is
     * thrown away, and Save takes it without Done being pressed first.
     */
    @Test
    fun aLabelOrGroupTypedInPlaceIsKeptWithoutDone() {
        val form = show(view())
        compose.onNodeWithTag(ContactEditorTags.label("phone", 0)).performClick()
        compose.onNodeWithTag(ContactEditorTags.choice("custom")).performClick()
        compose.onNodeWithTag(ContactEditorTags.label("phone", 0) + "-custom").performTextInput("Boat")
        assertEquals("Boat", form().phones.first().type)

        compose.onNodeWithTag(ContactEditorTags.NEW_GROUP).performScrollTo().performClick()
        compose.onNodeWithTag(ContactEditorTags.NEW_GROUP_NAME).performTextInput("Sailing")
        assertTrue("Sailing" in form().groups)
        compose.onNodeWithTag(ContactEditorTags.group("Sailing")).assertDoesNotExist()

        compose.onNodeWithTag(ContactEditorTags.CLOSE).performClick()
        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        compose.onNodeWithTag(ContactEditorTags.KEEP_EDITING).performClick()
        compose.onNodeWithTag(ContactEditorTags.SAVE).performClick()
        assertEquals(listOf("save"), events)
    }
}
