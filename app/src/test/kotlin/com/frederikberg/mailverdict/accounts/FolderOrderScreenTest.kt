package com.frederikberg.mailverdict.accounts

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.frederikberg.mailverdict.contract.FolderOrderItem
import com.frederikberg.mailverdict.kit.accounts.FolderOrderState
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
class FolderOrderScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun folder(
        id: String,
        name: String,
        role: String? = null,
        visible: Boolean = true,
        ai: Boolean = true,
        unread: Int = 0,
    ) = FolderOrderItem(id, name, specialUse = role, isVisible = visible, pipelineEnabled = ai, unreadCount = unread)

    private val folders =
        listOf(
            folder("f1", "INBOX", "inbox", unread = 12),
            folder("f2", "Sent", "sent"),
            folder("f3", "Receipts", ai = false),
            folder("f4", "Old", visible = false),
        )

    private fun show(state: FolderOrderState = FolderOrderState(folders = folders, hasLoaded = true)) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                FolderOrderScreen(
                    state,
                    SnackbarHostState(),
                    FolderOrderCallbacks(
                        onBack = { events += "back" },
                        onRetry = { events += "retry" },
                        onMove = { id, to -> events += "move:$id:$to" },
                        onVisible = { id, visible -> events += "visible:$id:$visible" },
                        onAi = { id, enabled -> events += "ai:$id:$enabled" },
                    ),
                )
            }
        }
    }

    private fun rowHeight(): Float {
        val node = compose.onNodeWithTag(FolderOrderTags.row("f1")).fetchSemanticsNode()
        return node.size.height.toFloat()
    }

    @Test
    fun everyFolderIsListedAndOnlyOnesTheAiReadsCarryItsSwitch() {
        show()

        compose.onNodeWithText("Inbox").assertIsDisplayed()
        compose.onNodeWithText("12 unread").assertIsDisplayed()
        compose.onNodeWithTag(FolderOrderTags.ai("f1")).assertIsDisplayed()
        compose.onNodeWithTag(FolderOrderTags.ai("f2")).assertDoesNotExist()
        compose.onNodeWithTag(FolderOrderTags.ai("f3")).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/folder-order.png")
    }

    @Test
    fun theSwitchAndTheAiChipAskForTheOppositeOfWhatTheyShow() {
        show()

        compose.onNodeWithTag(FolderOrderTags.visible("f1")).performClick()
        compose.onNodeWithTag(FolderOrderTags.visible("f4")).performClick()
        compose.onNodeWithTag(FolderOrderTags.ai("f1")).performClick()
        compose.onNodeWithTag(FolderOrderTags.ai("f3")).performClick()

        assertEquals(listOf("visible:f1:false", "visible:f4:true", "ai:f1:false", "ai:f3:true"), events)
    }

    @Test
    fun draggingTheGripPastTwoNeighboursMovesTheFolderTwoPlacesDownOnceWhenLetGo() {
        show()
        val step = rowHeight()

        compose.onNodeWithTag(FolderOrderTags.grip("f1")).performTouchInput {
            swipe(center, Offset(center.x, center.y + 2.4f * step), 400)
        }

        assertEquals(listOf("move:f1:2"), events)
    }

    @Test
    fun aShortDragThatNeverPassesANeighbourMovesNothing() {
        show()

        compose.onNodeWithTag(FolderOrderTags.grip("f2")).performTouchInput {
            swipe(center, Offset(center.x, center.y + 0.3f * rowHeight()), 400)
        }

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun aScreenReaderMovesAFolderUpOrDownWithoutADrag() {
        show()
        val grip = compose.onNodeWithTag(FolderOrderTags.grip("f2")).fetchSemanticsNode()
        val actions = grip.config[SemanticsActions.CustomActions]

        compose.runOnIdle { actions.first { it.label == "Move up" }.action() }
        compose.runOnIdle { actions.first { it.label == "Move down" }.action() }

        assertEquals(listOf("move:f2:0", "move:f2:2"), events)
    }

    @Test
    fun theFirstFolderCannotMoveUpAndTheLastCannotMoveDown() {
        show()

        fun action(
            id: String,
            label: String,
        ) = compose
            .onNodeWithTag(FolderOrderTags.grip(id))
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
            .first { it.label == label }
            .action

        compose.runOnIdle {
            assertEquals(false, action("f1", "Move up")())
            assertEquals(false, action("f4", "Move down")())
        }

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun anEmptyAccountAndAFailedReadSaySo() {
        show(FolderOrderState(hasLoaded = true, errorMessage = "database is down"))

        compose.onNodeWithTag(FolderOrderTags.EMPTY).assertIsDisplayed()
        compose.onNodeWithTag(FolderOrderTags.ERROR).assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), events)
    }
}
