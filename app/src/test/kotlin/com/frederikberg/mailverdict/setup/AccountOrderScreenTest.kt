package com.frederikberg.mailverdict.setup

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.settings.AccountOrderState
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
class AccountOrderScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun account(
        id: String,
        name: String,
        emoji: String?,
    ): AccountResponse =
        ContractJson.decodeFromString(
            AccountResponse.serializer(),
            """{"id":"$id","name":"$name","emoji":${emoji?.let { "\"$it\"" }},"imap_host":"h","imap_port":993,
            |"imap_user":"$name@example.com","created_at":"2026-01-01T00:00:00+00:00","updated_at":"2026-01-01T00:00:00+00:00"}
            """.trimMargin(),
        )

    private val state =
        AccountOrderState(
            accounts = listOf(account("a1", "Private", "🏠"), account("a2", "Work", "💼"), account("a3", "Club", null)),
            hasLoaded = true,
        )

    private fun show(state: AccountOrderState = this.state) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AccountOrderScreen(
                    state,
                    SnackbarHostState(),
                    AccountOrderCallbacks(
                        onBack = { calls += "back" },
                        onRetry = { calls += "retry" },
                        move = { id, to ->
                            calls += "move:$id:$to"
                            WriteOutcome.Done
                        },
                    ),
                )
            }
        }
    }

    private fun rowHeight(): Float =
        compose
            .onNodeWithTag(AccountOrderTags.row("a1"))
            .fetchSemanticsNode()
            .size.height
            .toFloat()

    @Test
    fun everyAccountIsListedWithItsAddress() {
        show()

        compose.onNodeWithTag(AccountOrderTags.row("a1")).assertIsDisplayed()
        compose.onNodeWithText("Work@example.com").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/account-order.png")
    }

    @Test
    fun draggingAnAccountsHandleUpSavesItsNewPlaceOnce() {
        show()

        compose.onNodeWithTag(AccountOrderTags.grip("a3")).performTouchInput {
            swipe(center, Offset(center.x, center.y - 2.4f * rowHeight()), 400)
        }

        assertEquals(listOf("move:a3:0"), calls)
    }

    @Test
    fun aSingleAccountSaysThereIsNothingToOrder() {
        show(AccountOrderState(accounts = state.accounts.take(1), hasLoaded = true))

        compose.onNodeWithTag(AccountOrderTags.SINGLE).assertIsDisplayed()
    }

    @Test
    fun aRefusedLoadShowsTheReasonAndRetries() {
        show(AccountOrderState(errorMessage = "database is down"))

        compose.onNodeWithText("Could not load your accounts: database is down").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), calls)
    }
}
