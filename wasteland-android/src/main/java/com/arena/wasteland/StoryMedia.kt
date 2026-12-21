package com.arena.wasteland

import android.content.ContentResolver
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.provider.DocumentsContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun ContentResolver.findStoryAsset(tree: Uri, path: String, folder: String, mimePrefix: String): Uri? {
    val parts = path.removePrefix("Assets/").split('/')
    if (!path.startsWith("Assets/$folder/") || parts.any { it.isBlank() || it == "." || it == ".." }) return null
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
                    else type.startsWith(mimePrefix))) {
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
    val status by key(assets, image.path) {
        produceState<ImageStatus>(ImageStatus.Loading) {
            value = ImageStatus.Loading
            value = withContext(Dispatchers.IO) {
                try {
                    resolver.findStoryAsset(assets, image.path, "img", "image/")?.let { resolver.decodeStoryImage(it) }
                        ?.let { ImageStatus.Ready(it) } ?: ImageStatus.Missing
                } catch (_: Exception) {
                    ImageStatus.Missing
                }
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


@Composable
internal fun StoryAudioPlayer(cue: StoryAudioCue?, paths: List<String>, assets: Uri?, enabled: Boolean) {
    if (!enabled || cue?.track == null || assets == null) return
    if (paths.isEmpty()) {
        Text("Audio track unavailable: ${cue.track}")
        return
    }
    val context = LocalContext.current
    val lookup by key(assets, paths) {
        produceState<Pair<Boolean, Uri?>>(false to null) {
            value = false to null
            val selected = withContext(Dispatchers.IO) {
                try {
                    paths.firstNotNullOfOrNull { context.contentResolver.findStoryAsset(assets, it, "audio", "audio/") }
                } catch (_: Exception) { null }
            }
            value = true to selected
        }
    }
    val (resolved, uri) = lookup
    if (!resolved) {
        Text("Finding audio file: ${cue.track}")
        return
    }
    val owner = generateSequence(context) { (it as? ContextWrapper)?.baseContext?.takeIf { base -> base !== it } }
        .filterIsInstance<LifecycleOwner>().firstOrNull()
    val selected = uri
    if (selected != null && owner != null) {
        var status by remember(selected, cue) { mutableStateOf("Preparing audio: ${cue.track}") }
        DisposableEffect(selected, cue, owner) {
            val player = MediaPlayer()
            var ready = false
            var failed = false
            var finished = false
            fun failPlayback() {
                failed = true
                status = "Could not play audio: ${cue.track}"
            }
            fun startPlayback() {
                try {
                    player.start()
                    status = if (player.isPlaying) "Playing audio: ${cue.track}" else "Audio ready: ${cue.track}"
                } catch (_: IllegalStateException) { failPlayback() }
            }
            val observer = LifecycleEventObserver { _, event ->
                if (ready && !failed && !finished) when (event) {
                    Lifecycle.Event.ON_RESUME -> startPlayback()
                    Lifecycle.Event.ON_PAUSE -> try {
                        if (player.isPlaying) player.pause()
                        status = "Audio paused: ${cue.track}"
                    } catch (_: IllegalStateException) { failPlayback() }
                    else -> Unit
                }
            }
            owner.lifecycle.addObserver(observer)
            try {
                player.setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                player.setDataSource(context, selected)
                player.isLooping = cue.loop
                val volume = cue.volume.toFloat()
                player.setVolume(volume, volume)
                player.setOnErrorListener { _, _, _ -> failPlayback(); true }
                player.setOnPreparedListener {
                    ready = true
                    if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) startPlayback()
                    else status = "Audio ready: ${cue.track}"
                }
                player.setOnCompletionListener {
                    finished = true
                    status = "Audio finished: ${cue.track}"
                }
                player.prepareAsync()
            } catch (_: Exception) {
                failPlayback()
            }
            onDispose {
                owner.lifecycle.removeObserver(observer)
                player.release()
            }
        }
        Text(status)
    } else Text("Audio file not available: ${cue.track}")
}
