package com.frederikberg.mailverdict.share

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.kit.share.ShareDestination
import com.frederikberg.mailverdict.kit.share.ShareFile
import com.frederikberg.mailverdict.kit.share.ShareItem
import com.frederikberg.mailverdict.kit.share.SharePhase
import com.frederikberg.mailverdict.kit.share.ShareState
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
class ShareScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val sent = mutableListOf<ShareDestination>()

    private fun item(name: String) = ShareItem(name, 1_000) { ShareFile(name, "application/pdf", ByteArray(0)) }

    private fun account(
        id: String,
        name: String,
        emoji: String?,
    ) = AccountResponse(
        id = id,
        name = name,
        imapHost = "imap.example.com",
        imapPort = 993,
        imapUser = "$name@example.com",
        emoji = emoji,
        createdAt = "2026-01-01T00:00:00+00:00",
        updatedAt = "2026-01-01T00:00:00+00:00",
    )

    private val accounts = listOf(account("a1", "Private", "🏠"), account("a2", "Work", null))

    private fun show(state: ShareState) {
        compose.setContent { MailVerdictTheme { ShareScreen(state, onSend = { sent += it }, onClose = {}) } }
    }

    @Test
    fun anAccountRowSavesTheDraftThereAndOrdersIsOneTap() {
        show(
            ShareState(
                phase = SharePhase.Choosing,
                items =
                    listOf(
                        item("Invoice 2026-12 for the very long-named supplier of office chairs.pdf"),
                        item("photo.jpg"),
                    ),
                refusal = "movie.mp4 is larger than the server takes and was left out.",
                previousAttemptDied = true,
                accounts = accounts,
                accountsLoaded = true,
            ),
        )

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/share-choose.png")
        compose.onNodeWithTag(ShareTags.account("a2")).performClick()
        compose.onNodeWithTag(ShareTags.ORDERS).performClick()

        assertEquals(listOf(ShareDestination.Draft("a2", "Work"), ShareDestination.Orders), sent)
    }

    @Test
    fun tooManyFilesForADraftLeaveOnlyOrdersAndSayWhy() {
        show(
            ShareState(
                phase = SharePhase.Choosing,
                items = (1..21).map { item("scan-$it.pdf") },
                accounts = accounts,
                accountsLoaded = true,
            ),
        )

        compose.onNodeWithTag(ShareTags.account("a1")).assertIsNotEnabled().performClick()
        compose.onNodeWithText("A draft takes up to 20 files.").assertExists()
        assertEquals(emptyList<ShareDestination>(), sent)
    }

    @Test
    fun aFailureOffersToSendTheRestAgain() {
        show(
            ShareState(
                phase = SharePhase.Failed(ShareDestination.Orders, "b.pdf: This file is larger than the server takes."),
                items = listOf(item("a.pdf"), item("b.pdf")),
            ),
        )

        compose.onRoot().captureRoboImage("build/outputs/roborazzi/share-failed.png")
        compose.onNodeWithTag(ShareTags.RETRY).performClick()

        assertEquals(listOf<ShareDestination>(ShareDestination.Orders), sent)
    }

    @Test
    fun sendingShowsHowFarItGot() {
        show(ShareState(phase = SharePhase.Sending(ShareDestination.Orders, 1, 3), items = listOf(item("a.pdf"))))

        compose.onNodeWithText("Adding 2 of 3").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/share-sending.png")
    }
}
