package com.frederikberg.mailverdict.assistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.ai.AiProviderTags
import com.frederikberg.mailverdict.ai.AiProvidersUi
import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiPurpose
import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.ChatList
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.ai.AiProvidersState
import com.frederikberg.mailverdict.kit.assistant.AssistantChatsState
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
class AssistantChatsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val assistant =
        ContractJson.decodeFromString(
            AssistantState.serializer(),
            AssistantFixtures.routes.getValue("GET /api/assistant"),
        )
    private val chats =
        ContractJson
            .decodeFromString(
                ChatList.serializer(),
                AssistantFixtures.routes.getValue("POST /api/assistant/chats/list"),
            ).chats

    private fun show(
        ai: AiProvidersState? = null,
        state: AssistantChatsState =
            AssistantChatsState(
                assistant = assistant,
                chats = chats,
                hasLoaded = true,
            ),
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AssistantChatsScreen(
                    state = state,
                    ai = ai?.let { AiProvidersUi(it) { asked, agreed -> events += "ai:${asked.size}:$agreed" } },
                    callbacks =
                        AssistantChatsCallbacks(
                            onBack = {},
                            onRetry = {},
                            onOpen = { events += "open:${it.id}" },
                            onNewChat = { events += "new" },
                            onAddAccount = { events += "setup" },
                            onDescribeRule = { events += "rule" },
                            onOpenSettings = { events += "settings" },
                            onLoadMore = {},
                        ),
                )
            }
        }
    }

    @Test
    fun aWaitingChatIsMarkedAndOpens() {
        show()
        compose.onNodeWithText("● Waiting for you").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chats.png")

        compose.onNodeWithTag(AssistantChatsTags.chat(AssistantFixtures.CHAT)).performClick()
        compose.onNodeWithTag(AssistantChatsTags.NEW).performClick()
        assertEquals(listOf("open:${AssistantFixtures.CHAT}", "new"), events)
    }

    private val provider = AiProvider("ai.example.org", "Example AI", listOf(AiPurpose.Assistant))

    @Test
    fun anUnansweredProviderIsAskedAboutWhereTheAnswerWouldBe() {
        show(ai = AiProvidersState(listOf(provider)))
        compose.onNodeWithText("May your mail be sent there", substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chats_ai_question.png")
        compose.onNodeWithTag(AiProviderTags.YES).performClick()
        compose.onNodeWithTag(AiProviderTags.NO).performClick()
        assertEquals(listOf("ai:1:true", "ai:1:false"), events)
    }

    @Test
    fun afterANoTheAssistantSaysItIsOffWithTheWayBack() {
        show(ai = AiProvidersState(listOf(provider.copy(agreed = false))))
        compose.onNodeWithText("your mail may not go to Example AI", substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chats_ai_off.png")
        compose.onNodeWithTag(AiProviderTags.ALLOW).performClick()
        assertEquals(listOf("ai:1:true"), events)
    }

    @Test
    fun anAssistantThatCannotAnswerSaysWhyAndOffersNoNewChat() {
        show(
            state =
                AssistantChatsState(
                    assistant = assistant.copy(available = false, unavailableReason = null),
                    hasLoaded = true,
                ),
        )
        compose.onNodeWithTag(AssistantChatsTags.UNAVAILABLE).assertIsDisplayed()
        compose.onNodeWithTag(AssistantChatsTags.NEW).assertDoesNotExist()
    }
}
