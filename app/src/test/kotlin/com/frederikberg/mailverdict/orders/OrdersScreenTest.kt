package com.frederikberg.mailverdict.orders

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderListResponse
import com.frederikberg.mailverdict.kit.fixtures.OrderFixtures
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.orders.OrderAction
import com.frederikberg.mailverdict.kit.orders.OrderDetailState
import com.frederikberg.mailverdict.kit.orders.OrderKindFilter
import com.frederikberg.mailverdict.kit.orders.OrderListState
import com.frederikberg.mailverdict.kit.orders.OrderUploadRow
import com.frederikberg.mailverdict.kit.orders.OrderViewState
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
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class OrdersScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private val activity =
        ContractJson
            .decodeFromString(
                OrderListResponse.serializer(),
                OrderFixtures.activityPage,
            ).items
    private val tickets = ContractJson.decodeFromString(OrderListResponse.serializer(), OrderFixtures.ticketPage).items
    private val train = ContractJson.decodeFromString(OrderDetail.serializer(), OrderFixtures.trainDetail)

    private val callbacks =
        OrdersCallbacks(
            onBack = { events += "back" },
            onOpen = { events += "open:$it" },
            onQuery = { events += "query:$it" },
            onKind = { events += "kind:$it" },
            onToggleOpen = { events += "open-chip" },
            onToggleFavorites = { events += "favorites-chip" },
            onRefresh = { events += "refresh" },
            onRetry = { events += "retry" },
            onLoadMore = { events += "more" },
            onAction = { action, item -> events += "action:$action:${item.id}" },
            onTakeOverHeld = { events += "take-over" },
            onAtTop = {},
            onTodayJumpTaken = { events += "today-taken" },
            onToday = { events += "today" },
            onAddFile = { events += "add-file" },
            onAddPhoto = { events += "add-photo" },
            onCatchUp = { events += "catch-up" },
        )

    private fun showList(
        state: OrderListState,
        offline: OfflineNotice? = null,
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                OrdersScreen(
                    state,
                    "",
                    offline,
                    refreshing = false,
                    snackbar = SnackbarHostState(),
                    callbacks = callbacks,
                )
            }
        }
    }

    @Test
    fun theActivityListShowsEachOrderWithItsMarksAndChips() {
        showList(OrderListState(rows = activity, hasLoaded = true, owesTodayJump = false, today = OrderFixtures.TODAY))

        compose.onNodeWithText("Wireless headphones").assertIsDisplayed()
        compose.onNodeWithText("3 mails · 1 file").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/orders-list.png")

        compose.onNodeWithTag(OrdersTags.row(OrderFixtures.HEADPHONES)).performClick()
        compose.onNodeWithTag(OrdersTags.kind(OrderKindFilter.Tickets.name)).performClick()
        compose.onNodeWithTag(OrdersTags.CHIP_FAVORITES).performClick()
        assertEquals(
            listOf("open:${OrderFixtures.HEADPHONES}", "kind:Tickets", "favorites-chip"),
            events,
        )
    }

    @Test
    fun aLongPressOffersTheActionsAndASwipeClosesTheOrder() {
        showList(OrderListState(rows = activity, hasLoaded = true, owesTodayJump = false, today = OrderFixtures.TODAY))

        compose.onNodeWithTag(OrdersTags.row(OrderFixtures.HEADPHONES)).performTouchInput { longClick() }
        compose.onNodeWithText("Add no more mail").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/orders-row-menu.png")
        compose.onNodeWithTag(OrdersTags.action(OrderAction.Delete)).performClick()
        compose.onNodeWithTag(OrdersTags.swipe(OrderFixtures.GROCERIES)).performTouchInput { swipeRight() }
        compose.waitForIdle()

        assertEquals(
            listOf("action:Delete:${OrderFixtures.HEADPHONES}", "action:Close:${OrderFixtures.GROCERIES}"),
            events,
        )
    }

    @Test
    fun ticketsReadAsATimelineThatOpensOnToday() {
        var state by mutableStateOf(
            OrderListState(
                view = OrderViewState(OrderKindFilter.Tickets),
                rows = tickets,
                hasLoaded = true,
                owesTodayJump = true,
                today = OrderFixtures.TODAY,
            ),
        )
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                OrdersScreen(
                    state,
                    "",
                    null,
                    refreshing = false,
                    snackbar = SnackbarHostState(),
                    callbacks =
                        OrdersCallbacks(
                            onBack = {},
                            onOpen = {},
                            onQuery = {},
                            onKind = {},
                            onToggleOpen = {},
                            onToggleFavorites = {},
                            onRefresh = {},
                            onRetry = {},
                            onLoadMore = {},
                            onAction = { _, _ -> },
                            onTakeOverHeld = {},
                            onAtTop = {},
                            onTodayJumpTaken = {
                                events += "today-taken"
                                state = state.copy(owesTodayJump = false)
                            },
                            onToday = {},
                            onAddFile = {},
                            onAddPhoto = {},
                            onCatchUp = {},
                        ),
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(OrdersTags.TODAY_MARKER).assertIsDisplayed()
        compose.onNodeWithTag(OrdersTags.TODAY).assertIsDisplayed()
        assertEquals(listOf("today-taken"), events)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/orders-timeline.png")
    }

    @Test
    fun aViewWithNothingInItSaysSoInItsOwnWords() {
        showList(
            OrderListState(
                view = OrderViewState(OrderKindFilter.Tickets, open = true),
                hasLoaded = true,
                today = OrderFixtures.TODAY,
            ),
            offline = OfflineNotice("Offline · Saved 5 min ago"),
        )
        compose.onNodeWithText("No open tickets").assertIsDisplayed()
        compose.onNodeWithTag(OrdersTags.OFFLINE).assertIsDisplayed()
    }

    private val detailCallbacks =
        OrderDetailCallbacks(
            onBack = { events += "back" },
            onRetry = { events += "retry" },
            onAction = { events += "action:$it" },
            onKind = { events += "kind:${it.raw}" },
            onOpenCode = { events += "code:${it.id}" },
            onFact = { events += "fact:${it.label}" },
            onCopyFact = { events += "copy:${it.label}" },
            onOpenDocument = { events += "document:${it.filename}" },
            onDeleteDocument = { events += "delete:${it.filename}" },
            onDismissUpload = { events += "dismiss:$it" },
            onAddFile = { events += "add-file" },
            onAddPhoto = { events += "add-photo" },
            onOpenMail = { events += "mail:${it.key}" },
            onRemoveMail = { events += "remove:${it.key}" },
        )

    /** A checkerboard standing in for the server's PNG. */
    private fun fakeCode(): ByteArray {
        val bitmap = Bitmap.createBitmap(21, 21, Bitmap.Config.ARGB_8888)
        for (x in 0 until 21) {
            for (y in 0 until 21) {
                bitmap.setPixel(
                    x,
                    y,
                    if ((x / 3 + y / 3) % 2 ==
                        0
                    ) {
                        -0x1000000
                    } else {
                        -1
                    },
                )
            }
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun showDetail(state: OrderDetailState) {
        val png = fakeCode()
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                OrderDetailScreen(state, OrderFixtures.TODAY, null, SnackbarHostState(), codeImage = {
                    png
                }, callbacks = detailCallbacks)
            }
        }
    }

    @Test
    fun theDetailShowsTheCodeFactsDocumentsAndMails() {
        showDetail(
            OrderDetailState(
                order = train,
                uploads =
                    listOf(
                        OrderUploadRow(
                            "u1",
                            "receipt.heic",
                            OrderUploadRow.Phase.Failed("The file could not be read."),
                        ),
                    ),
            ),
        )
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/order-detail.png")

        compose.onNodeWithTag(OrdersTags.code(OrderFixtures.TRAIN_CODE)).performClick()
        compose.onNodeWithText("QX7P2M").performClick()
        compose.onNodeWithText("QX7P2M").performTouchInput { longClick() }
        compose.onNodeWithText("Amount").assertIsDisplayed()
        compose.onNodeWithTag(OrdersTags.document("00000000-0000-4000-8000-0000000007e1")).performClick()
        compose.onNodeWithTag(OrdersTags.deleteDocument("00000000-0000-4000-8000-0000000007e2")).performClick()

        assertEquals(
            listOf(
                "code:${OrderFixtures.TRAIN_CODE}",
                "fact:Booking",
                "copy:Booking",
                "document:ticket-QX7P2M.pdf",
                "delete:seat-plan.jpg",
            ),
            events,
        )
    }

    @Test
    fun aGoneMailCannotBeOpenedButCanBeRemoved() {
        showDetail(OrderDetailState(order = train))
        val gone = "00000000-0000-4000-8000-0000000007d2"
        compose
            .onNode(hasScrollToNodeAction() and hasParent(hasTestTag(OrdersTags.DETAIL)))
            .performScrollToNode(hasTestTag(OrdersTags.mail(gone)))
        compose.onNodeWithTag(OrdersTags.mail(gone)).performClick()
        compose.onNodeWithTag(OrdersTags.removeMail(gone)).performClick()
        compose.onNodeWithTag(OrdersTags.mail("00000000-0000-4000-8000-0000000007d1")).performClick()

        assertEquals(listOf("remove:$gone", "mail:00000000-0000-4000-8000-0000000007d1"), events)
    }

    @Test
    fun theOptionsMenuOffersTheActionsAndTheKind() {
        showDetail(OrderDetailState(order = train))
        compose.onNodeWithTag(OrdersTags.OPTIONS).performClick()
        compose.onNodeWithText("Unfavorite").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/order-options.png")
        compose.onNodeWithTag("order-kind-other").performClick()
        assertEquals(listOf("kind:other"), events)
    }

    @Test
    fun aCodeShowsFullscreenAtFullBrightnessAndGivesTheBrightnessBack() {
        val png = fakeCode()
        val code = train.facts.first { it.code != null }
        var shown by mutableStateOf(true)
        val window = compose.activity.window
        val before = window.attributes.screenBrightness
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                if (shown) OrderCodeScreen(code, train.merchant, { png }, onClose = { shown = false })
            }
        }
        compose.waitForIdle()

        assertEquals(1f, window.attributes.screenBrightness)
        assertTrue(window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/order-code.png")

        compose.onNodeWithTag(OrdersTags.CODE_CLOSE).performClick()
        compose.waitForIdle()
        assertEquals(before, window.attributes.screenBrightness)
        assertEquals(0, window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
