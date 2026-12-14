package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.MessageActionKind
import com.frederikberg.mailverdict.contract.MessageActionRequest
import com.frederikberg.mailverdict.kit.api.performAction
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import java.util.UUID

/**
 * Marks the mail of a notification read, in one request with no list on screen to keep in step. True
 * when nothing is left to do for the notification: the mail is read, or no longer exists. False when
 * it is still unread (offline, refused), so the person is told rather than left thinking it worked.
 */
suspend fun markReadFromNotification(
    api: ApiClient,
    messageId: String,
): Boolean =
    try {
        api
            .performAction(
                messageId,
                MessageActionRequest(MessageActionKind.MarkRead, idempotencyKey = UUID.randomUUID().toString()),
            ).success
    } catch (e: ApiError) {
        e.statusCode == 404
    }
