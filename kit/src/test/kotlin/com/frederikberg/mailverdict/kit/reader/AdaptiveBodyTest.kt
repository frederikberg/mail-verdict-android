package com.frederikberg.mailverdict.kit.reader

import com.frederikberg.mailverdict.contract.BodyAppearance
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which form of a body the reader asks for, and how each form is put on a page. */
class AdaptiveBodyTest {
    /** The server's adaptive fixture bodies, as vendored with the contract. */
    private val fixtures: Map<String, String> =
        (
            Json.parseToJsonElement(
                checkNotNull(javaClass.getResourceAsStream("/fixtures/appearance-fixtures.json"))
                    .use { it.readBytes().decodeToString() },
            ) as JsonArray
        ).associate {
            it.jsonObject
                .getValue("name")
                .jsonPrimitive.content to
                it.jsonObject
                    .getValue("body_html")
                    .jsonPrimitive.content
        }

    private val styleBlock = Regex("<style>(.*?)</style>", RegexOption.DOT_MATCHES_ALL)

    @Test
    fun aWebViewThatDrawsLightDarkAsksForAdaptiveBodies() {
        assertEquals(BodyAppearance.Adaptive, ReaderAppearance.requested("123.0.6312.40"))
        assertEquals(BodyAppearance.Adaptive, ReaderAppearance.requested("131.0.6778.39"))
        assertEquals(BodyAppearance.Plain, ReaderAppearance.requested("122.0.6261.119"))
        assertEquals(BodyAppearance.Plain, ReaderAppearance.requested(null))
        assertEquals(BodyAppearance.Plain, ReaderAppearance.requested("unknown"))
    }

    @Test
    fun anAdaptiveBodyIsDrawnInTheSchemeAskedFor() {
        val body = ReaderBody.Html("<p>hi</p>", BodyAppearance.Adaptive)
        val dark = ReaderDocument.page(body, MailScheme.Dark)
        assertTrue(dark.html.contains("--mv-flow: dark;"))
        assertEquals("#09090b", dark.background)
        val light = ReaderDocument.page(body, MailScheme.Light)
        assertTrue(light.html.contains("--mv-flow: light;"))
        assertEquals("#ffffff", light.background)
        assertFalse(dark.html.contains("<script", ignoreCase = true))
    }

    @Test
    fun aBodyAsWrittenIsOnWhiteWhateverTheScheme() {
        for (appearance in listOf(BodyAppearance.Plain, null, BodyAppearance("future"))) {
            val page = ReaderDocument.page(ReaderBody.Html("<p>hi</p>", appearance), MailScheme.Dark)
            assertEquals("#ffffff", page.background)
            assertFalse(page.html, page.html.contains("light-dark("))
            assertFalse(page.html, page.html.contains("--mv-flow"))
        }
    }

    @Test
    fun everyFixtureKeepsTheServersStylesheetsThroughThePageBuilding() {
        assertTrue("no fixtures vendored", fixtures.size >= 18)
        for ((name, html) in fixtures) {
            val page = ReaderDocument.page(ReaderBody.Html(html, BodyAppearance.Adaptive), MailScheme.Dark)
            val served = styleBlock.findAll(html).map { it.groupValues[1] }.toList()
            val drawn = styleBlock.findAll(page.html).map { it.groupValues[1] }.toList()
            assertTrue("$name has no server stylesheet", served.isNotEmpty())
            served.forEach { assertTrue("$name lost a stylesheet: $it", it in drawn) }
            assertFalse(name, page.html.contains("prefers-color-scheme"))
        }
    }

    @Test
    fun aMessageReadAgainWithItsImagesKeepsTheFormOfTheRest() =
        runBlocking {
            val fixtures = FixtureInterceptor(Fixtures.routes)
            val api =
                ApiClient(
                    RequestFactory("http://fixture.invalid", "Test phone") { AuthMode.None },
                    OkHttpClient.Builder().addInterceptor(fixtures).build(),
                )
            val id = "00000000-0000-4000-8000-000000008001"
            val adaptive = ApiReaderBackend(api, BodyAppearance.Adaptive)
            assertEquals(
                BodyAppearance.Adaptive,
                adaptive
                    .thread(id)
                    .messages
                    .single()
                    .bodyAppearance,
            )
            assertEquals(BodyAppearance.Adaptive, adaptive.messageWithImages(id).bodyAppearance)
            val plain = ApiReaderBackend(api, BodyAppearance.Plain)
            assertEquals(
                BodyAppearance.Plain,
                plain
                    .thread(id)
                    .messages
                    .single()
                    .bodyAppearance,
            )
            val message = ReaderMessages.make(adaptive.thread(id).messages.single())
            assertTrue((message.body as ReaderBody.Html).isAdaptive)
        }
}
