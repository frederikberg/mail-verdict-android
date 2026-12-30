package com.frederikberg.mailverdict.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.contract.AiPurpose
import com.frederikberg.mailverdict.kit.search.MessageTarget
import com.frederikberg.mailverdict.kit.search.SearchRow
import com.frederikberg.mailverdict.kit.search.SemanticState
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.avatarPhotos
import com.frederikberg.mailverdict.maillist.mailArea
import com.frederikberg.mailverdict.ui.LocalAvatarPhotos

/**
 * Search wired to its store, kept for as long as the sign-in lasts so Back from a message finds the
 * results and the position where they were. [accountId] and
 * [folderId] narrow it to where it was opened from; [scopeLabel] names that place in the chip that
 * lifts the narrowing.
 */
@Composable
fun SearchRoute(
    graph: AppGraph,
    connection: Connection,
    accountId: String?,
    folderId: String?,
    scopeLabel: String?,
    onOpenMessage: (MessageTarget) -> Unit,
    onBack: () -> Unit,
    /** The mail with one person, from or to this address, already searched: no keyboard comes up. */
    address: String? = null,
    onOpenSecurity: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    val store =
        remember(connection, accountId, folderId, address) {
            if (address != null) {
                graph.addressSearchStore(connection, address)
            } else {
                graph.searchStore(connection, accountId, folderId, SearchPreferences(context, graph.fixtureMode))
            }
        }
    val state by store.state.collectAsState()
    DisposableEffect(store) {
        store.setOnScreen(true)
        onDispose { store.setOnScreen(false) }
    }
    val ai by connection.aiProviders.state.collectAsState()
    val meaningRefused = ai.withoutAgreement(AiPurpose.Search).isNotEmpty()
    // Allowed meanwhile: the list that went by the words is asked for by meaning again.
    LaunchedEffect(store, meaningRefused) {
        if (!meaningRefused && store.state.value.semanticState == SemanticState.Unavailable) store.runSearch()
    }
    val area = remember(connection) { graph.mailArea(connection) }
    val photos by area.avatars.photos.collectAsState()
    val accountIds = state.rows.filterIsInstance<SearchRow.Hit>().mapTo(HashSet()) { it.hit.accountId }
    LaunchedEffect(accountIds) { area.avatars.ensure(accountIds) }

    CompositionLocalProvider(LocalAvatarPhotos provides remember(connection) { graph.avatarPhotos(connection) }) {
        SearchScreen(
            state = state,
            initialQuery = state.context.query,
            scopeLabel = scopeLabel.takeIf { state.context.accountId != null || state.context.folderIds != null },
            photos = photos,
            meaningRefused = meaningRefused,
            callbacks =
                SearchCallbacks(
                    onBack = onBack,
                    onQuery = store::queryChanged,
                    onContext = store::updateContext,
                    onOpen = { onOpenMessage(MessageTarget(it.id, it.accountId, it.folderId)) },
                    onLoadMore = store::loadMore,
                    onChangeAi = onOpenSecurity,
                    onRefresh = store::runSearch,
                ),
            focusOnOpen = address == null,
        )
    }
}
