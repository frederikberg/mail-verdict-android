package com.frederikberg.mailverdict.push

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.contract.PushSubscriptionResponse
import com.frederikberg.mailverdict.contract.PushTransport
import com.frederikberg.mailverdict.kit.push.PushBackend
import com.frederikberg.mailverdict.kit.push.PushFolderGroup
import com.frederikberg.mailverdict.kit.push.PushStatus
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
class PushSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun folder(
        id: String,
        name: String,
        specialUse: String? = null,
    ) = FolderResponse(id = id, accountId = "a", imapName = name, specialUse = specialUse)

    private val groups =
        listOf(
            PushFolderGroup(
                "a",
                "Private",
                listOf(
                    folder("f-inbox", "INBOX", "inbox"),
                    folder("f-sent", "Sent", "sent"),
                    folder("f-news", "Newsletters"),
                ),
            ),
            PushFolderGroup(
                "b",
                "Work",
                listOf(folder("f-work", "INBOX", "inbox"), folder("f-trash", "Trash", "trash")),
            ),
        )

    private fun registered(
        muted: List<PushChannel> = emptyList(),
        folderIds: List<String>? = null,
    ) =
        PushStatus.Registered(
            PushSubscriptionResponse(
                id = "s1",
                transport = PushTransport.WebPush,
                label = "Android · Pixel 6",
                mutedChannels = muted,
                remindersEnabled = true,
                alertFolderIds = folderIds,
                createdAt = "2026-11-14T08:00:00Z",
            ),
        )

    private fun show(
        status: PushStatus,
        systemAllowed: Boolean = true,
        notice: String? = null,
        backend: PushBackend = PushBackend.UnifiedPush,
        folderGroups: List<PushFolderGroup> = groups,
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                PushSettingsScreen(
                    backend,
                    status,
                    systemAllowed,
                    notice,
                    folderGroups,
                    PushSettingsCallbacks(
                        onBack = { events += "back" },
                        onEnable = { events += "enable" },
                        onDisable = { events += "disable" },
                        onSendTest = { events += "test" },
                        onGetDistributor = { events += "get" },
                        onChooseDistributor = { events += "choose" },
                        onAllowSystem = { events += "allow" },
                        onMuted = { channel, muted -> events += "muted:${channel.raw}:$muted" },
                        onFolderScope = { events += "folders:${it?.joinToString(",")}" },
                    ),
                )
            }
        }
    }

    @Test
    fun withoutAHelperAppTheFirstStepIsToGetOne() {
        show(PushStatus.NoDistributor)
        compose.onNodeWithTag(PushTags.GET_DISTRIBUTOR).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/push-no-distributor.png")
        compose.onNodeWithTag(PushTags.GET_DISTRIBUTOR).performClick()
        assertEquals(listOf("get"), events)
    }

    @Test
    fun withAHelperAppButNotificationsOffTheOnlyActionIsToTurnThemOn() {
        show(PushStatus.Off)
        compose.onNodeWithTag(PushTags.ENABLE).assertIsDisplayed()
        compose.onNodeWithTag(PushTags.GET_DISTRIBUTOR).assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/push-off.png")
        compose.onNodeWithTag(PushTags.ENABLE).performClick()
        assertEquals(listOf("enable"), events)
    }

    @Test
    fun aServerThatCannotPushOffersNothingToPress() {
        show(PushStatus.ServerUnavailable)
        compose.onNodeWithTag(PushTags.ENABLE).assertDoesNotExist()
        compose.onNodeWithTag(PushTags.STATUS).assertIsDisplayed()
    }

    @Test
    fun aFailedSetupShowsTheReasonAndOffersAnotherTry() {
        show(PushStatus.Failed("The helper could not connect."))
        compose.onNodeWithTag(PushTags.ENABLE).assertIsDisplayed()
        compose.onNodeWithTag(PushTags.STATUS).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/push-failed.png")
    }

    @Test
    fun whenOnTheChannelSwitchesReflectWhatIsMuted() {
        show(registered(muted = listOf(PushChannel.System)))
        compose.onNodeWithTag(PushTags.channel(PushChannel.Mail)).assertIsOn()
        compose.onNodeWithTag(PushTags.channel(PushChannel.System)).assertIsOff()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/push-registered.png")
        compose.onNodeWithTag(PushTags.channel(PushChannel.Mail)).performClick()
        compose.onNodeWithTag(PushTags.channel(PushChannel.System)).performClick()
        assertEquals(listOf("muted:mail:true", "muted:system:false"), events)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h1400dp-xxhdpi")
    fun withoutAChoiceTheFoldersMailArrivesInAreTicked() {
        show(registered())
        compose.onNodeWithTag(PushTags.folder("f-inbox")).assertIsOn()
        compose.onNodeWithTag(PushTags.folder("f-news")).assertIsOn()
        compose.onNodeWithTag(PushTags.folder("f-sent")).assertIsOff()
        compose.onNodeWithTag(PushTags.folder("f-trash")).assertIsOff()
        compose.onNodeWithTag(PushTags.account("a")).assertIsOn()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/push-folders-default.png")
    }

    @Test
    fun tickingAFolderAsksForTheScopeThatHasItToo() {
        show(registered())
        compose.onNodeWithTag(PushTags.folder("f-sent")).performScrollTo().performClick()
        assertEquals(listOf("folders:f-inbox,f-sent,f-news,f-work"), events)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h1400dp-xxhdpi")
    fun anAccountWithNothingTickedHasItsSwitchOffAndSelectAllBecomesDeselectAll() {
        show(registered(folderIds = listOf("f-work")))
        compose.onNodeWithTag(PushTags.account("a")).assertIsOff()
        compose.onNodeWithTag(PushTags.account("b")).assertIsOn()
        compose.onNodeWithText("Select all").assertIsDisplayed()
        compose.onNodeWithTag(PushTags.SELECT_ALL).performClick()
        assertEquals(listOf("folders:f-inbox,f-sent,f-news,f-work,f-trash"), events)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/push-folders-chosen.png")
    }

    @Test
    fun theFolderChecklistIsAbsentWhileNotificationsAreOff() {
        show(PushStatus.Off)
        compose.onNodeWithTag(PushTags.SELECT_ALL).assertDoesNotExist()
    }

    @Test
    fun whenOnTestAndTurnOffAreOffered() {
        show(registered())
        compose.onNodeWithTag(PushTags.TEST).performClick()
        compose.onNodeWithTag(PushTags.DISABLE).performClick()
        assertEquals(listOf("test", "disable"), events)
    }

    @Test
    fun androidBlockingNotificationsIsSaidAndOffersTheSystemPrompt() {
        show(registered(), systemAllowed = false)
        compose.onNodeWithTag(PushTags.ALLOW_SYSTEM).assertIsDisplayed()
        compose.onNodeWithTag(PushTags.ALLOW_SYSTEM).performClick()
        assertEquals(listOf("allow"), events)
    }

    @Test
    fun noSystemPromptWhenAndroidAllowsThem() {
        show(registered(), systemAllowed = true)
        compose.onNodeWithTag(PushTags.ALLOW_SYSTEM).assertDoesNotExist()
    }

    @Test
    fun googlePushNeedsNoHelperAppSoNoneIsOfferedOrExplained() {
        show(registered(), backend = PushBackend.Fcm)

        compose.onNodeWithTag(PushTags.CHOOSE_DISTRIBUTOR).assertDoesNotExist()
        compose.onNodeWithText("Google’s push service", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("helper app", substring = true).assertCountEquals(0)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/push-registered-google.png")
    }

    @Test
    fun theHelperAppPathStillOffersToSwitchHelperApp() {
        show(registered(), backend = PushBackend.UnifiedPush)

        compose.onNodeWithTag(PushTags.CHOOSE_DISTRIBUTOR).assertIsDisplayed()
        compose.onNodeWithText("through a small helper app", substring = true).assertIsDisplayed()
    }

    @Test
    fun googlePushOffersTurningOnWithoutAnythingToInstallFirst() {
        show(PushStatus.Off, backend = PushBackend.Fcm)

        compose.onNodeWithTag(PushTags.ENABLE).assertIsDisplayed().performClick()
        compose.onNodeWithTag(PushTags.GET_DISTRIBUTOR).assertDoesNotExist()
        assertEquals(listOf("enable"), events)
    }
}
