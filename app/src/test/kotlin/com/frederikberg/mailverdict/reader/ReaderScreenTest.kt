package com.frederikberg.mailverdict.reader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.frederikberg.mailverdict.actions.ActionTags
import com.frederikberg.mailverdict.contract.BodyAppearance
import com.frederikberg.mailverdict.kit.actions.ActionContext
import com.frederikberg.mailverdict.kit.actions.MessageActionSet
import com.frederikberg.mailverdict.kit.actions.UiAction
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.reader.ApiReaderBackend
import com.frederikberg.mailverdict.kit.reader.ReaderPhase
import com.frederikberg.mailverdict.kit.reader.ReaderState
import com.frederikberg.mailverdict.kit.reader.ReaderStore
import com.frederikberg.mailverdict.kit.reader.countLine
import com.frederikberg.mailverdict.ui.clickOnText
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ReaderScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val conversation = "00000000-0000-4000-8000-000000001001"
    private val newsletter = "00000000-0000-4000-8000-000000001002"
    private val longOne = "00000000-0000-4000-8000-000000001005"

    private fun loaded(messageId: String): ReaderState {
        val client = OkHttpClient.Builder().addInterceptor(FixtureInterceptor(Fixtures.routes)).build()
        val api = ApiClient(RequestFactory("https://fixture.invalid", "Test phone") { AuthMode.None }, client)
        val store = ReaderStore(messageId, emptySet(), ApiReaderBackend(api, BodyAppearance.Plain))
        runBlocking { store.load() }
        return store.state.value
    }

    private fun show(
        state: ReaderState,
        offline: OfflineNotice? = null,
        tools: ReaderTools = ReaderTools.None,
        extras: PageExtras = PageExtras(),
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                ReaderScreen(
                    state = state,
                    offline = offline,
                    web = MessageWebContext("https://fixture.invalid", { null }, { events += "navigate:$it" }),
                    onBack = { events += "back" },
                    onRetry = { events += "retry" },
                    onToggle = { events += "toggle:$it" },
                    onShowImages = { events += "images:$it" },
                    onShowFullBody = { events += "full:$it" },
                    onOpenAttachment = { message, attachment ->
                        events +=
                            "attachment:${message.id}:${attachment.filename}"
                    },
                    onDismissNotice = {},
                    tools = tools,
                    extras = extras,
                )
            }
        }
    }

    @Test
    fun theMenuOffersTheAssistantsMailStartersWhereItCanStartAChat() {
        show(loaded(conversation), tools = ReaderTools(onAssistant = { events += it.raw }))

        listOf(
            ReaderTags.ASK_ASSISTANT,
            ReaderTags.SUMMARISE,
            ReaderTags.DRAFT_REPLY,
            ReaderTags.ADD_TO_CALENDAR,
        ).forEach { tag ->
            compose.onNodeWithTag(ReaderTags.MENU).performClick()
            compose.onNodeWithTag(tag).performClick()
        }

        assertEquals(listOf("ask", "summarise", "draft_reply", "add_to_calendar"), events)
    }

    /** With the calendar and contacts areas off the header is text and the menu is the mail app's alone. */
    @Test
    fun withTheAreasOffNoAddressLeadsAnywhereAndTheMenuHasNoAddToContacts() {
        show(loaded(conversation), tools = ReaderTools(onAssistant = { events += it.raw }))

        compose.onNodeWithTag(ReaderTags.address(AddressRole.From, conversation)).assertDoesNotExist()
        compose.onNodeWithTag(ReaderTags.recipients(conversation)).assertDoesNotExist()
        compose.onNodeWithTag(ReaderTags.MENU).performClick()
        compose.onNodeWithTag(ReaderTags.ADD_TO_CALENDAR).assertExists()
        compose.onNodeWithTag(ReaderTags.ADD_TO_CONTACTS).assertDoesNotExist()
    }

    @Test
    fun withTheAreasOnTheSenderAndEachRecipientLeadToTheirMenuAndTheAssistantAddsToContacts() {
        val state = loaded(conversation)
        show(
            state,
            tools = ReaderTools(onAssistant = { events += it.raw }, offersContacts = true),
            extras = PageExtras(onAddress = { _, role, written -> events += "${role.name}:$written" }),
        )

        compose.onNodeWithTag(ReaderTags.address(AddressRole.From, conversation)).performClick()
        val opened = state.messages.first { it.id == conversation }
        val recipient = MailFormat.senderName(opened.toWritten.first())
        compose.onNodeWithTag(ReaderTags.recipients(conversation), useUnmergedTree = true).clickOnText(recipient)
        compose.onNodeWithTag(ReaderTags.MENU).performClick()
        compose.onNodeWithTag(ReaderTags.ADD_TO_CONTACTS).performClick()

        assertEquals(listOf("From:${opened.fromWritten}", "To:${opened.toWritten.first()}", "add_to_contacts"), events)
    }

    @Test
    fun aConversationIsNewestFirstWithOnlyTheOpenedMessageExpanded() {
        val state = loaded(conversation)
        show(state)

        assertEquals(3, state.messages.size)
        compose.onNodeWithText("Hi Alex,", substring = true).assertIsDisplayed()
        compose.onNodeWithText("First draft is in.").assertIsDisplayed()
        compose.onNodeWithText("Can you draft the options?").assertIsDisplayed()
        compose.onNodeWithText("floor-plan.pdf").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reader-conversation.png")
    }

    @Test
    fun tappingAHeaderTogglesItAndAnAttachmentOpens() {
        val state = loaded(conversation)
        show(state)
        compose.onNodeWithTag(ReaderTags.toggle(state.messages.last().id)).performClick()
        compose
            .onNodeWithTag(
                ReaderTags.attachment(
                    state.messages
                        .first()
                        .attachments
                        .first()
                        .id,
                ),
            ).performClick()
        assertEquals(2, events.size)
        assertTrue(events[0].startsWith("toggle:"))
        assertTrue(events[1].endsWith("floor-plan.pdf"))
    }

    @Test
    fun aMessageWithBlockedImagesOffersToShowThem() {
        val state = loaded(newsletter)
        show(state)
        compose.onNodeWithText("Remote images are hidden.").assertIsDisplayed()
        compose.onNodeWithTag(ReaderTags.showImages(newsletter)).performClick()
        assertEquals(listOf("images:$newsletter"), events)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reader-newsletter.png")
    }

    @Test
    fun aVeryLongPlainBodyIsCutAndTheRestIsOneTapAway() {
        val state = loaded(longOne)
        show(state)
        compose.onNodeWithText("The rest of this long message is not shown.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(ReaderTags.showAll(longOne)).performScrollTo().performClick()
        assertEquals(listOf("full:$longOne"), events)
    }

    @Test
    fun aSavedConversationSaysSoInTheCapsule() {
        val state = loaded(conversation)
        val saved = System.currentTimeMillis() - 3 * 3_600_000
        show(state.copy(savedCopyAtMs = saved), OfflineNotice.make(Reachability.ServerUnreachable, saved))
        compose.onNodeWithText("Server unreachable · Saved 3 h ago").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reader-offline.png")
    }

    @Test
    fun aFailureOffersARetryAndLoadingShowsProgress() {
        show(ReaderState(phase = ReaderPhase.Failed("gone"), openedId = "x"))
        compose.onNodeWithText("Could not open this message: gone").assertIsDisplayed()
        compose.onNodeWithTag(ReaderTags.RETRY).performClick()
        assertEquals(listOf("retry"), events)
    }

    /** Several mails here: the bar asks which is meant, and unread ones are marked and unfolded. */
    @Test
    fun inAConversationTheBarOffersThisMailAndAllOfIt() {
        val state = loaded(conversation)
        val second = state.messages[1].id
        val chosen = mutableListOf<UiAction>()
        val context =
            ActionContext(
                isRead = true,
                isStarred = false,
                isInTrash = false,
                isInJunk = false,
                conversationMails = 3,
            )
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                ReaderScreen(
                    state = state.copy(newIds = setOf(second), expandedIds = state.expandedIds + second),
                    offline = OfflineNotice("Mail since 03:02 is still arriving"),
                    web = MessageWebContext("https://fixture.invalid", { null }, {}),
                    onBack = {},
                    onRetry = {},
                    onToggle = {},
                    onShowImages = {},
                    onShowFullBody = {},
                    onOpenAttachment = { _, _ -> },
                    onDismissNotice = {},
                    actions = ReaderActions(emptyFlow(), MessageActionSet.groups(context), { chosen += it }, {}, {}),
                    tools = ReaderTools(paging = ReaderPaging(true, true, {}, {}), onFind = {}),
                    extras = PageExtras(countLine = state.countLine(emptySet())),
                )
            }
        }
        compose.onNodeWithTag(ReaderTags.new(second), useUnmergedTree = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reader-conversation-new.png")
        compose.onNodeWithTag(ReaderTags.ARCHIVE).performClick()
        compose.onNodeWithText("Archive this mail").assertIsDisplayed()
        compose.onNodeWithText("Archive conversation · 3 mails").performClick()
        compose.onNodeWithTag(ReaderTags.DELETE).performClick()
        compose.onNodeWithText("Delete this mail").performClick()
        assertEquals(listOf(UiAction.ArchiveConversation, UiAction.Delete), chosen)
    }

    @Test
    fun theMenuOffersTheSameActionsAsTheListAndReportsTheOneChosen() {
        val state = loaded(conversation)
        val chosen = mutableListOf<UiAction>()
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                ReaderScreen(
                    state = state,
                    offline = null,
                    web = MessageWebContext("https://fixture.invalid", { null }, {}),
                    onBack = {},
                    onRetry = {},
                    onToggle = {},
                    onShowImages = {},
                    onShowFullBody = {},
                    onOpenAttachment = { _, _ -> },
                    onDismissNotice = {},
                    actions =
                        ReaderActions(
                            notices = emptyFlow(),
                            groups =
                                MessageActionSet.groups(
                                    ActionContext(
                                        isRead = true,
                                        isStarred = false,
                                        isInTrash = false,
                                        isInJunk = false,
                                    ),
                                ),
                            onAction = { chosen += it },
                            onUndo = {},
                            onRetryAction = {},
                        ),
                )
            }
        }
        compose.onNodeWithTag(ReaderTags.MENU).performClick()
        compose.onNodeWithText("Mark as unread").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reader-menu.png")
        compose.onNodeWithTag(ActionTags.menu(UiAction.MarkUnread)).performClick()
        compose.onNodeWithTag(ReaderTags.ARCHIVE).performClick()
        compose.onNodeWithTag(ReaderTags.DELETE).performClick()
        assertEquals(listOf(UiAction.MarkUnread, UiAction.Archive, UiAction.Delete), chosen)
    }
}
