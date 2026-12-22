package com.frederikberg.mailverdict.contacts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import com.frederikberg.mailverdict.kit.contacts.ContactBook
import com.frederikberg.mailverdict.kit.contacts.ContactFilter
import com.frederikberg.mailverdict.kit.contacts.ContactListItem
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * The contacts list's scroll properties, measured on the real screen: a row reports the same height
 * before and after the reader has passed it, a contact arriving above the reader moves nothing, and a
 * return lands on the contact that was at the top. Each assertion names its numbers.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ContactsScrollTest {
    @get:Rule
    val compose = createComposeRule()

    private var place: Pair<String, Int>? = null

    private val callbacks =
        ContactsCallbacks(
            onOpen = {},
            onOpenAddress = { _, _ -> },
            onQuery = {},
            onFilter = {},
            onRefresh = {},
            onPlace = { _, key, offset -> place = key to offset },
        )

    private var book by mutableStateOf(ContactsTestData.book)
    private var visible by mutableStateOf(true)
    private var restoreAt by mutableStateOf<Pair<String, Int>?>(null)

    private fun show() {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                if (visible) {
                    ContactsScreen(
                        ContactsTestData.loaded.copy(book = book),
                        "",
                        ContactSearchResults(),
                        recent = emptyList(),
                        today = ContactsTestData.TODAY,
                        offline = null,
                        place = restoreAt,
                        callbacks = callbacks,
                    )
                }
            }
        }
    }

    private val rowTag =
        SemanticsMatcher("contact row") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("contact:") ==
                true
        }

    /** The height of every contact row on screen now, by contact id. */
    private fun visibleRowHeights(): Map<String, Float> =
        compose
            .onAllNodes(rowTag)
            .fetchSemanticsNodes()
            .associate { node ->
                node.config[SemanticsProperties.TestTag].removePrefix("contact:") to node.size.height.toFloat()
            }

    @Test
    fun aRowReportsTheSameHeightBeforeAndAfterTheReaderPassesIt() {
        show()
        val rows = ContactsTestData.book.rows(ContactFilter.All)
        val first200 = rows.filterIsInstance<ContactListItem.Row>().take(200).map { it.contact.id }
        val lastIndex = rows.indices.last { (rows[it] as? ContactListItem.Row)?.contact?.id == first200.last() }

        val down = HashMap<String, Float>()
        for (index in 0..lastIndex step STEP) {
            compose.onNodeWithTag(ContactsTags.LIST).performScrollToIndex(index)
            visibleRowHeights().forEach { (id, h) -> down.putIfAbsent(id, h) }
        }
        val up = HashMap<String, Float>()
        for (index in (lastIndex downTo 0 step STEP) + 0) {
            compose.onNodeWithTag(ContactsTags.LIST).performScrollToIndex(index)
            visibleRowHeights().forEach { (id, h) -> up.putIfAbsent(id, h) }
        }

        assertTrue("rows measured going down: ${down.size}", first200.all { it in down })
        assertTrue("rows measured going up: ${up.size}", first200.all { it in up })
        val before = first200.sumOf { down.getValue(it).toDouble() }
        val after = first200.sumOf { up.getValue(it).toDouble() }
        val heights = first200.map { down.getValue(it) }.toSet()
        println(
            "contacts scroll: 200 rows, ${"%.1f".format(
                before,
            )} px going down, ${"%.1f".format(after)} px going up, heights $heights",
        )
        assertEquals(before, after, 0.0)
        assertEquals("one height for every row: $heights", 1, heights.size)
    }

    @Test
    fun contactsArrivingAboveTheReaderMoveNothing() {
        show()
        compose.onNodeWithTag(ContactsTags.LIST).performScrollToIndex(120)
        compose.waitForIdle()
        val anchored = place!!

        val arrivals =
            (1..5).map { n ->
                ContactsTestData.contact("new$n", "Aaron Aal $n", listOf("aal$n@example.com" to "home"))
            }
        book =
            ContactBook.of(
                ContactsTestData.everyone + arrivals,
                addressbooks = ContactsTestData.books,
                locale = Locale.UK,
            )
        compose.waitForIdle()

        println("contacts prepend: top row $anchored before five arrivals above it, $place after")
        assertEquals(anchored, place)
    }

    @Test
    fun aReturnLandsOnTheContactThatWasAtTheTop() {
        show()
        compose.onNodeWithTag(ContactsTags.LIST).performScrollToIndex(150)
        compose.waitForIdle()
        val left = place!!

        visible = false
        compose.waitForIdle()
        // A contact arrived while the reader was away, so the same contact now sits one row lower.
        book =
            ContactBook.of(
                ContactsTestData.everyone +
                    ContactsTestData.contact("new", "Aaron Aal", listOf("aal@example.com" to "home")),
                addressbooks = ContactsTestData.books,
                locale = Locale.UK,
            )
        restoreAt = left
        visible = true
        compose.waitForIdle()

        println("contacts restore: left at $left, back at $place")
        assertEquals(left, place)
    }

    private companion object {
        const val STEP = 6
    }
}
