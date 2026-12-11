package com.frederikberg.mailverdict.kit.avatars

import com.frederikberg.mailverdict.kit.api.getContactPhoto
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.awaitRaw
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The bytes of a photo. An embedded photo is this server's and goes through the app's client with
 * its credential; a third party's photo goes through [plainHttp], which carries none, so the app's
 * credential never reaches someone else's server.
 */
class AvatarPhotoFetcher(
    private val api: ApiClient,
    private val plainHttp: OkHttpClient,
) {
    /** Null when the photo is missing, refused or larger than [AvatarPhotoLoader.MAX_PHOTO_BYTES]. */
    suspend fun fetch(source: AvatarPhotoSource): ByteArray? {
        val bytes =
            when (source) {
                is AvatarPhotoSource.Embedded -> api.getContactPhoto(source.contactId).data
                is AvatarPhotoSource.Remote -> {
                    val request =
                        Request
                            .Builder()
                            .url(source.url)
                            .header("Accept", "image/*")
                            .build()
                    val response = plainHttp.newCall(request).awaitRaw()
                    if (response.code !in 200..299) return null
                    response.body
                }
            }
        return bytes.takeIf { it.isNotEmpty() && it.size <= AvatarPhotoLoader.MAX_PHOTO_BYTES }
    }
}
