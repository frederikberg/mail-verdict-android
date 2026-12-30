package com.frederikberg.mailverdict.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.mailboxes.MailboxesEntry
import com.frederikberg.mailverdict.spamreview.SpamReviewRoute
import kotlinx.serialization.Serializable

/** The queue of messages the filter calls spam that nobody has ruled on yet. */
@Serializable
data object SpamReviewDestination : Route

/** The overview's way into the queue. */
@Composable
fun spamReviewMailboxesEntry(onOpen: () -> Unit): MailboxesEntry =
    MailboxesEntry("spam-review", stringResource(R.string.spamreview_title), Icons.Default.Warning, onClick = onOpen)

/** The queue; a row opens the reader paging through it. */
fun NavGraphBuilder.spamReviewDestinations(
    graph: AppGraph,
    connection: Connection,
    navController: NavHostController,
) {
    composable<SpamReviewDestination> {
        SpamReviewRoute(
            graph = graph,
            connection = connection,
            onBack = { navController.popBackStack() },
            onOpen = { navController.navigate(Route.Reader(it.messageId, listOf(it.folderId), fromSpamReview = true)) },
            onOpenRules = { navController.navigate(Route.Rules) },
        )
    }
}
