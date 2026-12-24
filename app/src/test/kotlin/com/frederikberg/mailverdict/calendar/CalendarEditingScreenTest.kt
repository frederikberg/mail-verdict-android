package com.frederikberg.mailverdict.calendar

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.EventForm
import com.frederikberg.mailverdict.kit.calendar.EventFormStore
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.EventQuestion
import com.frederikberg.mailverdict.kit.calendar.FixtureCalendarWrites
import com.frederikberg.mailverdict.kit.calendar.GuestPicker
import com.frederikberg.mailverdict.kit.calendar.MemoryEventDrafts
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.calendar.NoCalendarCopy
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth

/**
 * Creating and changing events, drawn from the fixtures through the real calendar store and the kit's quick
 * sheet and form stores: the quick sheet (`c4-*`), the full form (`c5-*`) and the one question (`c7-2` to
 * `c7-4`), recorded for a person to compare with the design's screens and the iPhone's pictures of the same
 * ids; and what each says and does. The moment is the iPhone's: Wednesday 23 December 2026, 14:02 in Berlin.
 * `-dark`, `-larger` (1.5x text), `-large` (2x) and `-360` (a 360 dp wide phone) say how a picture differs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarEditingScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = CalendarTestData.today
    private val now = CalendarTestData.now
    private val zone = CalendarTestData.zone
    private val clock = CalendarClock(zone, clock24 = true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun store(): CalendarStore {
        val store =
            CalendarStore(
                // The fixture run's own backend: a write is kept and shows, as on a server.
                FixtureCalendarWrites(
                    ApiCalendarBackend(CalendarTestData.api(Fixtures.calendarAndContactRoutes(now, zone))),
                ),
                NoCalendarCopy,
                scope,
                { zone },
                { today },
                { now.toEpochMilli() },
            )
        runBlocking {
            store.open()
            withTimeout(10_000) {
                store.state.first { it.status(YearMonth.from(today)) is MonthStatus.Loaded && it.settings != null }
            }
        }
        return store
    }

    private fun quick(
        store: CalendarStore,
        context: QuickEventStore.Context = QuickEventStore.Context(),
        line: String? = null,
    ): QuickEventStore {
        val sheet = QuickEventStore(context, store, MemoryEventDrafts(), scope, { now }, { clock }, 1)
        runBlocking {
            sheet.open()
            line?.let(sheet::setLine)
        }
        return sheet
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-$name.png")

    private fun captureScreen(name: String) = captureScreenRoboImage("build/outputs/roborazzi/calendar-$name.png")

    private var lookDark by mutableStateOf(false)
    private var lookScale by mutableStateOf<Float?>(null)
    private var scene by mutableStateOf<(@Composable () -> Unit)?>(null)
    private var started = false

    /** Shows [content] in the one composition a test may set, in the look asked for. */
    private fun present(
        dark: Boolean,
        fontScale: Float?,
        content: @Composable () -> Unit,
    ) {
        lookDark = dark
        lookScale = fontScale
        scene = content
        if (!started) {
            started = true
            compose.setContent { Look(lookDark, lookScale) { scene?.invoke() } }
        }
    }

    @Composable
    private fun Look(
        dark: Boolean,
        fontScale: Float?,
        content: @Composable () -> Unit,
    ) {
        MailVerdictTheme(darkTheme = dark, dynamicColor = false) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                content()
            }
        }
    }

    /** The List of [store] with [sheet]'s content over it in a sheet-shaped frame: the List dimmed, the sheet at the bottom with its handle. */
    @OptIn(ExperimentalMaterial3Api::class)
    private fun showSheet(
        store: CalendarStore,
        sheet: QuickEventStore,
        dark: Boolean = false,
        fontScale: Float? = null,
        callbacks: QuickSheetCallbacks = callbacks(sheet),
        /** The sheet's height above a keyboard on a phone on its side, its 48 dp handle included. */
        room: Dp? = null,
        /** The platform sheet's own frame: its handle and the window's insets padded, as [sheetOnDevice] sets them. */
        asOnDevice: Boolean = false,
    ) {
        present(dark, fontScale) {
            hostView = LocalView.current
            Box(Modifier.fillMaxSize()) {
                val calendar by store.state.collectAsState()
                CalendarScreen(
                    calendarScreenState(
                        calendar,
                        CalendarListModel.of(calendar, now, zone, today),
                        now,
                        zone,
                        today,
                        Reachability.Online,
                    ),
                    CalendarCallbacks({}, {}, {}, {}, {}, {}, {}, {}, onCreate = {}),
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                ) {
                    Column(
                        when {
                            asOnDevice ->
                                Modifier
                                    .fillMaxHeight()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                            room != null -> Modifier.height(room)
                            else -> Modifier
                        },
                    ) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            BottomSheetDefaults.DragHandle()
                        }
                        val state by sheet.state.collectAsState()
                        QuickEventContent(
                            QuickSheetView.of(sheet, state) { reminder, allDay ->
                                EventPage.reminderText(reminder, clock, today, allDay)
                            },
                            callbacks,
                            rememberCalendarColors(),
                            clock24 = true,
                            focusOnOpen = false,
                        )
                    }
                }
                // The keyboard the insets stand for, so a picture shows what the person sees above it.
                if (asOnDevice) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(keyboardShown)
                            .background(Color(0xFFD0D3DA)),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private var keyboardShown by mutableStateOf(0.dp)

    private val events = mutableListOf<String>()

    private fun callbacks(sheet: QuickEventStore) =
        QuickSheetCallbacks(
            onLine = sheet::setLine,
            onAdd = { runBlocking { sheet.add() } },
            onTakeBack = sheet::takeBack,
            onChip = { events += "chip:$it" },
            onInvite = sheet::invitePerson,
            onUseEarlier = sheet::useEarlierDraft,
            onUndo = { runBlocking { sheet.undo() } },
            onMore = { events += "more" },
        )

    // C4: the quick sheet

    @Test
    fun theLineIsReadAndShownBeforeItIsSaved() {
        val store = store()
        val sheet = quick(store, line = "Lunch with Lena tomorrow 12:30 at Pizzeria Roma")
        showSheet(store, sheet)
        compose.onNodeWithText("Lunch with Lena").assertIsDisplayed()
        compose.onNodeWithText("Tomorrow, Thu 24 Dec").assertIsDisplayed()
        compose.onNodeWithText("12:30 – 13:00").assertIsDisplayed()
        assertNoLineStartsWithASeparator("Tomorrow, Thu 24 Dec")
        compose.onNodeWithTag(QuickSheetTags.takeBack("tomorrow")).assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.ADD).assertIsEnabled()
        capture("c4-1")
    }

    /** A hardware keyboard's Enter adds, as the on-screen keyboard's Done does, and the next line starts empty. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun enterOnAHardwareKeyboardAdds() {
        val store = store()
        val sheet = quick(store, line = "Haircut tomorrow 10:00")
        showSheet(store, sheet)
        compose.onNodeWithTag(QuickSheetTags.LINE).performClick()
        compose.onNodeWithTag(QuickSheetTags.LINE).performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()
        assertEquals(
            "Added: Haircut, Thu 24 Dec, 10:00",
            sheet.state.value.added
                ?.message,
        )
        assertEquals("", sheet.state.value.line)
    }

    @Test
    fun theSheetLooksTheSameInDarkAndAtLargeTextAndOnANarrowPhone() {
        val store = store()
        val sheet = quick(store, line = "Lunch with Lena tomorrow 12:30 at Pizzeria Roma")
        showSheet(store, sheet, dark = true)
        capture("c4-1-dark")
        showSheet(store, sheet, fontScale = 1.5f)
        capture("c4-1-larger")
        showSheet(store, sheet, fontScale = 2f)
        capture("c4-1-large")
    }

    @Config(qualifiers = "en-rGB-w360dp-h780dp-xxhdpi")
    @Test
    fun aNarrowPhoneKeepsEveryPartOfThePreview() {
        val store = store()
        val sheet = quick(store, line = "Lunch with Lena tomorrow 12:30 at Pizzeria Roma")
        showSheet(store, sheet)
        compose.onNodeWithText("Tomorrow, Thu 24 Dec").assertIsDisplayed()
        capture("c4-1-360")
        showSheet(store, sheet, fontScale = 1.3f)
        capture("c4-1-360-1.3")
        assertEveryChipWhole()
    }

    /** Every chip lies inside the sheet's width: none is cut at the edge ("3" for 30 min, "Le" for Length). */
    private fun assertEveryChipWhole() {
        val width = compose.onRoot().getBoundsInRoot().right
        for (chip in QuickEventStore.Chip.entries) {
            val nodes = compose.onAllNodesWithTag(QuickSheetTags.chip(chip)).fetchSemanticsNodes()
            for (node in nodes) {
                val bounds = node.boundsInRoot
                assertTrue(
                    "$chip ends at ${bounds.right} of $width",
                    bounds.right <= with(compose.density) { width.toPx() },
                )
            }
        }
    }

    /** On its side with the keyboard up, an add still says so beside the line: "Added: …" outranks the chips. */
    @Config(qualifiers = "en-rGB-w844dp-h390dp-xxhdpi")
    @Test
    fun onAShortWindowAnAddIsSaidBesideTheLine() {
        val store = store()
        val sheet = quick(store, line = "Gym tomorrow 19:00")
        showSheet(store, sheet, room = 170.dp)
        compose.onNodeWithTag(QuickSheetTags.ADD).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(QuickSheetTags.ADDED).assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.ADD).assertIsDisplayed()
        capture("c4-added-landscape-keyboard")
    }

    /**
     * The phone the sheet was seen on, on its side with the keyboard up: 914 x 411 dp, a 24 dp status bar, a 24 dp
     * navigation bar and a 261 dp keyboard, which the platform sheet pads together with its 48 dp handle. That leaves
     * the content 78 dp, less than the line and an "Added: ..." row above it: the add is said in the line itself.
     */
    @Config(qualifiers = "en-rGB-w914dp-h411dp-xxhdpi")
    @Test
    fun onAPhoneOnItsSideWithTheKeyboardUpAnAddIsSaidWithItsUndo() {
        val store = store()
        val sheet = quick(store, line = "Gym 19:00")
        showSheet(store, sheet, asOnDevice = true)
        sheetOnDevice(status = 24.dp, navigation = 24.dp, keyboard = 261.dp)
        compose.onNodeWithTag(QuickSheetTags.LINE).assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.ADD).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(QuickSheetTags.ADDED, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Added: Gym, Wed 23 Dec, 19:00", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.UNDO).assertIsDisplayed()
        assertInsideTheSheet(QuickSheetTags.UNDO, keyboard = 261.dp)
        capture("c4-added-landscape-keyboard-device")
        compose.onNodeWithTag(QuickSheetTags.UNDO).performClick()
        compose.waitForIdle()
        assertEquals("Gym 19:00", sheet.state.value.line)
    }

    /** The window's insets as a phone hands them over with the keyboard up. */
    private fun sheetOnDevice(
        status: Dp,
        navigation: Dp,
        keyboard: Dp,
    ) {
        fun px(dp: Dp) = with(compose.density) { dp.roundToPx() }
        val insets =
            WindowInsetsCompat
                .Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(status), 0, 0))
                .setVisible(WindowInsetsCompat.Type.statusBars(), true)
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, px(navigation)))
                .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px(keyboard)))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(checkNotNull(hostView), insets) }
        keyboardShown = keyboard
        compose.waitForIdle()
    }

    /** [tag] ends above the keyboard: a displayed-assertion does not see what the sheet's height cuts off. */
    private fun assertInsideTheSheet(
        tag: String,
        keyboard: Dp,
    ) {
        val bottom = compose.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().bottom
        val keyboardTop = compose.onRoot().getBoundsInRoot().bottom - keyboard
        assertTrue("$tag ends at $bottom, the keyboard starts at $keyboardTop", bottom <= keyboardTop)
    }

    /**
     * A phone on its side with the keyboard up leaves the sheet a strip: the line being typed and its add button
     * stay in it, the chips give way first, and what was read scrolls in what is left.
     */
    @Config(qualifiers = "en-rGB-w844dp-h390dp-xxhdpi")
    @Test
    fun onAShortWindowTheLineAndItsAddButtonStayInSight() {
        val store = store()
        val sheet = quick(store, line = "Lunch with Lena tomorrow 12:30 at Pizzeria Roma")
        showSheet(store, sheet)
        compose.onNodeWithTag(QuickSheetTags.chip(QuickEventStore.Chip.More)).assertIsDisplayed()
        capture("c4-1-landscape")
        showSheet(store, sheet, room = 170.dp)
        compose.onNodeWithTag(QuickSheetTags.LINE).assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.ADD).assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.chip(QuickEventStore.Chip.Day)).assertIsNotDisplayed()
        capture("c4-1-landscape-keyboard")
    }

    @Test
    fun returnAddsTheEventStaysAndOffersUndo() {
        val store = store()
        val sheet =
            quick(
                store,
                QuickEventStore.Context(day = today.plusDays(1)),
                line = "Lunch with Lena 12:30 at Pizzeria Roma",
            )
        showSheet(store, sheet)
        compose.onNodeWithTag(QuickSheetTags.ADD).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(QuickSheetTags.ADDED).assertIsDisplayed()
        compose.onNodeWithText("Added: Lunch with Lena, Thu 24 Dec, 12:30").assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.UNDO).assertIsDisplayed()
        compose.onNodeWithText("New event on Thu 24 Dec").assertIsDisplayed()
        compose.onNodeWithTag(QuickSheetTags.ADD).assertIsNotEnabled()
        capture("c4-2")
        showSheet(store, sheet, dark = true)
        capture("c4-2-dark")
    }

    /** A "·" between the preview's parts stands only between two parts on one line, never at the start of one. */
    private fun assertNoLineStartsWithASeparator(first: String) {
        val start =
            compose
                .onNodeWithText(first)
                .fetchSemanticsNode()
                .boundsInRoot.left
        val separators = compose.onAllNodes(hasText("·")).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
        for (separator in separators) {
            assertTrue("a \"·\" starts a line at ${separator.boundsInRoot}", separator.boundsInRoot.left > start + 1f)
        }
    }

    @Test
    fun germanWordsAreReadOnEveryPhone() {
        val store = store()
        showSheet(store, quick(store, line = "Zahnarzt Mi 15 Uhr 45min"))
        compose.onNodeWithText("15:00 – 15:45").assertIsDisplayed()
        capture("c4-3")
    }

    @Test
    fun aPersonIsNamedAndInvitedOnlyByTheirOwnTap() {
        val store = store()
        val sheet =
            quick(
                store,
                QuickEventStore.Context(person = EventForm.Guest("lena.hofmann@example.com", "Lena Hofmann")),
            )
        runBlocking { sheet.setLine("Climbing with Lena") }
        showSheet(store, sheet)
        compose.onNodeWithText("Lena Hofmann is not a guest").assertIsDisplayed()
        capture("c4-5")
        compose.onNodeWithTag(QuickSheetTags.INVITE).performClick()
        compose.waitForIdle()
        assertEquals(listOf("lena.hofmann@example.com"), sheet.form().guests.map { it.email })
    }

    @Test
    fun anEarlierDraftIsOfferedNotLost() {
        val store = store()
        val drafts = MemoryEventDrafts()
        val first = QuickEventStore(QuickEventStore.Context(), store, drafts, scope, { now }, { clock }, 1)
        runBlocking {
            first.open()
            first.setLine("Call plumber about the boiler fri")
            first.flushDraft()
        }
        val lena =
            QuickEventStore(
                QuickEventStore.Context(
                    person = EventForm.Guest("lena.hofmann@example.com", "Lena Hofmann"),
                ),
                store,
                drafts,
                scope,
                {
                    now
                },
                { clock },
                1,
            )
        runBlocking { lena.open() }
        showSheet(store, lena)
        compose.onNodeWithTag(QuickSheetTags.EARLIER).assertIsDisplayed()
        capture("c4-earlier")
        compose.onNodeWithTag(QuickSheetTags.EARLIER_USE).performClick()
        compose.waitForIdle()
        assertEquals("Call plumber about the boiler fri", lena.state.value.line)
    }

    @Test
    fun aRefusalKeepsTheLineAndSaysWhy() {
        val routes =
            Fixtures.calendarAndContactRoutes(now, zone) - "POST /api/calendar/events"
        val store =
            CalendarStore(
                ApiCalendarBackend(
                    CalendarTestData.api(routes),
                ),
                NoCalendarCopy,
                scope,
                { zone },
                { today },
                {
                    now.toEpochMilli()
                },
            )
        runBlocking {
            store.open()
            withTimeout(10_000) { store.state.first { it.settings != null } }
        }
        val sheet = quick(store, line = "Workshop tomorrow 10:00")
        runBlocking { sheet.add() }
        showSheet(store, sheet)
        compose.onNodeWithTag(QuickSheetTags.NOTICE).assertIsDisplayed()
        assertEquals("Workshop tomorrow 10:00", sheet.state.value.line)
        capture("c4-refused")
    }

    // C5: the form

    private fun form(
        store: CalendarStore,
        mode: EventFormStore.Mode,
        drafts: MemoryEventDrafts = MemoryEventDrafts(),
    ): EventFormStore {
        val form = EventFormStore(mode, store, drafts, scope, { now }, { clock }, 1)
        runBlocking { form.open() }
        return form
    }

    private fun showForm(
        store: CalendarStore,
        form: EventFormStore,
        dark: Boolean = false,
        fontScale: Float? = null,
        callbacks: EventFormCallbacks = formCallbacks(form),
        obstacle: ReminderObstacle? = null,
    ) {
        present(dark, fontScale) {
            val state by form.state.collectAsState()
            val calendar by store.state.collectAsState()
            hostView = LocalView.current
            EventFormScreen(
                EventFormView.of(form, state, calendar, clock, today, clock24 = true, obstacle),
                callbacks,
                guestsPage = { onBack ->
                    val picker = remember { GuestPicker(state.form.guests) {} }
                    val picked by picker.state.collectAsState()
                    GuestPickerContent(picker, picked, "", {}, emptyList(), null, null, onBack)
                },
            )
        }
        compose.waitForIdle()
    }

    private var hostView: View? = null

    /** The window as a phone draws it edge to edge: a status bar of [top] over the screen's top. */
    private fun statusBar(top: Dp) {
        val px = with(compose.density) { top.roundToPx() }
        val insets =
            WindowInsetsCompat
                .Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
                .setVisible(WindowInsetsCompat.Type.statusBars(), true)
                .build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(checkNotNull(hostView), insets) }
        compose.waitForIdle()
    }

    private fun assertBelow(
        tag: String,
        top: Dp,
    ) {
        val bounds = compose.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()
        assertTrue("$tag starts at ${bounds.top}, under a status bar of $top", bounds.top >= top)
    }

    private fun formCallbacks(form: EventFormStore) =
        EventFormCallbacks(
            onClose = { events += "close" },
            onDiscard = { events += "discard" },
            onSave = { events += "save" },
            onTitle = form::setTitle,
            onAllDay = form::setAllDay,
            onRemoveReminder = form::removeReminder,
            onAddReminder = { reminder -> form.update { it.copy(reminders = it.reminders + reminder) } },
            onUndoRemoval = form::undoRemoval,
            onDiscardRestored = form::discardRestored,
        )

    private val review get() = EventKey(EventFixtures.DESIGN_REVIEW, null)

    private fun reviewOccurrence(store: CalendarStore): EventKey =
        store.state.value.events.values
            .flatten()
            .first {
                it.objectId.equals(EventFixtures.DESIGN_REVIEW, true) &&
                    LocalDate.parse(it.dtstart.take(10)) == today
            }.let(EventKey::of)

    @Test
    fun theEditFormShowsWhenTheEventIsAndSavesOnlyOnceSomethingChanged() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        showForm(store, form)
        compose.onNodeWithText("Edit event").assertIsDisplayed()
        compose.onNodeWithTag(EventFormTags.START_DAY).assertIsDisplayed()
        compose.onNodeWithText("11:00").assertIsDisplayed()
        compose.onNodeWithText("12:30").assertIsDisplayed()
        compose.onNodeWithTag(EventFormTags.SAVE).assertIsNotEnabled()
        capture("c5-1")
        showForm(store, form, dark = true)
        capture("c5-1-dark")
        showForm(store, form, fontScale = 1.5f)
        capture("c5-1-larger")
        showForm(store, form, fontScale = 2f)
        capture("c5-1-large")
    }

    /**
     * Custom… under Add reminder: a page of the form's own where the number is typed and a unit picked, the
     * reminder in words before Add, then a line of the form like any other, with the form where it was.
     */
    @Test
    fun aCustomReminderIsTypedAndSaysWhatItWillBeBeforeItIsAdded() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        showForm(store, form)
        compose.onNodeWithTag(EventFormTags.ADD_REMINDER).performScrollTo().performClick()
        compose.onNodeWithTag(EventFormTags.option("Custom…")).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CustomReminderTags.AMOUNT).performTextReplacement("45")
        compose.onNodeWithTag(CustomReminderTags.unit(1)).performClick()
        compose.onNodeWithTag(CustomReminderTags.WORDS).assertTextEquals("45 min before")
        capture("c5-custom-reminder")
        compose.onNodeWithTag(CustomReminderTags.AMOUNT).performTextReplacement("")
        compose.onNodeWithTag(CustomReminderTags.ADD).assertIsNotEnabled()
        compose.onNodeWithTag(CustomReminderTags.AMOUNT).performTextReplacement("3")
        compose.onNodeWithTag(CustomReminderTags.unit(1440)).performClick()
        compose.onNodeWithTag(CustomReminderTags.WORDS).assertTextEquals("3 days before")
        compose.onNodeWithTag(CustomReminderTags.ADD).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CustomReminderTags.PAGE).assertDoesNotExist()
        assertTrue(
            form.state.value.form.reminders
                .contains(EventReminder(offsetMinutes = -3 * 1440)),
        )
        compose.onNodeWithText("3 days before").assertExists()
    }

    /**
     * Every page the form opens keeps its controls below the status bar, as the form's own bar does: Guests (the
     * picker the quick sheet also shows, where the sheet supplies the room) and Custom reminder.
     */
    @Test
    fun everyPageOfTheFormKeepsItsControlsBelowTheStatusBar() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        showForm(store, form)
        statusBar(40.dp)
        assertBelow(EventFormTags.CLOSE, 40.dp)
        compose.onNodeWithTag(EventFormTags.GUESTS).performScrollTo().performClick()
        compose.waitForIdle()
        // A phone hands every new layout the same bars; the test's window has to be told again.
        statusBar(40.dp)
        assertBelow(EventEditTags.GUESTS_BACK, 40.dp)
        capture("c5-guests-status-bar")
        compose.onNodeWithTag(EventEditTags.GUESTS_BACK).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(EventFormTags.ADD_REMINDER).performScrollTo().performClick()
        compose.onNodeWithTag(EventFormTags.option("Custom…")).performClick()
        compose.waitForIdle()
        statusBar(40.dp)
        assertBelow(CustomReminderTags.AMOUNT, 40.dp)
        compose.onNodeWithText("Custom reminder").assertIsDisplayed()
        assertTrue(compose.onNodeWithText("Custom reminder").getBoundsInRoot().top >= 40.dp)
    }

    @Config(qualifiers = "en-rGB-w360dp-h780dp-xxhdpi")
    @Test
    fun startsAndEndsStayReadableOnANarrowPhone() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        showForm(store, form)
        capture("c5-1-360")
        showForm(store, form, fontScale = 1.3f)
        capture("c5-1-360-1.3")
        showForm(store, form, fontScale = 2f)
        compose.onNodeWithText("12:30").assertIsDisplayed()
        capture("c5-1-360-large")
    }

    @Test
    fun aNewEventFromTheSheetOpensWithEverythingSoFar() {
        val store = store()
        val sheet = quick(store, line = "Lunch with Lena tomorrow 12:30 at Pizzeria Roma")
        val form = form(store, EventFormStore.Mode.New(sheet.prefill))
        showForm(store, form)
        compose.onNodeWithText("New event").assertIsDisplayed()
        compose.onNodeWithTag(EventFormTags.SAVE).assertIsEnabled()
        capture("c5-2")
    }

    /** A form whose reminders this phone will not ring says so under them, as the event's page does. */
    @Test
    fun remindersThisPhoneWillNotRingSaySoInTheForm() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        showForm(store, form, obstacle = ReminderObstacle.OffOnThisPhone)
        compose.onNodeWithText("Reminders are off on this phone.").performScrollTo().assertIsDisplayed()
        capture("c5-1-reminders-off")
    }

    @Test
    fun endsBeforeStartsSaysWhyAndSaveWaits() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        form.update { it.withEnd(it.startDay, 10 * 60) }
        showForm(store, form)
        compose.onNodeWithTag(EventFormTags.ENDS_BEFORE).assertIsDisplayed()
        compose.onNodeWithText("Cannot save yet: Ends before it starts").assertIsDisplayed()
        compose.onNodeWithTag(EventFormTags.SAVE).assertIsNotEnabled()
        capture("c5-3")
    }

    @Test
    fun aRemovedReminderComesBackWithUndoAtTheBottom() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        showForm(store, form)
        compose.onNodeWithTag(EventFormTags.removeReminder(0)).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Reminder removed").assertIsDisplayed()
        capture("c5-removed")
        compose.onNodeWithTag(EventFormTags.BOTTOM_UNDO).performClick()
        compose.waitForIdle()
        assertEquals(1, form.state.value.form.reminders.size)
    }

    @Test
    fun aRestoredDraftSaysWhatWasRestoredAndDiscardCanBeUndone() {
        val store = store()
        val drafts = MemoryEventDrafts()
        val key = reviewOccurrence(store)
        val first = form(store, EventFormStore.Mode.Edit(key), drafts)
        first.update { it.copy(notes = it.notes + "\n\nBring the printouts.") }
        runBlocking { first.flushDraft() }
        val reopened = form(store, EventFormStore.Mode.Edit(key), drafts)
        showForm(store, reopened)
        compose.onNodeWithTag(EventFormTags.RESTORED).assertIsDisplayed()
        capture("c5-6")
        compose.onNodeWithTag(EventFormTags.RESTORED_DISCARD).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Restored changes discarded").assertIsDisplayed()
        capture("c5-discarded")
    }

    @Test
    fun aFormBroughtBackAfterTheProcessEndedShowsWhatWasTypedUnderTheBar() {
        val store = store()
        val drafts = MemoryEventDrafts()
        val prefill = EventForm(title = "Pottery class", startDay = today.plusDays(1))
        val first = form(store, EventFormStore.Mode.New(prefill), drafts)
        first.update { it.withAllDay(false).copy(startMinute = 9 * 60, place = "Old mill") }
        runBlocking { first.flushDraft() }
        val resumed =
            EventFormStore(
                EventFormStore.Mode.New(prefill),
                store,
                drafts,
                scope,
                { now },
                { clock },
                1,
                resumed = true,
            )
        runBlocking { resumed.open() }
        showForm(store, resumed)
        statusBar(24.dp)
        compose.onNodeWithTag(EventFormTags.RESTORED).assertIsDisplayed()
        compose.onNodeWithTag(EventFormTags.EARLIER).assertDoesNotExist()
        compose.onNodeWithText("Old mill").assertIsDisplayed()
        // The notice sits under the bar, whatever place the scrolling form kept.
        val bar = compose.onNodeWithTag(EventFormTags.CLOSE).getBoundsInRoot()
        val note = compose.onNodeWithTag(EventFormTags.RESTORED).getBoundsInRoot()
        assertTrue("${note.top} below ${bar.bottom}", note.top >= bar.bottom)
        capture("c5-restored-after-process-death")
    }

    @Test
    fun theWordsAllDayToggleItAsTheSwitchDoes() {
        val store = store()
        val form = form(store, EventFormStore.Mode.New(EventForm(title = "Gym", startDay = today, allDay = false)))
        showForm(store, form)
        compose.onNodeWithText("All day", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertTrue(form.state.value.form.allDay)
    }

    /** Back pressed while a field holds the cursor asks at once, as the contact form does. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun backWithAFieldInFocusAsksAtOnce() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        form.setTitle("Design review, round three")
        showForm(store, form)
        compose.onNodeWithTag(EventFormTags.TITLE).performClick()
        compose.onNodeWithTag(EventFormTags.TITLE).performKeyInput { pressKey(Key.Back) }
        compose.waitForIdle()
        compose.onNodeWithTag(EventFormTags.DISCARD_QUESTION).assertExists()
        assertTrue("close" !in events)
    }

    @Test
    fun closingWithChangesAsksFirst() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        form.setTitle("Design review, round three")
        showForm(store, form)
        compose.onNodeWithTag(EventFormTags.CLOSE).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(EventFormTags.DISCARD_QUESTION).assertExists()
        assertTrue("nothing closes before the person says so", "close" !in events)
        captureScreen("c5-discard-question")
        compose.onNodeWithTag(EventFormTags.DISCARD).performClick()
        compose.waitForIdle()
        // Discard is its own way out: a form from the quick sheet throws the sheet's line away with it.
        assertEquals("discard", events.last())
    }

    // C7: the one question

    private fun showQuestion(
        question: EventQuestion,
        failure: String? = null,
        fontScale: Float? = null,
    ) {
        present(false, fontScale) {
            EventQuestionDialog(question, busy = false, failure = failure, onAnswer = { mail, whole ->
                events +=
                    "answer:$mail:$whole"
            }) {
                events += "cancel"
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun aChangeToASeriesWithGuestsAsksWhichEventsAndWhetherToMail() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        form.update { it.withStart(it.startDay, 12 * 60) }
        runBlocking { form.save() }
        val question = form.state.value.question!!
        assertEquals("Save this change?", question.title)
        showQuestion(question)
        compose.onNodeWithText("Save and mail 3 guests").assertIsDisplayed()
        captureScreen("c7-2")
        showQuestion(question, fontScale = 2f)
        captureScreen("c7-2-large")
        showQuestion(question)
        compose.onNodeWithTag(EventEditTags.QUESTION_MAIL).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save without mailing").assertIsDisplayed()
        compose.onNodeWithTag(EventEditTags.QUESTION_CONFIRM).performClick()
        assertEquals("answer:false:false", events.last())
    }

    @Test
    fun repeatNeverOnOneOccurrenceSaysItReachesEveryEvent() {
        val store = store()
        val form = form(store, EventFormStore.Mode.Edit(reviewOccurrence(store)))
        form.update { it.copy(rrule = null) }
        runBlocking { form.save() }
        val question = form.state.value.question!!
        showQuestion(question)
        compose.onNodeWithText("Change all events?").assertIsDisplayed()
        captureScreen("c7-series")
    }

    @Test
    fun deleteSaysTheOutcomeInRed() {
        val question =
            EventQuestion(
                EventQuestion.Kind.Delete,
                "Delete this event?",
                "This cannot be undone.",
                null,
                EventQuestion.ScopeChoice("Only this event, 23 Dec", "All events of the series"),
                null,
                EventQuestion.MailPart(
                    3,
                    "Tell the 3 guests by mail",
                    "A cancellation to Mira Klein, Ben Fischer, Ada Lovelace",
                    emptyList(),
                ),
            )
        showQuestion(question)
        compose.onNodeWithText("Delete and mail 3 guests").assertIsDisplayed()
        captureScreen("c7-3")
        showQuestion(question, failure = "Not deleted: the server cannot be reached. Delete again when you are online.")
        captureScreen("c7-3-failed")
    }

    @Test
    fun aNewEventWithGuestsAsksBeforeTheInvitationsGo() {
        val store = store()
        val sheet = quick(store, line = "Workshop tomorrow 10:00")
        sheet.setGuests(
            listOf(
                EventForm.Guest("mira.klein@example.com", "Mira Klein"),
                EventForm.Guest("ben@example.com", "Ben Fischer"),
            ),
        )
        runBlocking { sheet.add() }
        val question = sheet.state.value.question!!
        showQuestion(question)
        compose.onNodeWithText("Save and send").assertIsDisplayed()
        compose.onNodeWithText("Save without sending").performClick()
        assertEquals("answer:false:false", events.last())
        showQuestion(question)
        captureScreen("c7-4")
    }
}
