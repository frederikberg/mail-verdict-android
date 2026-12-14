package com.frederikberg.mailverdict.nav

import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.settings.AccountOrderStore
import com.frederikberg.mailverdict.kit.settings.UnifiedSetupStore
import com.frederikberg.mailverdict.setup.AccountOrderRoute
import com.frederikberg.mailverdict.setup.UnifiedViewsRoute
import kotlinx.serialization.Serializable

/** The unified views' setup. */
@Serializable
data object UnifiedViewsDestination : Route

/** The order accounts are listed in. */
@Serializable
data object AccountOrderDestination : Route

/** The setup screens reached from Settings. */
fun NavGraphBuilder.setupDestinations(
    connection: Connection,
    navController: NavHostController,
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<UnifiedViewsDestination> {
        UnifiedViewsRoute(store = remember(connection) { UnifiedSetupStore(connection.api) }, onBack = back)
    }
    composable<AccountOrderDestination> {
        AccountOrderRoute(store = remember(connection) { AccountOrderStore(connection.api) }, onBack = back)
    }
}
