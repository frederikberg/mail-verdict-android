package com.frederikberg.mailverdict.kit.fixtures

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Base64

/**
 * Canned address books, contacts and groups, invented people throughout. The three birthdays are counted
 * from [routes]'s `today`, so the "today" and "this week" marks of a list have something to mark.
 *
 * `GET /contacts` answers the whole book in one page, narrowed only by the `addressbook_id` and `group`
 * parameters; `q` and `cursor` are not looked at. `GET /contacts/changes` answers that nothing changed.
 * Names are structured except Ivan Petrov's, which is stored the old way, as one string in the family
 * name. The rows a list has to draw well are there too: a contact with a photo (an invented picture,
 * served as its bytes), one with a name of about sixty characters, and one with no name, company or mail
 * address, only a phone number.
 */
object ContactFixtures {
    val BOOK = EventFixtures.id('a', 1)
    val SHARED_BOOK = EventFixtures.id('a', 2)

    val LENA = contactId(1)
    val ADA = contactId(2)
    val BEN = contactId(3)
    val NO_NAME = contactId(12)
    val SHARED = contactId(13)
    val WITH_PHOTO = contactId(14)
    val LONG_NAME = contactId(15)
    val PHONE_ONLY = contactId(16)

    private const val SYNC_TOKEN = "fixture-token"

    /** An address that mailed the person but is in no address book. */
    const val STRANGER = "stranger@example.net"

    private fun contactId(n: Int) = EventFixtures.id('b', n)

    class Book(
        val id: String,
        val name: String,
        val readOnly: Boolean,
        val count: Int,
    )

    val books =
        listOf(
            Book(BOOK, "Contacts", readOnly = false, count = 15),
            Book(SHARED_BOOK, "Shared with the team", readOnly = true, count = 1),
        )

    private class Person(
        val n: Int,
        val name: String,
        val emails: List<Pair<String, String>>,
        val organization: String? = null,
        val title: String? = null,
        val phones: List<Pair<String, String>> = emptyList(),
        /** Street, postal code, city, region, country. */
        val address: List<String>? = null,
        val birthday: String? = null,
        val notes: String? = null,
        val groups: List<String> = emptyList(),
        val photo: Boolean = false,
        val book: Book = books.first(),
        val urls: List<String> = emptyList(),
        val oneStringName: Boolean = false,
    ) {
        val id: String get() = contactId(n)

        private val nameJson: String get() =
            when {
                name.isEmpty() -> "null"
                oneStringName -> """{"given":"","family":"$name","additional":"","prefix":"","suffix":""}"""
                else ->
                    """{"given":"${name.substringBeforeLast(' ')}","family":"${name.substringAfterLast(' ')}",""" +
                        """"additional":"","prefix":"","suffix":""}"""
            }

        private val addressJson: String get() =
            address
                ?.let { (street, code, city, region, country) ->
                    val text = listOf(street, city, region, code, country).filter { it.isNotEmpty() }.joinToString(", ")
                    """{"text":"$text","label":"home","street":"$street","postal_code":"$code","city":"$city",""" +
                        """"region":"$region","country":"$country"}"""
                }.orEmpty()

        val json: String get() =
            """
            {"id":"$id","addressbook_id":"${book.id}","addressbook_name":"${book.name}","read_only":${book.readOnly},
             "summary":"$name","name":$nameJson,"emails":[${emails.joinToString(
                ",",
            ) { """{"email":"${it.first}","type":"${it.second}"}""" }}],
             "organization":${text(organization)},"title":${text(title)},
             "phones":[${phones.joinToString(",") { """{"number":"${it.first}","type":"${it.second}"}""" }}],
             "addresses":[$addressJson],
             "birthday":${text(birthday)},"urls":[${urls.joinToString(",") { "\"$it\"" }}],"notes":${text(notes)},
             "categories":[${groups.joinToString(",") { "\"$it\"" }}],
             "photo":${if (photo) """{"kind":"embedded","url":"/api/contacts/$id/photo","version":"1a2b-3c4d"}""" else "null"}}
            """.trimIndent()

        private fun text(value: String?) = value?.let { "\"$it\"" } ?: "null"
    }

    private fun people(today: LocalDate): List<Person> {
        val dayFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd")
        val yearless = DateTimeFormatter.ofPattern("--MM-dd")
        return listOf(
            Person(
                1,
                "Lena Hofmann",
                listOf("lena@example.com" to "home", "lena.hofmann@work.example" to "work"),
                organization = "Studio Kaltwasser",
                title = "Product designer",
                phones = listOf("+49 171 555 0101" to "cell", "+49 241 555 0100" to "work"),
                urls = listOf("https://lena-hofmann.example.com"),
                address = listOf("Lindenstraße 4", "52062", "Aachen", "", "Germany"),
                birthday = dayFormat.format(today.plusDays(100).minusYears(34)),
                groups = listOf("Family", "Climbing"),
                notes = "Climbs on Saturdays.",
            ),
            Person(
                2,
                "Ada Lovelace",
                listOf("ada@example.com" to "work"),
                organization = "Analytical Engines Ltd",
                title = "Engineer",
                phones = listOf("+44 20 5550 0102" to "work"),
                groups = listOf("Work"),
                birthday = yearless.format(today.plusDays(5)),
                urls = listOf("https://example.com/ada"),
            ),
            Person(
                3,
                "Ben Fischer",
                listOf("ben@example.com" to "home"),
                phones = listOf("+49 170 555 0103" to "cell"),
                groups = listOf("Work", "Climbing"),
                birthday = yearless.format(today.plusDays(40)),
            ),
            Person(4, "Clara Neumann", listOf("clara@example.com" to "home"), groups = listOf("Family")),
            Person(5, "Dmitri Volkov", listOf("dmitri@example.org" to "work"), organization = "Volkov & Sons"),
            Person(6, "Élodie Martin", listOf("elodie@example.fr" to "home"), groups = listOf("Neighbours")),
            Person(
                7,
                "Felix Brandt",
                listOf("felix@example.com" to "home"),
                phones = listOf("+49 241 555 0107" to "home"),
                groups = listOf("Family", "Neighbours"),
            ),
            Person(
                8,
                "Grace Hopper",
                listOf("grace@example.com" to "work"),
                organization = "Navy",
                groups = listOf("Work"),
            ),
            Person(9, "Hannah Weiss", listOf("hannah@example.com" to "home"), groups = listOf("Work")),
            Person(10, "Ivan Petrov", listOf("ivan@example.org" to "home"), oneStringName = true),
            Person(
                11,
                "Julia Roth",
                listOf("julia@example.com" to "home"),
                birthday = yearless.format(today),
                phones = listOf("+49 241 555 0111" to "cell"),
                groups = listOf("Neighbours"),
            ),
            Person(12, "", listOf("hello@shop.example" to "work")),
            Person(
                13,
                "Priya Nair",
                listOf("priya@team.example" to "work"),
                organization = "Platform team",
                book = books.last(),
            ),
            Person(
                14,
                "Sofia Lindqvist",
                listOf("sofia@lindqvist.example" to "work"),
                organization = "Lindqvist Arkitekter",
                phones = listOf("+46 8 555 0114" to "cell"),
                groups = listOf("Work"),
                photo = true,
            ),
            Person(
                15,
                "Maximiliane Charlotte Friederike von Hohenzollern-Sigmaringen",
                listOf("maximiliane.hohenzollern-sigmaringen@denkmalpflege-rheinland.example" to "work"),
                organization = "Stiftung für Denkmalpflege und Baukultur im Rheinland",
                title = "Leiterin der Abteilung Restaurierung",
            ),
            Person(16, "", emptyList(), phones = listOf("+49 241 555 0199" to "cell")),
        )
    }

    private fun group(
        id: String,
        name: String,
        kind: String,
        count: Int,
    ) = """{"id":"$id","name":"$name","kind":"$kind","count":$count}"""

    fun routes(today: LocalDate): Map<String, String> =
        buildMap {
            val everyone = people(today)
            val own = everyone.filter { it.book == books.first() }

            fun page(list: List<Person>) = """{"contacts":[${list.joinToString(
                ",",
            ) { it.json }}],"has_more":false,"next_cursor":null,"total":${list.size},"sync_token":"$SYNC_TOKEN"}"""
            put("POST /api/contacts/list", page(everyone))
            put("GET /api/contacts/changes", """{"changed":[],"removed":[],"sync_token":"$SYNC_TOKEN"}""")
            put(
                "GET /api/contacts/recent",
                """{"contacts":[${listOf(1, 3, 2, 7).joinToString(",") { n -> everyone.first { it.n == n }.json }}]}""",
            )
            for (book in books) {
                put(
                    "POST /api/contacts/list?addressbook_id=${book.id}",
                    page(
                        everyone.filter {
                            it.book ==
                                book
                        },
                    ),
                )
            }
            val groups =
                own
                    .flatMap { it.groups }
                    .groupingBy { it }
                    .eachCount()
                    .toSortedMap()
            for ((name, _) in groups) {
                put(
                    "POST /api/contacts/list?group=category:$name",
                    page(own.filter { name in it.groups }),
                )
            }
            put(
                "GET /api/contacts/groups",
                """{"groups":[${groups.entries.joinToString(
                    ",",
                ) { (name, count) -> group("category:$name", name, "category", count) }}],"partial":false}""",
            )
            put("GET /api/addressbooks", "[${books.joinToString(",") { addressbook(it) }}]")
            put("POST /api/addressbooks", addressbook(books.first()))
            put("POST /api/contacts", own.first().json)
            for (person in everyone) {
                put("GET /api/contacts/${person.id}", person.json)
                put("PATCH /api/contacts/${person.id}", person.json)
                put("DELETE /api/contacts/${person.id}", "{}")
                for ((email, _) in person.emails) put("POST /api/contacts/resolve?email=$email", person.json)
            }
            put("POST /api/contacts/resolve?email=$STRANGER", "null")
            everyone.filter { it.photo }.forEach { put("GET /api/contacts/${it.id}/photo", photo) }
            putAll(mailWithLena(today))
        }

    /**
     * A person's mail as the server's search answers it, one address at a time: Lena's private address finds
     * three conversations, her work address two, each with the server's own count for that address, and each
     * opens in the reader. Any other address searched from or to finds nothing (the search a person's page and
     * "All mail with" make), while a search typed into the search screen still answers with the inbox.
     */
    private fun mailWithLena(today: LocalDate): Map<String, String> {
        val private = "lena@example.com"
        val work = "lena.hofmann@work.example"
        val mails =
            listOf(
                LenaMail(
                    1,
                    private,
                    "Climbing on Saturday?",
                    "Hi Alex, the hall is open from 10 on Saturday. Call me on +49 171 555 0101 if you are late.",
                    0,
                ),
                LenaMail(2, private, "Re: Book club: next date", "Thursday works for me, I can bring the cake.", 4),
                LenaMail(3, private, "Photos from the hike", "Here are mine, the one at the dam is my favourite.", 20),
                LenaMail(4, work, "Moodboard for the shop", "The second direction is in the folder now.", 2),
                LenaMail(5, work, "Re: Logo sketches", "Round two attached, the green one is my pick.", 9),
            )

        fun answer(
            address: String,
            total: Int,
        ): String {
            val found = mails.filter { it.from == address }
            return """{"query":"$address","results":[${found.joinToString(",") { it.summary(today) }}],""" +
                """"total":$total,"has_more":${total > found.size}}"""
        }
        return buildMap {
            put("POST /api/search?q=$private", answer(private, 30))
            put("POST /api/search?q=$work", answer(work, 17))
            put("POST /api/search?fields=from", """{"query":"","results":[],"total":0,"has_more":false}""")
            for (mail in mails) {
                put("GET /api/messages/${mail.id}/thread", """{"messages":[${mail.detail(today)}]}""")
                put("GET /api/messages/${mail.id}", mail.detail(today))
                put(
                    "POST /api/messages/${mail.id}/action",
                    """{"message_id":"${mail.id}","action":"mark_read","success":true,"applied":true}""",
                )
            }
        }
    }

    private class LenaMail(
        n: Int,
        val from: String,
        val subject: String,
        val text: String,
        val daysAgo: Long,
    ) {
        val id = EventFixtures.id('l', n)
        private val thread = EventFixtures.id('l', n + 50)
        private val account = if (from.endsWith("work.example")) Fixtures.WORK_ACCOUNT else Fixtures.PRIVATE_ACCOUNT
        private val folder = if (account == Fixtures.WORK_ACCOUNT) WORK_INBOX else MailFixtures.INBOX

        private fun at(today: LocalDate) = today.minusDays(daysAgo).atTime(8, 7).toString() + ":00+00:00"

        private val snippet get() = if (". " in text) text.substringBefore(". ") + "." else text

        fun summary(today: LocalDate) =
            """{"id":"$id","account_id":"$account","folder_id":"$folder","thread_id":"$thread",""" +
                """"subject":"$subject","from_addr":"Lena Hofmann <$from>","to_addrs":["alex@example.com"],""" +
                """"received_at":"${at(
                    today,
                )}","is_seen":true,"is_flagged":false,"is_answered":false,"is_draft":false,""" +
                """"snippet":"$snippet","mirrored_at":"${at(today)}","has_attachments":false,"verdict_is_spam":null}"""

        fun detail(today: LocalDate) =
            """{"id":"$id","account_id":"$account","folder_id":"$folder","thread_id":"$thread",""" +
                """"message_id":"<lena-$id@example.com>","is_draft":false,"subject":"$subject",""" +
                """"from_addr":"Lena Hofmann <$from>","to_addrs":["Alex Example <alex@example.com>"],""" +
                """"received_at":"${at(today)}","created_at":"${at(today)}","is_seen":true,"is_flagged":false,""" +
                """"snippet":"$snippet","body_text":"$text","body_html":null,"has_blocked_images":false,"attachments":[]}"""
    }

    /** The work account's inbox, where Lena's mail from work arrives. */
    private const val WORK_INBOX = "00000000-0000-4000-8000-0000000002f1"

    /**
     * The person page's events as the server's search finds them, placed around [now] in [zone]: a lunch with
     * Lena tomorrow, the climbing hall on the coming Saturday, and an evening twelve days ago the page leaves
     * out, each of which also opens. Only Lena's address finds them; anyone else has no events with Alex.
     */
    fun eventsWithLena(
        now: Instant,
        zone: ZoneId,
    ): Map<String, String> {
        val today = now.atZone(zone).toLocalDate()
        val saturday = today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))

        fun at(
            day: LocalDate,
            hour: Int,
            minute: Int = 0,
        ) = day.atTime(hour, minute).atZone(zone)
        val events =
            listOf(
                PersonEvent(
                    LUNCH,
                    "Lunch with Lena",
                    EventFixtures.PERSONAL,
                    at(today.plusDays(1), 12, 30),
                    60,
                    "Pizzeria Roma",
                ),
                PersonEvent(
                    CLIMBING_WITH_LENA,
                    "Climbing with Lena",
                    EventFixtures.CLIMBING,
                    at(saturday, 10),
                    150,
                    "Kletterhalle Aachen",
                ),
                PersonEvent(
                    BOOK_CLUB,
                    "Book club",
                    EventFixtures.PERSONAL,
                    at(today.minusDays(12), 19),
                    120,
                    "Café Kittel",
                ),
            )
        val lena = """{"email":"lena@example.com","cn":"Lena Hofmann","partstat":"accepted","role":"req-participant"}"""
        return buildMap {
            val hits =
                events.joinToString(",") {
                    """{${it.common(
                        zone,
                    )},"recurrence_id":null,"rrule":null,"organizer":null,"partstat":"accepted",""" +
                        """"upcoming":${it.start.toInstant() > now},"calendar_hidden":false,""" +
                        """"match":{"field":"guest","text":"Lena Hofmann <lena@example.com>"}}"""
                }
            // Lena's events for her first address (the search names it first); anyone else has none with Alex.
            put(
                "POST /api/calendar/events/search?attendee=lena@example.com",
                """{"hits":[$hits],"next_cursor":null,"truncated":false}""",
            )
            put("POST /api/calendar/events/search", """{"hits":[],"next_cursor":null,"truncated":false}""")
            for (event in events) {
                put(
                    "GET /api/calendar/events/${event.id}",
                    """{${event.common(
                        zone,
                    )},"sequence":0,"organizer":{"email":"alex@example.com","cn":"Alex Example"},""" +
                        """"attendees":[$lena],"is_exception":false,"pending":false,"read_only":false,"transparency":"opaque"}""",
                )
            }
        }
    }

    private class PersonEvent(
        val id: String,
        val summary: String,
        val calendar: String,
        val start: ZonedDateTime,
        val minutes: Long,
        val place: String,
    ) {
        /** The fields a search hit and the event itself share. */
        fun common(zone: ZoneId): String {
            val time = DateTimeFormatter.ISO_OFFSET_DATE_TIME
            return """"object_id":"$id","calendar_id":"$calendar","uid":"$id@example.com","summary":"$summary",""" +
                """"dtstart":"${time.format(start)}","dtend":"${time.format(start.plusMinutes(minutes))}",""" +
                """"tz":"${zone.id}","all_day":false,"location":"$place","status":"confirmed","is_recurring":false"""
        }
    }

    /** The events only a search by Lena's address finds: the lunch, the climbing and the book club. */
    val eventsOnlyWithLena: List<String> get() = listOf(LUNCH, CLIMBING_WITH_LENA, BOOK_CLUB)

    private val LUNCH = EventFixtures.id('f', 1)
    private val CLIMBING_WITH_LENA = EventFixtures.id('f', 2)
    private val BOOK_CLUB = EventFixtures.id('f', 3)

    /** The invented picture every contact with a photo shows, as the photo route answers it. */
    private val photo: String by lazy {
        val bytes =
            checkNotNull(ContactFixtures::class.java.getResourceAsStream("/fixtures/contact-photo.png")) {
                "contact-photo.png is not packaged"
            }.use { it.readBytes() }
        "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)
    }

    private fun addressbook(book: Book) =
        """{"id":"${book.id}","dav_account_id":"${EventFixtures.SERVER}","dav_account_name":"Nextcloud",
        |"display_name":"${book.name}","read_only":${book.readOnly},"total_count":${book.count}}
        """.trimMargin()
}
