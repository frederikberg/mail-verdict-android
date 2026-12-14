package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.SpamReviewListResponse
import com.frederikberg.mailverdict.kit.net.ApiClient

/** One page of the messages the classifier calls spam that nobody has ruled on; [before] is the previous page's cursor. */
suspend fun ApiClient.listSpamReview(
    before: String? = null,
    limit: Int? = null,
): SpamReviewListResponse =
    send(
        SpamReviewListResponse.serializer(),
        "/verdicts/spam-review",
        query = query("before" to before, "limit" to limit),
    )
