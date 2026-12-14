package com.frederikberg.mailverdict.accounts

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.contract.ImageExceptionResponse
import com.frederikberg.mailverdict.kit.accounts.ImageExceptionsState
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
class ImageExceptionsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private val state =
        ImageExceptionsState(
            exceptions =
                listOf(
                    ImageExceptionResponse("x1", "domain", "newsletter.example", "2026-11-02T08:00:00+00:00"),
                    ImageExceptionResponse("x2", "sender", "billing@shop.example", "2026-11-12T08:00:00+00:00"),
                ),
            hasLoaded = true,
        )

    private fun show(state: ImageExceptionsState = this.state) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                ImageExceptionsScreen(
                    state,
                    SnackbarHostState(),
                    ImageExceptionsCallbacks(
                        onBack = { events += "back" },
                        onRetry = { events += "retry" },
                        onRemove = { events += "remove:${it.id}" },
                    ),
                )
            }
        }
    }

    @Test
    fun eachExceptionNamesItsSenderOrDomainAndRemovingOneAsksForThatRowOnly() {
        show()

        compose.onNodeWithText("newsletter.example").assertIsDisplayed()
        compose.onNodeWithText("billing@shop.example").assertIsDisplayed()
        compose.onNodeWithTag(ImageExceptionsTags.remove("x2")).performClick()

        assertEquals(listOf("remove:x2"), events)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/image-exceptions.png")
    }

    @Test
    fun anEmptyListAndAFailedReadSaySo() {
        show(ImageExceptionsState(hasLoaded = true, errorMessage = "database is down"))

        compose.onNodeWithTag(ImageExceptionsTags.EMPTY).assertIsDisplayed()
        compose.onNodeWithTag(ImageExceptionsTags.ERROR).assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), events)
    }
}
