package com.frederikberg.mailverdict.contacts

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A contact's picture as the form sends it: the middle square of the photo, at most [EDGE] pixels on a
 * side, as a JPEG `data:` URL, well under the server's limit for an upload. [ImageDecoder] turns the
 * photo upright as the camera recorded it; it exists from Android 9, and below that the picture is taken
 * as its pixels lie.
 */
object ContactPhotos {
    private const val EDGE = 512
    private const val JPEG_QUALITY = 85
    private const val PREFIX = "data:image/jpeg;base64,"

    /** The picture at [uri] as a `data:` URL, or null when it cannot be read as an image. */
    fun dataUrl(
        resolver: ContentResolver,
        uri: Uri,
    ): String? =
        try {
            decode(resolver, uri)?.let { square(it) }?.let { bitmap ->
                val jpeg = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpeg)
                bitmap.recycle()
                PREFIX + Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP)
            }
        } catch (_: IOException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: SecurityException) {
            null
        }

    /** A picture picked in the form, for its preview; null for anything that is not one of ours. */
    fun preview(dataUrl: String?): ImageBitmap? {
        if (dataUrl == null || !dataUrl.startsWith(PREFIX)) return null
        val bytes =
            runCatching { Base64.decode(dataUrl.removePrefix(PREFIX), Base64.DEFAULT) }.getOrNull() ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }

    private fun decode(
        resolver: ContentResolver,
        uri: Uri,
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val shortest = min(info.size.width, info.size.height)
                if (shortest > EDGE * 2) {
                    val scale = EDGE * 2.0 / shortest
                    decoder.setTargetSize(
                        (info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= EDGE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun square(bitmap: Bitmap): Bitmap {
        val side = min(bitmap.width, bitmap.height)
        val cropped = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        val target = min(side, EDGE)
        val scaled = if (target == side) cropped else Bitmap.createScaledBitmap(cropped, target, target, true)
        if (cropped !== bitmap) bitmap.recycle()
        if (scaled !== cropped) cropped.recycle()
        return scaled
    }
}
