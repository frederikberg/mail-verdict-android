package com.frederikberg.mailverdict.maillist

import androidx.compose.ui.graphics.ImageBitmap
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.actions.FileIntentPersistence
import com.frederikberg.mailverdict.kit.actions.InMemoryIntentPersistence
import com.frederikberg.mailverdict.kit.actions.IntentPersistence
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoFetcher
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoLoader
import com.frederikberg.mailverdict.kit.cache.FileOfflineCache
import com.frederikberg.mailverdict.kit.cache.NoOfflineCache
import com.frederikberg.mailverdict.kit.cache.OfflineCache
import com.frederikberg.mailverdict.kit.maillist.ListScope
import com.frederikberg.mailverdict.kit.maillist.MailArea
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.nav.Route
import com.frederikberg.mailverdict.ui.decodeAvatar
import java.io.File
import java.security.MessageDigest

/** The list and reader stores of [connection], kept for as long as it lasts. */
fun AppGraph.mailArea(connection: Connection): MailArea =
    connectionStores.get(connection, MailArea::class) { scope ->
        MailArea(
            connection,
            scope,
            offlineCache(connection),
            mailPreferences,
            mailPreferences,
            intentPersistence(connection),
            mailPreferences,
        )
    }

/** The decoded sender photos of [connection], shared by every list. The plain client carries no credential: only this server's own photos get the app's, through the API client. */
fun AppGraph.avatarPhotos(connection: Connection): AvatarPhotoLoader<ImageBitmap> =
    connectionStores.get(connection, AvatarPhotoLoader::class) { scope ->
        AvatarPhotoLoader(
            scope,
            AvatarPhotoFetcher(connection.api, httpClient)::fetch,
            ::decodeAvatar,
            { it.width * it.height * BYTES_PER_PIXEL },
        )
    }

private const val BYTES_PER_PIXEL = 4

/** One directory per server, so two servers never share a saved page; none at all in a fixture run, which keeps nothing. */
private fun AppGraph.offlineCache(connection: Connection): OfflineCache =
    if (fixtureMode) {
        NoOfflineCache
    } else {
        FileOfflineCache(File(mailCacheRoot, serverDirectory(connection.serverUrl)))
    }

/** What the queue has not got to the server yet is kept in files, not in the cache: the system may empty a cache, and an unsent action is not a copy of anything. */
private fun AppGraph.intentPersistence(connection: Connection): IntentPersistence =
    if (fixtureMode) {
        InMemoryIntentPersistence()
    } else {
        FileIntentPersistence(File(actionsRoot, serverDirectory(connection.serverUrl) + ".json"))
    }

/** One directory name per server, the same wherever the app keeps something per server. */
internal fun serverDirectory(serverUrl: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(serverUrl.trim().lowercase().toByteArray())
        .take(8)
        .joinToString("") { "%02x".format(it) }

/** The list a navigation route names. */
fun Route.MailList.toListScope(): ListScope =
    when {
        unifiedViewId != null -> ListScope.Unified(unifiedViewId, unifiedName ?: title)
        accountId != null && folderId != null -> ListScope.Folder(accountId, folderId)
        else -> error("a mail list route names a folder or a unified view")
    }
