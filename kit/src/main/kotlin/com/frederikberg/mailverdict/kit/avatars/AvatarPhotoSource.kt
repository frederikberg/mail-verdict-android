package com.frederikberg.mailverdict.kit.avatars

import com.frederikberg.mailverdict.contract.ContactPhotoIndexEntry
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Where a sender's photo is read from. */
sealed interface AvatarPhotoSource {
    /**
     * This server's own `/contacts/{id}/photo`, fetched with the app's credential. [version] changes with
     * the picture, so a changed photo is a different source and is fetched again.
     */
    data class Embedded(
        val contactId: String,
        val version: String? = null,
    ) : AvatarPhotoSource

    /** A third party's own address, listed only for a sender the account allowlists; fetched without the app's credential. */
    data class Remote(
        val url: String,
    ) : AvatarPhotoSource

    companion object {
        /** Null for a photo address that is neither a path on this server nor an http(s) address. */
        fun of(entry: ContactPhotoIndexEntry): AvatarPhotoSource? =
            when {
                entry.photoUrl.startsWith("/") -> Embedded(entry.contactId, entry.version)
                entry.photoUrl.toHttpUrlOrNull() != null -> Remote(entry.photoUrl)
                else -> null
            }
    }
}
