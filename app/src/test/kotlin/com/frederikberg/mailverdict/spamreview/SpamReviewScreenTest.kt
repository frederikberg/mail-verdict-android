package com.frederikberg.mailverdict.spamreview

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.SpamReviewItem
import com.frederikberg.mailverdict.kit.spamreview.SpamReviewState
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
class SpamReviewScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun item(
        id: String,
        from: String,
        subject: String?,
        reasoning: String,
        isJunk: Boolean = false,
        envelopeSender: String? = null,
        account: String = "a1",
    ): SpamReviewItem =
        ContractJson.decodeFromString(
            SpamReviewItem.serializer(),
            """{"message_id":"$id","account_id":"$account","folder_id":"f1","is_junk":$isJunk,
            |"subject":${subject?.let { "\"$it\"" }},"from_addr":"$from",
            |"envelope_sender":${envelopeSender?.let { "\"$it\"" }},"received_at":"2026-11-19T07:40:00+00:00",
            |"verdict_id":"v-$id","model_used":"example-model","reasoning":"$reasoning",
            |"verdict_created_at":"2026-11-19T07:41:00+00:00"}
            """.trimMargin(),
        )

    private val state =
        SpamReviewState(
            items =
                listOf(
                    item(
                        "m1",
                        "Prize Desk <win@lucky-draw.example>",
                        "You have been selected",
                        "Unsolicited prize offer asking for personal details.",
                        envelopeSender = "bounce@mailer.example",
                    ),
                    item(
                        "m2",
                        "Ana Ortiz <ana@partner.example>",
                        "Re: invoice 4411",
                        "The link target does not match the sender's domain.",
                        isJunk = true,
                        account = "a2",
                    ),
                    item("m3", "deals@shop.example", null, "Bulk promotion from a sender never written to."),
                ),
            hasLoaded = true,
            hasMore = true,
        )

    private fun show(
        state: SpamReviewState = this.state,
        deciding: Set<String> = emptySet(),
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                SpamReviewScreen(
                    state = state,
                    accountNames = mapOf("a1" to "Private", "a2" to "Work"),
                    deciding = deciding,
                    snackbar = SnackbarHostState(),
                    callbacks =
                        SpamReviewCallbacks(
                            onBack = { events += "back" },
                            onRetry = { events += "retry" },
                            onOpen = { events += "open:${it.messageId}" },
                            onDecide = { item, isSpam -> events += "decide:${item.messageId}:$isSpam" },
                            onDecideAll = { events += "all:$it" },
                            onLoadMore = {},
                        ),
                )
            }
        }
    }

    @Test
    fun eachRowSaysWhyItWasFlaggedAndRulesItsOwnMessage() {
        show()

        compose.onNodeWithText("3+ to review").assertIsDisplayed()
        compose.onNodeWithText("Envelope sender: bounce@mailer.example").assertIsDisplayed()
        compose.onNodeWithText("Junk").assertIsDisplayed()
        compose.onNodeWithText("Work").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/spamreview.png")

        compose.onNodeWithTag(SpamReviewTags.notSpam("m2")).performClick()
        compose.onNodeWithTag(SpamReviewTags.spam("m1")).performClick()
        compose.onNodeWithTag(SpamReviewTags.row("m3")).performClick()

        assertEquals(listOf("decide:m2:false", "decide:m1:true", "open:m3"), events)
    }

    @Test
    fun aRowBeingRuledCannotBeRuledAgain() {
        show(deciding = setOf("m1"))

        compose.onNodeWithTag(SpamReviewTags.spam("m1")).assertIsNotEnabled()
        compose.onNodeWithTag(SpamReviewTags.notSpam("m1")).assertIsNotEnabled()
    }

    @Test
    fun rulingEveryRowAsksFirstWithTheCount() {
        show()

        compose.onNodeWithTag(SpamReviewTags.MENU).performClick()
        compose.onNodeWithTag(SpamReviewTags.ALL_SPAM).performClick()
        compose.onNodeWithText("Mark 3 messages as spam?").assertIsDisplayed()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithTag(SpamReviewTags.CONFIRM).performClick()

        assertEquals(listOf("all:true"), events)
    }
}
