package com.frederikberg.mailverdict.setup

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.contract.UnifiedFolderResponse
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.settings.UnifiedSetupState
import com.frederikberg.mailverdict.ui.EmojiPickerTags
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
class UnifiedViewsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var createOutcome: WriteOutcome = WriteOutcome.Done

    private fun view(
        id: String,
        name: String,
        emoji: String?,
        folderCount: Int,
    ): UnifiedFolderResponse =
        ContractJson.decodeFromString(
            UnifiedFolderResponse.serializer(),
            """{"id":"$id","unified_name":"$name","emoji":${emoji?.let { "\"$it\"" }},"total_count":0,"unread_count":0,
            |"folders":[${(1..folderCount).joinToString(",") {
                """{"folder_id":"x$it","account_id":"a1","account_name":"Private","imap_name":"INBOX"}"""
            }}]}
            """.trimMargin(),
        )

    private fun folder(
        id: String,
        name: String,
        special: String?,
        views: List<String>,
    ): FolderResponse =
        ContractJson.decodeFromString(
            FolderResponse.serializer(),
            """{"id":"$id","account_id":"a1","imap_name":"$name","special_use":${special?.let { "\"$it\"" }},
            |"unified_view_ids":[${views.joinToString(",") { "\"$it\"" }}]}
            """.trimMargin(),
        )

    private val account: AccountResponse =
        ContractJson.decodeFromString(
            AccountResponse.serializer(),
            """{"id":"a1","name":"Private","imap_host":"h","imap_port":993,"imap_user":"u",
            |"created_at":"2026-01-01T00:00:00+00:00","updated_at":"2026-01-01T00:00:00+00:00"}
            """.trimMargin(),
        )

    private val state =
        UnifiedSetupState(
            views =
                listOf(
                    view("v1", "Inboxes", "📥", 2),
                    view("v2", "Work", null, 1),
                    view("v3", "Home", "🏠", 0),
                ),
            accounts = listOf(account),
            folders =
                mapOf(
                    "a1" to
                        listOf(
                            folder("f1", "INBOX", "inbox", listOf("v1")),
                            folder("f2", "Projects", null, listOf("v1", "v2")),
                            folder("f3", "Receipts", null, emptyList()),
                        ),
                ),
            hasLoaded = true,
        )

    private fun show(state: UnifiedSetupState = this.state) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                UnifiedViewsScreen(
                    state,
                    SnackbarHostState(),
                    UnifiedViewsCallbacks(
                        onBack = { calls += "back" },
                        onRetry = { calls += "retry" },
                        create = {
                            calls += "create:$it"
                            createOutcome
                        },
                        rename = { id, name ->
                            calls += "rename:$id:$name"
                            WriteOutcome.Done
                        },
                        setEmoji = { id, emoji ->
                            calls += "emoji:$id:$emoji"
                            WriteOutcome.Done
                        },
                        delete = {
                            calls += "delete:$it"
                            WriteOutcome.Done
                        },
                        move = { id, to ->
                            calls += "move:$id:$to"
                            WriteOutcome.Done
                        },
                        toggleFolderView = { folderId, viewId ->
                            calls += "toggle:$folderId:$viewId"
                            WriteOutcome.Done
                        },
                    ),
                )
            }
        }
    }

    private fun rowHeight(): Float =
        compose
            .onNodeWithTag(UnifiedViewsTags.row("v1"))
            .fetchSemanticsNode()
            .size.height
            .toFloat()

    @Test
    fun everyViewShowsItsFolderCountAndEveryFolderTheViewsItIsIn() {
        show()

        compose.onNodeWithTag(UnifiedViewsTags.row("v1")).assertIsDisplayed()
        compose.onNodeWithText("2 folders").assertIsDisplayed()
        compose.onNodeWithText("1 folder").assertIsDisplayed()
        compose.onNodeWithText("Inbox").assertIsDisplayed()
        compose.onNodeWithText("Inboxes, Work").assertIsDisplayed()
        compose.onNodeWithText("No view").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/unified-views.png")
    }

    @Test
    fun anIconIsChosenFromThePaletteAndCanBeRemoved() {
        show()

        compose.onNodeWithTag(UnifiedViewsTags.emoji("v2")).performClick()
        compose.onNodeWithTag(EmojiPickerTags.choice("🚀")).performClick()
        compose.onNodeWithTag(UnifiedViewsTags.emoji("v1")).performClick()
        compose.onNodeWithTag(EmojiPickerTags.CLEAR).performClick()

        assertEquals(listOf("emoji:v2:🚀", "emoji:v1:null"), calls)
    }

    @Test
    fun aViewIsDeletedOnlyAfterTheConfirmation() {
        show()

        compose.onNodeWithTag(UnifiedViewsTags.menu("v2")).performClick()
        compose.onNodeWithTag(UnifiedViewsTags.menuDelete("v2")).performClick()
        compose.onNodeWithText("Delete the \"Work\" view?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<String>(), calls)

        compose.onNodeWithTag(UnifiedViewsTags.menu("v2")).performClick()
        compose.onNodeWithTag(UnifiedViewsTags.menuDelete("v2")).performClick()
        compose.onNodeWithTag(UnifiedViewsTags.CONFIRM_DELETE).performClick()
        assertEquals(listOf("delete:v2"), calls)
    }

    @Test
    fun aNewViewIsAddedAndItsNameFieldEmptiesOnlyWhenTheServerTookIt() {
        createOutcome = WriteOutcome.Failed("A view named Work already exists", 409)
        show()

        compose.onNodeWithTag(UnifiedViewsTags.NEW_NAME).performTextInput("Work")
        compose.onNodeWithTag(UnifiedViewsTags.ADD).performClick()
        compose.onNodeWithText("A view named \"Work\" already exists.").assertIsDisplayed()
        compose.onNodeWithTag(UnifiedViewsTags.NEW_NAME).assertTextContains("Work")

        createOutcome = WriteOutcome.Done
        compose.onNodeWithTag(UnifiedViewsTags.ADD).performClick()
        assertEquals(listOf("create:Work", "create:Work"), calls)
        compose.onNodeWithTag(UnifiedViewsTags.ADD).assertIsNotEnabled()
    }

    @Test
    fun aFolderIsPutInAViewFromItsMenu() {
        show()

        compose.onNodeWithTag(UnifiedViewsTags.folder("f3")).performScrollTo()
        compose.onNodeWithTag(UnifiedViewsTags.folder("f3")).performClick()
        compose.onNodeWithTag(UnifiedViewsTags.folderChoice("v3")).performClick()

        assertEquals(listOf("toggle:f3:v3"), calls)
    }

    @Test
    fun draggingAViewsHandlePastItsNeighbourSavesItsNewPlaceOnce() {
        show()

        compose.onNodeWithTag(UnifiedViewsTags.grip("v1")).performTouchInput {
            swipe(center, Offset(center.x, center.y + 2.4f * rowHeight()), 400)
        }

        assertEquals(listOf("move:v1:2"), calls)
    }

    @Test
    fun aScreenReaderMovesAViewWithoutADrag() {
        show()
        val actions =
            compose
                .onNodeWithTag(
                    UnifiedViewsTags.grip("v2"),
                ).fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]

        compose.runOnIdle { actions.first { it.label == "Move up" }.action() }

        assertEquals(listOf("move:v2:0"), calls)
    }

    @Test
    fun aRefusedLoadShowsTheReasonAndRetries() {
        show(state.copy(errorMessage = "database is down"))

        compose.onNodeWithText("Could not load your views: database is down").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), calls)
    }
}
