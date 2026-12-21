package com.arena.wasteland

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun ContentResolver.findStoryImage(tree: Uri, path: String): Uri? {
    val parts = path.removePrefix("Assets/").split('/')
    if (!path.startsWith("Assets/img/") || parts.any { it.isBlank() || it == "." || it == ".." }) return null
    val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE)
    var id = DocumentsContract.getTreeDocumentId(tree)
    parts.forEachIndexed { index, part ->
        val directory = index < parts.lastIndex
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
        var child: String? = null
        query(children, columns, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val type = cursor.getString(2).orEmpty()
                if (cursor.getString(1) == part && (if (directory) type == DocumentsContract.Document.MIME_TYPE_DIR
                    else type.startsWith("image/"))) {
                    if (child != null) return null
                    child = cursor.getString(0)
                }
            }
        }
        id = child ?: return null
    }
    return DocumentsContract.buildDocumentUriUsingTree(tree, id)
}

private fun ContentResolver.decodeStoryImage(uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds); Unit } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1440) sample *= 2
    return openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null,
        BitmapFactory.Options().apply { inSampleSize = sample }) }
}

private sealed interface ImageStatus {
    data object Loading : ImageStatus
    data object Missing : ImageStatus
    data class Ready(val bitmap: Bitmap) : ImageStatus
}

@Composable
internal fun StoryImagePreview(image: StoryImage, assets: Uri?) {
    val label = image.description.ifBlank { image.path }
    if (assets == null) {
        Text("Select Assets to load image: $label")
        return
    }
    val resolver = LocalContext.current.contentResolver
    val status by produceState<ImageStatus>(ImageStatus.Loading, assets, image.path) {
        value = ImageStatus.Loading
        value = withContext(Dispatchers.IO) {
            try {
                resolver.findStoryImage(assets, image.path)?.let { resolver.decodeStoryImage(it) }
                    ?.let { ImageStatus.Ready(it) } ?: ImageStatus.Missing
            } catch (_: Exception) {
                ImageStatus.Missing
            }
        }
    }
    when (val result = status) {
        ImageStatus.Loading -> Text("Loading image: $label")
        ImageStatus.Missing -> Text("Image unavailable: $label")
        is ImageStatus.Ready -> Image(result.bitmap.asImageBitmap(), contentDescription = label,
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp))
    }
}
