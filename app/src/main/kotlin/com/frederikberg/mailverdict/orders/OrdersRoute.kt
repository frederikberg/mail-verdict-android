package com.frederikberg.mailverdict.orders

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.OrderListItem
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.orders.OrderAction
import com.frederikberg.mailverdict.kit.orders.OrderKindFilter
import com.frederikberg.mailverdict.kit.orders.OrderUpload
import com.frederikberg.mailverdict.kit.orders.OrderUploadFile
import com.frederikberg.mailverdict.kit.orders.OrderUploadOutcome
import com.frederikberg.mailverdict.kit.orders.OrderViewState
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The orders list wired to its store; a file added here goes wherever the server places it. */
@Composable
fun OrdersRoute(
    graph: AppGraph,
    connection: Connection,
    openTickets: Boolean,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenRules: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember(connection) { graph.orderListStore(connection, context) }
    val state by store.state.collectAsState()
    val reachability by connection.reachability.collectAsState()
    var query by rememberSaveable { mutableStateOf(state.query) }
    var refreshing by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<OrderListItem?>(null) }
    var catchingUp by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var switchedOff by remember(connection) { mutableStateOf(false) }
    LaunchedEffect(connection) {
        val accounts = runCatching { connection.api.listAccounts() }.getOrDefault(emptyList())
        switchedOff = accounts.isNotEmpty() && accounts.none { it.ordersEnabled }
    }
    val upload = remember(connection) { OrderUpload(connection.api) }
    val couldNotUpdate = stringResource(R.string.orders_could_not_update)
    val couldNotAdd = stringResource(R.string.orders_could_not_add)
    val adding = stringResource(R.string.orders_adding)
    val stillReading = stringResource(R.string.orders_still_reading)
    val added = stringResource(R.string.orders_added)

    // Asked for once: coming back from an order must not undo the filters changed since.
    var landOnOpenTickets by rememberSaveable { mutableStateOf(openTickets) }
    LaunchedEffect(store) {
        if (landOnOpenTickets) {
            landOnOpenTickets = false
            val tickets = OrderViewState(OrderKindFilter.Tickets, open = true)
            // The same list is already there, so only its jump to today is owed.
            if (store.state.value.view == tickets) store.requestTodayJump() else store.setView(tickets)
        }
        store.loadOrRefresh()
    }

    fun run(
        action: OrderAction,
        item: OrderListItem,
    ) {
        scope.launch {
            try {
                store.perform(action, item)?.let { snackbar.showSnackbar(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                snackbar.showSnackbar(couldNotUpdate.format(e.userMessage))
            }
        }
    }

    fun send(file: OrderUploadFile) {
        scope.launch {
            val outcome = upload.upload(file) { scope.launch { snackbar.showSnackbar(adding.format(file.filename)) } }
            when (outcome) {
                is OrderUploadOutcome.Attached -> {
                    store.loadOrRefresh()
                    snackbar.showSnackbar(added.format(file.filename))
                }
                is OrderUploadOutcome.Failed -> snackbar.showSnackbar(couldNotAdd.format(outcome.message))
                is OrderUploadOutcome.StillReading -> snackbar.showSnackbar(stillReading.format(file.filename))
            }
        }
    }

    val pickers =
        rememberOrderFilePickers(
            onPicked = ::send,
            onFailure = { message -> scope.launch { snackbar.showSnackbar(couldNotAdd.format(message)) } },
        )

    OrdersScreen(
        state = state,
        query = query,
        offline = OfflineNotice.make(reachability, state.savedAtMs),
        refreshing = refreshing,
        snackbar = snackbar,
        switchedOff = switchedOff,
        callbacks =
            OrdersCallbacks(
                onBack = onBack,
                onOpen = onOpen,
                onQuery = {
                    query = it
                    store.setQuery(it)
                },
                onKind = { scope.launch { store.setKind(it) } },
                onToggleOpen = { scope.launch { store.toggleOpen() } },
                onToggleFavorites = { scope.launch { store.toggleFavorites() } },
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        store.load()
                        refreshing = false
                    }
                },
                onRetry = { scope.launch { store.load() } },
                onLoadMore = { scope.launch { store.loadMore() } },
                onAction = { action, item ->
                    if (action ==
                        OrderAction.Delete
                    ) {
                        pendingDelete = item
                    } else {
                        run(action, item)
                    }
                },
                onTakeOverHeld = store::takeOverHeld,
                onAtTop = { atTop ->
                    store.isAtTop = atTop
                    if (atTop &&
                        store.state.value.held
                            .isNotEmpty()
                    ) {
                        store.takeOverHeld()
                    }
                },
                onTodayJumpTaken = store::todayJumpTaken,
                onToday = store::requestTodayJump,
                onAddFile = pickers.pickFiles,
                onAddPhoto = pickers.pickPhotos,
                onCatchUp = { catchingUp = true },
                onOpenRules = onOpenRules,
            ),
    )
    pendingDelete?.let { item ->
        DeleteOrderDialog(
            onConfirm = {
                pendingDelete = null
                run(OrderAction.Delete, item)
            },
            onDismiss = { pendingDelete = null },
        )
    }
    if (catchingUp) OrderCatchUpDialog(connection.api, onDismiss = { catchingUp = false })
}
