package com.frederikberg.mailverdict.share

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import com.frederikberg.mailverdict.kit.orders.OrderUploadFile
import com.frederikberg.mailverdict.kit.share.ShareFile
import com.frederikberg.mailverdict.kit.share.ShareFitPolicy
import com.frederikberg.mailverdict.kit.share.ShareImagePlan
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Applies [ShareImagePlan]: re-encodes an image as JPEG, scaled down when the plan asks.
 *
 * The header is read first, so an image that needs nothing is never decoded, and a scaled one is
 * decoded at the target size rather than in full. [ImageDecoder] turns the photo upright as the camera
 * recorded it, which a re-encoded copy would otherwise lose; it exists from Android 9, and below that
 * the image goes out as it is.
 */
object ShareImageFit {
    /** The fitted file, or null when the bytes should go out unchanged (nothing to do, or the image cannot be decoded). */
    fun apply(
        file: File,
        filename: String,
        contentType: String,
        policy: ShareFitPolicy,
    ): ShareFile? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val plan = ShareImagePlan.plan(contentType, filename, bounds.outWidth, bounds.outHeight, policy) ?: return null
        return try {
            val bitmap =
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = max(info.size.width, info.size.height)
                    val edge = plan.maxLongEdge
                    if (edge != null && edge < longest) {
                        val scale = edge.toDouble() / longest
                        decoder.setTargetSize(
                            (info.size.width * scale).roundToInt().coerceAtLeast(1),
                            (info.size.height * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                }
            val jpeg = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpeg)
            bitmap.recycle()
            ShareFile(OrderUploadFile.jpegFilename(filename), "image/jpeg", jpeg.toByteArray())
        } catch (_: IOException) {
            null
        } catch (_: OutOfMemoryError) {
            // The original bytes are still a valid file to send; only the conversion did not fit.
            null
        }
    }

    private const val JPEG_QUALITY = 85
}
