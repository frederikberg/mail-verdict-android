package com.frederikberg.mailverdict.contacts

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactForm
import com.frederikberg.mailverdict.kit.contacts.ContactsState
import com.frederikberg.mailverdict.reader.LinkMenuIcons
import com.frederikberg.mailverdict.reader.LinkMenuLine
import com.frederikberg.mailverdict.reader.ReaderLinkMenu
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import kotlin.math.roundToInt

/**
 * Every contacts and connections screen on a 360 dp phone, the most common Android width (390 dp is an iPhone's),
 * at the normal text size and at 1.3: the band where a layout chosen by font scale alone would cut words. Pictures
 * to look at, named `<screen>-360` and `<screen>-360-130`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class ContactsNarrowPicturesTest(
    private val scale: Float,
) {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val suffix = if (scale == 1f) "-360" else "-360-${(scale * 100).roundToInt()}"

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { ContactsLook(scale = scale, content = content) }
        compose.waitForIdle()
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name$suffix.png")

    private val listCallbacks =
        ContactsCallbacks(
            onOpen = {},
            onOpenAddress = { _, _ -> },
            onQuery = {},
            onFilter = {},
            onRefresh = {},
            onPlace = { _, _, _ -> },
            onNew = {},
            onAddCorrespondent = {},
            onSelect = {},
            selection = SelectionCallbacks({}, {}, {}, {}, {}, {}),
        )

    @Composable
    private fun Book(
        state: ContactsState = ContactsTestData.loaded,
        query: String = "",
        selected: Set<String>? = null,
    ) = ContactsScreen(
        state,
        query,
        if (query.isEmpty()) {
            ContactSearchResults()
        } else {
            ContactSearchResults(ContactsTestData.book.search(query), ContactsTestData.fromMail)
        },
        recent = emptyList(),
        today = ContactsTestData.TODAY,
        offline = null,
        place = null,
        callbacks = listCallbacks,
        selected = selected,
    )

    private val personCallbacks =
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
            onEdit = {},
            onAddToContacts = {},
            onAddToAContact = {},
            onDelete = {},
            onAddToGroup = {},
            onOpenMail = {},
            onAllMail = {},
            onOpenEvent = {},
        )

    @Composable
    private fun Page(
        person: Person,
        withMail: Boolean = false,
    ) = PersonScreen(
        person,
        deleted = false,
        mail = if (withMail) ContactsTestData.lenaMail else null,
        today = ContactsTestData.TODAY,
        snackbar = SnackbarHostState(),
        callbacks = personCallbacks,
        events = if (withMail) ContactsTestData.lenaEvents else null,
    )

    private val lena = Person.Contact(ContactsTestData.lena, addressbook = ContactsTestData.books.first())

    @Composable
    private fun Form() =
        ContactEditorScreen(
            ContactEditorView(
                form =
                    ContactForm.of(
                        ContactsTestData.lena.copy(name = ContactNameIO(given = "Lena", family = "Hofmann")),
                    ),
                isNew = false,
                dirty = false,
                identity = "lena.hofmann@example.com",
                photo = null,
                newPhoto = null,
                knownGroups = listOf("Book club", "Climbing", "Family", "Work"),
                addressbooks = ContactsTestData.books,
            ),
            ContactsTestData.TODAY,
            ZoneOffset.UTC,
            ContactEditorCallbacks({}, {}, {}, {}, {}, onDelete = {}),
        )

    @Test fun list() {
        show { Book() }
        capture("contacts-k1-2")
    }

    @Test fun listUnderAGroup() {
        show { Book(ContactsTestData.loaded.copy(filter = ContactFilter.Category("Climbing"))) }
        capture("contacts-k1-2-climbing")
    }

    @Test fun search() {
        show { Book(query = "web") }
        capture("contacts-k1-3")
    }

    @Test fun selecting() {
        show { Book(selected = setOf("ada", "ben", "clara")) }
        capture("contacts-k1-4")
    }

    @Test fun person() {
        show { Page(lena, withMail = true) }
        capture("contacts-k2-3")
    }

    @Test fun personMail() {
        show { Page(lena, withMail = true) }
        compose.onNodeWithTag(PersonTags.event("e2")).performScrollTo()
        compose.waitForIdle()
        capture("connections-k2-2")
    }

    @Test fun notAContact() {
        show { Page(Person.Address("tom.webster@example.co.uk", "Tom Webster")) }
        capture("contacts-k2-4")
    }

    @Test fun readOnly() {
        show { Page(Person.Contact(ContactsTestData.grace)) }
        capture("contacts-k4-3")
    }

    @Test fun form() {
        show { Form() }
        capture("contacts-k3-1")
    }

    @Test fun formAddress() {
        show { Form() }
        compose.onNodeWithTag(ContactEditorTags.value("country", 0)).performScrollTo()
        compose.waitForIdle()
        capture("contacts-k3-5")
    }

    @Test fun formBirthday() {
        show { Form() }
        compose.onNodeWithTag(ContactEditorTags.BIRTHDAY).performScrollTo().performClick()
        compose.onNodeWithTag(ContactEditorTags.YEAR_UNKNOWN).performScrollTo()
        compose.waitForIdle()
        capture("contacts-k3-3")
    }

    @Test fun picker() {
        show {
            ContactPickerScreen(
                "+49 241 123456",
                "",
                {},
                ContactsTestData.book.contacts.filterNot { it.readOnly },
                SnackbarHostState(),
                {},
                writing = null,
            ) {}
        }
        capture("contacts-picker")
    }

    /** A sheet is a window of its own, which takes the text size from the system's, not from the screen under it. */
    private fun systemFontScale() = RuntimeEnvironment.setFontScale(scale)

    @Test fun addressMenu() {
        systemFontScale()
        show {
            ReaderLinkMenu(
                "ada@example.com",
                listOf(
                    LinkMenuLine("Show Ada Lovelace", "show", LinkMenuIcons.person, leads = true) {},
                    LinkMenuLine("New mail to ada@example.com", "new", LinkMenuIcons.mail) {},
                    LinkMenuLine("Copy address", "copy", LinkMenuIcons.copy) {},
                ),
                onDismiss = {},
            )
        }
        captureScreenRoboImage("build/outputs/roborazzi/connections-x1-4$suffix.png")
    }

    @Test fun numberMenu() {
        systemFontScale()
        show {
            ReaderLinkMenu(
                "+49 171 555 0101",
                listOf(
                    LinkMenuLine("Call", "call", LinkMenuIcons.call) {},
                    LinkMenuLine("Send a message", "message", LinkMenuIcons.message) {},
                    LinkMenuLine("Show Lena Hofmann", "show", LinkMenuIcons.person, leads = true) {},
                ),
                onDismiss = {},
                subtitle = "Lena Hofmann · mobile",
            )
        }
        captureScreenRoboImage("build/outputs/roborazzi/connections-x1-call$suffix.png")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "scale {0}")
        fun scales(): List<Array<Any>> = listOf(arrayOf(1f), arrayOf(1.3f))
    }
}
