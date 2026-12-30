package com.frederikberg.mailverdict.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.accounts.AccountDetailRoute
import com.frederikberg.mailverdict.accounts.AccountsRoute
import com.frederikberg.mailverdict.accounts.AddAccountRoute
import com.frederikberg.mailverdict.accounts.EditAccountRoute
import com.frederikberg.mailverdict.accounts.FolderOrderRoute
import com.frederikberg.mailverdict.accounts.ImageExceptionsRoute
import com.frederikberg.mailverdict.accounts.accountsStore
import com.frederikberg.mailverdict.accounts.identitiesStore
import com.frederikberg.mailverdict.compose.composeArea
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.kit.accounts.FolderOrderStore
import com.frederikberg.mailverdict.kit.accounts.ImageExceptionsStore
import com.frederikberg.mailverdict.kit.assistant.setsUpAccounts
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.settings.AdminSettingsCategory
import com.frederikberg.mailverdict.kit.settings.AdminSettingsStore
import com.frederikberg.mailverdict.rules.RulesRoute
import com.frederikberg.mailverdict.rules.rulesStore
import com.frederikberg.mailverdict.security.OperatorViewRoute
import com.frederikberg.mailverdict.security.SecurityRoute
import com.frederikberg.mailverdict.settings.AccessKeysRoute
import com.frederikberg.mailverdict.settings.AdminSettingsRoute
import com.frederikberg.mailverdict.settings.SettingWrites
import com.frederikberg.mailverdict.settings.UserSettingsRoute
import com.frederikberg.mailverdict.settings.accessKeysStore
import com.frederikberg.mailverdict.settings.rememberSettingWrites
import com.frederikberg.mailverdict.settings.userSettingsStore
import kotlinx.serialization.Serializable

/** One account's folders: their order, which show in the sidebar, and which the AI looks at. */
@Serializable
data class FolderOrderDestination(
    val accountId: String,
) : Route

/** The senders and domains of one account whose remote images load without asking. */
@Serializable
data class ImageExceptionsDestination(
    val accountId: String,
) : Route

/** The agents, scripts and other clients that act as the person. */
@Serializable
data object AccessKeysDestination : Route

/** The person's devices, their Mail Key and the ways back in. */
@Serializable
data object SecurityDestination : Route

/** What whoever runs the server can read, in the server's own words. */
@Serializable
data object OperatorViewDestination : Route

/** One server-wide settings category, for an administrator. */
@Serializable
data class AdminSettingsDestination(
    val category: String,
) : Route

/**
 * The screens for accounts, rules, mail settings and security.
 */
fun NavGraphBuilder.accountDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<Route.Accounts> {
        // Read again here so a tap on Add has an answer to choose between the chat and the form.
        rememberAssistantState(graph, connection)
        AccountsRoute(
            store = graph.accountsStore(connection),
            onBack = back,
            onAdd = { navController.navigateToAddAccount(graph, connection) },
            onOpen = { navController.navigate(Route.Account(it)) },
        )
    }
    composable<Route.AddAccount> {
        AddAccountRoute(
            store = graph.accountsStore(connection),
            onBack = back,
        )
    }
    composable<Route.Account> { entry ->
        val accountId = entry.toRoute<Route.Account>().accountId
        val assistant = rememberAssistantState(graph, connection)
        AccountDetailRoute(
            store = graph.accountsStore(connection),
            identities = graph.identitiesStore(connection, accountId),
            accountId = accountId,
            onBack = back,
            onEdit = { navController.navigate(Route.EditAccount(accountId)) },
            onOpenFolders = { navController.navigate(FolderOrderDestination(accountId)) },
            onOpenImageExceptions = { navController.navigate(ImageExceptionsDestination(accountId)) },
            onFixWithAssistant =
                if (assistant.setsUpAccounts) {
                    {
                        navController.navigate(
                            AssistantRoutes.newChat(ChatStarterKind.FixAccount, accountId = accountId),
                        )
                    }
                } else {
                    null
                },
        )
    }
    composable<Route.EditAccount> { entry ->
        EditAccountRoute(
            store = graph.accountsStore(connection),
            accountId = entry.toRoute<Route.EditAccount>().accountId,
            onBack = back,
        )
    }
    composable<FolderOrderDestination> { entry ->
        val accountId = entry.toRoute<FolderOrderDestination>().accountId
        val store = remember(connection, accountId) { FolderOrderStore(connection.api, accountId) }
        FolderOrderRoute(store = store, onBack = back)
    }
    composable<ImageExceptionsDestination> { entry ->
        val accountId = entry.toRoute<ImageExceptionsDestination>().accountId
        val store = remember(connection, accountId) { ImageExceptionsStore(connection.api, accountId) }
        ImageExceptionsRoute(store = store, onBack = back)
    }
    composable<AdminSettingsDestination> { entry ->
        val category = AdminSettingsCategory.byId(entry.toRoute<AdminSettingsDestination>().category)
        val me by connection.me.me.collectAsState()
        val store = remember(connection, category) { category?.let { AdminSettingsStore(connection.api, it) } }
        AdminSettingsRoute(
            category = category,
            store = store,
            me = me,
            onBack = back,
            writes = settingWrites(graph, connection),
        )
    }
    composable<AccessKeysDestination> { AccessKeysRoute(store = graph.accessKeysStore(connection), onBack = back) }
    composable<Route.Rules> {
        RulesRoute(
            store = graph.rulesStore(connection),
            accounts = graph.accountsStore(connection),
            onBack = back,
            onDescribeRule = { navController.navigate(AssistantRoutes.newChat(ChatStarterKind.Rule)) },
        )
    }
    composable<Route.MailSettings> {
        UserSettingsRoute(graph.userSettingsStore(connection), back, settingWrites(graph, connection))
    }
    composable<SecurityDestination> {
        SecurityRoute(
            graph = graph,
            connection = connection,
            onOpenOperatorView = { navController.navigate(OperatorViewDestination) },
            onBack = back,
        )
    }
    composable<OperatorViewDestination> { OperatorViewRoute(connection, onBack = back) }
}

/** Written also as the screen goes; what the server then refuses is said wherever the person is. */
@Composable
private fun settingWrites(
    graph: AppGraph,
    connection: Connection,
): SettingWrites = rememberSettingWrites(graph.appScope, graph.composeArea(connection)::notify)
