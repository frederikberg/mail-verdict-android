package com.frederikberg.mailverdict.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.contract.AccessKeyResponse
import com.frederikberg.mailverdict.contract.AccessMode
import com.frederikberg.mailverdict.kit.settings.AccessKeysState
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
class AccessKeysScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun key(
        subject: String,
        label: String?,
        access: AccessMode,
        scopes: List<String> = emptyList(),
        signInId: String? = "in-$subject",
        revokedAt: String? = null,
    ) = AccessKeyResponse(
        subject = subject,
        label = label,
        userId = "u1",
        userDisplayName = "Alex",
        access = access,
        scopes = scopes,
        createdAt = "2026-10-01T08:00:00+00:00",
        signInId = signInId,
        lastSeenAt = "2026-11-19T18:30:00+00:00",
        revokedAt = revokedAt,
    )

    private val state =
        AccessKeysState(
            keys =
                listOf(
                    key("agent", "Calendar assistant", AccessMode.Scoped, listOf("calendar:write")),
                    key("script", null, AccessMode.Full),
                    key("unused", "Fresh key", AccessMode.Scoped, signInId = null),
                    key("old", "Backup script", AccessMode.Scoped, revokedAt = "2026-11-10T09:00:00+00:00"),
                ),
            hasLoaded = true,
        )

    private fun show(state: AccessKeysState = this.state) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AccessKeysScreen(
                    state,
                    SnackbarHostState(),
                    AccessKeysCallbacks(
                        onBack = { events += "back" },
                        onRetry = { events += "retry" },
                        onSignOut = { events += "sign-out:${it.subject}" },
                    ),
                )
            }
        }
    }

    @Test
    fun aFullAccessKeyIsMarkedAndAScopedOneSaysWhatItMayDoAndWhatItCannot() {
        show()

        compose.onNodeWithText("Full access").assertIsDisplayed()
        compose.onNodeWithText("Everything you may do, mail and settings included.").assertIsDisplayed()
        compose.onNodeWithText("Calendars: can read and change, in every calendar").assertIsDisplayed()
        compose.onAllNodesWithText("Nothing: it can do nothing but ask who it is.").assertCountEquals(2)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/access-keys.png")
    }

    @Test
    fun onlyAKeyThatIsInUseOffersSignOut() {
        show()

        compose.onNodeWithTag(AccessKeysTags.signOut("agent")).assertIsDisplayed()
        compose.onNodeWithTag(AccessKeysTags.signOut("script")).assertIsDisplayed()
        compose.onNodeWithTag(AccessKeysTags.signOut("unused")).assertDoesNotExist()
        compose.onNodeWithTag(AccessKeysTags.signOut("old")).assertDoesNotExist()
    }

    @Test
    fun signingOutAsksFirstAndSaysWhatItDoes() {
        show()

        compose.onNodeWithTag(AccessKeysTags.signOut("agent")).performClick()
        compose.onNodeWithText("Sign out Calendar assistant?").assertIsDisplayed()
        compose.onNodeWithText("This access key stops working for good.", substring = true).assertIsDisplayed()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithTag(AccessKeysTags.CONFIRM).performClick()

        assertEquals(listOf("sign-out:agent"), events)
    }

    @Test
    fun cancellingTheConfirmationSignsNothingOut() {
        show()

        compose.onNodeWithTag(AccessKeysTags.signOut("agent")).performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun anEmptyListAndAFailedReadSaySo() {
        show(AccessKeysState(hasLoaded = true, errorMessage = "database is down"))

        compose.onNodeWithTag(AccessKeysTags.EMPTY).assertIsDisplayed()
        compose.onNodeWithTag(AccessKeysTags.ERROR).assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), events)
    }
}
