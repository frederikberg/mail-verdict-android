package com.frederikberg.mailverdict.contacts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The Material fast-scroll thumb at the list's right edge, laid over the list. It shows while the list
 * moves; dragging it moves through the whole list, with a bubble naming the letter at the top. Every row
 * has a fixed height, so a share of the track is the same share of the rows. A jump is one immediate
 * write. Only the thumb takes touches, and only while it shows, so the rows under it keep theirs.
 */
@Composable
fun FastScroller(
    listState: LazyListState,
    itemCount: Int,
    letterAt: (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    val letter by rememberUpdatedState(letterAt)
    val count by rememberUpdatedState(itemCount)
    var dragging by remember { mutableStateOf(false) }
    var lingering by remember { mutableStateOf(false) }
    val moving = listState.isScrollInProgress
    LaunchedEffect(moving, dragging) {
        if (moving || dragging) {
            lingering = true
        } else {
            delay(HIDE_AFTER_MS)
            lingering = false
        }
    }
    val shown = moving || dragging || lingering
    val alpha by animateFloatAsState(if (shown) 1f else 0f, label = "fast-scroll")
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val trackPx = with(density) { (maxHeight - THUMB_HEIGHT).toPx() }.coerceAtLeast(1f)
        val fraction by remember(listState) {
            derivedStateOf {
                val visible = listState.layoutInfo.visibleItemsInfo.size
                val scrollable = (count - visible).coerceAtLeast(1)
                (listState.firstVisibleItemIndex.toFloat() / scrollable).coerceIn(0f, 1f)
            }
        }
        var dragY by remember { mutableFloatStateOf(0f) }
        val thumbY = if (dragging) dragY.roundToInt() else (fraction * trackPx).roundToInt()
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, thumbY) }
                .size(width = TOUCH_WIDTH, height = THUMB_HEIGHT)
                .alpha(alpha)
                .then(
                    if (shown) {
                        Modifier.pointerInput(listState, trackPx) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragY = fraction * trackPx
                                    dragging = true
                                },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                                onVerticalDrag = { change, dy ->
                                    change.consume()
                                    dragY = (dragY + dy).coerceIn(0f, trackPx)
                                    val index = (dragY / trackPx * (count - 1)).roundToInt().coerceAtLeast(0)
                                    scope.launch { listState.scrollToItem(index) }
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ).testTag(ContactsTags.FAST_SCROLL_THUMB),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .padding(end = 4.dp)
                    .size(width = THUMB_WIDTH, height = THUMB_HEIGHT)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(THUMB_WIDTH / 2)),
            )
        }
        if (dragging) {
            letter(listState.firstVisibleItemIndex)?.let { text ->
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(-BUBBLE_GAP.roundToPx(), thumbY - (BUBBLE - THUMB_HEIGHT).roundToPx() / 2) }
                        .size(BUBBLE)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(50, 50, 0, 50))
                        .testTag(ContactsTags.FAST_SCROLL_BUBBLE),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

private val TOUCH_WIDTH = 40.dp
private val THUMB_WIDTH = 8.dp
private val THUMB_HEIGHT = 48.dp
private val BUBBLE = 56.dp
private val BUBBLE_GAP = 44.dp
private const val HIDE_AFTER_MS = 1_500L

/** Lists shorter than this many rows have no thumb: a fling crosses them. */
const val FAST_SCROLL_MIN_ITEMS = 60
