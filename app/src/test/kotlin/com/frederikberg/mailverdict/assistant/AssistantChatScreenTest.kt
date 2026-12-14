package com.frederikberg.mailverdict.assistant

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.frederikberg.mailverdict.contract.AssistantItem
import com.frederikberg.mailverdict.contract.ChatDetail
import com.frederikberg.mailverdict.contract.ChatSecret
import com.frederikberg.mailverdict.contract.ChatSecretState
import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ChipKind
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.ItemsPage
import com.frederikberg.mailverdict.contract.ReceiptItem
import com.frederikberg.mailverdict.kit.assistant.AssistantChatState
import com.frederikberg.mailverdict.kit.assistant.AssistantComposerFile
import com.frederikberg.mailverdict.kit.assistant.AssistantTranscript
import com.frederikberg.mailverdict.kit.assistant.ChipTarget
import com.frederikberg.mailverdict.kit.fixtures.AssistantFixtures
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class AssistantChatScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private val page = ContractJson.decodeFromString(ItemsPage.serializer(), AssistantFixtures.itemsPage)
    private val chat =
        ContractJson.decodeFromString(
            ChatDetail.serializer(),
            AssistantFixtures.routes.getValue("GET /api/assistant/chats/${AssistantFixtures.CHAT}"),
        )

    private fun id(n: Int) = "00000000-0000-4000-8000-00000000$n"

    private fun show(
        state: AssistantChatState =
            AssistantChatState(chat = chat, transcript = AssistantTranscript().merge(page.items), hasLoaded = true),
        text: String = "",
        details: Boolean = false,
        hint: String? = null,
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AssistantChatScreen(
                    state = state,
                    title = state.chat?.title ?: "New chat",
                    text = text,
                    askBeforeChanges = false,
                    snackbar = SnackbarHostState(),
                    chipActions =
                        ChipActions(
                            canOpen = { it !is ChipTarget.Order },
                            onOpen = { events += "open:${it::class.simpleName}" },
                        ),
                    hint = hint,
                    itemCallbacks =
                        ItemCallbacks(
                            onAnswer = { item, decision, rows, from ->
                                events +=
                                    "answer:${item.id}:$decision:$rows:$from"
                            },
                            onUndo = { item, rows -> events += "undo:$item:$rows" },
                            onSaveSecret = { name, value -> events += "secret:$name:$value" },
                            onDetails = if (details) ({ events += "details:$it" }) else null,
                            onOpenAttachment = { events += "open-file:${it.filename}" },
                        ),
                    callbacks =
                        AssistantChatCallbacks(
                            onBack = {},
                            onText = { events += "text:$it" },
                            onSend = { events += "send" },
                            onStop = { events += "stop" },
                            onLoadOlder = { events += "older" },
                            onAskBeforeChanges = { events += "ask:$it" },
                            onRename = {},
                            onCompact = {},
                            onDelete = {},
                            onKey = { _, _ -> },
                            onRemoveKey = { events += "remove-key:$it" },
                            onAttach = { events += "attach" },
                            onRemoveFile = { events += "remove-file:$it" },
                        ),
                )
            }
        }
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag(AssistantChatTags.LIST).performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun everyKindIsDrawnAndAnUnknownOneShowsItsFallbackLine() {
        show()
        page.items.forEach { scrollTo(AssistantItemTags.item(it.id)) }
        scrollTo(AssistantItemTags.item(id(1011)))
        compose.onNodeWithText("A card this app does not know yet, shown as its fallback line").assertIsDisplayed()

        scrollTo(AssistantItemTags.item(id(1001)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_top.png")
        scrollTo(AssistantItemTags.item(id(1005)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_confirmation.png")
        scrollTo(AssistantItemTags.item(id(1007)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_rule.png")
        scrollTo(AssistantItemTags.item(id(1012)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_end.png")
    }

    @Test
    fun aBatchSendsOnlyTheTickedRowsAndNoneTickedCannotBeApproved() {
        show()
        val item = id(1005)
        val approveSelected = AssistantItemTags.action(item, "approve_selected")
        scrollTo(approveSelected)
        compose.onNodeWithTag(AssistantItemTags.tick(id(1052))).performClick()
        compose.onNodeWithTag(approveSelected).performClick()
        assertEquals("answer:$item:approve_selected:[${id(1051)}, ${id(1053)}]:null", events.last())

        compose.onNodeWithTag(AssistantItemTags.tick(id(1051))).performClick()
        compose.onNodeWithTag(AssistantItemTags.tick(id(1053))).performClick()
        compose.onNodeWithTag(approveSelected).assertIsNotEnabled()
    }

    @Test
    fun aSendCarriesTheChosenSender() {
        show()
        val item = id(1006)
        scrollTo(AssistantItemTags.from(item))
        compose.onNodeWithTag(AssistantItemTags.from(item)).performClick()
        compose.onNodeWithText("alex@team.example.com").performClick()
        scrollTo(AssistantItemTags.action(item, "send"))
        compose.onNodeWithTag(AssistantItemTags.action(item, "send")).performClick()

        assertEquals("answer:$item:send:null:00000000-0000-4000-8000-0000000004a2", events.last())
    }

    @Test
    fun aSecretIsTypedIntoAMaskedFieldAndSavedUnderItsName() {
        show()
        val item = id(1008)
        scrollTo(AssistantItemTags.secretField(item))
        compose
            .onNodeWithTag(AssistantItemTags.secretField(item))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        compose.onNodeWithTag(AssistantItemTags.secretSave(item)).assertIsNotEnabled()
        compose.onNodeWithTag(AssistantItemTags.secretField(item)).performTextInput("abcd efgh")
        compose.onNodeWithTag(AssistantItemTags.secretSave(item)).performClick()

        assertEquals("secret:password:abcd efgh", events.last())
    }

    @Test
    fun undoTakesBackOneRowAndAFailedRowOffersNone() {
        show()
        scrollTo(AssistantItemTags.undo(id(1042)))
        compose.onNodeWithTag(AssistantItemTags.undo(id(1042))).performClick()
        assertEquals("undo:${id(1004)}:[${id(1042)}]", events.last())
        compose.onNodeWithTag(AssistantItemTags.undo(id(1043))).assertDoesNotExist()
    }

    @Test
    fun theRowsOfOneCallAreOneLineWhoseUndoTakesBackEveryOneOfThem() {
        show()
        val line = id(1044)
        scrollTo(AssistantItemTags.unfold(line))
        compose.onNodeWithText("Moved 2 mails to Newsletters").assertIsDisplayed()
        compose.onNodeWithText("Moved “Winter sale” to Newsletters").assertDoesNotExist()

        compose.onNodeWithTag(AssistantItemTags.undo(line)).performClick()
        assertEquals("undo:${id(1004)}:[${id(1044)}, ${id(1045)}]", events.last())
        compose.onNodeWithTag(AssistantItemTags.unfold(line)).performClick()
        compose.onNodeWithTag(AssistantChatTags.LIST).performScrollToNode(hasText("Moved “Winter sale” to Newsletters"))
        compose.onNodeWithText("Moved “Winter sale” to Newsletters").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_receipt.png")
    }

    @Test
    fun aFailedStepSaysWhyOnceTheActivityIsOpened() {
        show()
        scrollTo(AssistantItemTags.item(id(1002)))
        compose.onNodeWithText("Looked at 14 mails and your calendar").performClick()
        compose
            .onNodeWithText("Searching by meaning isn't available on this server right now; search by words instead.")
            .assertIsDisplayed()
    }

    @Test
    fun aFileOfAMessageOpensAndFilesPickedForTheNextOneCanBeTakenOff() {
        val file = AssistantComposerFile("scan.pdf", "application/pdf", byteArrayOf(1), id = "local-1")
        show(
            AssistantChatState(
                chat = chat,
                transcript = AssistantTranscript().merge(page.items),
                hasLoaded = true,
                files = listOf(file),
            ),
        )
        scrollTo(AssistantItemTags.item(id(1001)))
        compose.onNodeWithTag(AssistantItemTags.attachment(0)).performClick()
        assertEquals("open-file:hosting-invoice.pdf", events.last())

        compose.onNodeWithTag(AssistantChatTags.ATTACH).performClick()
        assertEquals("attach", events.last())
        compose.onNodeWithTag(AssistantChatTags.file(0)).performClick()
        assertEquals("remove-file:local-1", events.last())
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_files.png")
    }

    @Test
    fun aPasswordTheServerRefusedSaysSoAboveTheMessageField() {
        show()
        compose.onNodeWithTag(AssistantChatTags.refused("password")).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_refused.png")
    }

    @Test
    fun aSendReceiptsUndoIsOfferedOnlyUntilItsUndoUntil() {
        val receipt = page.items.filterIsInstance<ReceiptItem>().first { it.id == id(1004) }
        val rows =
            receipt.rows.map {
                when (it.id) {
                    id(1041) -> it.copy(undoUntil = "2000-01-01T00:00:00+00:00")
                    id(1042) -> it.copy(undoUntil = "2999-01-01T00:00:00+00:00")
                    else -> it
                }
            }
        val items = page.items.map { if (it.id == receipt.id) receipt.copy(rows = rows) else it }
        show(AssistantChatState(chat = chat, transcript = AssistantTranscript().merge(items), hasLoaded = true))

        scrollTo(AssistantItemTags.undo(id(1042)))
        compose.onNodeWithTag(AssistantItemTags.undo(id(1042))).assertIsDisplayed()
        compose.onNodeWithTag(AssistantItemTags.undo(id(1041))).assertDoesNotExist()
    }

    @Test
    fun aChatNotOpenedYetSaysWhatItsFirstMessageCarriesAlong() {
        show(AssistantChatState(hasLoaded = true), hint = "The assistant gets the mail you were reading.")

        compose.onNodeWithTag(AssistantChatTags.HINT).assertIsDisplayed()
    }

    @Test
    fun aChipOpensItsTargetAndOneTheAppCannotOpenIsNotPressable() {
        show()
        scrollTo(AssistantItemTags.item(id(1004)))
        compose
            .onNodeWithTag(
                AssistantChipTags.chip("event", AssistantFixtures.EVENT),
                useUnmergedTree = true,
            ).performClick()
        assertEquals("open:Event", events.last())
    }

    @Test
    fun aChipOfAnUnknownOrUnopenableKindIsALabelOnly() {
        val actions = ChipActions(canOpen = { it !is ChipTarget.Order }, onOpen = { events += "open" })
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    ChipView(Chip(ChipKind("bicycle"), "b1", "Blue bike"), actions)
                    ChipView(Chip(ChipKind.Order, "o1", "Rail ticket"), actions)
                    ChipView(Chip(ChipKind.Mail, "m1", "Gone", missing = true), actions)
                }
            }
        }
        listOf("bicycle" to "b1", "order" to "o1", "mail" to "m1").forEach { (kind, chipId) ->
            compose
                .onNodeWithTag(AssistantChipTags.chip(kind, chipId))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        }
        compose.onNodeWithText("Blue bike", substring = true).assertIsDisplayed()
    }

    @Test
    fun askBeforeChangesIsOneTapAndWaitingSaysAMessageDeclinesIt() {
        show()
        compose.onNodeWithTag(AssistantChatTags.ASK).performClick()
        assertEquals("ask:true", events.last())
        compose.onNodeWithTag(AssistantChatTags.DECLINES).assertIsDisplayed()
    }

    @Test
    fun aNewChatOffersExamplesAndSendsNothingEmpty() {
        show(AssistantChatState(hasLoaded = true))
        compose.onNodeWithTag(AssistantChatTags.SEND).assertIsNotEnabled()
        compose.onNodeWithTag(AssistantChatTags.example(0)).performClick()
        assertEquals("text:What still needs an answer from me?", events.last())
        compose.onNodeWithTag(AssistantChatTags.KEY).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_new_chat.png")
    }

    @Test
    fun technicalDetailsAreOfferedOnlyWhenSwitchedOn() {
        show(details = true)
        scrollTo(AssistantItemTags.details(id(1002)))
        compose.onNodeWithTag(AssistantItemTags.details(id(1002))).performClick()
        assertEquals("details:${id(1002)}", events.last())
    }

    @Test
    fun aChipOfAGoneThingSaysSoInWordsAndNotOnlyByItsStrikeThrough() {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                ChipView(Chip(ChipKind.Mail, "m1", "Invoice March", missing = true), ChipActions.None)
            }
        }

        compose.onNodeWithText("no longer exists", substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chip_gone.png")
    }

    @Test
    fun theNoticeThatKeptATypedPasswordOffersToDropItAndAnswersWithItsAction() {
        val notice =
            ContractJson.decodeFromString(
                AssistantItem.serializer(),
                """{"id":"n1","chat_id":"c","seq":9,"version":9,"created_at":"2026-12-10T09:00:00+00:00",
                |"updated_at":"2026-12-10T09:00:00+00:00","fallback_text":"kept","kind":"notice",
                |"code":"secret_in_message","level":"info",
                |"text":"What you just sent looked like the password, so it was kept in the key field.",
                |"actions":[{"id":"not_password","label":"That was not the password","style":"secondary"}]}
                """.trimMargin(),
            )
        show(
            AssistantChatState(chat = chat, transcript = AssistantTranscript().merge(listOf(notice)), hasLoaded = true),
        )

        compose.onNodeWithTag(AssistantItemTags.action("n1", "not_password")).performClick()

        assertEquals("answer:n1:not_password:null:null", events.last())
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chat_not_password.png")
    }

    @Test
    fun aStoredSecretCanBeRemovedFromTheKeyListAndAUsedOneCannot() {
        val secrets =
            listOf(
                ChatSecret(
                    "token",
                    ChatSecretState.Set,
                    null,
                    "2026-12-10T09:00:00+00:00",
                    "2026-12-11T09:00:00+00:00",
                ),
                ChatSecret(
                    "password",
                    ChatSecretState.Used,
                    "Personal",
                    "2026-12-10T09:00:00+00:00",
                    "2026-12-11T09:00:00+00:00",
                ),
            )
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    SecretRows(secrets, onPick = { events += "pick:$it" }, onRemove = { events += "remove-key:$it" })
                }
            }
        }

        compose.onNodeWithTag(AssistantChatTags.removeSecret("password"), useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(AssistantChatTags.removeSecret("token"), useUnmergedTree = true).performClick()

        assertEquals("remove-key:token", events.last())
    }
}
