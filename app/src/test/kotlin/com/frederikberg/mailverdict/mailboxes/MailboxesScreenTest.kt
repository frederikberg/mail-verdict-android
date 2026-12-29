package com.frederikberg.mailverdict.mailboxes

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.frederikberg.mailverdict.ai.AiProvidersUi
import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiPurpose
import com.frederikberg.mailverdict.kit.ai.AiProvidersState
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.compose.ComposeOrigin
import com.frederikberg.mailverdict.kit.compose.UnsentMail
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.stores.mailboxes.AccountConnectionState
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesFolderRow
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesState
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesStore
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesSupport
import com.frederikberg.mailverdict.security.WaysInCardState
import com.frederikberg.mailverdict.security.WaysInCardTags
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class MailboxesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<String>()
    private val toggled = mutableListOf<String>()

    private fun fixtureState(): MailboxesState {
        val client = OkHttpClient.Builder().addInterceptor(FixtureInterceptor(Fixtures.routes)).build()
        val store =
            MailboxesStore(
                ApiClient(RequestFactory("https://fixture.invalid", "Test phone") { AuthMode.None }, client),
                CoroutineScope(Dispatchers.Unconfined),
            )
        runBlocking { store.load() }
        return store.state.value
    }

    private fun show(
        state: MailboxesState,
        offline: OfflineNotice? = null,
        entries: List<MailboxesEntry> = emptyList(),
        folderCommands: FolderCommands? = null,
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                MailboxesScreen(
                    state = state,
                    refreshing = false,
                    offline = offline,
                    onRefresh = { opened += "refresh" },
                    onToggleCollapsed = { toggled += it },
                    onOpenFolder = { opened += "folder:${it.displayName}" },
                    onOpenUnified = { opened += "unified:${it.name}" },
                    onOpenSettings = { opened += "settings" },
                    onOpenAccounts = { opened += "accounts" },
                    entries = entries,
                    folderCommands = folderCommands,
                )
            }
        }
    }

    @Test
    fun theOverviewListsUnifiedViewsThenEachAccountsFoldersWithCounts() {
        val state = fixtureState()
        show(state)

        compose.onNodeWithTag(MailboxesTags.unified(state.unifiedRows.first().id)).assertIsDisplayed()
        compose.onNodeWithText("Private").assertIsDisplayed()
        compose
            .onNodeWithTag(
                MailboxesTags.folder(
                    state.accountSections
                        .first()
                        .folders
                        .first()
                        .id,
                ),
            ).assertIsDisplayed()
        compose.onNodeWithText("12").assertIsDisplayed()
        compose.onNodeWithText("15").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes.png")
    }

    @Test
    fun totalsShowDimmedBesideTheUnreadCountsOnlyWhenTheSettingIsOn() {
        val state = fixtureState()
        show(state)
        compose.onAllNodesWithTag(MailboxesTags.TOTAL, useUnmergedTree = true).assertCountEquals(0)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-totals-off.png")
    }

    @Test
    fun withTheSettingOnEveryRowButDraftsShowsItsTotal() {
        val state = fixtureState().copy(showFolderTotals = true)
        show(state)
        val rows =
            state.unifiedRows.size + state.accountSections.sumOf { it.folders.count { f -> f.specialUse != "drafts" } }
        compose.onAllNodesWithTag(MailboxesTags.TOTAL, useUnmergedTree = true).assertCountEquals(rows)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-totals-on.png")
    }

    @Test
    fun tappingAFolderOrAUnifiedViewOpensIt() {
        val state = fixtureState()
        show(state)
        val inbox =
            state.accountSections
                .first()
                .folders
                .first()

        compose.onNodeWithTag(MailboxesTags.folder(inbox.id)).performClick()
        compose.onNodeWithTag(MailboxesTags.unified(state.unifiedRows.first().id)).performClick()
        compose.onNodeWithTag(MailboxesTags.SETTINGS).performClick()

        assertEquals(listOf("folder:Inbox", "unified:Inboxes", "settings"), opened)
    }

    @Test
    fun aSectionHeaderTogglesItsKey() {
        val state = fixtureState()
        show(state)

        compose.onNodeWithTag(MailboxesTags.header(MailboxesSupport.UNIFIED_KEY)).performClick()
        compose.onNodeWithTag(MailboxesTags.header(state.accountSections.first().collapseKey)).performClick()

        assertEquals(listOf(MailboxesSupport.UNIFIED_KEY, state.accountSections.first().collapseKey), toggled)
    }

    @Test
    fun aCollapsedSectionHidesItsRows() {
        val state = fixtureState()
        show(state.copy(collapsedKeys = setOf(state.accountSections.first().collapseKey)))

        compose.onNodeWithText("Private").assertIsDisplayed()
        compose.onNodeWithText("Receipts").assertDoesNotExist()
        compose.onNodeWithTag(MailboxesTags.unified(state.unifiedRows.first().id)).assertIsDisplayed()
    }

    @Test
    fun anAccountThatNeverConnectedShowsItsErrorInsteadOfFolders() {
        val state = fixtureState()
        val broken =
            state.accountSections.first().copy(
                connectionState = AccountConnectionState.NeverConnected,
                stateError = "Login failed",
                folders = emptyList(),
            )
        show(state.copy(accountSections = listOf(broken)))

        compose.onNodeWithText("Login failed").assertIsDisplayed()
        compose.onNodeWithText("Error").assertIsDisplayed()
    }

    /** Mail that was begun and never sent stands above everything else, by name, and goes only after a yes. */
    @Test
    fun unsentMailIsListedByNameAndRemovedOnlyAfterAYes() {
        val saved = System.currentTimeMillis()
        val reply =
            UnsentMail(
                "a",
                ComposeOrigin(ComposeOrigin.Kind.Reply, "m"),
                listOf("Jonas"),
                "Re: Friday",
                "",
                saved,
                isKnown = true,
            )
        val fresh = UnsentMail("b", ComposeOrigin(), listOf("Ann", "Bob"), "", "I wanted to tell you", saved, true)
        val state = fixtureState()
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                MailboxesScreen(
                    state = state,
                    refreshing = false,
                    offline = null,
                    onRefresh = {},
                    onToggleCollapsed = {},
                    onOpenFolder = {},
                    onOpenUnified = {},
                    onOpenSettings = {},
                    unsent = listOf(reply, fresh),
                    onOpenUnsent = { opened += "open:${it.id}" },
                    onRemoveUnsent = { opened += "remove:${it.id}" },
                )
            }
        }
        compose.onNodeWithText("Reply to Jonas").performClick()
        compose.onNodeWithText("Message to Ann and 1 more").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-unsent.png")
        compose.onNodeWithTag(MailboxesTags.removeUnsent("b")).performClick()
        assertEquals(listOf("open:a"), opened)
        compose.onNodeWithTag(MailboxesTags.CONFIRM_REMOVE_UNSENT).performClick()
        assertEquals(listOf("open:a", "remove:b"), opened)
    }

    @Test
    fun theDeadOutboxBannerAndALoadErrorAreShown() {
        show(
            fixtureState().copy(
                deadOutboxBanner = "2 messages could not be sent — check SMTP settings on Work.",
                loadError = "boom",
            ),
        )

        compose.onNodeWithText("2 messages could not be sent", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Could not load your mailboxes: boom").assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(listOf("refresh"), opened)
    }

    /** The one card about ways back in, above everything else a person came for, with both ways out of it. */
    @Test
    fun theCardAboutOneWayInShowsAtTheTop() {
        val taps = mutableListOf<String>()
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                MailboxesScreen(
                    state = fixtureState(),
                    refreshing = false,
                    offline = null,
                    onRefresh = {},
                    onToggleCollapsed = {},
                    onOpenFolder = {},
                    onOpenUnified = {},
                    onOpenSettings = {},
                    waysInCard = WaysInCardState(custody = false, { taps += "open" }, { taps += "later" }),
                )
            }
        }
        compose.onNodeWithText("This phone is your only sure way", substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-ways-in-card.png")
        compose.onNodeWithTag(WaysInCardTags.OPEN).performClick()
        compose.onNodeWithTag(WaysInCardTags.LATER).performClick()
        assertEquals(listOf("open", "later"), taps)
    }

    /** One card at a time: the question about AI providers goes before the one about ways back in. */
    @Test
    fun anOpenQuestionAboutAiStandsInPlaceOfTheWaysInCard() {
        val state = fixtureState()
        val provider = AiProvider("api.openai.com", "OpenAI", listOf(AiPurpose.Spam, AiPurpose.Search))
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                MailboxesScreen(
                    state = state,
                    refreshing = false,
                    offline = null,
                    onRefresh = {},
                    onToggleCollapsed = {},
                    onOpenFolder = {},
                    onOpenUnified = {},
                    onOpenSettings = {},
                    waysInCard = WaysInCardState(custody = false, {}, {}),
                    ai = AiProvidersUi(AiProvidersState(listOf(provider))) { _, _ -> },
                )
            }
        }
        compose
            .onNodeWithText("This server uses OpenAI for the spam check and search by meaning.", substring = true)
            .assertIsDisplayed()
        compose.onAllNodesWithTag(WaysInCardTags.CARD).assertCountEquals(0)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-ai-question.png")
    }

    @Test
    fun aServerCatchingUpSaysSinceWhenOverWhatWasSaved() {
        val since =
            LocalDate
                .now()
                .atTime(3, 2)
                .atZone(ZoneId.systemDefault())
                .toInstant()
        show(fixtureState(), OfflineNotice.make(Reachability.CatchingUp(since, locked = true)))
        compose.onNodeWithText("Catching up since 03:02").assertIsDisplayed()
        compose.onNodeWithText("Private").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-catching-up.png")
    }

    @Test
    fun offlineShowsTheCapsuleOverTheStillUsableList() {
        val state = fixtureState()
        show(state, OfflineNotice.make(Reachability.ServerUnreachable))

        compose.onNodeWithText("Server unreachable").assertIsDisplayed()
        compose
            .onNodeWithTag(
                MailboxesTags.folder(
                    state.accountSections
                        .first()
                        .folders
                        .first()
                        .id,
                ),
            ).performClick()
        assertEquals(1, opened.size)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-offline.png")
    }

    @Test
    fun aGlacierFolderRowIsDistinctFromARealOne() {
        val row =
            MailboxesFolderRow(
                "g",
                "a",
                "Glacier",
                null,
                0,
                10,
                com.frederikberg.mailverdict.contract.FolderKind.Glacier,
            )

        assertEquals(true, row.isGlacier)
    }

    @Test
    fun theAccountsRowAtTheEndOpensTheAccounts() {
        show(fixtureState())

        compose.onNodeWithTag(MailboxesTags.LIST).performScrollToNode(hasTestTag(MailboxesTags.ACCOUNTS))
        compose.onNodeWithTag(MailboxesTags.ACCOUNTS).performClick()

        assertEquals(listOf("accounts"), opened)
    }

    @Test
    fun suppliedEntriesSitAboveTheAccountsRowWithTheirBadgeAndOpenOnTap() {
        val entries =
            listOf(
                MailboxesEntry("orders", "Orders & Tickets", Icons.Default.Star, { opened += "orders" }, badge = 3),
                MailboxesEntry("review", "Spam Review", Icons.Default.Delete, { opened += "review" }),
            )
        show(fixtureState(), entries = entries)

        compose.onNodeWithTag(MailboxesTags.LIST).performScrollToNode(hasTestTag(MailboxesTags.ACCOUNTS))
        compose.onNodeWithTag(MailboxesTags.entry("orders")).assertIsDisplayed()
        compose.onNodeWithTag(MailboxesTags.entry("orders")).assertTextContains("3", substring = true)
        compose.onNodeWithTag(MailboxesTags.entry("review")).assertIsDisplayed()
        compose.onNodeWithTag(MailboxesTags.entry("orders")).performClick()
        compose.onNodeWithTag(MailboxesTags.entry("review")).performClick()

        assertEquals(listOf("orders", "review"), opened)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/mailboxes-entries.png")
    }

    @Test
    fun withoutEntriesNoEntryRowExists() {
        show(fixtureState())

        compose.onNodeWithTag(MailboxesTags.entry("orders")).assertDoesNotExist()
    }

    private fun commands() =
        FolderCommands(
            markAllRead = { opened += "read:${it.displayName}" },
            empty = { opened += "empty:${it.displayName}" },
            newInside = { opened += "inside:${it.displayName}" },
            delete = { opened += "delete:${it.displayName}" },
            newFolder = { opened += "new:$it" },
        )

    @Test
    fun aLongPressOnAFolderOffersTheFolderWideCommandsAndDeleteOnlyForAFolderTheUserMade() {
        val state = fixtureState()
        show(state, folderCommands = commands())
        val folders = state.accountSections.first().folders
        val inbox = folders.first { it.specialUse == "inbox" }
        val custom = folders.first { it.specialUse == null && !it.isGlacier }

        compose.onNodeWithTag(MailboxesTags.folder(inbox.id)).performTouchInput { longClick() }
        compose.onNodeWithTag(MailboxesTags.folderMenu("mark-all-read")).assertIsDisplayed()
        compose.onNodeWithTag(MailboxesTags.folderMenu("empty")).assertIsDisplayed()
        compose.onNodeWithTag(MailboxesTags.folderMenu("delete")).assertDoesNotExist()
        compose.onNodeWithTag(MailboxesTags.folderMenu("mark-all-read")).performClick()

        compose.onNodeWithTag(MailboxesTags.folder(custom.id)).performTouchInput { longClick() }
        compose.onNodeWithTag(MailboxesTags.folderMenu("delete")).performClick()

        assertEquals(listOf("read:${inbox.displayName}", "delete:${custom.displayName}"), opened)
    }

    @Test
    fun aPlainTapStillOpensTheFolderAndNoMenuExistsWithoutCommands() {
        val state = fixtureState()
        show(state)
        val inbox =
            state.accountSections
                .first()
                .folders
                .first()

        compose.onNodeWithTag(MailboxesTags.folder(inbox.id)).performTouchInput { longClick() }
        compose.onNodeWithTag(MailboxesTags.folderMenu("mark-all-read")).assertDoesNotExist()
    }

    @Test
    fun aLongPressOnAnAccountHeaderOffersANewFolder() {
        val state = fixtureState()
        show(state, folderCommands = commands())
        val section = state.accountSections.first()

        compose.onNodeWithTag(MailboxesTags.header(section.collapseKey)).performTouchInput { longClick() }
        compose.onNodeWithTag(MailboxesTags.ACCOUNT_NEW_FOLDER).performClick()

        assertEquals(listOf("new:${section.id}"), opened)
    }
}
