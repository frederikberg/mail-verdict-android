package com.frederikberg.mailverdict.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contacts.ContactsLook
import com.frederikberg.mailverdict.contract.DavAccountResponse
import com.frederikberg.mailverdict.contract.DavAccountState
import com.frederikberg.mailverdict.contract.DavCollectionKind
import com.frederikberg.mailverdict.contract.DavCollectionSummary
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.shell.AreasSetupOffer
import com.frederikberg.mailverdict.kit.shell.CalendarServersState
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesState
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesStore
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import com.frederikberg.mailverdict.mailboxes.MailboxesScreen
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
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

/**
 * The shell's own screens drawn from fixture data: the set-up row on Mailboxes, the set-up page in both of its
 * variants, the calendar servers with a healthy and a failing one, and the bar; in light, dark and at the
 * largest text. Each is handed exactly the callbacks its route wires.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ShellScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()

    private fun picture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/shell-$name.png")

    /** Dark and large text, switched under one composition: a rule takes one `setContent` per test. */
    private var look by mutableStateOf(false to false)

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { ContactsLook(dark = look.first, large = look.second, content = content) }

    /** [name]'s picture in light, dark and at the largest text, ending back in light at the normal size. */
    private fun everyLook(name: String) {
        for ((suffix, next) in listOf(
            "" to (false to false),
            "-dark" to (true to false),
            "-large" to (false to true),
        )) {
            look = next
            compose.waitForIdle()
            picture("$name$suffix")
        }
        look = false to false
        compose.waitForIdle()
    }

    private fun mailboxesState(): MailboxesState {
        val client = OkHttpClient.Builder().addInterceptor(FixtureInterceptor(Fixtures.routes)).build()
        val store =
            MailboxesStore(
                ApiClient(RequestFactory("https://fixture.invalid", "Test phone") { AuthMode.None }, client),
                CoroutineScope(Dispatchers.Unconfined),
            )
        runBlocking { store.load() }
        return store.state.value
    }

    @Test
    fun withoutACalendarServerMailboxesCarriesOneRowThatLeadsToTheSetUpPage() {
        val state = mailboxesState()
        show {
            val entries =
                listOf(
                    MailboxesEntry("orders", "Orders & Tickets", Icons.Default.ShoppingCart, onClick = {}),
                    MailboxesEntry(
                        ShellTags.SETUP_ROW,
                        "Calendar and contacts",
                        ImageVector.vectorResource(R.drawable.ic_shell_calendar),
                        onClick = { done += "setup" },
                        action = "Set up",
                    ),
                )
            MailboxesScreen(
                state = state,
                refreshing = false,
                offline = null,
                onRefresh = {},
                onToggleCollapsed = {},
                onOpenFolder = {},
                onOpenUnified = {},
                onOpenSettings = {},
                entries = entries,
            )
        }
        compose.onNodeWithTag(MailboxesTags.LIST).performScrollToNode(hasText("Calendar and contacts"))
        everyLook("s1-10")
        compose.onNodeWithTag(MailboxesTags.entry(ShellTags.SETUP_ROW)).performClick()
        assertEquals(listOf("setup"), done)
    }

    private fun showSetup(
        offer: AreasSetupOffer,
        notInterested: Boolean,
    ) = show {
        AreasSetupScreen(
            offer = offer,
            onBack = { done += "back" },
            onSetUpWithAssistant = { done += "assistant" },
            onOpenWeb = { done += "web:$it" },
            onNotInterested = if (notInterested) ({ done += "not interested" }) else null,
        )
    }

    @Test
    fun theSetUpPageOffersTheAssistantWhereItCanSetAccountsUpAndCanBePutAway() {
        showSetup(AreasSetupOffer.Assistant, notInterested = true)
        everyLook("c9-1-assistant")
        compose.onNodeWithTag(AreasSetupTags.ASSISTANT).performClick()
        compose.onNodeWithTag(AreasSetupTags.NOT_INTERESTED).performClick()
        assertEquals(listOf("assistant", "not interested"), done)
    }

    @Test
    fun withoutTheAssistantThePageOpensMailVerdictOnTheWebAndFromSettingsHasNothingToPutAway() {
        showSetup(AreasSetupOffer.Web("https://mail.example.org"), notInterested = false)
        everyLook("c9-1-web")
        compose.onNodeWithTag(AreasSetupTags.NOT_INTERESTED).assertDoesNotExist()
        compose.onNodeWithTag(AreasSetupTags.WEB).performClick()
        assertEquals(listOf("web:https://mail.example.org"), done)
    }

    private val now = 1_800_000_000_000L

    private fun server(
        id: String,
        name: String,
        state: DavAccountState,
        error: String? = null,
    ) = DavAccountResponse(
        id = id,
        name = name,
        discoveryUrl = "https://dav.example.org/",
        username = "alex",
        isActive = true,
        state = state,
        stateError = error,
        lastPolledAt = "2027-01-15T07:58:00+00:00",
        collections =
            (1..7).map { DavCollectionSummary("c$it", DavCollectionKind.Calendar, "C$it", null, true, 3) } +
                (1..2).map { DavCollectionSummary("b$it", DavCollectionKind.Addressbook, "B$it", null, true, 3) },
        createdAt = "2026-01-01T00:00:00+00:00",
        updatedAt = "2026-01-01T00:00:00+00:00",
    )

    private val servers =
        CalendarServersState(
            servers =
                listOf(
                    server("climbing", "Climbing club", DavAccountState.Error, "401 Unauthorized: sign-in refused"),
                    server("home", "Home server", DavAccountState.Error, "fetch failed"),
                    server("nextcloud", "Nextcloud", DavAccountState.Active),
                ),
        )

    private fun showServers(
        state: CalendarServersState = servers,
        onChangePassword: suspend (String, String) -> String? = { _, _ -> null },
    ) = show {
        CalendarServersScreen(
            state = state,
            rows = state.rows(now),
            callbacks =
                CalendarServersCallbacks(
                    onSyncNow = { done += "sync:$it" },
                    onChangePassword = onChangePassword,
                    onRetry = { done += "retry" },
                ),
            onBack = {},
        )
    }

    @Test
    fun theServersShowTheirStateWithChangePasswordOnlyWhereTheSignInWasRefused() {
        showServers()
        everyLook("c8-4-servers")
        compose.onNodeWithText("2 calendars", substring = true).assertDoesNotExist()
        compose.onNodeWithText("7 calendars, 2 address books · synced 2 min ago").assertIsDisplayed()
        compose.onNodeWithText("The server refused the sign-in: 401 Unauthorized: sign-in refused").assertIsDisplayed()
        compose.onNodeWithText("The server cannot be reached. It is tried again by itself.").assertIsDisplayed()
        compose.onNodeWithText("Change password").assertIsDisplayed()
        compose.onNodeWithTag(CalendarServersTags.action("home")).assertTextEquals("Sync now").performClick()
        compose.onNodeWithTag(CalendarServersTags.action("nextcloud")).performClick()
        assertEquals(listOf("sync:home", "sync:nextcloud"), done)
    }

    @Test
    fun aRefusedPasswordStaysTypedBesideTheServersReason() {
        val sent = mutableListOf<String>()
        showServers(onChangePassword = { _, password ->
            sent += password
            "The password was not changed: Sign-in refused by the server"
        })
        compose.onNodeWithTag(CalendarServersTags.action("climbing")).performClick()
        compose.onNodeWithTag(CalendarServersTags.password("climbing")).performTextInput("hunter2")
        compose.onNodeWithTag(CalendarServersTags.save("climbing")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("The password was not changed: Sign-in refused by the server").assertIsDisplayed()
        compose.onNodeWithTag(CalendarServersTags.password("climbing")).assertIsDisplayed()
        compose.onNodeWithTag(CalendarServersTags.save("climbing")).assertIsDisplayed()
        assertEquals(listOf("hunter2"), sent)
        picture("c8-4-password-refused")
    }

    @Test
    fun theBarCarriesTodaysDayAndTheWaitingInvitationsInAmber() {
        show {
            ShellBar(
                RootArea.Calendar,
                dayOfMonth = 22,
                invitations = 4,
                mailDot = true,
                onTap = { done += it.name },
            )
        }
        compose.onNodeWithTag(ShellTags.BADGE, useUnmergedTree = true).assertIsDisplayed()
        everyLook("bar")
        compose.onNodeWithTag(ShellTags.tab(RootArea.Contacts)).performClick()
        assertEquals(listOf("Contacts"), done)
    }

    /** The dot comes and goes without moving anything in the bar, and the tab says it in words while it shows. */
    @Test
    fun theMailTabsDotMovesNothingAndIsReadWithTheTab() {
        var dot by mutableStateOf(false)
        show { ShellBar(RootArea.Calendar, dayOfMonth = 22, invitations = 4, mailDot = dot, onTap = {}) }
        val mail = ShellTags.tab(RootArea.Mail)

        fun bounds() =
            (listOf(ShellTags.BAR) + RootArea.entries.map(ShellTags::tab)).map {
                compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot
            }
        compose.onNodeWithTag(ShellTags.MAIL_DOT, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(mail).assert(hasContentDescription("Mail, new notifications").not())
        // The Calendar tab's count is read with the tab, as TalkBack meets it on the item.
        compose
            .onNodeWithTag(ShellTags.tab(RootArea.Calendar))
            .assert(hasContentDescription("Calendar, 4 invitations wait"))
        val without = bounds()

        dot = true
        compose.waitForIdle()
        compose.onNodeWithTag(ShellTags.MAIL_DOT, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag(mail).assert(hasContentDescription("Mail, new notifications"))
        assertEquals("the bar and every tab stay where they were", without, bounds())

        dot = false
        compose.waitForIdle()
        compose.onNodeWithTag(ShellTags.MAIL_DOT, useUnmergedTree = true).assertDoesNotExist()
        assertEquals(without, bounds())
    }
}
