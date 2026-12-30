package com.frederikberg.mailverdict.nav

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.orders.OrderCodeRoute
import com.frederikberg.mailverdict.orders.OrderDetailRoute
import com.frederikberg.mailverdict.orders.OrdersRoute
import kotlinx.serialization.Serializable

/** The orders and tickets wallet; [openTickets] lands it on the tickets still open, on the timeline at today. */
@Serializable
data class OrdersDestination(
    val openTickets: Boolean = false,
) : Route

/** One order. */
@Serializable
data class OrderDestination(
    val orderId: String,
) : Route

/** One code of an order, fullscreen at full brightness. */
@Serializable
data class OrderCodeDestination(
    val orderId: String,
    val factId: String,
) : Route

/** The wallet's screens; a mail of an order opens in the ordinary reader, paging through the order's mails. */
fun NavGraphBuilder.ordersDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<OrdersDestination> { entry ->
        OrdersRoute(
            graph = graph,
            connection = connection,
            openTickets = entry.toRoute<OrdersDestination>().openTickets,
            onBack = back,
            onOpen = { navController.navigate(OrderDestination(it)) },
            onOpenRules = { navController.navigate(Route.Rules) },
        )
    }
    composable<OrderDestination> { entry ->
        val orderId = entry.toRoute<OrderDestination>().orderId
        OrderDetailRoute(
            graph = graph,
            connection = connection,
            orderId = orderId,
            onBack = back,
            onOpenCode = { navController.navigate(OrderCodeDestination(orderId, it)) },
            onOpenMail = { messageId, folderId ->
                navController.navigate(Route.Reader(messageId, listOfNotNull(folderId), orderId = orderId))
            },
        )
    }
    composable<OrderCodeDestination> { entry ->
        val args = entry.toRoute<OrderCodeDestination>()
        OrderCodeRoute(graph, connection, args.orderId, args.factId, onClose = back)
    }
}
