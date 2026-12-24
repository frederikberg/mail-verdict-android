package com.frederikberg.mailverdict.contacts

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoSource
import com.frederikberg.mailverdict.kit.contacts.ContactBook
import com.frederikberg.mailverdict.kit.contacts.ContactForm
import com.frederikberg.mailverdict.kit.contacts.ContactsOffline
import com.frederikberg.mailverdict.kit.contacts.ContactsState
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.live.Reachability
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import java.util.Locale

/**
 * The contacts screens in dark and at the largest text the phone offers, and the rows a tidy book never shows:
 * a photo, a name of sixty characters, a contact with only a number. Pictures to look at; every screen is drawn
 * with the actions its route wires.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ContactsPicturesTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val photos = contactPhotos()

    /** [name]'s picture; with [photo], once that photo is drawn. */
    private fun picture(
        name: String,
        dark: Boolean = false,
        large: Boolean = false,
        photo: AvatarPhotoSource? = null,
        content: @Composable () -> Unit,
    ) {
        compose.setContent { ContactsLook(dark, large, photos, content = content) }
        if (photo != null) compose.waitUntil(5_000) { photos.cached(photo) != null }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private val sofiaPhoto = ContactsTestData.sofia.photoSource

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
            onCopyToMyBook = {},
            onDelete = {},
            onAddToGroup = {},
            onOpenMail = {},
            onAllMail = {},
            onOpenEvent = {},
        )

    @Composable
    private fun Book(
        state: ContactsState = ContactsTestData.loaded,
        recent: List<ContactResponse> = emptyList(),
        offline: OfflineNotice? = null,
    ) = ContactsScreen(
        state,
        "",
        ContactSearchResults(),
        recent = recent,
        today = ContactsTestData.TODAY,
        offline = offline,
        place = null,
        callbacks = listCallbacks,
    )

    private val recent =
        with(ContactsTestData) { listOf(lena, sofia, everyone.first { it.id == "clara" }, maximiliane) }

    /** The faces at the largest text: first names whole, on two lines where they need them. */
    @Test fun recentLarge() = picture("contacts-k1-1-recent-large", large = true) { Book(recent = recent) }

    /** The capsule over the list stays one line at the largest text and says how old the list is. */
    @Test fun offlineLarge() =
        picture("contacts-offline-large", large = true) {
            Book(
                ContactsTestData.loaded.copy(unreachable = true),
                offline = ContactsOffline.notice(Reachability.Offline, unreachable = true, listFrom = "11:02"),
            )
        }

    @Composable
    private fun Search() =
        ContactsScreen(
            ContactsTestData.loaded,
            "web",
            ContactSearchResults(ContactsTestData.book.search("web"), ContactsTestData.fromMail),
            recent = emptyList(),
            today = ContactsTestData.TODAY,
            offline = null,
            place = null,
            callbacks = listCallbacks,
        )

    /** A short book holding every kind of row: a photo, a title before the name, a long name, no name at all. */
    private val rows =
        ContactsState(
            book =
                ContactBook.of(
                    with(ContactsTestData) {
                        listOf(sofia, maximiliane, phoneOnly) + everyone.filter { it.id in setOf("clara", "petra") }
                    },
                    addressbooks = ContactsTestData.books,
                    locale = Locale.UK,
                ),
            opened = true,
            completeAtMs = 1_000,
        )

    @Composable
    private fun Page(
        person: Person,
        withMail: Boolean = false,
    ) = PersonScreen(
        // The page as the route builds it, with the address book its footer names with the server.
        (person as? Person.Contact)
            ?.let { c -> c.copy(addressbook = ContactsTestData.books.firstOrNull { it.id == c.contact.addressbookId }) }
            ?: person,
        deleted = false,
        mail = if (withMail) ContactsTestData.lenaMail else null,
        today = ContactsTestData.TODAY,
        snackbar = SnackbarHostState(),
        callbacks = personCallbacks,
        events = if (withMail) ContactsTestData.lenaEvents else null,
    )

    private val lena = Person.Contact(ContactsTestData.lena, addressbook = ContactsTestData.books.first())

    @Test fun listLarge() = picture("contacts-k1-2-large", large = true) { Book() }

    @Test fun searchDark() = picture("contacts-k1-3-dark", dark = true) { Search() }

    @Test fun searchLarge() = picture("contacts-k1-3-large", large = true) { Search() }

    @Test fun rowsLight() = picture("contacts-rows", photo = sofiaPhoto) { Book(rows) }

    @Test fun rowsDark() = picture("contacts-rows-dark", dark = true, photo = sofiaPhoto) { Book(rows) }

    // At the largest text the photo's row is below the screen's end.
    @Test fun rowsLarge() = picture("contacts-rows-large", large = true) { Book(rows) }

    /** The end of a person's page, their mail and events, as [name]. */
    private fun personEnd(
        name: String,
        dark: Boolean = false,
        large: Boolean = false,
    ) {
        compose.setContent { ContactsLook(dark, large, photos) { Page(lena, withMail = true) } }
        compose.onNodeWithTag(PersonTags.event("e2")).performScrollTo()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    /** The page's latest mail at the largest text: subjects on two lines, the date under them. */
    @Test fun personMailLarge() {
        compose.setContent { ContactsLook(large = true, photos = photos) { Page(lena, withMail = true) } }
        compose.onNodeWithTag(PersonTags.mail("m3")).performScrollTo()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/connections-k2-2-large-mail.png")
    }

    @Test fun personEndDark() = personEnd("connections-k2-2-dark", dark = true)

    @Test fun personEndLarge() = personEnd("connections-k2-2-large", large = true)

    @Test fun personDark() = picture("contacts-k2-3-dark", dark = true) { Page(lena, withMail = true) }

    @Test fun personLarge() {
        picture("contacts-k2-3-large", large = true) { Page(lena, withMail = true) }
        assertBreaksOnlyBetweenGroups("+49 171 555 0142")
        assertBreaksOnlyBetweenGroups("+49 241 555 0100")
    }

    /**
     * A phone number too wide for its line breaks between its groups of digits, never inside one: the number on
     * screen, with its spaces or no-break spaces, ends every line but its last at a space.
     */
    private fun assertBreaksOnlyBetweenGroups(number: String) {
        // The number's own text in its line: not the row it is merged into (whose layout is its label's), nor a title.
        val node =
            compose
                .onAllNodes(
                    (hasText(number) or hasText(number.replace(' ', '\u00A0'))) and
                        hasAnyAncestor(hasTestTag(PersonTags.line(number))),
                    useUnmergedTree = true,
                ).onFirst()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val text = layout.layoutInput.text.text
        assertEquals(number, text.replace('\u00A0', ' '))
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            assertTrue("$number breaks after \"${text.substring(0, end)}\"", text[end - 1].isWhitespace())
        }
    }

    @Test fun notAContactLarge() =
        picture("contacts-k2-4-large", large = true) {
            Page(Person.Address("tom.webster@example.co.uk", "Tom Webster"))
        }

    @Test fun readOnlyDark() =
        picture(
            "contacts-k4-3-dark",
            dark = true,
        ) { Page(Person.Contact(ContactsTestData.grace)) }

    @Test fun photo() =
        picture("contacts-person-photo", photo = sofiaPhoto) {
            Page(Person.Contact(ContactsTestData.sofia))
        }

    @Test fun photoDark() =
        picture(
            "contacts-person-photo-dark",
            dark = true,
            photo = sofiaPhoto,
        ) { Page(Person.Contact(ContactsTestData.sofia)) }

    @Test fun photoLarge() =
        picture("contacts-person-photo-large", large = true, photo = sofiaPhoto) {
            Page(Person.Contact(ContactsTestData.sofia))
        }

    @Test fun longName() = picture("contacts-person-long-name") { Page(Person.Contact(ContactsTestData.maximiliane)) }

    @Test fun longNameDark() =
        picture("contacts-person-long-name-dark", dark = true) { Page(Person.Contact(ContactsTestData.maximiliane)) }

    @Test fun longNameLarge() =
        picture("contacts-person-long-name-large", large = true) { Page(Person.Contact(ContactsTestData.maximiliane)) }

    @Test fun noName() = picture("contacts-person-no-name") { Page(Person.Contact(ContactsTestData.phoneOnly)) }

    @Test fun noNameDark() =
        picture("contacts-person-no-name-dark", dark = true) { Page(Person.Contact(ContactsTestData.phoneOnly)) }

    @Test fun noNameLarge() {
        picture("contacts-person-no-name-large", large = true) { Page(Person.Contact(ContactsTestData.phoneOnly)) }
        assertBreaksOnlyBetweenGroups("+49 241 555 0199")
    }

    private fun form(): ContactEditorView {
        val form =
            ContactForm.of(
                ContactsTestData.lena.copy(name = ContactNameIO(given = "Lena", family = "Hofmann")),
            )
        return ContactEditorView(
            form = form,
            isNew = false,
            dirty = false,
            identity = "lena.hofmann@example.com",
            photo = null,
            newPhoto = null,
            knownGroups = listOf("Book club", "Climbing", "Family", "Work"),
            addressbooks = ContactsTestData.books,
        )
    }

    @Composable
    private fun Form() =
        ContactEditorScreen(
            form(),
            ContactsTestData.TODAY,
            ZoneOffset.UTC,
            ContactEditorCallbacks({}, {}, {}, {}, {}, onDelete = {}),
        )

    /** A restored draft at the largest text: the sentence across the card, Discard under it. */
    @Test fun formRestoredLarge() =
        picture("contacts-k3-restored-large", large = true) {
            ContactEditorScreen(
                form().copy(
                    restored =
                        RestoredNotice(
                            ContactsTestData.TODAY
                                .atTime(9, 41)
                                .toInstant(ZoneOffset.UTC)
                                .toEpochMilli(),
                            true,
                        ),
                ),
                ContactsTestData.TODAY,
                ZoneOffset.UTC,
                ContactEditorCallbacks({}, {}, {}, {}, {}, onDelete = {}),
            )
        }

    /** A contact whose names were cleared says, before Save, what it will be called. */
    @Test fun formWithoutAName() =
        picture("contacts-k3-shown-as") {
            ContactEditorScreen(
                form().let { it.copy(form = it.form.copy(given = "", family = ""), dirty = true) },
                ContactsTestData.TODAY,
                ZoneOffset.UTC,
                ContactEditorCallbacks({}, {}, {}, {}, {}, onDelete = {}),
            )
        }

    @Test fun formDark() = picture("contacts-k3-1-dark", dark = true) { Form() }

    @Test fun formLarge() = picture("contacts-k3-1-large", large = true) { Form() }
}
