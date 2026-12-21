package com.arena.wasteland

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.concurrent.Executors
import android.os.Handler
import android.os.Looper

private val storyReader = Executors.newSingleThreadExecutor()
private const val MAX_PACK_BYTES = 12 * 1024 * 1024

@Composable
internal fun PackPreview() {
    val resolver = LocalContext.current.contentResolver
    var pack by remember { mutableStateOf<StoryPack?>(null) }
    var id by remember { mutableStateOf("") }
    var entryVariables by remember { mutableStateOf(StoryCommands.initialClock) }
    var fieldValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var lookup by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            loading = true
            error = null
            storyReader.execute {
                val result = runCatching {
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val length = input.read(buffer)
                            if (length == -1) break
                            require(output.size() + length <= MAX_PACK_BYTES) { "Story pack exceeds 12 MiB" }
                            output.write(buffer, 0, length)
                        }
                        output.toByteArray()
                    } ?: kotlin.error("Unable to open story pack")
                    StoryPack.parse(bytes.toString(Charsets.UTF_8))
                }
                Handler(Looper.getMainLooper()).post {
                    result.onSuccess { pack = it; id = it.startId; entryVariables = StoryCommands.initialClock; fieldValues = emptyMap(); lookup = "" }
                        .onFailure { error = it.message ?: "Unable to read story pack" }
                    loading = false
                }
            }
        }
    }
    Column {
        Button(onClick = { picker.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
            enabled = !loading) { Text("Import story pack (preview)") }
        if (loading) Text("Reading story pack…")
        error?.let { Text(it) }
        pack?.let { currentPack ->
            Text("${currentPack.passages.size} passages · preview (state is not saved)")
            OutlinedTextField(lookup, { lookup = it }, label = { Text("Passage ID") }, singleLine = true)
            TextButton(onClick = { entryVariables = StoryCommands.initialClock; fieldValues = emptyMap(); id = lookup.trim() }, enabled = lookup.trim() in currentPack.passages) {
                Text("Open passage")
            }
            TextButton(onClick = { entryVariables = StoryCommands.initialClock; fieldValues = emptyMap(); id = currentPack.startId }) { Text("Return to entry") }
            Text(currentPack.passages.getValue(id).name)
            val passage = remember(currentPack, id, entryVariables) { currentPack.staticPassage(id, entryVariables) }
            if (passage == null) Text(currentPack.blockedHint(id, entryVariables))
            else {
                val clock = passage.variables
                Text("Day ${clock["GameDay"]} · %02d:%02d".format(clock["CurHr"], clock["CurMn"]))
                passage.meters.forEach { (name, meter) ->
                    Text("$name: ${meter.current} / ${meter.max}")
                    LinearProgressIndicator(progress = { (meter.current.toFloat() / meter.max).coerceIn(0f, 1f) })
                }
                passage.audio.lastOrNull()?.track?.let { Text("Audio not loaded: $it") }
                passage.images.forEach { image ->
                    Text("Image not loaded: ${image.description.ifBlank { image.path }}")
                }
                if (passage.text.isNotBlank()) Text(passage.text)
                passage.fields.forEach { field ->
                    OutlinedTextField(
                        value = fieldValues[field.key] ?: field.default,
                        onValueChange = { fieldValues = fieldValues + (field.key to it) },
                        label = { Text(field.key) },
                        singleLine = true
                    )
                }
                passage.actions.forEach { action ->
                    TextButton(onClick = { entryVariables = action.variables }) { Text(action.label) }
                }
                passage.choices.forEach { choice ->
                    TextButton(onClick = { entryVariables = choice.entryVariables; id = choice.targetId }) { Text(choice.label) }
                }
            }
        }
    }
}
