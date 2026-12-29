package com.frederikberg.mailverdict.security

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.frederikberg.mailverdict.contract.AgentKeyResponse
import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiPurpose
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.DeviceApprovalRequest
import com.frederikberg.mailverdict.contract.MailKeyStanding
import com.frederikberg.mailverdict.contract.OperatorView
import com.frederikberg.mailverdict.contract.ParkedMailbox
import com.frederikberg.mailverdict.contract.PersonDevice
import com.frederikberg.mailverdict.contract.PersonStanding
import com.frederikberg.mailverdict.contract.StartOverSummary
import com.frederikberg.mailverdict.contract.UnlockHistoryEntry
import com.frederikberg.mailverdict.contract.UnlockState
import com.frederikberg.mailverdict.contract.WaitingDevice
import com.frederikberg.mailverdict.contract.WaysIn
import com.frederikberg.mailverdict.kit.ai.AiProvidersState
import com.frederikberg.mailverdict.kit.fixtures.UnlockFixtures
import com.frederikberg.mailverdict.kit.unlock.DeviceSetupState
import com.frederikberg.mailverdict.kit.unlock.MailKey
import com.frederikberg.mailverdict.kit.unlock.MailKeyKept
import com.frederikberg.mailverdict.kit.unlock.SecurityState
import com.frederikberg.mailverdict.kit.unlock.SetupStep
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Every scene between the sign-in and the mailbox, of Security and of letting a device in, each with its picture. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class SecurityScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val taps = mutableListOf<String>()
    private val typing = MailKeyTyping()
    private val mailKey = MailKey.orNull("M6SC7-N75YR-3HGA9-T9DE6-TZMF3")!!
    private val earlier = ParkedMailbox("p", "2026-11-29T08:00:00Z")

    private fun draw(
        dark: Boolean = false,
        content: @Composable () -> Unit,
    ) = compose.setContent { MailVerdictTheme(darkTheme = dark, dynamicColor = false) { Surface { content() } } }

    private fun picture(name: String) =
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/security/$name.png")

    private fun setup(
        step: SetupStep,
        kept: MailKeyKept? = null,
        problem: String? = null,
        keeping: MailKeyKeeping = MailKeyKeeping(onCopy = { taps += "copy" }),
        dark: Boolean = false,
        providers: List<AiProvider> = emptyList(),
    ) = draw(dark) {
        DeviceSetupScreen(
            DeviceSetupState(step, account = "mum@example.com", kept = kept, problem = problem, providers = providers),
            typing,
            keeping,
            MailKeyFilling(onScan = {}),
            DeviceSetupCallbacks(
                onSignOut = { taps += "sign-out" },
                onContinue = { taps += "continue" },
                onSetUpHere = { taps += "set-up-here" },
                onAskAnotherDevice = { taps += "ask" },
                onUseMailKey = { taps += "use-key" },
                onNothingLeft = { taps += "neither" },
                onEnter = { taps += "enter:${typing.text}" },
                onStartOver = { taps += "start-over" },
                onUseAi = { taps += "use-ai:$it" },
                onCheck = { taps += "check:${typing.text}" },
                onChooseAgain = { taps += "back" },
                onStopWaiting = { taps += "stop-waiting" },
            ),
        )
    }

    /** With the key on show there is no way past it that leaves the person without it. */
    @Test
    fun theMailKeyIsShownAndACopyAloneDoesNotGoOn() {
        setup(SetupStep.ShowingMailKey(mailKey))
        compose.onNodeWithTag(MailKeyTags.TEXT).assertTextContains("M6SC7", substring = true)
        compose.onNodeWithTag(MailKeyTags.COPY).performClick()
        compose.onNodeWithTag(DeviceSetupTags.CONTINUE).assertIsNotEnabled()
        assertTrue(compose.onAllNodesWithTag(DeviceSetupTags.SIGN_OUT).fetchSemanticsNodes().isEmpty())
        assertEquals(listOf("copy"), taps)
        picture("setup-mail-key")
    }

    /** A password manager Android does not know: the key put there by hand and filled in counts like any other. */
    @Test
    fun aKeyKeptByHandIsTakenAsSoonAsItIsFilledIn() {
        setup(
            SetupStep.ShowingMailKey(mailKey),
            keeping = MailKeyKeeping(problem = "Your password manager did not take it."),
        )
        compose.onNodeWithTag(MailKeyTags.FIELD).performScrollTo().performTextInput("M6SC7")
        compose.waitForIdle()
        assertTrue(taps.isEmpty())
        compose.onNodeWithTag(MailKeyTags.FIELD).performTextInput("-N75YR-3HGA9-T9DE6-TZMF3")
        compose.waitForIdle()
        assertEquals(listOf("check:${typing.text}"), taps)
    }

    @Test
    fun theSystemsBackGoesOneStepBack() {
        setup(SetupStep.EnteringMailKey())
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(listOf("back"), taps)
    }

    @Test
    fun theMailKeyScreenAsksAboutTheAiProvidersWithOneSwitch() {
        setup(SetupStep.ShowingMailKey(mailKey), providers = providers)
        compose
            .onNodeWithTag(DeviceSetupTags.USE_AI)
            .performScrollTo()
            .assertIsOn()
            .performClick()
        assertEquals(listOf("use-ai:false"), taps)
        picture("setup-mail-key-ai")
    }

    @Test
    fun aSavedKeyGoesOnAndOffersToBeChecked() {
        setup(
            SetupStep.ShowingMailKey(mailKey),
            MailKeyKept.InPasswordManager,
            keeping = MailKeyKeeping(MailKeyKeeping.Saved.Password),
        )
        compose.onNodeWithTag(MailKeyTags.FIELD).performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithTag(DeviceSetupTags.CONTINUE)
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(listOf("continue"), taps)
        picture("setup-mail-key-offered")
    }

    @Test
    fun aCheckedKeySaysSo() {
        setup(
            SetupStep.ShowingMailKey(mailKey),
            MailKeyKept.Proven,
            keeping = MailKeyKeeping(MailKeyKeeping.Saved.Password),
            dark = true,
        )
        compose.onNodeWithTag(MailKeyTags.CHECKED).performScrollTo().assertIsDisplayed()
        picture("setup-mail-key-proven")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", fontScale = 1.6f)
    fun theMailKeyStaysWholeInLargeText() {
        setup(SetupStep.ShowingMailKey(mailKey))
        compose.onNodeWithTag(MailKeyTags.TEXT).assertIsDisplayed()
        compose.onNodeWithTag(DeviceSetupTags.CONTINUE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(MailKeyTags.TEXT).performScrollTo()
        picture("setup-mail-key-large-text")
    }

    @Test
    fun aNewPhoneHasItsWaysIn() {
        setup(SetupStep.Choosing)
        listOf(DeviceSetupTags.APPROVE, DeviceSetupTags.USE_KEY, DeviceSetupTags.NEITHER, DeviceSetupTags.SIGN_OUT)
            .forEach { compose.onNodeWithTag(it).performClick() }
        assertEquals("signing out asks first", listOf("ask", "use-key", "neither"), taps)
        compose.onNodeWithTag(DeviceSetupTags.CONFIRM_SIGN_OUT).performClick()
        assertEquals(listOf("ask", "use-key", "neither", "sign-out"), taps)
        picture("setup-choice")
    }

    @Test
    fun aSetUpNobodyFinishedIsOfferedHere() {
        setup(SetupStep.Unfinished)
        compose.onNodeWithTag(DeviceSetupTags.SET_UP_HERE).performClick()
        assertEquals(listOf("set-up-here"), taps)
        picture("setup-unfinished")
    }

    @Test
    fun theDigitsAreShownWhileItWaits() {
        val until = today(15, 12)
        setup(SetupStep.Waiting(DeviceApprovalRequest("a", "47", until.toString())))
        compose.onNodeWithTag(DeviceSetupTags.DIGITS).assertIsDisplayed()
        compose.onNodeWithText("Waiting until 15:12").assertIsDisplayed()
        picture("setup-digits")
    }

    @Test
    fun aNoSaysThatAskingAgainIsPossible() {
        setup(SetupStep.NotLetIn(expired = false))
        compose.onNodeWithText("Ask again").performClick()
        assertEquals(listOf("ask"), taps)
        picture("setup-not-let-in")
    }

    @Test
    fun aRequestNobodyAnsweredSaysSo() {
        setup(SetupStep.NotLetIn(expired = true))
        picture("setup-nobody-answered")
    }

    @Test
    fun theMailKeyIsTypedHiddenAndAWrongOneIsExplained() {
        val sentence = "This Mail Key does not open this mailbox. If you made a newer one, use that."
        setup(SetupStep.EnteringMailKey(), problem = sentence)
        compose.onNodeWithTag(DeviceSetupTags.CONTINUE).assertIsNotEnabled()
        compose.onNodeWithTag(MailKeyTags.FIELD).performTextInput("M6SC7")
        assertTrue(compose.onAllNodesWithTag(MailKeyTags.TEXT).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText(sentence).assertIsDisplayed()
        compose.onNodeWithTag(DeviceSetupTags.CONTINUE).performClick()
        assertEquals(listOf("enter:M6SC7"), taps)
        picture("setup-enter-key")
    }

    @Test
    fun startingOverShowsTheNumbersAndAsksOnceMore() {
        setup(
            SetupStep.NothingLeft(
                StartOverSummary(2, StartOverSummary.AtProvider(18_234), StartOverSummary.OnlyHere(412, 37, 9, 14)),
            ),
        )
        compose.onNodeWithText("18,234 mails in 2 accounts, from your mail provider").assertIsDisplayed()
        picture("setup-nothing-left")
        compose.onNodeWithTag(DeviceSetupTags.START_OVER).performScrollTo().performClick()
        assertTrue(taps.isEmpty())
        compose.onNodeWithTag(DeviceSetupTags.CONFIRM_START_OVER).performClick()
        assertEquals(listOf("start-over"), taps)
    }

    @Test
    fun anEarlierMailboxIsOffered() {
        setup(SetupStep.Reopening(earlier))
        compose.onNodeWithText("29 Nov 2026", substring = true).assertIsDisplayed()
        picture("setup-earlier-mailbox")
    }

    @Test
    fun aServerThatDoesNotAnswerIsSaidPlainly() {
        setup(SetupStep.Failed("The server does not answer right now. Check the connection and try again."))
        picture("setup-not-connected")
    }

    private fun today(
        hour: Int,
        minute: Int,
    ): Instant =
        LocalDate
            .now()
            .atTime(hour, minute)
            .atZone(ZoneId.systemDefault())
            .toInstant()

    private fun security(
        mailKey: MailKeyStanding,
        proven: Int,
        custody: Boolean = false,
    ) = SecurityState(
        hasLoaded = true,
        unlock =
            UnlockState(
                "u",
                if (custody) PersonStanding.Custody else PersonStanding.SetUp,
                waysIn = WaysIn(3, mailKey, 1, proven, custody),
                parked = if (proven > 2) listOf(earlier) else emptyList(),
            ),
        devices =
            listOf(
                PersonDevice(
                    "me",
                    "phone",
                    "Mum's phone",
                    current = true,
                    createdAt = "2026-10-01T00:00:00Z",
                    lastUsedAt = today(9, 41).toString(),
                ),
                PersonDevice(
                    "laptop",
                    "browser",
                    "Firefox on the laptop",
                    createdAt = "2026-10-01T00:00:00Z",
                    lastUsedAt = today(8, 5).toString(),
                ),
                PersonDevice(
                    "library",
                    "browser",
                    "Library computer",
                    visit = true,
                    createdAt = "2026-10-01T00:00:00Z",
                    expiresAt = today(18, 30).toString(),
                ),
                PersonDevice(
                    "old",
                    "phone",
                    "Old phone",
                    setUp = false,
                    createdAt = "2026-10-01T00:00:00Z",
                ),
            ),
        agentKeys = listOf(AgentKeyResponse("k", "Home assistant", true)),
        restarts =
            listOf(
                UnlockHistoryEntry(today(3, 4).toString(), "cold_start", "phone", "me", today(3, 2).toString()),
            ),
    )

    private fun show(
        state: SecurityState,
        waiting: List<WaitingDevice> = emptyList(),
        dark: Boolean = false,
        ai: AiProvidersState = AiProvidersState(),
    ) = draw(dark) {
        SecurityScreen(
            state,
            waiting,
            ai = ai,
            callbacks =
                SecurityCallbacks(
                    onCheckKey = { taps += "check" },
                    onNewKey = { taps += "new-key" },
                    onChangeLocks = { taps += "locks" },
                    onLetIn = { taps += "let-in:${it.id}" },
                    onRemove = { taps += "remove:${it.id}" },
                    onRemoveLost = { taps += "lost:${it.id}" },
                    onAiAnswer = { asked, agreed -> taps += "ai:${asked.single().address}:$agreed" },
                ),
        )
    }

    private val providers =
        listOf(
            AiProvider("api.openai.com", "OpenAI", listOf(AiPurpose.Spam, AiPurpose.Search), agreed = null),
            AiProvider("ai.example.org", null, listOf(AiPurpose.Assistant), agreed = true),
        )

    private val waiting =
        WaitingDevice("a1", "browser", "Firefox on the laptop", copy = "c", createdAt = "2026-12-29T08:00:00Z")

    @Test
    fun securityTellsALostDeviceFromOneStillAtHand() {
        show(security(MailKeyStanding.Proven, proven = 4), listOf(waiting.copy(label = "Tablet")))
        picture("security")
        compose.onNodeWithTag(SecurityTags.waiting("a1")).performClick()
        compose.onNodeWithTag(SecurityTags.options("laptop")).performScrollTo().performClick()
        compose.onNode(hasText("Remove") and hasAnyAncestor(isPopup())).performClick()
        picture("security-remove")
        compose.onNodeWithTag(SecurityTags.REMOVE_LOST).performClick()
        assertEquals(listOf("let-in:a1", "lost:laptop"), taps)
    }

    @Test
    fun securityHasASwitchForEveryAiProvider() {
        show(security(MailKeyStanding.Proven, proven = 4), ai = AiProvidersState(providers))
        compose
            .onNodeWithTag(SecurityTags.aiProvider("api.openai.com"))
            .performScrollTo()
            .assertIsOff()
            .performClick()
        picture("security-ai")
        compose
            .onNodeWithTag(SecurityTags.aiProvider("ai.example.org"))
            .performScrollTo()
            .assertIsOn()
            .performClick()
        assertEquals(listOf("ai:api.openai.com:true", "ai:ai.example.org:false"), taps)
    }

    @Test
    fun theLowerHalfOfSecurity() {
        show(security(MailKeyStanding.Proven, proven = 4), dark = true)
        compose.onNodeWithTag(SecurityTags.OPERATOR).performScrollTo()
        picture("security-lower")
    }

    /** Replacing the Mail Key and changing every lock are asked about before anything happens. */
    @Test
    fun whatReplacesKeysAsksFirst() {
        show(security(MailKeyStanding.Proven, proven = 4))
        compose.onNodeWithTag(SecurityTags.NEW_KEY).performClick()
        assertTrue(taps.isEmpty())
        compose.onNodeWithTag(SecurityTags.CONFIRM).performClick()
        compose.onNodeWithTag(SecurityTags.CHANGE_LOCKS).performScrollTo().performClick()
        compose.onNodeWithTag(SecurityTags.CONFIRM).performClick()
        assertEquals(listOf("new-key", "locks"), taps)
    }

    @Test
    fun oneWayInOffersTheCheck() {
        show(security(MailKeyStanding.Unproven, proven = 1))
        compose.onNodeWithTag(SecurityTags.CHECK_KEY).performClick()
        assertEquals(listOf("check"), taps)
        picture("security-one-way-in")
    }

    @Test
    fun custodyIsNeverDressedUp() {
        show(security(MailKeyStanding.Unproven, proven = 1, custody = true))
        compose
            .onNodeWithTag(SecurityTags.WAYS_BACK)
            .assertTextContains("Whoever runs this server can still open your mailbox", substring = true)
        picture("security-custody")
    }

    @Test
    fun aNewMailKeyIsNotLeftBeforeItIsKept() {
        draw { NewMailKeyScreen(mailKey, MailKeyKeeping(), kept = false, onDone = {}) }
        compose.onNodeWithTag(SecurityTags.DONE).assertIsNotEnabled()
        picture("security-new-mail-key")
    }

    @Test
    fun aDeviceIsLetInByTwoDigitsOnly() {
        var state = LetDeviceInState(waiting)
        val shown =
            androidx.compose.runtime
                .mutableStateOf(state)
        draw {
            LetDeviceInScreen(
                shown.value,
                onDigits = {
                    state = shown.value.copy(digits = it)
                    shown.value = state
                },
                onLetIn = { taps += "let-in:${shown.value.digits}" },
                onRefuse = { taps += "refuse" },
                onLater = { taps += "later" },
            )
        }
        compose.onNodeWithTag(LetDeviceInTags.CONFIRM).assertIsNotEnabled()
        picture("let-device-in")
        compose.onNodeWithTag(LetDeviceInTags.DIGITS).performTextInput("4a7")
        compose.onNodeWithTag(LetDeviceInTags.CONFIRM).performClick()
        compose.onNodeWithTag(LetDeviceInTags.REFUSE).performClick()
        compose.onNodeWithTag(LetDeviceInTags.LATER).performClick()
        assertEquals(listOf("let-in:47", "refuse", "later"), taps)
        shown.value = LetDeviceInState(waiting, problem = "These are not the digits it shows. Look again.")
        picture("let-device-in-wrong-digits")
        shown.value = LetDeviceInState(waiting, over = true)
        compose.onNodeWithText("This request has ended", substring = true).assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag(LetDeviceInTags.DIGITS).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun whatTheOperatorSeesIsTheServersOwnText() {
        val answer =
            ContractJson.decodeFromString(
                OperatorView.serializer(),
                UnlockFixtures.routes.getValue("GET /api/unlock/operator-view"),
            )
        draw { OperatorViewScreen(answer.copy(now = "The server itself holds a key to your mail."), null, {}, {}) }
        compose.onNodeWithTag(OperatorViewTags.NOW).assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag(OperatorViewTags.details("every")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag(OperatorViewTags.details("mail")).performClick()
        compose.onNodeWithText(answer.comparesMeans).assertIsDisplayed()
        picture("operator-view")
    }
}
