package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.OrderCodeOut
import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderFactKind
import com.frederikberg.mailverdict.contract.OrderFactOut
import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.contract.OrderListItem
import com.frederikberg.mailverdict.contract.OrderUpdateRequest
import com.frederikberg.mailverdict.kit.api.orderResourcePath
import com.frederikberg.mailverdict.kit.cache.FileOrderOfflineCache
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

/** Wallet logic that needs no server: the timeline, the saved view, key facts, the summary, brightness, the offline copy. */
class OrderWalletTest {
    @get:Rule
    val folder = TemporaryFolder()

    // Timeline

    @Test
    fun theTimelineHasLaterAndTodaysTicketsAboveTheMarkerAndPastOnesBelow() {
        val later = ticket("2026-05-20")
        val soon = ticket("2026-05-12")
        val todays = ticket("2026-05-10")
        val past = ticket("2026-05-02")
        val older = ticket("2026-01-15")
        // Out of order on purpose: the timeline must not depend on how pages arrived.
        val built = OrderTimeline.build(listOf(past, soon, todays, older, later), today = "2026-05-10")

        assertEquals(
            listOf(later, soon, todays).map(OrderTimelineEntry::Order) + OrderTimelineEntry.Today +
                listOf(past, older).map(OrderTimelineEntry::Order),
            built.entries,
        )
        assertEquals(3, built.todayIndex)
    }

    @Test
    fun theMarkerIsThereWhenNothingIsAheadOrNothingHasPassed() {
        val past = ticket("2026-01-01")
        val future = ticket("2026-12-01")
        assertEquals(
            listOf(OrderTimelineEntry.Today, OrderTimelineEntry.Order(past)),
            OrderTimeline.build(listOf(past), "2026-05-10").entries,
        )
        assertEquals(
            listOf(OrderTimelineEntry.Order(future), OrderTimelineEntry.Today),
            OrderTimeline.build(listOf(future), "2026-05-10").entries,
        )
        assertEquals(listOf(OrderTimelineEntry.Today), OrderTimeline.build(emptyList(), "2026-05-10").entries)
    }

    @Test
    fun aDayKeepsTheServersOrderAndUndatedTicketsGoLast() {
        val a = ticket("2026-03-01")
        val b = ticket("2026-03-01")
        val undated = ticket(null)
        val c = ticket("2026-03-01")
        val built = OrderTimeline.build(listOf(a, undated, b, c), "2026-05-10")
        assertEquals(
            listOf(OrderTimelineEntry.Today) + listOf(a, b, c, undated).map(OrderTimelineEntry::Order),
            built.entries,
        )
    }

    @Test
    fun withoutATimelineDateTheEventStartPlacesTheTicket() {
        val dated = ticket(null).copy(eventStart = "2026-06-01")
        assertEquals(
            listOf(OrderTimelineEntry.Order(dated), OrderTimelineEntry.Today),
            OrderTimeline.build(listOf(dated), "2026-05-10").entries,
        )
    }

    @Test
    fun centringPutsTheMiddleOfTheMarkerInTheMiddleOfTheViewport() {
        // 10 rows of 100 px above a 40 px marker, a 600 px viewport: the marker's middle is 1020 px down.
        val (first, offset) =
            OrderTimeline.centredOnToday(
                todayIndex = 10,
                rowPx = 100,
                markerPx = 40,
                viewportPx = 600,
            )
        assertEquals(1020 - 300, first * 100 + offset)
        assertEquals(7 to 20, first to offset)
        // Too little above the marker to centre it: the list starts at its top.
        assertEquals(0 to 0, OrderTimeline.centredOnToday(todayIndex = 2, rowPx = 100, markerPx = 40, viewportPx = 600))
    }

    @Test
    fun daysReadAsWeekdayDayMonthWithTheYearOnlyWhenNotThisYear() {
        val today = "2026-05-10"
        assertEquals("Sat 31 Oct", OrderDay.label("2026-10-31", today, Locale.UK))
        assertEquals("Mon 4 Jan 2027", OrderDay.label("2027-01-04", today, Locale.UK))
        assertEquals("someday", OrderDay.label("someday", today, Locale.UK))
        assertEquals("Sat 31 Oct – Mon 2 Nov", OrderDay.range("2026-10-31", "2026-11-02", today, Locale.UK))
        assertEquals("Sat 31 Oct", OrderDay.range("2026-10-31", "2026-10-31", today, Locale.UK))
        assertNull(OrderDay.range(null, "2026-11-02", today, Locale.UK))
    }

    // View state

    @Test
    fun theViewSurvivesEncodingAndAnythingUnreadableIsTheDefaultView() {
        val chosen = OrderViewState(OrderKindFilter.Tickets, open = true, favorites = true)
        assertEquals(chosen, OrderViewState.decode(chosen.encode()))
        assertEquals(OrderViewState(), OrderViewState.decode(null))
        assertEquals(OrderViewState(), OrderViewState.decode("not json"))
        assertEquals(OrderViewState(open = true), OrderViewState.decode("""{"kind":"Gadgets","open":true}"""))
    }

    @Test
    fun eachChoiceIsADifferentListAndOnlyTicketsAreATimeline() {
        val all =
            OrderKindFilter.entries.flatMap { kind ->
                listOf(false, true).flatMap { open ->
                    listOf(false, true).map { fav -> OrderViewState(kind, open, fav) }
                }
            }
        assertEquals(12, all.map { it.identity }.toSet().size)
        assertEquals(listOf(OrderKindFilter.Tickets), all.filter { it.isTimeline }.map { it.kind }.distinct())
    }

    // Actions

    @Test
    fun actionsReadForTheFlagsAndOnlyFlagFlipsAreRequests() {
        val open = OrderFlags(isFavorite = false, isOpen = true, isSealed = false)
        assertEquals(
            listOf(
                "Favorite",
                "Close",
                "Seal",
                "Rewrite summary",
                "Delete order…",
            ),
            OrderActionSet.entries(open).map {
                it.title
            },
        )
        assertEquals("Add no more mail", OrderActionSet.entries(open).first { it.action == OrderAction.Seal }.hint)
        val closed = OrderFlags(isFavorite = true, isOpen = false, isSealed = true)
        assertEquals(listOf("Unfavorite", "Reopen", "Unseal"), OrderActionSet.entries(closed).take(3).map { it.title })
        assertEquals(false, OrderActionSet.toggle(OrderAction.Close, open)!!.update.isOpen)
        assertEquals(true, OrderActionSet.toggle(OrderAction.Close, closed)!!.update.isOpen)
        assertEquals(
            """{"is_sealed":true}""",
            ContractJson.encodeToString(
                OrderUpdateRequest.serializer(),
                OrderActionSet.toggle(OrderAction.Seal, open)!!.update,
            ),
        )
        assertNull(OrderActionSet.toggle(OrderAction.Rewrite, open))
        assertNull(OrderActionSet.toggle(OrderAction.Delete, open))
        assertTrue(OrderActionSet.entries(open).single { it.action == OrderAction.Delete }.isDestructive)
    }

    // Key facts

    private fun fact(
        kind: OrderFactKind,
        value: String,
        trackingUrl: String? = null,
        code: OrderCodeOut? = null,
        label: String = "",
    ) = OrderFactOut(
        id = "f-${kind.raw}-$value",
        kind = kind,
        label = label,
        value = value,
        trackingUrl = trackingUrl,
        code = code,
    )

    @Test
    fun onlyWebAddressesOpenFromAFact() {
        assertEquals(
            "https://dhl.example/track?n=1",
            fact(OrderFactKind.TrackingNumber, "1", "https://dhl.example/track?n=1").linkUrl,
        )
        assertEquals("https://shop.example/manage", fact(OrderFactKind.Link, " https://shop.example/manage ").linkUrl)
        assertNull(fact(OrderFactKind.TrackingNumber, "1").linkUrl)
        assertNull(fact(OrderFactKind.Link, "javascript:alert(1)").linkUrl)
        assertNull(fact(OrderFactKind.Link, "tel:+4912345").linkUrl)
        assertNull(fact(OrderFactKind.Link, "ftp://files.example/ticket").linkUrl)
        assertNull(fact(OrderFactKind.Link, "mailverdict://auth/callback").linkUrl)
        assertNull(fact(OrderFactKind.TrackingNumber, "1", "file://host/etc/passwd").linkUrl)
        assertNull(fact(OrderFactKind.Link, "not a link").linkUrl)
        // A tracking number's own value is never a link, only the server's built address.
        assertNull(fact(OrderFactKind.TrackingNumber, "https://evil.example").linkUrl)
        assertNull(fact(OrderFactKind.OrderNumber, "https://evil.example").linkUrl)
    }

    @Test
    fun aFactWithoutALabelIsNamedByItsKindAndACodeCopiesItsPayload() {
        assertEquals("Booking", fact(OrderFactKind.BookingCode, "X").displayLabel)
        assertEquals("Detail", fact(OrderFactKind("frequent_flyer"), "X").displayLabel)
        assertEquals("Seat", fact(OrderFactKind.Seat, "12A", label = "  Seat ").displayLabel)
        val qr = OrderCodeOut("QR", "5471205382", "/api/x.png", 1)
        assertEquals("5471205382", fact(OrderFactKind.Code, "", code = qr).copyText)
        assertEquals("Ticketcode", fact(OrderFactKind.Code, "Ticketcode", code = qr).copyText)
        assertNull(fact(OrderFactKind.Code, "", code = OrderCodeOut("Aztec", null, "/x")).copyText)
    }

    @Test
    fun unknownKindsDecodeAndAreKeptRatherThanRejected() {
        val decoded =
            ContractJson.decodeFromString(
                OrderFactOut.serializer(),
                """{"id":"f","kind":"frequent_flyer","label":"","value":"1","carrier":null,"tracking_url":null,"code":null,"document_id":null}""",
            )
        assertFalse(decoded.kind.isKnown)
        assertFalse(ContractJson.decodeFromString(OrderKind.serializer(), "\"voucher\"").isKnown)
    }

    @Test
    fun onlyServerPathsUnderApiAreFetched() {
        assertEquals("/orders/o/files/f", orderResourcePath("/api/orders/o/files/f"))
        assertNull(orderResourcePath("https://elsewhere.example/api/orders/o"))
        assertNull(orderResourcePath("/other/x"))
        assertNull(orderResourcePath("/api/../admin"))
        assertNull(orderResourcePath("/api/"))
    }

    @Test
    fun anOrderIconUnknownToTheAppShowsAsAReceipt() {
        assertEquals("🚆", OrderIcon.of("train").emoji)
        assertEquals(OrderIcon.of("receipt"), OrderIcon.of("something-new"))
        assertEquals("1 mail", orderCountText(1, 0))
        assertEquals("3 mails · 1 file", orderCountText(3, 1))
    }

    // Summary

    @Test
    fun theSummaryReadsParagraphsBulletsAndBoldAndNothingElse() {
        val blocks =
            OrderSummaryDocument.parse(
                "Arrives **Friday**.\nTracked by DHL.\n\n- Seat **12A**\n* Coach 5\n\n# not a heading",
            )
        assertEquals(
            listOf(
                SummaryBlock.Paragraph(
                    listOf(
                        SummaryInline("Arrives ", false),
                        SummaryInline("Friday", true),
                        SummaryInline(". Tracked by DHL.", false),
                    ),
                ),
                SummaryBlock.Bullets(
                    listOf(
                        listOf(SummaryInline("Seat ", false), SummaryInline("12A", true)),
                        listOf(SummaryInline("Coach 5", false)),
                    ),
                ),
                SummaryBlock.Paragraph(listOf(SummaryInline("# not a heading", false))),
            ),
            blocks,
        )
        assertEquals(
            listOf(SummaryInline("a ", false), SummaryInline("**", false), SummaryInline("b", false)),
            OrderSummaryDocument.inlines("a **b"),
        )
    }

    // Brightness

    @Test
    fun brightnessGoesBackToWhatThePersonHadAndOnlyOnce() {
        val hold = BrightnessHold()
        assertNull(hold.release())
        assertEquals(1f, hold.engage(0.4f))
        // Showing again while the code is up must not save the raised value.
        assertNull(hold.engage(1f))
        assertEquals(0.4f, hold.release())
        assertNull(hold.release())
        assertFalse(hold.isEngaged)
        assertEquals(1f, hold.engage(-1f))
        assertEquals(-1f, hold.release())
    }

    // Stable order

    @Test
    fun scrolledDownRowsKeepTheirPlacesAndNewOnesAreHeld() {
        val shown = listOf("a", "b", "c")
        val fresh = listOf("n", "c", "a")
        assertEquals(StableRows(fresh, emptyList()), StableOrder.apply(shown, fresh, atTop = true) { it })
        assertEquals(StableRows(listOf("a", "c"), listOf("n")), StableOrder.apply(shown, fresh, atTop = false) { it })
    }

    // Offline copy

    private fun detail(
        id: String,
        updatedAt: String = "2026-05-01T00:00:00+00:00",
        facts: List<OrderFactOut> = emptyList(),
    ) = OrderDetail(
        id = id,
        merchant = "Rail",
        subject = "Aachen to Berlin",
        status = "ticket issued",
        title = "t",
        isOpen = true,
        icon = "train",
        summaryPreview = "p",
        mailCount = 1,
        updatedAt = updatedAt,
        summary = "s",
        facts = facts,
        kind = OrderKind.Ticket,
        eventStart = "2026-06-01",
        timelineDate = "2026-06-01",
    )

    @Test
    fun anOrderAndItsCodeComeBackFromTheOfflineCopy() =
        runBlocking {
            val cache = FileOrderOfflineCache(folder.newFolder())
            val code = fact(OrderFactKind.Code, "", code = OrderCodeOut("Aztec", null, "/api/orders/o1/codes/c.png", 1))
            cache.saveOrder(detail("o1", facts = listOf(code)))
            cache.saveCode(code.id, byteArrayOf(0x89.toByte(), 0x50))

            assertEquals(detail("o1", facts = listOf(code)), cache.order("o1")?.detail)
            assertArrayEquals(byteArrayOf(0x89.toByte(), 0x50), cache.code(code.id))
            assertNull(cache.order("missing"))
            cache.saveOrderList("tickets-open-any", listOf(detail("o1").listItem))
            assertEquals(listOf("o1"), cache.orderList("tickets-open-any")?.items?.map { it.id })
        }

    @Test
    fun theOfflineCopyKeepsTheMostRecentlyUsedWithinItsBudget() =
        runBlocking {
            var now = 1_000L
            val cache =
                FileOrderOfflineCache(folder.newFolder(), FileOrderOfflineCache.Budget(orders = 2)) {
                    now.also {
                        now +=
                            10_000
                    }
                }
            cache.saveOrder(detail("a"))
            cache.saveOrder(detail("b"))
            cache.order("a") // a is used again, so b is the oldest
            cache.saveOrder(detail("c"))
            assertNotNull(cache.order("a"))
            assertNull(cache.order("b"))
            assertNotNull(cache.order("c"))
        }

    @Test
    fun aDamagedSavedOrderIsForgottenRatherThanTrusted() =
        runBlocking {
            val dir = folder.newFolder()
            val cache = FileOrderOfflineCache(dir)
            cache.saveOrder(detail("o1"))
            File(dir, "orders/o1.json").writeText("{truncated")
            assertNull(cache.order("o1"))
            assertFalse(File(dir, "orders/o1.json").exists())
        }

    @Test
    fun onlyTodaysAndLaterTicketsAreKeptReadyNearestFirst() {
        val past = ticket("2026-05-01")
        val todays = ticket("2026-05-10")
        val soon = ticket("2026-05-12")
        val later = ticket("2026-09-01")
        val goods = ticket("2026-05-11").copy(kind = OrderKind.Order)
        assertEquals(
            listOf(todays, soon, later).map { it.id },
            OrderOfflineCopy.upcoming(listOf(later, past, goods, soon, todays), "2026-05-10").map { it.id },
        )
    }

    @Test
    fun aSavedCopyIsCurrentOnlyWhenItsVersionAndEveryCodeAreThere() =
        runBlocking {
            val cache = FileOrderOfflineCache(folder.newFolder())
            val code = fact(OrderFactKind.Code, "", code = OrderCodeOut("QR", "1", "/api/c.png"))
            val saved = detail("o1", facts = listOf(code))
            cache.saveOrder(saved)
            assertFalse("a code is missing", OrderOfflineCopy.isCurrent(saved.listItem, cache))
            cache.saveCode(code.id, byteArrayOf(1))
            assertTrue(OrderOfflineCopy.isCurrent(saved.listItem, cache))
            assertFalse(
                "the server has a newer version",
                OrderOfflineCopy.isCurrent(saved.listItem.copy(updatedAt = "2026-05-02T00:00:00+00:00"), cache),
            )
        }

    companion object {
        private var counter = 0

        fun ticket(day: String?): OrderListItem =
            OrderListItem(
                id = "t${++counter}",
                merchant = "m",
                subject = "s",
                status = "",
                title = "",
                isOpen = true,
                icon = "ticket",
                summaryPreview = "",
                mailCount = 1,
                updatedAt = "2026-05-01T00:00:00+00:00",
                kind = OrderKind.Ticket,
                eventStart = day,
                timelineDate = day,
            )
    }
}
