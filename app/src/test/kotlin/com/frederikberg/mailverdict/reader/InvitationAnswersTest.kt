package com.frederikberg.mailverdict.reader

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import com.frederikberg.mailverdict.kit.calendar.CardButton
import com.frederikberg.mailverdict.kit.calendar.InvitationCard
import com.frederikberg.mailverdict.kit.calendar.InvitationCard.Section
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.ceil

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w340dp-h700dp-xxhdpi")
class InvitationAnswersTest {
    @get:Rule
    val compose = createComposeRule()

    private val card =
        InvitationCard(
            title = "Team offsite",
            time = "Fri, Dec 18 · 09:00–10:30",
            location = null,
            organizer = null,
            attendees = null,
            cancelled = false,
            barColor = "#22c55e",
            sections =
                listOf(
                    Section.Answers(
                        buttons = Reply.entries.map { it to CardButton(it.label, enabled = true, busy = false) },
                        notes = emptyList(),
                        sending = null,
                        dead = null,
                        comment = null,
                        noteLabel = "Add a note",
                        noteEnabled = true,
                    ),
                ),
        )

    /** Every answer label is laid out whole on one line at the narrow width of a small phone. */
    @Test
    fun theThreeAnswerLabelsAreNotClippedAtANarrowWidth() {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                InvitationCardView(card, InvitationCallbacks(), Modifier.fillMaxWidth())
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/invitation-answers-narrow.png")
        for (reply in Reply.entries) {
            val results = mutableListOf<TextLayoutResult>()
            val label = compose.onNodeWithText(reply.label, useUnmergedTree = true).fetchSemanticsNode()
            label.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.single()
            assertEquals("${reply.label} wraps", 1, layout.lineCount)
            assertTrue(
                "${reply.label} needs ${layout.multiParagraph.maxIntrinsicWidth} px of ${layout.size.width}",
                ceil(layout.multiParagraph.maxIntrinsicWidth) <= layout.size.width,
            )
        }
    }
}
