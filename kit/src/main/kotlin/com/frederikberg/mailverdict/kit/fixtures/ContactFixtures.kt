package com.frederikberg.mailverdict.kit.fixtures

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Canned address books, contacts and groups, invented people throughout. The three birthdays are counted
 * from [routes]'s `today`, so the "today" and "this week" marks of a list have something to mark.
 *
 * `GET /contacts` answers the whole book in one page, narrowed only by the `addressbook_id` and `group`
 * parameters; `q` and `cursor` are not looked at. A photo is described but its bytes are not served,
 * because the interceptor answers JSON only.
 */
object ContactFixtures {
    val BOOK = EventFixtures.id('a', 1)
    val SHARED_BOOK = EventFixtures.id('a', 2)

    val LENA = contactId(1)
    val ADA = contactId(2)
    val BEN = contactId(3)
    val NO_NAME = contactId(12)
    val SHARED = contactId(13)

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
            Book(BOOK, "Contacts", readOnly = false, count = 12),
            Book(SHARED_BOOK, "Shared with the team", readOnly = true, count = 1),
        )

    private class Person(
        val n: Int,
        val name: String,
        val emails: List<Pair<String, String>>,
        val organization: String? = null,
        val title: String? = null,
        val phones: List<Pair<String, String>> = emptyList(),
        val address: String? = null,
        val birthday: String? = null,
        val notes: String? = null,
        val groups: List<String> = emptyList(),
        val photo: Boolean = false,
        val book: Book = books.first(),
        val urls: List<String> = emptyList(),
    ) {
        val id: String get() = contactId(n)

        val json: String get() =
            """
            {"id":"$id","addressbook_id":"${book.id}","addressbook_name":"${book.name}","read_only":${book.readOnly},
             "summary":"$name","emails":[${emails.joinToString(
                ",",
            ) { """{"email":"${it.first}","type":"${it.second}"}""" }}],
             "organization":${text(organization)},"title":${text(title)},
             "phones":[${phones.joinToString(",") { """{"number":"${it.first}","type":"${it.second}"}""" }}],
             "addresses":[${address?.let { """{"text":"$it","label":"home"}""" }.orEmpty()}],
             "birthday":${text(birthday)},"urls":[${urls.joinToString(",") { "\"$it\"" }}],"notes":${text(notes)},
             "categories":[${groups.joinToString(",") { "\"$it\"" }}],
             "photo":${if (photo) """{"kind":"embedded","url":"/api/contacts/$id/photo"}""" else "null"}}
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
                address = "Lindenstraße 4, 52062 Aachen",
                birthday = dayFormat.format(today.plusDays(100).minusYears(34)),
                groups = listOf("Family", "Climbing"),
                photo = true,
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
            Person(10, "Ivan Petrov", listOf("ivan@example.org" to "home")),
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
            ) { it.json }}],"has_more":false,"next_cursor":null}"""
            put("GET /api/contacts", page(everyone))
            for (book in books) {
                put(
                    "GET /api/contacts?addressbook_id=${book.id}",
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
                    "GET /api/contacts?group=category:$name",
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
                for ((email, _) in person.emails) put("GET /api/contacts/resolve?email=$email", person.json)
            }
            put("GET /api/contacts/resolve?email=$STRANGER", "null")
        }

    private fun addressbook(book: Book) =
        """{"id":"${book.id}","dav_account_id":"${EventFixtures.SERVER}","dav_account_name":"Nextcloud",
        |"display_name":"${book.name}","read_only":${book.readOnly},"total_count":${book.count}}
        """.trimMargin()
}
