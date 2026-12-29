package com.frederikberg.mailverdict.assistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.ChatList
import com.frederikberg.mailverdict.contract.ContractJson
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
        noticePending: Boolean = false,
        state: AssistantChatsState =
            AssistantChatsState(
                assistant = assistant.copy(providerNoticePending = noticePending),
                chats = chats,
                hasLoaded = true,
            ),
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AssistantChatsScreen(
                    state = state,
                    callbacks =
                        AssistantChatsCallbacks(
                            onBack = {},
                            onRetry = {},
                            onOpen = { events += "open:${it.id}" },
                            onNewChat = { events += "new" },
                            onAddAccount = { events += "setup" },
                            onDescribeRule = { events += "rule" },
                            onOpenSettings = { events += "settings" },
                            onAcknowledgeNotice = { events += "ack" },
                            onLoadMore = {},
                        ),
                )
            }
        }
    }

    @Test
    fun aWaitingChatIsMarkedAndOpens() {
        show(noticePending = true)
        compose.onNodeWithText("● Waiting for you").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_chats.png")

        compose.onNodeWithTag(AssistantChatsTags.chat(AssistantFixtures.CHAT)).performClick()
        compose.onNodeWithTag(AssistantChatsTags.NOTICE_OK).performClick()
        compose.onNodeWithTag(AssistantChatsTags.NEW).performClick()
        assertEquals(listOf("open:${AssistantFixtures.CHAT}", "ack", "new"), events)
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
