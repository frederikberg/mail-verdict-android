package com.frederikberg.mailverdict.kit.fixtures

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The server's adaptive fixture bodies (`docs/api-contract/appearance-fixtures.json`, vendored with the
 * contract and packaged as a resource) as mail in the work account's Projects folder, one per fixture,
 * so each can be opened on a real web view in both schemes. Asked for as written, a message answers with a
 * short note on white instead: the server's raw fixtures are not vendored.
 */
object AppearanceFixtures {
    const val PROJECTS = "00000000-0000-4000-8000-0000000002f3"

    private fun id(n: Int) = "00000000-0000-4000-8000-0000000080" + n.toString().padStart(2, '0')

    private fun thread(n: Int) = "00000000-0000-4000-8000-0000000081" + n.toString().padStart(2, '0')

    private class Fixture(
        val n: Int,
        val name: String,
        val about: String,
        val bodyHtml: String,
    )

    private val fixtures: List<Fixture> =
        run {
            val text =
                checkNotNull(AppearanceFixtures::class.java.getResourceAsStream("/fixtures/appearance-fixtures.json")) {
                    "appearance-fixtures.json is not packaged"
                }.use { it.readBytes().decodeToString() }
            (Json.parseToJsonElement(text) as JsonArray).mapIndexed { index, element ->
                val fixture = element.jsonObject
                Fixture(
                    n = index + 1,
                    name = fixture.getValue("name").jsonPrimitive.content,
                    about = fixture.getValue("about").jsonPrimitive.content,
                    bodyHtml = fixture.getValue("body_html").jsonPrimitive.content,
                )
            }
        }

    /** Received a minute apart, newest first, so the list keeps the fixture file's order. */
    private fun receivedAt(n: Int) = "2026-11-10T12:${(60 - n).toString().padStart(2, '0')}:00+00:00"

    private fun summary(fixture: Fixture): JsonObject =
        buildJsonObject {
            put("id", id(fixture.n))
            put("account_id", Fixtures.WORK_ACCOUNT)
            put("folder_id", PROJECTS)
            put("thread_id", thread(fixture.n))
            put("subject", fixture.name)
            put("from_addr", "Colour Fixtures <fixtures@example.com>")
            put("to_addrs", buildJsonArray { add(JsonPrimitive("alex@example.com")) })
            put("received_at", receivedAt(fixture.n))
            put("is_seen", true)
            put("is_flagged", false)
            put("is_answered", false)
            put("is_draft", false)
            put("snippet", fixture.about)
            put("mirrored_at", receivedAt(fixture.n))
            put("has_attachments", false)
        }

    private fun detail(
        fixture: Fixture,
        adaptive: Boolean,
    ): JsonObject =
        buildJsonObject {
            put("id", id(fixture.n))
            put("account_id", Fixtures.WORK_ACCOUNT)
            put("folder_id", PROJECTS)
            put("thread_id", thread(fixture.n))
            put("message_id", "<appearance-${fixture.n}@example.com>")
            put("subject", fixture.name)
            put("from_addr", "Colour Fixtures <fixtures@example.com>")
            put("to_addrs", buildJsonArray { add(JsonPrimitive("Alex Example <alex@example.com>")) })
            put("received_at", receivedAt(fixture.n))
            put("created_at", receivedAt(fixture.n))
            put("is_seen", true)
            put("snippet", fixture.about)
            put("body_html", if (adaptive) fixture.bodyHtml else "<p>${fixture.about}</p>")
            put("body_appearance", if (adaptive) "adaptive" else "plain")
            put("has_blocked_images", false)
        }

    val routes: Map<String, String> =
        buildMap {
            put(
                "GET /api/accounts/${Fixtures.WORK_ACCOUNT}/messages?folder_id=$PROJECTS",
                buildJsonObject {
                    put("messages", JsonArray(fixtures.map(::summary)))
                    put("has_more", false)
                    put("as_of", "2026-11-14T09:00:00+00:00")
                }.toString(),
            )
            for (fixture in fixtures) {
                val path = "/api/messages/${id(fixture.n)}"

                fun threadBody(adaptive: Boolean) =
                    buildJsonObject {
                        put("messages", JsonArray(listOf(detail(fixture, adaptive))))
                    }.toString()
                put("GET $path/thread?appearance=adaptive", threadBody(adaptive = true))
                put("GET $path/thread", threadBody(adaptive = false))
                put("GET $path?appearance=adaptive", detail(fixture, adaptive = true).toString())
                put("GET $path", detail(fixture, adaptive = false).toString())
                // A notification's target is located first; fixture mode opens one of these the same way.
                put(
                    "GET $path/location",
                    buildJsonObject {
                        put("id", id(fixture.n))
                        put("account_id", Fixtures.WORK_ACCOUNT)
                        put("folder_id", PROJECTS)
                        put("thread_id", thread(fixture.n))
                    }.toString(),
                )
            }
        }
}
