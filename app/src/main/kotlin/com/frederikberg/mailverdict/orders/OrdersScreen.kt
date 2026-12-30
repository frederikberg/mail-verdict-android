package com.frederikberg.mailverdict.orders

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.contract.OrderListItem
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.orders.OrderAction
import com.frederikberg.mailverdict.kit.orders.OrderDay
import com.frederikberg.mailverdict.kit.orders.OrderKindFilter
import com.frederikberg.mailverdict.kit.orders.OrderListState
import com.frederikberg.mailverdict.kit.orders.OrderTimeline
import com.frederikberg.mailverdict.kit.orders.OrderTimelineEntry
import com.frederikberg.mailverdict.kit.orders.flags
import com.frederikberg.mailverdict.kit.orders.orderCountText
import com.frederikberg.mailverdict.kit.orders.timelineDay
import com.frederikberg.mailverdict.ui.FeatureOff
import com.frederikberg.mailverdict.ui.OfflineCapsule
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import java.time.format.TextStyle

class OrdersCallbacks(
    val onBack: () -> Unit,
    val onOpen: (String) -> Unit,
    val onQuery: (String) -> Unit,
    val onKind: (OrderKindFilter) -> Unit,
    val onToggleOpen: () -> Unit,
    val onToggleFavorites: () -> Unit,
    val onRefresh: () -> Unit,
    val onRetry: () -> Unit,
    val onLoadMore: () -> Unit,
    val onAction: (OrderAction, OrderListItem) -> Unit,
    val onTakeOverHeld: () -> Unit,
    val onAtTop: (Boolean) -> Unit,
    val onTodayJumpTaken: () -> Unit,
    val onToday: () -> Unit,
    val onAddFile: () -> Unit,
    val onAddPhoto: () -> Unit,
    val onCatchUp: () -> Unit,
    val onOpenRules: () -> Unit = {},
)

/**
 * The orders and tickets list. A kind control (All, Orders, Tickets) and the Open and Favorites chips
 * choose the view; Tickets read as a timeline around today with a Today button to come back to it,
 * everything else is newest activity first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    state: OrderListState,
    query: String,
    offline: OfflineNotice?,
    refreshing: Boolean,
    snackbar: SnackbarHostState,
    callbacks: OrdersCallbacks,
    /** Order recognition is off for every account, so mail adds nothing here. */
    switchedOff: Boolean = false,
) {
    var adding by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.orders_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (state.view.isTimeline) {
                        TextButton(onClick = callbacks.onToday, modifier = Modifier.testTag(OrdersTags.TODAY)) {
                            Text(stringResource(R.string.orders_today))
                        }
                    }
                    Box {
                        IconButton(onClick = { adding = true }, modifier = Modifier.testTag(OrdersTags.ADD)) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.orders_add))
                        }
                        DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.orders_add_file)) },
                                onClick = {
                                    adding = false
                                    callbacks.onAddFile()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.orders_add_photo)) },
                                onClick = {
                                    adding = false
                                    callbacks.onAddPhoto()
                                },
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { more = true }, modifier = Modifier.testTag(OrdersTags.MORE)) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.orders_more))
                        }
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.orders_catch_up)) },
                                onClick = {
                                    more = false
                                    callbacks.onCatchUp()
                                },
                                modifier = Modifier.testTag(OrdersTags.CATCH_UP),
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ViewControls(state, query, offline, callbacks)
            Box(Modifier.fillMaxSize()) {
                when {
                    state.isLoading && state.rows.isEmpty() ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    state.errorMessage != null && state.rows.isEmpty() ->
                        Column(
                            Modifier.fillMaxSize().padding(24.dp).testTag(OrdersTags.ERROR),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(state.errorMessage.orEmpty(), color = MaterialTheme.colorScheme.error)
                            Button(onClick = callbacks.onRetry) { Text(stringResource(R.string.orders_retry)) }
                        }
                    state.hasLoaded && state.rows.isEmpty() && switchedOff && state.query.isEmpty() ->
                        FeatureOff(
                            stringResource(R.string.orders_off),
                            stringResource(R.string.feature_off_open_rules),
                            callbacks.onOpenRules,
                            Modifier.testTag(OrdersTags.OFF),
                        )
                    state.hasLoaded && state.rows.isEmpty() ->
                        Text(
                            emptyMessage(state),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(24.dp).testTag(OrdersTags.EMPTY),
                        )
                    else ->
                        PullToRefreshBox(isRefreshing = refreshing, onRefresh = callbacks.onRefresh) {
                            if (state.view.isTimeline) {
                                TimelineList(
                                    state,
                                    callbacks,
                                )
                            } else {
                                ActivityList(state, callbacks)
                            }
                        }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewControls(
    state: OrderListState,
    query: String,
    offline: OfflineNotice?,
    callbacks: OrdersCallbacks,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = callbacks.onQuery,
            placeholder = { Text(stringResource(R.string.orders_filter)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { callbacks.onQuery("") }) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.orders_filter_clear))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions.Default,
            modifier = Modifier.fillMaxWidth().testTag(OrdersTags.FILTER),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            OrderKindFilter.entries.forEachIndexed { index, kind ->
                SegmentedButton(
                    selected = state.view.kind == kind,
                    onClick = { callbacks.onKind(kind) },
                    shape = SegmentedButtonDefaults.itemShape(index, OrderKindFilter.entries.size),
                    modifier = Modifier.testTag(OrdersTags.kind(kind.name)),
                ) { Text(kindLabel(kind)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = state.view.open,
                onClick = callbacks.onToggleOpen,
                label = { Text(stringResource(R.string.orders_open)) },
                leadingIcon = { if (state.view.open) Icon(Icons.Default.Check, contentDescription = null) },
                modifier = Modifier.testTag(OrdersTags.CHIP_OPEN),
            )
            FilterChip(
                selected = state.view.favorites,
                onClick = callbacks.onToggleFavorites,
                label = { Text(stringResource(R.string.orders_favorites)) },
                leadingIcon = {
                    Icon(
                        if (state.view.favorites) Icons.Default.Check else Icons.Default.Star,
                        contentDescription = null,
                        tint = if (state.view.favorites) MaterialTheme.colorScheme.onSurface else OrderColors.Favorite,
                    )
                },
                modifier = Modifier.testTag(OrdersTags.CHIP_FAVORITES),
            )
            Spacer(Modifier.weight(1f))
            offline?.let { OfflineCapsule(it, Modifier.testTag(OrdersTags.OFFLINE)) }
        }
    }
}

@Composable
private fun kindLabel(kind: OrderKindFilter): String =
    when (kind) {
        OrderKindFilter.All -> stringResource(R.string.orders_kind_all)
        OrderKindFilter.Orders -> stringResource(R.string.orders_kind_orders)
        OrderKindFilter.Tickets -> stringResource(R.string.orders_kind_tickets)
    }

@Composable
private fun emptyMessage(state: OrderListState): String {
    val tickets = state.view.isTimeline
    return when {
        state.query.isNotEmpty() -> stringResource(R.string.orders_empty_filtered)
        state.view.favorites ->
            stringResource(if (tickets) R.string.orders_empty_favorite_tickets else R.string.orders_empty_favorites)
        state.view.open ->
            stringResource(
                if (tickets) R.string.orders_empty_open_tickets else R.string.orders_empty_open,
            )
        else -> stringResource(if (tickets) R.string.orders_empty_tickets else R.string.orders_empty)
    }
}

/** A list that is a different list per view and filter: a new one starts at its own start, not at the old offset. */
@Composable
private fun rememberViewListState(state: OrderListState): LazyListState =
    rememberSaveable(state.view.identity, state.query, saver = LazyListState.Saver) { LazyListState() }

@Composable
private fun ActivityList(
    state: OrderListState,
    callbacks: OrdersCallbacks,
) {
    val listState = rememberViewListState(state)
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
            .distinctUntilChanged()
            .collect(callbacks.onAtTop)
    }
    PageAhead(listState, state.rows.size, state.hasMore, callbacks.onLoadMore)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag(OrdersTags.LIST)) {
            items(state.rows, key = { it.id }) { item ->
                OrderSwipeRow(item.id, item.flags, onAction = { callbacks.onAction(it, item) }) {
                    OrderRow(
                        item,
                        state.today,
                        onOpen = { callbacks.onOpen(item.id) },
                        onAction = { callbacks.onAction(it, item) },
                    )
                }
                HorizontalDivider()
            }
            if (state.hasMore) {
                item(key = "more") {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.width(24.dp))
                    }
                }
            }
        }
        if (state.held.isNotEmpty()) {
            Button(
                onClick = callbacks.onTakeOverHeld,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp).testTag(OrdersTags.NEW_ACTIVITY),
            ) { Text(stringResource(R.string.orders_new_activity)) }
        }
    }
}

/**
 * Asks for the next page a couple of screens before the end, and again whenever the rows grow while the
 * reader is still near it.
 */
@Composable
private fun PageAhead(
    listState: LazyListState,
    rowCount: Int,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(listState, rowCount, hasMore) {
        if (!hasMore) return@LaunchedEffect
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: 0
        }.filter { it >= rowCount - PAGE_AHEAD_ROWS }
            .first()
        onLoadMore()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OrderRow(
    item: OrderListItem,
    today: String,
    onOpen: () -> Unit,
    onAction: (OrderAction) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag(OrdersTags.row(item.id)),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OrderTile(item.icon, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MerchantLine(item.merchant, Modifier.weight(1f, fill = false))
                    Marks(item.isFavorite, item.isSealed)
                    Spacer(Modifier.weight(1f))
                    Text(
                        activityDate(item),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    item.subject,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip(item.status, item.isOpen)
                    if (item.kind == OrderKind.Ticket) {
                        OrderDay.range(item.eventStart, item.eventEnd, today)?.let { OrderChip(it, OrderColors.Day) }
                    }
                    Text(
                        orderCountText(item.mailCount, item.fileCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (item.summaryPreview.isNotBlank()) {
                    Text(
                        item.summaryPreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            OrderActionMenuItems(item.flags) {
                menu = false
                onAction(it)
            }
        }
    }
}

@Composable
fun MerchantLine(
    merchant: String,
    modifier: Modifier = Modifier,
) {
    Text(
        merchant.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** A favorite's star and a sealed order's lock, each named for a screen reader. */
@Composable
fun Marks(
    favorite: Boolean,
    sealed: Boolean,
) {
    if (favorite) {
        Icon(
            Icons.Default.Star,
            contentDescription = stringResource(R.string.orders_favorite_mark),
            tint = OrderColors.Favorite,
            modifier = Modifier.width(14.dp),
        )
    }
    if (sealed) {
        Icon(
            Icons.Default.Lock,
            contentDescription = stringResource(R.string.orders_sealed_mark),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(14.dp),
        )
    }
}

/** The status the server wrote, blue while the order is open, muted once it is closed. */
@Composable
fun StatusChip(
    status: String,
    isOpen: Boolean,
) {
    if (status.isBlank()) return
    val locale = LocalConfiguration.current.locales[0]
    OrderChip(
        status.replaceFirstChar { it.titlecase(locale) },
        if (isOpen) OrderColors.Open else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun activityDate(item: OrderListItem): String =
    MailFormat.listDate(item.lastActivityAt ?: item.lastMailAt)

/**
 * Tickets by the day they are for: what is ahead above the Today marker, what has passed below. Every
 * row has one height, scaled with the font, so the marker sits exactly where it was laid out and a jump
 * to it lands in one step; coming back from an order is no jump, so the list stays where it was.
 */
@Composable
private fun TimelineList(
    state: OrderListState,
    callbacks: OrdersCallbacks,
) {
    val timeline = remember(state.rows, state.today) { OrderTimeline.build(state.rows, state.today) }
    val listState = rememberViewListState(state)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val rowHeight = TIMELINE_ROW * fontScale
    val markerHeight = TIMELINE_MARKER * fontScale
    val density = LocalDensity.current
    LaunchedEffect(listState, state.owesTodayJump, state.hasLoaded, timeline.todayIndex) {
        if (!state.owesTodayJump || !state.hasLoaded) return@LaunchedEffect
        val viewport = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
        val (first, offset) =
            with(density) {
                OrderTimeline.centredOnToday(
                    timeline.todayIndex,
                    rowHeight.roundToPx(),
                    markerHeight.roundToPx(),
                    viewport,
                )
            }
        listState.scrollToItem(first, offset)
        callbacks.onTodayJumpTaken()
    }
    PageAhead(listState, timeline.entries.size, state.hasMore, callbacks.onLoadMore)
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag(OrdersTags.TIMELINE)) {
        items(timeline.entries, key = { it.key }) { entry ->
            when (entry) {
                OrderTimelineEntry.Today -> TodayMarker(state.today, Modifier.height(markerHeight))
                is OrderTimelineEntry.Order -> {
                    val item = entry.item
                    Column(Modifier.height(rowHeight)) {
                        OrderSwipeRow(item.id, item.flags, onAction = { callbacks.onAction(it, item) }) {
                            TimelineRow(
                                item,
                                state.today,
                                Modifier.height(rowHeight - 1.dp),
                                onOpen = { callbacks.onOpen(item.id) },
                                onAction = { callbacks.onAction(it, item) },
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        if (state.hasMore) {
            item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.width(24.dp))
                }
            }
        }
    }
}

@Composable
private fun TodayMarker(
    today: String,
    modifier: Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(OrdersTags.TODAY_MARKER),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(R.string.orders_today_marker, OrderDay.label(today, today)).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineRow(
    item: OrderListItem,
    today: String,
    modifier: Modifier,
    onOpen: () -> Unit,
    onAction: (OrderAction) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    // The day's column grows with the text: a day number cut to dots says nothing.
    val dayWidth = 44.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val day = OrderDay.parse(item.timelineDay)
    val locale = LocalConfiguration.current.locales[0]
    Box(modifier) {
        Row(
            Modifier
                .fillMaxSize()
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(horizontal = 16.dp)
                .testTag(OrdersTags.row(item.id)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.width(dayWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                if (day != null) {
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        day.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        day.month.getDisplayName(TextStyle.SHORT, locale).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "?",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OrderTile(item.icon, 18.dp)
                    MerchantLine(item.merchant, Modifier.weight(1f, fill = false))
                    Marks(item.isFavorite, item.isSealed)
                }
                Text(
                    item.subject,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip(item.status, item.isOpen)
                    // Only a stay of several days says more than the day column does.
                    if (item.eventEnd != null && item.eventStart != null && item.eventEnd != item.eventStart) {
                        Text(
                            OrderDay.range(item.eventStart, item.eventEnd, today).orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            OrderActionMenuItems(item.flags) {
                menu = false
                onAction(it)
            }
        }
    }
}

private val TIMELINE_ROW = 88.dp
private val TIMELINE_MARKER = 44.dp
private const val PAGE_AHEAD_ROWS = 20
