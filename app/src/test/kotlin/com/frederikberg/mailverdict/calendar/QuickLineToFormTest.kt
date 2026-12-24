package com.frederikberg.mailverdict.calendar

import com.frederikberg.mailverdict.kit.calendar.EventDraftStorage
import com.frederikberg.mailverdict.kit.calendar.MemoryEventDrafts
import com.frederikberg.mailverdict.kit.calendar.QuickEventDraft
import com.frederikberg.mailverdict.kit.calendar.QuickEventDrafts
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * The line typed in the quick sheet and carried to the full form with More: Discard in the form throws both away,
 * so the next sheet opens empty, also when the app's process ended while the form was open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickLineToFormTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun stop() = scope.cancel()

    private val drafts = MemoryEventDrafts()

    private fun editing(storage: EventDraftStorage = drafts): CalendarEditing {
        val calendar =
            CalendarTestData.opened(CalendarTestData.store(), listOf(YearMonth.from(CalendarTestData.today)))
        return CalendarEditing(calendar, storage, scope) { CalendarTestData.now }
    }

    /** Drafts on a slow disk: writing the quick sheet's line takes a moment, as on a busy phone. */
    private class SlowQuickWrites(
        private val inner: EventDraftStorage,
    ) : EventDraftStorage by inner {
        override suspend fun saveQuick(drafts: QuickEventDrafts) {
            delay(300)
            inner.saveQuick(drafts)
        }
    }

    private suspend fun CalendarEditing.openedSheet(): QuickEventStore {
        openQuick(QuickEventStore.Context())
        val sheet = quick.first { it != null }!!
        withTimeout(5_000) { sheet.state.first { it.isOpen } }
        return sheet
    }

    /** Waits until the kept draft has no line, as the sheet's own writes reach it a moment after the call. */
    private suspend fun lineKept(): String? {
        repeat(50) {
            val line = drafts.loadQuick().current?.line
            if (line == null) return null
            delay(20)
        }
        return drafts.loadQuick().current?.line
    }

    @Test
    fun discardingTheFormThrowsAwayTheLineItCameFrom() =
        runBlocking {
            val editing = editing()
            editing.openedSheet().setLine("Pottery class")
            editing.handQuickToForm()
            editing.formFromQuickFinished()
            assertEquals(null, lineKept())
            editing.closeQuick()
            assertEquals(
                "the next sheet opens empty",
                "",
                editing
                    .openedSheet()
                    .state.value.line,
            )
        }

    @Test
    fun afterTheProcessEndedTheFormsDiscardStillEmptiesTheKeptLine() =
        runBlocking {
            // What a sheet left on disk before the process ended under the form it handed its line to.
            drafts.saveQuick(QuickEventDrafts(QuickEventDraft("Pottery class", readAtMs = 0, savedAtMs = 0)))
            val editing = editing()
            editing.formFromQuickFinished()
            assertEquals(null, lineKept())
            assertEquals(
                "the next sheet opens empty",
                "",
                editing
                    .openedSheet()
                    .state.value.line,
            )
        }

    /** The form closed unchanged after the process ended under it: the sheet comes back with the line it handed over. */
    @Test
    fun afterTheProcessEndedClosingTheFormBringsTheSheetBackWithItsLine() =
        runBlocking {
            drafts.saveQuick(QuickEventDrafts(QuickEventDraft("Pottery class", readAtMs = 0, savedAtMs = 0)))
            val editing = editing()
            editing.backToQuick()
            val sheet = withTimeout(5_000) { editing.quick.first { it != null }!! }
            withTimeout(5_000) { sheet.state.first { it.isOpen } }
            assertEquals("Pottery class", sheet.state.value.line)
        }

    /**
     * Discard on a form brought back after the process ended, then + at once: the line is gone before the form
     * closes, so the sheet that + opens can never show it again and send it with one tap of Add.
     */
    @Test
    fun aSheetOpenedRightAfterTheDiscardNeverShowsTheLine() =
        runBlocking {
            drafts.saveQuick(QuickEventDrafts(QuickEventDraft("Pottery class", readAtMs = 0, savedAtMs = 0)))
            val editing = editing(SlowQuickWrites(drafts))
            editing.formFromQuickFinished()
            assertEquals(
                "the sheet opened as the form closed",
                "",
                editing
                    .openedSheet()
                    .state.value.line,
            )
        }
}
