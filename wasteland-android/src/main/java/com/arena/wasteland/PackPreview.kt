package com.arena.wasteland

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.concurrent.Executors
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.os.Handler
import android.os.Looper

private val storyReader = Executors.newSingleThreadExecutor()
private const val MAX_PACK_BYTES = 12 * 1024 * 1024

private data class PreviewSnapshot(val id: String, val integers: Map<String, Int>, val fields: Map<String, String>, val strings: Map<String, String>, val audio: StoryAudioCue?)

private const val DEMO_JSON = """
{
  "schema_version": 1,
  "format": "SugarCube",
  "start_id": "1",
  "passages": [
    {"id": "1", "name": "Engine check", "source": "<<set ${'$'}points to 1>>[[Advance the clock|Result][${'$'}points += 2]]"},
    {"id": "2", "name": "Result", "source": "<<IncTime 5 minutes>><<if ${'$'}points is 3>>Engine state verified.<</if>>"}
  ]
}
"""
private val demoPack by lazy { StoryPack.parse(DEMO_JSON) }

private val fieldLabels = mapOf(
    "name" to "Name", "surname" to "Surname", "skincolour" to "Skin colour", "haircolour" to "Hair colour",
    "eyecolour" to "Eye colour", "height" to "Height (cm)", "penissize" to "Penis length (cm)"
)
private val attributeSlots = mapOf(
    "dexterityStat" to "Dexterity", "intelligenceStat" to "Intelligence", "charismaStat" to "Charisma",
    "constitutionStat" to "Constitution", "keensenseStat" to "Keen Sense", "strengthStat" to "Strength"
)

private fun StoryAction.displayLabel(): String {
    val subject = updatedSlots.mapNotNull(attributeSlots::get).singleOrNull() ?: return label
    return when (label) {
        "[+]" -> "Increase $subject"
        "[-]" -> "Decrease $subject"
        else -> label
    }
}

@Composable
internal fun PackPreview() {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val access = remember(context) { context.getSharedPreferences("preview_documents", Context.MODE_PRIVATE) }
    fun savedUri(key: String): Uri? = access.getString(key, null)?.let(Uri::parse)?.takeIf { uri ->
        resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
    }
    fun rememberUri(key: String, uri: Uri) {
        val previous = savedUri(key)
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            access.edit().putString(key, uri.toString()).apply()
            if (previous != null && previous != uri) {
                resolver.releasePersistableUriPermission(previous, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: SecurityException) {
            // Providers without persistent grants still work for the active preview session.
        }
    }
    var pack by remember { mutableStateOf<StoryPack?>(null) }
    var id by remember { mutableStateOf("") }
    var entryVariables by remember { mutableStateOf(StoryCommands.initialClock) }
    var storyStrings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var fieldValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var popupDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var carriedAudio by remember { mutableStateOf<StoryAudioCue?>(null) }
    var audioEnabled by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf<List<PreviewSnapshot>>(emptyList()) }
    fun start(next: StoryPack, target: String = next.startId) {
        pack = next
        id = target
        entryVariables = next.initialVariables
        fieldValues = emptyMap()
        storyStrings = next.initialStrings
        history = emptyList()
        carriedAudio = null
        popupDialog = null
    }
    var lookup by remember { mutableStateOf("") }
    var assetsRoot by remember { mutableStateOf(savedUri("assets")) }
    var recentPack by remember { mutableStateOf(savedUri("pack")) }
    val chooseAssets = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) result.data?.data?.let { uri ->
            assetsRoot = uri
            rememberUri("assets", uri)
        }
    }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun loadPack(uri: Uri, newlyPicked: Boolean) {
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
                result.onSuccess {
                    if (newlyPicked) {
                        rememberUri("pack", uri)
                        recentPack = savedUri("pack")
                    }
                    start(it)
                    lookup = ""
                }.onFailure { error = it.message ?: "Unable to read story pack" }
                loading = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) result.data?.data?.let { loadPack(it, true) }
    }
    Column {
        Button(onClick = {
            picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "application/octet-stream", "text/plain"))
                putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                    Uri.parse("content://com.android.providers.downloads.documents/root/downloads"))
            })
        },
            enabled = !loading) { Text("Import story pack (preview)") }
        recentPack?.let { uri ->
            if (pack == null) TextButton(onClick = { loadPack(uri, false) }, enabled = !loading) {
                Text("Open last imported pack")
            }
        }
        TextButton(onClick = { error = null; start(demoPack) }, enabled = !loading) { Text("Run engine demo") }
        if (loading) Text("Reading story pack…")
        error?.let { Text(it) }
        pack?.let { currentPack ->
            Text("${currentPack.passages.size} passages · preview (state is not saved)")
            if (currentPack !== demoPack) TextButton(onClick = { chooseAssets.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, assetsRoot
                    ?: DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download"))
            }) }) {
                Text(if (assetsRoot == null) "Select Assets folder" else "Change Assets folder")
            }
            if (currentPack !== demoPack) {
                OutlinedTextField(lookup, { lookup = it }, label = { Text("Passage ID") }, singleLine = true)
            TextButton(onClick = { start(currentPack, lookup.trim()) }, enabled = lookup.trim() in currentPack.passages) {
                Text("Open passage")
            }
            }
            TextButton(onClick = { start(currentPack) }) { Text("Return to entry") }
            TextButton(onClick = {
                history.lastOrNull()?.let { previous ->
                    entryVariables = previous.integers
                    fieldValues = previous.fields
                    storyStrings = previous.strings
                    carriedAudio = previous.audio
                    id = previous.id
                    history = history.dropLast(1)
                }
            }, enabled = history.isNotEmpty()) { Text("Previous passage") }
            Text(currentPack.passages.getValue(id).name)
            val passage = remember(currentPack, id, entryVariables, fieldValues, storyStrings) { currentPack.staticPassage(id, entryVariables, fieldValues, storyStrings) }
            val activeAudio = passage?.audio?.lastOrNull() ?: carriedAudio
            if (currentPack !== demoPack) {
                TextButton(onClick = { audioEnabled = !audioEnabled }, enabled = assetsRoot != null) {
                    Text(if (audioEnabled) "Mute story audio" else "Enable story audio")
                }
                StoryAudioPlayer(activeAudio, activeAudio?.track?.let { currentPack.audioTracks[it] }.orEmpty(), assetsRoot, audioEnabled)
            }
            if (passage == null) Text(currentPack.blockedHint(id, entryVariables))
            else {
                val clock = passage.variables
                Text("Day ${clock["GameDay"]} · %02d:%02d".format(clock["CurHr"], clock["CurMn"]))
                passage.meters.forEach { (name, meter) ->
                    Text("$name: ${meter.current} / ${meter.max}")
                    LinearProgressIndicator(progress = { (meter.current.toFloat() / meter.max).coerceIn(0f, 1f) })
                }
                passage.images.forEach { image ->
                    StoryImagePreview(image, assetsRoot)
                }
                if (passage.headings.isEmpty()) {
                    if (passage.text.isNotBlank()) Text(passage.text)
                } else {
                    val headings = passage.headings.toMutableList()
                    val paragraph = mutableListOf<String>()
                    passage.text.lines().forEach { line ->
                        val heading = headings.firstOrNull()?.takeIf { it.text == line.trim() }
                        if (heading == null) paragraph += line
                        else {
                            if (paragraph.any { it.isNotBlank() }) Text(paragraph.joinToString("\n").trim())
                            paragraph.clear()
                            headings.removeAt(0)
                            Text(heading.text, style = when (heading.level) {
                                1 -> MaterialTheme.typography.headlineLarge
                                2 -> MaterialTheme.typography.headlineMedium
                                else -> MaterialTheme.typography.titleLarge
                            })
                        }
                    }
                    if (paragraph.any { it.isNotBlank() }) Text(paragraph.joinToString("\n").trim())
                }
                passage.fields.forEach { field ->
                    OutlinedTextField(
                        value = fieldValues[field.key] ?: field.default,
                        onValueChange = { fieldValues = fieldValues + (field.key to it) },
                        label = { Text(fieldLabels[field.key] ?: field.key) },
                        singleLine = true
                    )
                }
                var expanded by remember(currentPack, id) { mutableStateOf<Set<Int>>(emptySet()) }
                passage.reveals.forEachIndexed { index, reveal ->
                    if (index in expanded) Text(reveal.content)
                    else TextButton(onClick = { expanded = expanded + index }) { Text(reveal.label) }
                }
                passage.popups.forEach { popup ->
                    TextButton(onClick = {
                        val view = currentPack.popupView(popup.passage, passage.variables)
                        // The enclosing passage is replayed on state change; reject changes it would overwrite.
                        val compatible = view != null && currentPack.staticPassage(id, view.variables, fieldValues, storyStrings)
                            ?.variables == view.variables
                        if (compatible && view != null) {
                            entryVariables = view.variables
                            popupDialog = popup.title to view.text
                        } else {
                            popupDialog = popup.title to "This popup contains unsupported content."
                        }
                    }) { Text(popup.label) }
                }
                popupDialog?.let { (title, text) ->
                    AlertDialog(onDismissRequest = { popupDialog = null }, title = { Text(title) },
                        text = { Text(text) },
                        confirmButton = { TextButton(onClick = { popupDialog = null }) { Text("Close") } })
                }
                if ((passage.variables["getpipegun"] ?: 0) > 0 && passage.strings["equipedweapon"] in setOf("None", "Pipe Gun")) {
                    val equipped = passage.strings["equipedweapon"] == "Pipe Gun"
                    val nextWeapon = if (equipped) "None" else "Pipe Gun"
                    val nextStrings = storyStrings + ("equipedweapon" to nextWeapon)
                    val canChange = remember(currentPack, id, entryVariables, nextStrings) {
                        currentPack.staticPassage(id, entryVariables, strings = nextStrings)
                            ?.strings?.get("equipedweapon") == nextWeapon
                    }
                    TextButton(onClick = { storyStrings = nextStrings }, enabled = canChange) {
                        Text(if (equipped) "Unequip pipe gun" else "Equip pipe gun")
                    }
                }
                passage.actions.forEach { action ->
                    TextButton(onClick = { entryVariables = action.variables; storyStrings = action.strings }, enabled = action.variables != passage.variables || action.strings != passage.strings) {
                        Text(action.displayLabel())
                    }
                }
                passage.choices.forEach { choice ->
                    TextButton(onClick = {
                        history = (history + PreviewSnapshot(id, entryVariables, fieldValues, storyStrings, carriedAudio)).takeLast(32)
                        carriedAudio = activeAudio
                        entryVariables = choice.entryVariables
                        storyStrings = choice.strings
                        id = choice.targetId
                    }) { Text(choice.label) }
                }
            }
        }
    }
}
