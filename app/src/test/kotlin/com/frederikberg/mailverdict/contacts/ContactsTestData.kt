package com.frederikberg.mailverdict.contacts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactAddressIO
import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.contract.ContactPhoneIO
import com.frederikberg.mailverdict.contract.ContactPhotoKind
import com.frederikberg.mailverdict.contract.ContactPhotoOut
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.contract.ContactSource
import com.frederikberg.mailverdict.contract.SearchResult
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoLoader
import com.frederikberg.mailverdict.kit.contacts.ContactBook
import com.frederikberg.mailverdict.kit.contacts.ContactsState
import com.frederikberg.mailverdict.kit.contacts.PersonAllMail
import com.frederikberg.mailverdict.kit.contacts.PersonEventRow
import com.frederikberg.mailverdict.kit.contacts.PersonEvents
import com.frederikberg.mailverdict.kit.contacts.PersonMail
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos
import com.frederikberg.mailverdict.ui.decodeAvatar
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.time.LocalDate
import java.util.Locale

/**
 * An invented address book shaped like the one the design draws: a few hundred people, eight groups, two
 * birthdays this week, and the rows a tidy book hides.
 */
internal object ContactsTestData {
    val TODAY: LocalDate = LocalDate.of(2026, 12, 22)

    val books =
        listOf(
            AddressbookSummaryResponse("book", "dav", "Nextcloud", "Contacts", readOnly = false, totalCount = 318),
        )

    fun contact(
        id: String,
        name: String,
        emails: List<Pair<String, String?>> = emptyList(),
        organization: String? = null,
        title: String? = null,
        phones: List<Pair<String, String?>> = emptyList(),
        addresses: List<String> = emptyList(),
        birthday: String? = null,
        urls: List<String> = emptyList(),
        notes: String? = null,
        categories: List<String> = emptyList(),
        readOnly: Boolean = false,
        book: String = "Contacts",
    ) = ContactResponse(
        id = id,
        addressbookId = if (readOnly) "directory" else "book",
        addressbookName = book,
        readOnly = readOnly,
        summary = name,
        emails = emails.map { ContactEmailIO(it.first, it.second) },
        organization = organization,
        title = title,
        phones = phones.map { ContactPhoneIO(it.first, it.second) },
        addresses = addresses.map { ContactAddressIO(it, "home") },
        birthday = birthday,
        urls = urls,
        notes = notes,
        categories = categories,
    )

    val lena =
        contact(
            "lena",
            "Lena Hofmann",
            emails = listOf("lena.hofmann@example.com" to "home", "lena@studio-kaltwasser.example.org" to "work"),
            organization = "Studio Kaltwasser",
            title = "Product designer",
            phones = listOf("+49 171 555 0142" to "cell", "+49 241 555 0100" to "work"),
            addresses = listOf("Lothringerstraße 61, 52070 Aachen"),
            birthday = "1992-03-12",
            urls = listOf("lena-hofmann.example.com"),
            notes = "Vegetarian. Has the key to the climbing hall locker (no. 214).",
            categories = listOf("Climbing", "Book club"),
        )

    /** Someone with a photo of their own: the invented picture fixture mode serves too. */
    val sofia =
        contact(
            "sofia",
            "Sofia Lindqvist",
            emails = listOf("sofia@lindqvist.example" to "work"),
            organization = "Lindqvist Arkitekter",
            phones = listOf("+46 8 555 0114" to "cell"),
            categories = listOf("Work"),
        ).copy(photo = ContactPhotoOut(ContactPhotoKind.Embedded, "/api/contacts/sofia/photo", "1"))

    /** A name of about sixty characters, with a company and a job title as long. */
    val maximiliane =
        contact(
            "maximiliane",
            "Maximiliane Charlotte Friederike von Hohenzollern-Sigmaringen",
            emails = listOf("maximiliane.hohenzollern-sigmaringen@denkmalpflege-rheinland.example" to "work"),
            organization = "Stiftung für Denkmalpflege und Baukultur im Rheinland",
            title = "Leiterin der Abteilung Restaurierung",
            phones = listOf("+49 228 555 0115" to "work", "+49 228 555 0116" to "fax"),
        )

    /** No name, no company, no mail address: only a number. */
    val phoneOnly = contact("phone-only", "", phones = listOf("+49 241 555 0199" to "cell"))

    /** The invented picture behind [sofia]'s photo. */
    val photoBytes: ByteArray by lazy {
        val stream = ContactsTestData::class.java.getResourceAsStream("/fixtures/contact-photo.png")
        checkNotNull(stream) { "the fixtures' photo is not on the class path" }.use { it.readBytes() }
    }

    val grace =
        contact(
            "grace",
            "Grace Hopper",
            emails = listOf("grace.hopper@navy.example.mil" to "work"),
            organization = "Navy Research",
            title = "Rear admiral",
            phones = listOf("+1 202 555 0143" to "work"),
            readOnly = true,
            book = "Company directory",
        )

    private val named =
        listOf(
            contact(
                "ada",
                "Ada Lovelace",
                listOf("ada@example.com" to "work"),
                organization = "Analytical Engines Ltd",
            ),
            contact(
                "anna",
                "Anna Schmitz",
                listOf("anna.schmitz@example.com" to "home"),
                categories = listOf("Family"),
            ),
            contact("ben", "Ben Fischer", listOf("ben@example.com" to "home"), organization = "Fischer Immobilien"),
            contact("bikeshop", "Bikeshop Example", listOf("service@bikeshop.example.com" to "work")),
            contact(
                "clara",
                "Clara Neumann",
                listOf("clara.neumann@example.com" to "home"),
                birthday = "1990-12-22",
                categories = listOf("Family", "Climbing"),
            ),
            contact(
                "petra",
                "Dr. Petra Weber",
                listOf("praxis@weber.example.com" to "work"),
                organization = "Zahnarztpraxis Dr. Weber",
            ).copy(name = ContactNameIO(given = "Petra", family = "Weber", prefix = "Dr.")),
            contact("felix", "Felix Brandt", listOf("felix@example.net" to "home"), birthday = "--12-26"),
            contact(
                "jonas",
                "Jonas Albrecht",
                listOf("jonas@webwerk.example.com" to "work"),
                organization = "Webwerk GmbH",
            ),
            contact(
                "mira",
                "Mira Klein",
                listOf("mira@example.com" to "home"),
                urls = listOf("mira-klein.example.com/weblog"),
                // A note of several lines with a link in it, as people keep them.
                notes =
                    "Met at the climbing hall in 2019; she runs the Thursday book club since Jonas moved away. " +
                        "The reading list is at https://lists.example.org/bookclub and she keeps it current.\n\n" +
                        "Allergic to hazelnuts. Prefers a call to a message after 20:00. " +
                        "Lent her the Ishiguro in March; she still has it.",
                categories = listOf("Book club", "Neighbours"),
            ),
            lena,
            grace,
            sofia,
            maximiliane,
            phoneOnly,
        )

    // Invented people from E on, so the top of the list is the named ones above, as the design draws it.
    private val firstNames =
        "Emma Finn Greta Hugo Ida Jakob Klara Leon Marta Noah".split(' ') +
            "Olga Paul Rosa Sven Tara Ute Vera Willi Yusuf Zoe".split(' ')
    private val lastNames =
        "Adler Becker Brandt Engel Fuchs Graf Hahn Huber".split(' ') +
            "Keller Lange Meyer Roth Vogel Wolf Ziegler Zimmer".split(' ')

    /** 318 contacts in all: the named ones above and invented people across the alphabet. */
    val everyone: List<ContactResponse> =
        named +
            firstNames
                .flatMap { first -> lastNames.map { last -> "$first $last" } }
                .take(318 - named.size)
                .mapIndexed { index, name ->
                    val groups =
                        buildList {
                            if (index % 26 == 0) add("Family")
                            if (index % 4 == 1) add("Work")
                            if (index % 43 == 2) add("Climbing")
                            if (index % 61 == 3) add("Book club")
                            if (index % 37 == 4) add("Neighbours")
                            if (index % 23 == 5) add("Choir")
                            if (index % 31 == 6) add("Running")
                            if (index % 53 == 7) add("Board games")
                        }
                    val id = "p" + index.toString().padStart(3, '0')
                    contact(
                        id,
                        name,
                        listOf(name.lowercase().replace(' ', '.') + "@example.com" to "home"),
                        organization = if (index % 3 == 0) "Company $index" else null,
                        categories = groups,
                    )
                }

    val book: ContactBook = ContactBook.of(everyone, addressbooks = books, locale = Locale.UK)

    val loaded = ContactsState(book = book, opened = true, completeAtMs = 1_000)

    val fromMail =
        listOf(
            ContactSearchHitOut(
                null,
                "Webhosting Nordwind",
                "billing@nordwind.example.com",
                ContactSource.Recent,
                "2026-11-02T09:00:00+00:00",
            ),
            ContactSearchHitOut(
                null,
                "Tom Webster",
                "tom.webster@example.co.uk",
                ContactSource.Recent,
                "2026-10-14T09:00:00+00:00",
            ),
        )

    private fun mail(
        id: String,
        subject: String,
        snippet: String,
        at: String,
    ) = SearchResult(
        id = id,
        accountId = "account",
        folderId = "inbox",
        threadId = "thread-$id",
        subject = subject,
        fromAddr = "Lena Hofmann <lena.hofmann@example.com>",
        receivedAt = at,
        snippet = snippet,
        mirroredAt = at,
        hasAttachments = false,
    )

    /** "Events with Lena" as the kit reads the server's search: a lunch tomorrow and the climbing hall on Saturday. */
    val lenaEvents =
        PersonEvents.Loaded(
            listOf(
                PersonEventRow("e1", null, "Lunch with Lena", "Tomorrow, 12:30 · Pizzeria Roma", "#0d9488"),
                PersonEventRow("e2", null, "Climbing with Lena", "Sat 26 Dec, 10:00 · Kletterhalle Aachen", "#65a30d"),
            ),
        )

    val lenaMail =
        PersonMail(
            listOf(
                mail(
                    "m1",
                    "Climbing on Saturday?",
                    "Hi Sam, the hall is open from 10 on Saturday.",
                    "2026-12-22T08:07:00+00:00",
                ),
                mail(
                    "m2",
                    "Re: Book club: next date",
                    "Thursday works for me, I can bring the cake.",
                    "2026-12-18T17:30:00+00:00",
                ),
                mail(
                    "m3",
                    "Photos from the hike",
                    "Here are mine, the one at the dam is the best.",
                    "2026-12-02T19:12:00+00:00",
                ),
            ),
            listOf(
                PersonAllMail("lena.hofmann@example.com", 30),
                PersonAllMail("lena@studio-kaltwasser.example.org", 17),
            ),
        )

    val tomMail =
        PersonMail(
            listOf(
                mail(
                    "t1",
                    "Invoice 2026-1104 for your server",
                    "Hello Sam, your invoice for November is ready.",
                    "2026-11-02T09:00:00+00:00",
                ),
                mail(
                    "t2",
                    "Re: Migration window",
                    "Sunday night is fine, I will be online from ten.",
                    "2026-10-14T21:00:00+00:00",
                ),
            ),
            listOf(PersonAllMail("tom.webster@example.co.uk", 6)),
        )
}

/** Contact photos read from [ContactsTestData.photoBytes], whatever photo a contact names. */
internal fun contactPhotos(): AvatarPhotoLoader<ImageBitmap> =
    AvatarPhotoLoader(CoroutineScope(Dispatchers.Default), { ContactsTestData.photoBytes }, ::decodeAvatar, { 1 })

/**
 * A screen as a picture shows it: the app's theme as a phone draws it (the system's palette, light or dark), at the
 * largest text the phone offers, at another text size ([scale]) or at the normal one.
 */
@Composable
internal fun ContactsLook(
    dark: Boolean = false,
    large: Boolean = false,
    photos: AvatarPhotoLoader<ImageBitmap>? = null,
    scale: Float? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val fontScale = scale ?: if (large) LARGEST_FONT_SCALE else null
    CompositionLocalProvider(
        LocalAvatarPhotos provides photos,
        LocalDensity provides if (fontScale != null) Density(density.density, fontScale = fontScale) else density,
    ) {
        MailVerdictTheme(darkTheme = dark, content = content)
    }
}

/** The largest text size Android's settings offer. */
private const val LARGEST_FONT_SCALE = 2f
