package com.frederikberg.mailverdict.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.frederikberg.mailverdict.kit.settings.DragReorder
import kotlinx.coroutines.isActive
import androidx.compose.runtime.key as composeKey

/** What a row of a [ReorderableList] needs to be draggable. */
class ReorderRow(
    /** Goes on whatever the person grabs: it starts the drag and offers the move up and down to screen readers. */
    val handle: Modifier,
    val dragging: Boolean,
)

/** The grip of a row: three bars the person drags, 48 dp square so a thumb finds it. */
@Composable
fun DragGrip(
    contentDescription: String,
    row: ReorderRow,
    modifier: Modifier = Modifier,
) {
    Box(modifier.size(48.dp).then(row.handle), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Default.Menu,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A scrolling column of [items] the person puts in order by dragging each row's [ReorderRow.handle]. The
 * rows step aside while one is held and [onMove] hears of the move once, when it is let go. Near the top and
 * bottom edge the column scrolls on its own, so a row can be carried past what fits on the screen. Meant for
 * lists of a screen or two: every row is composed.
 *
 * A screen reader gets "move up" and "move down" on the handle instead of a gesture.
 */
@Composable
fun <T> ReorderableList(
    items: List<T>,
    key: (T) -> Any,
    onMove: (from: Int, to: Int) -> Unit,
    moveUpLabel: String,
    moveDownLabel: String,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
    row: @Composable (item: T, reorder: ReorderRow) -> Unit,
) {
    val scroll = rememberScrollState()
    // What is drawn: the list as the store has it, reshuffled while a row is held. A drop keeps it until the
    // store's own answer arrives, which is the same order, or the old one when the move was refused.
    var order by remember { mutableStateOf(items) }
    val heights = remember { HashMap<Any, Float>() }
    val drag = remember { DragState() }
    var viewport by remember { mutableFloatStateOf(0f) }
    var headerHeight by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(items) { if (drag.key == null) order = items }

    fun heightsInOrder() = order.map { heights[key(it)] ?: 0f }

    fun settle() {
        val held = drag.key ?: return
        val index = order.indexOfFirst { key(it) == held }
        if (index < 0) return
        val settled = DragReorder.settle(heightsInOrder(), index, drag.offset)
        if (settled.index != index) {
            order = order.toMutableList().also { it.add(settled.index, it.removeAt(index)) }
        }
        drag.offset = settled.offset
    }

    fun drop() {
        val held = drag.key ?: return
        val to = order.indexOfFirst { key(it) == held }
        val from = items.indexOfFirst { key(it) == held }
        drag.key = null
        drag.offset = 0f
        if (from >= 0 && to >= 0 && from != to) onMove(from, to) else order = items
    }

    // While a row is held near an edge the column scrolls and the row travels with it, so it stays under the finger.
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    val held = drag.key
    LaunchedEffect(held) {
        if (held == null) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { }
            val index = order.indexOfFirst { key(it) == held }
            if (index < 0) continue
            val top = headerHeight + heightsInOrder().take(index).sum() + drag.offset - scroll.value
            val bottom = top + (heights[held] ?: 0f)
            val step =
                when {
                    top < edge -> -(edge - top).coerceAtMost(edge) / 4
                    bottom > viewport - edge -> (bottom - (viewport - edge)).coerceAtMost(edge) / 4
                    else -> 0f
                }
            if (step != 0f) {
                drag.offset += scroll.scrollBy(step)
                settle()
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .onSizeChanged { viewport = it.height.toFloat() }
            .verticalScroll(scroll),
    ) {
        Column(Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height.toFloat() }) { header() }
        order.forEach { item ->
            val itemKey = key(item)
            composeKey(itemKey) {
                val holding = drag.key == itemKey
                val index = order.indexOfFirst { key(it) == itemKey }
                val handle =
                    Modifier
                        .semantics(mergeDescendants = true) {
                            customActions =
                                listOfNotNull(
                                    CustomAccessibilityAction(moveUpLabel) {
                                        if (index > 0) onMove(index, index - 1)
                                        index > 0
                                    },
                                    CustomAccessibilityAction(moveDownLabel) {
                                        if (index < order.lastIndex) onMove(index, index + 1)
                                        index < order.lastIndex
                                    },
                                )
                        }.pointerInput(itemKey) {
                            detectDragGestures(
                                onDragStart = {
                                    drag.key = itemKey
                                    drag.offset = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    drag.offset += amount.y
                                    settle()
                                },
                                onDragEnd = ::drop,
                                onDragCancel = {
                                    drag.key = null
                                    drag.offset = 0f
                                    order = items
                                },
                            )
                        }
                Surface(
                    shadowElevation = if (holding) 8.dp else 0.dp,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { heights[itemKey] = it.height.toFloat() }
                            .zIndex(if (holding) 1f else 0f)
                            .graphicsLayer { translationY = if (holding) drag.offset else 0f },
                ) { row(item, ReorderRow(handle, holding)) }
            }
        }
        footer()
    }
}

private class DragState {
    var key by mutableStateOf<Any?>(null)
    var offset by mutableFloatStateOf(0f)
}
