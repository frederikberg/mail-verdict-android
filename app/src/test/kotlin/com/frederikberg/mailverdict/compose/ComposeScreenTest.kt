package com.frederikberg.mailverdict.compose

import android.content.ClipData
import android.content.ClipDescription
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import com.frederikberg.mailverdict.contract.PendingSendResponse
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.compose.ApiComposerBackend
import com.frederikberg.mailverdict.kit.compose.ComposeAttachment
import com.frederikberg.mailverdict.kit.compose.ComposeDocument
import com.frederikberg.mailverdict.kit.compose.ComposeFormatItem
import com.frederikberg.mailverdict.kit.compose.ComposeIntent
import com.frederikberg.mailverdict.kit.compose.ComposeOrigin
import com.frederikberg.mailverdict.kit.compose.ComposeRecovery
import com.frederikberg.mailverdict.kit.compose.ComposerPhase
import com.frederikberg.mailverdict.kit.compose.ComposerStore
import com.frederikberg.mailverdict.kit.compose.FileComposeRecovery
import com.frederikberg.mailverdict.kit.compose.RecipientField
import com.frederikberg.mailverdict.kit.compose.RecipientSuggestions
import com.frederikberg.mailverdict.kit.compose.RecoveryContent
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage
import com.frederikberg.mailverdict.kit.contacts.Connections
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.fixtures.MailFixtures
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.time.ZoneOffset
import java.util.Base64

/** The composer against the canned server, which records what it is sent. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ComposeScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val server = FixtureInterceptor(Fixtures.routes)
    private val api =
        ApiClient(
            RequestFactory("https://fixture.invalid", "Test phone") { AuthMode.None },
            OkHttpClient.Builder().addInterceptor(server).build(),
        )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val closings = mutableListOf<ComposeClosing>()

    @After
    fun stop() = scope.cancel()

    private val pages = mutableListOf<ConnectionPage>()

    @get:Rule
    val folder = TemporaryFolder()

    private var network = true

    private fun open(
        kind: ComposeIntent.Kind,
        areasOn: Boolean = false,
        recovery: ComposeRecovery? = null,
    ): ComposerStore {
        val store =
            ComposerStore(
                ComposeIntent(kind),
                ApiComposerBackend(api),
                scope,
                recovery,
                zone = ZoneOffset.UTC,
                hasNetwork = { network },
            )
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                val screenScope = rememberCoroutineScope()
                ComposeStoreScreen(
                    store = store,
                    suggestions = RecipientSuggestions(ApiComposerBackend(api)::searchContacts, screenScope),
                    onAttach = {},
                    onClosed = { closings += it },
                    connections = Connections(areasOn),
                    onOpenPage = { pages += it },
                )
            }
        }
        compose.waitUntil(10_000) { store.state.value.phase == ComposerPhase.Editing }
        compose.waitForIdle()
        return store
    }

    private fun SemanticsNodeInteractionsProvider.waitFor(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(
        10_000,
    ) { onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }

    private fun body(): ComposeBodyText =
        compose.activity.window.decorView
            .findViewWithTag(ComposeTags.BODY)

    /** Typing at the caret: the edit reaches the field's filters and watchers as a keyboard's does. */
    private fun typeBody(text: String) {
        compose.runOnUiThread {
            val field = body()
            field.requestFocus()
            field.text.insert(field.selectionEnd, text)
        }
        compose.waitForIdle()
    }

    private fun bodyText(): String {
        var text = ""
        compose.runOnUiThread { text = body().text.toString() }
        return text
    }

    private fun outbox(): List<FixtureInterceptor.Recorded> = server.recorded.filter { it.key == "POST /api/outbox" }

    private fun json(recorded: FixtureInterceptor.Recorded): JsonObject =
        Json
            .parseToJsonElement(
                recorded.body.decodeToString(),
            ).jsonObject

    @Test
    fun aFilledNewMessageSendsTheRequestTheWebSends() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("ada@example.com,")
        compose.onNodeWithTag(ComposeTags.chip(RecipientField.To, "ada@example.com")).assertExists()
        compose.onNodeWithTag(ComposeTags.SUBJECT).performTextInput("Friday")
        typeBody("See you at ten.\n\nAlex")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-new.png")

        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }

        val body = json(outbox().single())
        assertEquals(JsonPrimitive(Fixtures.PRIVATE_ACCOUNT), body["account_id"])
        assertEquals(JsonPrimitive("send"), body["kind"])
        assertEquals(listOf("ada@example.com"), body["to"]!!.jsonArray.map { (it as JsonPrimitive).content })
        assertEquals(JsonPrimitive("Friday"), body["subject"])
        assertEquals(JsonPrimitive("See you at ten.\n\nAlex"), body["body_text"])
        assertEquals(JsonPrimitive("<p>See you at ten.</p><p><br></p><p>Alex</p>"), body["body_html"])
        assertEquals(JsonPrimitive("00000000-0000-4000-8000-0000000004a1"), body["identity_id"])
        assertTrue(body["idempotency_key"] is JsonPrimitive)
        assertEquals("Message queued for sending", closings.single().notice)
    }

    @Test
    fun aReplyOpensAddressedQuotedAndThreaded() {
        open(ComposeIntent.Kind.Reply(MESSAGE))
        compose.onNodeWithTag(ComposeTags.chip(RecipientField.To, "ada@example.com")).assertExists()
        compose.waitFor("Re: Quarterly planning")
        compose.waitFor("On Sat, 14 Nov 2026, 08:12, Ada Lovelace wrote:")
        compose.onNodeWithTag(ComposeTags.QUOTE_TOGGLE).performClick()
        compose.waitFor("I put the three options", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-reply.png")

        typeBody("Option two.")
        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        val body = json(outbox().single())
        assertEquals(JsonPrimitive("<fixture-1@example.com>"), body["in_reply_to"])
        assertTrue(body["body_html"].toString().contains("gmail_quote"))
        assertTrue(body["body_text"].toString().startsWith("\"Option two.\\n\\nOn Sat, 14 Nov 2026"))
    }

    @Test
    fun leavingWithUnsavedWorkSavesADraft() {
        open(ComposeIntent.Kind.Reply(MESSAGE))
        typeBody("Half a thought")
        compose.onNodeWithTag(ComposeTags.CLOSE).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }

        val body = json(outbox().single())
        assertEquals(JsonPrimitive("draft"), body["kind"])
        assertEquals(JsonPrimitive("<fixture-1@example.com>"), body["in_reply_to"])
        assertEquals("Draft saved", closings.single().notice)
    }

    @Test
    fun leavingWithoutAConnectionKeepsTheMailAndSaysWhere() {
        val recovery = FileComposeRecovery(folder.root)
        open(ComposeIntent.Kind.Reply(MESSAGE), recovery = recovery)
        typeBody("Written on a train")
        network = false
        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitFor("Your mail stays on this phone", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-not-sent.png")
        assertEquals("Written on a train", bodyText())

        compose.onNodeWithTag(ComposeTags.CLOSE).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        assertEquals("Kept on this phone, on Mailboxes", closings.single().notice)
        assertEquals("Reply to Ada Lovelace", recovery.all().single().title)
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun aReplyBegunEarlierIsOnScreenAgainWithTheCaretAfterIt() {
        val recovery = FileComposeRecovery(folder.root)
        recovery.write(
            "earlier",
            RecoveryContent(
                to = listOf("ada@example.com"),
                subject = "Re: Quarterly planning",
                document = ComposeDocument.fromText("Half a thought"),
                origin = ComposeOrigin(ComposeOrigin.Kind.Reply, MESSAGE),
                accountId = Fixtures.PRIVATE_ACCOUNT,
            ),
        )
        open(ComposeIntent.Kind.Reply(MESSAGE), recovery = recovery)
        compose.waitUntil(10_000) { bodyText() == "Half a thought" }
        compose.waitFor("This is your unsent reply to this mail", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-kept.png")
        typeBody(" and the rest")
        assertEquals("Half a thought and the rest", bodyText())
    }

    @Test
    fun aTapOnTheWordSubjectWritesInTheSubject() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithText("Subject").performClick()
        compose.onNodeWithTag(ComposeTags.SUBJECT).assertIsFocused()
        compose.onNodeWithText("To").performClick()
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).assertIsFocused()
    }

    @Test
    fun anUntouchedComposerClosesWithoutSaving() {
        open(ComposeIntent.Kind.Reply(MESSAGE))
        compose.onNodeWithTag(ComposeTags.CLOSE).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun aSavedDraftReopensWithItsFieldsAndReplacesItselfWhenSaved() {
        open(ComposeIntent.Kind.Draft(MailFixtures.DRAFT_ID))
        compose.onNodeWithTag(ComposeTags.chip(RecipientField.To, "Ada Lovelace <ada@example.com>")).assertExists()
        compose.waitFor("Draft")
        compose.waitUntil(10_000) { bodyText().startsWith("Option two works for me if we move the review.") }
        compose.waitFor("On Sat, 14 Nov 2026, 08:12, Ada Lovelace wrote:")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-draft.png")

        compose.onNodeWithTag(ComposeTags.MENU).performClick()
        compose.onNodeWithTag(ComposeTags.SAVE_DRAFT).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        val body = json(outbox().single())
        assertEquals(JsonPrimitive(MailFixtures.DRAFT_ID), body["replaces_message_id"])
        assertEquals(JsonPrimitive("draft"), body["kind"])
    }

    @Test
    fun anAttachedFileIsSentAndNamedInTheForm() {
        val store = open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        // The system picker is device-only; what it hands back arrives here.
        store.addAttachments(
            listOf(ComposeAttachment("floor-plan.pdf", "application/pdf", "%PDF-1.4 plan".toByteArray())),
        )
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("ada@example.com")
        compose.onNodeWithTag(ComposeTags.SUBJECT).performTextInput("Plan")
        compose.waitFor("floor-plan.pdf", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-attachment.png")

        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        val recorded = outbox().single()
        assertTrue(recorded.contentType!!.startsWith("multipart/form-data"))
        val form = recorded.body.decodeToString()
        assertTrue(form, "name=\"attachments\"; filename=\"floor-plan.pdf\"" in form)
        assertTrue(form, "\"to\":[\"ada@example.com\"]" in form)
    }

    @Test
    fun aSuggestionFromTheContactsBecomesARecipient() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performClick()
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("ad")
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag(ComposeTags.suggestion("ada@example.com"))).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(ComposeTags.suggestion("ada@example.com")).performClick()
        compose.onNodeWithTag(ComposeTags.chip(RecipientField.To, "ada@example.com")).assertExists()
        assertTrue(server.requests.contains("POST /api/contacts/search"))
    }

    @Test
    fun aRecentAddressIsOfferedAsNotInContactsWithItsLastMail() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performClick()
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("gr")
        compose.waitFor("Not in contacts · last mail", substring = true)
        assertTrue(server.requests.contains("POST /api/contacts/search"))
    }

    @Test
    fun aLongPressOnAChipOffersTheMenuAndMoveToCcMovesIt() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("ada@example.com,")
        val chip = ComposeTags.chip(RecipientField.To, "ada@example.com")

        compose.onNodeWithTag(chip).performTouchInput { longClick() }
        for (tag in listOf(
            ComposeTags.CHIP_COPY,
            ComposeTags.CHIP_CUT,
            ComposeTags.CHIP_EDIT,
            ComposeTags.CHIP_REMOVE,
        )) {
            compose.onNodeWithTag(tag).assertExists()
        }
        // With the calendar and contacts areas off a recipient leads nowhere new.
        compose.onNodeWithTag(ComposeTags.CHIP_SHOW_PERSON).assertDoesNotExist()
        compose.onNodeWithTag(ComposeTags.chipMove(RecipientField.Cc)).performClick()

        compose.waitUntil(10_000) {
            compose
                .onAllNodes(
                    hasTestTag(ComposeTags.chip(RecipientField.Cc, "ada@example.com")),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithTag(chip).assertDoesNotExist()
    }

    @Test
    fun withTheAreasOnARecipientsMenuShowsTheirPageFirst() {
        open(ComposeIntent.Kind.Reply(MESSAGE), areasOn = true)
        compose.onNodeWithTag(ComposeTags.chip(RecipientField.To, "ada@example.com")).performTouchInput { longClick() }
        compose.onNodeWithTag(ComposeTags.CHIP_SHOW_PERSON).performClick()
        assertEquals(listOf(ConnectionPage.Person(email = "ada@example.com")), pages)
    }

    @Test
    fun sendWithoutARecipientSaysWhatIsMissing() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("ada")
        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitFor("Not a valid email address: ada")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-invalid.png")
        assertTrue(outbox().isEmpty())
    }

    @Test
    fun formattingFromThePanelArrivesInTheSentHtml() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("ada@example.com,")
        typeBody("Agenda\nRoom")
        compose.onNodeWithTag(ComposeFormatTags.TOGGLE).performClick()
        compose.runOnUiThread { body().setSelection(0, 6) }
        compose.onNodeWithTag(ComposeFormatTags.item(ComposeFormatItem.Bold)).performClick()
        compose.runOnUiThread { body().setSelection(11) }
        compose.onNodeWithTag(ComposeFormatTags.item(ComposeFormatItem.BulletList)).performClick()
        compose.onNodeWithTag(ComposeFormatTags.item(ComposeFormatItem.BulletList)).assertIsSelected()
        typeBody("\nTime")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-format.png")

        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        val body = json(outbox().single())
        assertEquals(
            JsonPrimitive("<p><strong>Agenda</strong></p><ul><li><p>Room</p></li><li><p>Time</p></li></ul>"),
            body["body_html"],
        )
        assertEquals(JsonPrimitive("**Agenda**\n- Room\n- Time"), body["body_text"])
    }

    @Test
    fun aPastedImageShowsInTheBodyAndIsSentInlineUnderItsContentId() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.onNodeWithTag(ComposeTags.field(RecipientField.To)).performTextInput("ada@example.com,")
        typeBody("Look: ")
        val uri = Uri.parse("content://images.test/chart.png")
        shadowOf(compose.activity.contentResolver).registerInputStream(uri, ByteArrayInputStream(PNG))
        compose.runOnUiThread {
            val clip = ClipData(ClipDescription("chart", arrayOf("image/png")), ClipData.Item(uri))
            ViewCompat.performReceiveContent(
                body(),
                ContentInfoCompat.Builder(clip, ContentInfoCompat.SOURCE_CLIPBOARD).build(),
            )
        }
        compose.waitForIdle()
        var shown = 0
        compose.runOnUiThread { shown = body().text.getSpans(0, body().text.length, BodyImageSpan::class.java).size }
        assertEquals("the image is drawn in the body", 1, shown)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-inline-image.png")

        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        val form = outbox().single().body.decodeToString()
        val data =
            Json
                .parseToJsonElement(
                    form.substringAfter("name=\"data\"").substringAfter("\r\n\r\n").substringBefore("\r\n--"),
                ).jsonObject
        val contentId = (data["inline_attachment_content_ids"]!!.jsonArray.single() as JsonPrimitive).content
        val html = (data["body_html"] as JsonPrimitive).content
        assertTrue(html, "<img src=\"cid:$contentId\">" in html)
        assertTrue(form, "name=\"attachments\"; filename=\"pasted-image-1.png\"" in form)
    }

    @Test
    fun pastedHtmlKeepsItsFormatting() {
        open(ComposeIntent.Kind.New(Fixtures.PRIVATE_ACCOUNT))
        compose.runOnUiThread {
            val clip =
                ClipData.newHtmlText(
                    "copied",
                    "Plan: step one",
                    "<p>Plan: <em>step one</em></p><ol><li>Draft</li></ol>",
                )
            ViewCompat.performReceiveContent(
                body(),
                ContentInfoCompat.Builder(clip, ContentInfoCompat.SOURCE_CLIPBOARD).build(),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag(ComposeTags.MENU).performClick()
        compose.onNodeWithTag(ComposeTags.SAVE_DRAFT).performClick()
        compose.waitUntil(10_000) { closings.isNotEmpty() }
        assertEquals(
            JsonPrimitive("<p>Plan: <em>step one</em></p><ol><li><p>Draft</p></li></ol>"),
            json(outbox().single())["body_html"],
        )
    }

    @Test
    fun theUndoCapsuleCountsDownWithUndo() {
        val row = PendingSendResponse("p1", Fixtures.PRIVATE_ACCOUNT, "2026-11-14T09:00:10Z", "2026-11-14T09:00:00Z")
        var undone = false
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                Box(Modifier.padding(top = 24.dp)) {
                    UndoCapsule(row, seconds = 7, account = "Private", cancelling = false, onUndo = { undone = true })
                }
            }
        }
        compose.waitFor("Sending in 7s…")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-undo.png")
        compose.onNodeWithTag(UndoSendTags.undo("p1")).performClick()
        assertTrue(undone)
    }

    private companion object {
        const val MESSAGE = "00000000-0000-4000-8000-000000001001"

        /** A 1×1 PNG. */
        val PNG: ByteArray =
            Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
            )
    }

    /** A mail that may have arrived goes out only after the question is answered with yes. */
    @Test
    fun sendingAMailThatMayHaveArrivedAsksFirst() {
        val recovery = FileComposeRecovery(folder.root)
        val intent = ComposeIntent.Kind.Unsent
        recovery.write(
            "kept",
            RecoveryContent(
                to = listOf("ada@example.com"),
                subject = "Lunch",
                document = ComposeDocument.fromText("Shall we?"),
                outboxId = "o1",
                mayHaveArrived = true,
            ),
        )
        val store =
            ComposerStore(
                ComposeIntent(intent, "kept"),
                ApiComposerBackend(api),
                scope,
                recovery,
                zone = ZoneOffset.UTC,
            )
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                val screenScope = rememberCoroutineScope()
                ComposeStoreScreen(
                    store = store,
                    suggestions = RecipientSuggestions(ApiComposerBackend(api)::searchContacts, screenScope),
                    onAttach = {},
                    onClosed = { closings += it },
                )
            }
        }
        compose.waitUntil(10_000) { store.state.value.phase == ComposerPhase.Editing }
        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitFor("Send it again?")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-send-again.png")
        assertTrue(server.requests.none { it == "POST /api/outbox" })

        compose.onNodeWithTag(ComposeTags.SEND_AGAIN).performClick()
        compose.waitUntil(10_000) { server.requests.any { it == "POST /api/outbox" } }
    }

    @Test
    fun aSecondMessageIsSaidAndAskedAbout() {
        val recovery = FileComposeRecovery(folder.root)
        recovery.write(
            "kept",
            RecoveryContent(
                to = listOf("ada@example.com"),
                subject = "Lunch",
                document = ComposeDocument.fromText("At ten, not at nine."),
                earlierSent = true,
            ),
        )
        val store =
            ComposerStore(
                ComposeIntent(ComposeIntent.Kind.Unsent, "kept"),
                ApiComposerBackend(api),
                scope,
                recovery,
                zone = ZoneOffset.UTC,
            )
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                val screenScope = rememberCoroutineScope()
                ComposeStoreScreen(
                    store = store,
                    suggestions = RecipientSuggestions(ApiComposerBackend(api)::searchContacts, screenScope),
                    onAttach = {},
                    onClosed = { closings += it },
                )
            }
        }
        compose.waitUntil(10_000) { store.state.value.phase == ComposerPhase.Editing }
        compose.waitFor(ComposerStore.EARLIER_SENT)
        compose.onNodeWithTag(ComposeTags.SEND).performClick()
        compose.waitFor("Send a second message?")
        compose.waitFor("An earlier version of this message went out already. This one is sent as a second message.")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/compose-second-message.png")
        assertTrue(server.requests.none { it == "POST /api/outbox" })

        compose.onNodeWithText("Send second message").performClick()
        compose.waitUntil(10_000) { server.requests.any { it == "POST /api/outbox" } }
        compose.waitUntil(10_000) { closings.isNotEmpty() }
    }
}
