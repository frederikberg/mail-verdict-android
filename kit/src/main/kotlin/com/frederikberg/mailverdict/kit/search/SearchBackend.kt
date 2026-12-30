package com.frederikberg.mailverdict.kit.search

import com.frederikberg.mailverdict.contract.SearchRequest
import com.frederikberg.mailverdict.contract.SemanticSearchRequest
import com.frederikberg.mailverdict.kit.api.search
import com.frederikberg.mailverdict.kit.api.semanticSearch
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId

/** What one search request came back with. */
sealed interface SearchOutcome {
    data class Page(
        val hits: List<SearchHit>,
        val hasMore: Boolean,
        val nextCursor: String?,
        val total: Int?,
        /** The server is still reading the person's mail for the search: matches can be missing. */
        val catchingUp: Boolean = false,
    ) : SearchOutcome

    /**
     * [semanticUnavailable]: a semantic query the server could not embed, the one failure that has a fallback.
     * [catchingUp]: the server is locked and this phone is unlocking it, which is no failure to a person.
     * [away]: the server's search does not answer at the moment, which passes by itself.
     */
    data class Failure(
        val message: String,
        val semanticUnavailable: Boolean,
        val catchingUp: Boolean = false,
        val away: Boolean = false,
    ) : SearchOutcome
}

/** The seam between the store and the network, so the store's timing rules run in virtual time. */
fun interface SearchBackend {
    suspend fun search(
        context: SearchContext,
        before: String?,
    ): SearchOutcome
}

/** Asks the server. A preset window is resolved at the moment of each request. */
class ApiSearchBackend(
    private val api: ApiClient,
    private val now: () -> Instant = Instant::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : SearchBackend {
    override suspend fun search(
        context: SearchContext,
        before: String?,
    ): SearchOutcome {
        val bounds = context.timeWindow?.bounds(now(), zone())
        val after = bounds?.first?.toString()
        val until = bounds?.second?.toString()
        return try {
            when (context.mode) {
                SearchMode.Text -> {
                    val response =
                        api.search(
                            SearchRequest(
                                q = context.query.trim(),
                                accountId = context.accountId,
                                folderIds = context.folderIds,
                                fields = context.fields?.map { it.wire },
                                receivedAfter = after,
                                receivedBefore = until,
                                before = before,
                            ),
                        )
                    SearchOutcome.Page(
                        response.results.map(SearchHit::of),
                        response.hasMore,
                        response.nextCursor,
                        response.total,
                        response.catchingUp,
                    )
                }
                SearchMode.Semantic -> {
                    val response =
                        api.semanticSearch(
                            SemanticSearchRequest(
                                q = context.query.trim(),
                                accountId = context.accountId,
                                folderIds = context.folderIds,
                                receivedAfter = after,
                                receivedBefore = until,
                            ),
                        )
                    SearchOutcome.Page(
                        response.results.map(SearchHit::of),
                        hasMore = false,
                        nextCursor = null,
                        total = response.results.size,
                        catchingUp = response.catchingUp,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            val detail = (e as? ApiError.Detail)?.detail
            SearchOutcome.Failure(
                e.userMessage,
                semanticUnavailable = detail == SEMANTIC_UNAVAILABLE,
                catchingUp = e.isLocked,
                away = detail == SEARCH_UNAVAILABLE,
            )
        }
    }

    private companion object {
        const val SEMANTIC_UNAVAILABLE = "semantic_unavailable"
        const val SEARCH_UNAVAILABLE = "search_unavailable"
    }
}
