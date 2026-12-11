package com.frederikberg.mailverdict.orders

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.frederikberg.mailverdict.kit.orders.OrderUploadFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/** The two ways to pick something for the orders: any file, or photos from the gallery. */
class OrderFilePickers(
    val pickFiles: () -> Unit,
    val pickPhotos: () -> Unit,
)

/**
 * The system file picker on its own, offering the documents of [types] (any type when empty), each picked
 * one read and prepared the same way as for the orders.
 */
@Composable
fun rememberFilePicker(
    types: List<String>,
    onPicked: (OrderUploadFile) -> Unit,
    onFailure: (String) -> Unit,
): () -> Unit {
    val read = rememberPickedReader(onPicked, onFailure)
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { read(it) }
    val offered = types.ifEmpty { listOf("*/*") }.toTypedArray()
    return { files.launch(offered) }
}

/**
 * The system file picker and photo picker, neither of which needs a permission. Each picked item is read
 * and arrives once, ready to send: a HEIC photo, which the server cannot read, is turned into a JPEG.
 */
@Composable
fun rememberOrderFilePickers(
    onPicked: (OrderUploadFile) -> Unit,
    onFailure: (String) -> Unit,
): OrderFilePickers {
    val read = rememberPickedReader(onPicked, onFailure)
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { read(it) }
    val photos =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { read(it) }
    return OrderFilePickers(
        pickFiles = { files.launch(arrayOf("*/*")) },
        pickPhotos = { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}

/** Reads each picked document off the main thread and hands it on, or why it could not be read. */
@Composable
private fun rememberPickedReader(
    onPicked: (OrderUploadFile) -> Unit,
    onFailure: (String) -> Unit,
): (List<Uri>) -> Unit {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val failed by rememberUpdatedState(onFailure)
    return { uris ->
        scope.launch {
            for (uri in uris) {
                val file = withContext(Dispatchers.IO) { runCatching { readPicked(resolver, uri) } }
                file.fold(picked) { failed(it.message ?: uri.toString()) }
            }
        }
    }
}

private fun readPicked(
    resolver: ContentResolver,
    uri: Uri,
): OrderUploadFile {
    val name =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    val type = resolver.getType(uri)
    val data = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("The file could not be read.")
    if (OrderUploadFile.needsJpegConversion(type, name.orEmpty())) {
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
        if (bitmap != null) {
            val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            return OrderUploadFile(OrderUploadFile.jpegFilename(name.orEmpty()), "image/jpeg", jpeg.toByteArray())
        }
    }
    return OrderUploadFile.prepared(name, type, data)
}

private const val MAX_PHOTOS = 10
private const val JPEG_QUALITY = 90
