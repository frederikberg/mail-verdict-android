package com.frederikberg.mailverdict.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoLoader
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoSource
import com.frederikberg.mailverdict.kit.avatars.AvatarStyle
import kotlinx.coroutines.delay

/** Where avatars fetch their photos from; absent (a preview, a screenshot test) they show initials. */
val LocalAvatarPhotos = staticCompositionLocalOf<AvatarPhotoLoader<ImageBitmap>?> { null }

/** How long a row is on screen before its photo is asked for, so rows flung past cost nothing. */
private const val SETTLE_MS = 120L

/**
 * A sender: their photo when there is one, otherwise their initials on a colour the same sender
 * always gets. [identity] picks the colour (an address where there is one), [accountEmoji] marks the
 * account a row of a unified view belongs to at the bottom-trailing corner. A photo already loaded is
 * drawn in the first frame, so a row scrolling back never flashes initials.
 */
@Composable
fun Avatar(
    identity: String,
    displayName: String,
    photo: AvatarPhotoSource?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    accountEmoji: String? = null,
) {
    val photos = LocalAvatarPhotos.current
    var image by remember(photo, photos) { mutableStateOf(photo?.let { photos?.cached(it) }) }
    LaunchedEffect(photo, photos) {
        if (photo == null || photos == null || image != null) return@LaunchedEffect
        delay(SETTLE_MS)
        image = photos.load(photo)
    }
    // Sized in dp whatever the user's font scale, so the letters stay inside the circle.
    val density = LocalDensity.current
    Box(modifier.size(size).clearAndSetSemantics { }) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(CircleShape),
            )
        } else {
            val hue = AvatarStyle.color(identity)
            val color = Color(0xFF000000.toInt() or hue)
            val ink = avatarInk(hue)
            Box(
                Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(color.copy(alpha = AvatarStyle.FILL_SHARE)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    AvatarStyle.initials(displayName),
                    color = ink,
                    fontWeight = FontWeight.Medium,
                    fontSize = with(density) { (size * INITIALS_SHARE).toSp() },
                    maxLines = 1,
                )
            }
        }
        if (!accountEmoji.isNullOrEmpty()) {
            Text(
                accountEmoji,
                fontSize = with(density) { (size * BADGE_SHARE).toSp() },
                maxLines = 1,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .padding(1.dp),
            )
        }
    }
}

/**
 * The colour of what is drawn on an avatar's pale fill of [hue]: a tone of the hue that reads on it, on the page
 * and on a card alike, in the light and the dark theme.
 */
@Composable
fun avatarInk(hue: Int): Color {
    val scheme = MaterialTheme.colorScheme
    val grounds = listOf(scheme.surface, scheme.surfaceContainerHighest).map { it.toArgb() and 0xFFFFFF }
    return remember(hue, grounds) { Color(0xFF000000.toInt() or AvatarStyle.ink(hue, grounds)) }
}

private const val INITIALS_SHARE = 0.4f
private const val BADGE_SHARE = 0.35f
