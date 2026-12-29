package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.SearchRequest
import com.frederikberg.mailverdict.contract.SearchResponse
import com.frederikberg.mailverdict.contract.SemanticSearchRequest
import com.frederikberg.mailverdict.contract.SemanticSearchResponse
import com.frederikberg.mailverdict.kit.net.ApiClient

/** Field-scoped text search ranked by field tier; 503 `search_unavailable` when no search answers. */
suspend fun ApiClient.search(request: SearchRequest): SearchResponse =
    send(
        SearchResponse.serializer(),
        "/search",
        method = "POST",
        body = encode(SearchRequest.serializer(), request),
        isRead = true,
    )

/** Semantic search; answers 503 `semantic_unavailable` when the server has no embedding provider. */
suspend fun ApiClient.semanticSearch(request: SemanticSearchRequest): SemanticSearchResponse =
    send(
        SemanticSearchResponse.serializer(),
        "/embeddings/search",
        method = "POST",
        body = encode(SemanticSearchRequest.serializer(), request),
        isRead = true,
    )
