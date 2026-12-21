package com.arena.wasteland

import org.json.JSONObject

internal data class PackedPassage(val id: String, val name: String, val source: String)
internal data class StoryPack(val startId: String, val passages: Map<String, PackedPassage>) {
    private val byName = passages.values.groupBy { it.name }

    fun blockedHint(id: String, initial: Map<String, Int>): String {
        val source = passages.getValue(id).source
        if (StoryCommands.evaluate(source, initial) == null) {
            val names = MACROS.findAll(source).map { it.groupValues[1] }.distinct().take(12).toList()
            return if (names.isEmpty()) "Unsupported or malformed command syntax."
                else "Cannot run this command sequence. Commands present: ${names.joinToString(", ")}."
        }
        return "Unsupported formatting or link target. No state change was applied."
    }

    // Read only the audited standalone initializers needed by the opening and character form.
    // This is not execution of StoryInit or any of its macros.
    val initialVariables: Map<String, Int> by lazy {
        val init = byName["StoryInit"]?.singleOrNull()?.source ?: return@lazy StoryCommands.initialClock
        val found = INITIALIZER.findAll(init).flatMap { line ->
            line.groupValues[1].split(',').asSequence().mapNotNull { INT_ASSIGNMENT.matchEntire(it.trim()) }
        }.filter { it.groupValues[1] in START_KEYS }.groupBy { it.groupValues[1] }
        StoryCommands.initialClock + found.mapNotNull { (key, matches) ->
            val value = matches.singleOrNull()?.groupValues?.get(2)?.toIntOrNull()
            value?.let { key to it }
        }.toMap()
    }

    val initialStrings: Map<String, String> by lazy {
        val init = byName["StoryInit"]?.singleOrNull()?.source ?: return@lazy emptyMap()
        val weapons = INITIALIZER.findAll(init).flatMap { line -> line.groupValues[1].split(',').asSequence() }
            .mapNotNull { WEAPON_INITIALIZER.matchEntire(it.trim())?.groupValues?.get(2) }.toList()
        weapons.singleOrNull()?.let { mapOf("equipedweapon" to it) }.orEmpty()
    }

    val audioTracks: Map<String, List<String>> by lazy {
        passages.values.asSequence().flatMap { CACHE_AUDIO.findAll(it.source) }
            .mapNotNull { command ->
                val paths = AUDIO_PATH.findAll(command.groupValues[2]).map { it.groupValues[1] }.toList()
                if (paths.isEmpty()) null else command.groupValues[1] to paths
            }.groupBy({ it.first }, { it.second }).mapNotNull { (name, definitions) ->
                definitions.singleOrNull()?.let { name to it }
            }.toMap()
    }

    fun popupText(name: String): String? = popupView(name, emptyMap())?.takeIf { it.variables.isEmpty() }?.text

    fun popupView(name: String, initial: Map<String, Int>): PopupView? {
        val target = byName[name]?.singleOrNull() ?: return null
        // State-changing popups can only set unconditional integer literals. No navigation,
        // timers, media, nested calls or user code run in a popup.
        val plain = POPUP_MACRO.replace(target.source, "")
        if (plain.contains("<<") || plain.contains(">>")) return null
        val view = staticPassage(target.id, initial) ?: return null
        if (view.choices.isNotEmpty() || view.actions.isNotEmpty() || view.popups.isNotEmpty() ||
            view.fields.isNotEmpty() || view.reveals.isNotEmpty() || view.images.isNotEmpty() ||
            view.audio.isNotEmpty() || view.meters.isNotEmpty()) return null
        return PopupView(view.text, view.variables)
    }

    fun staticPassage(id: String, initial: Map<String, Int> = emptyMap(), inputs: Map<String, String> = emptyMap(), strings: Map<String, String> = emptyMap()): StaticPassage? {
        val result = StoryCommands.evaluate(passages.getValue(id).source, initial, strings) ?: return null
        val markup = projectStoryMarkup(result.text) ?: return null
        val source = markup.text
        // Don't expose choices hidden by macros, setters, or other Twine markup.
        if (listOf("<<", ">>", "{{", "@@", "[img[", "''", "//", "``", "^^", "~~")
                .any { source.contains(it, ignoreCase = true) }) return null
        val choices = mutableListOf<StoryChoice>()
        var unsupported = false
        val text = LINKS.replace(source) { match ->
            val raw = match.groupValues[1]
            val setter = match.groups[2]?.value
            val next = if (setter == null) result
                else if (setter.contains('<') || setter.contains('>')) null
                else StoryCommands.evaluate("<<set $setter>>", result.variables, result.strings)
            val operator = listOf("->", "<-", "|").filter { raw.contains(it) }
            val delimiter = operator.singleOrNull()
            val parts = delimiter?.let { raw.split(it) } ?: listOf(raw)
            val label = if (delimiter == "<-") parts.last() else parts.first()
            val name = if (delimiter == "<-") parts.first() else parts.last()
            val target = byName[name.trim()]?.singleOrNull()
            if (operator.size > 1 || parts.size > 2 || target == null || next == null || label.isBlank() || raw.contains('<') && delimiter != "<-") {
                unsupported = true
            } else {
                choices += StoryChoice(label.trim(), target.id, next.variables, next.strings)
            }
            ""
        }.trim()
        if (unsupported || text.contains("[[") || text.contains("]]") || text.contains('<')) return null
        val displayText = INLINE_VALUE.replace(text) { match ->
            val key = match.groupValues[1]
            inputs[key] ?: result.variables[key]?.toString() ?: result.strings[key] ?: match.value
        }.replace("&emsp;", " ")
        return StaticPassage(displayText, choices, result.variables, result.meters, markup.images, result.audio, result.fields, result.actions, result.popups, result.reveals, result.strings, markup.headings)
    }

    companion object {
        private val START_KEYS = setOf("GameDay", "CurHr", "CurMn", "CurSc", "strength", "intelligence",
            "dexterity", "charisma", "constitution", "keensense", "totalPoints", "health", "maxHealth", "gunpowder")
        private val INITIALIZER = Regex("""^[ \t]*<<set[ \t]+([^<>\r\n]+)>>[ \t]*\r?$""", RegexOption.MULTILINE)
        private val WEAPON_INITIALIZER = Regex("""\${'$'}equipedweapon\s+(?:to|=)\s+(['"])(None)\1""")
        private val INT_ASSIGNMENT = Regex("""\$([A-Za-z_]\w*)[ \t]+(?:to|=)[ \t]+(-?\d+)""")
        private val INLINE_VALUE = Regex("""\$([A-Za-z_]\w*)""")
        private val POPUP_MACRO = Regex("""<<set\s+\$[A-Za-z_]\w*\s+(?:to|=)\s+-?\d+\s*>>""")
        private val CACHE_AUDIO = Regex("""<<cacheaudio\s+["']([A-Za-z][\w-]*)["']([^<>]*)>>""")
        private val AUDIO_PATH = Regex("""["'](?:\./)?(Assets/audio/[A-Za-z0-9_ .-]+\.(?:mp3|ogg|wav))["']""", RegexOption.IGNORE_CASE)
        private val MACROS = Regex("""<<\s*/?([A-Za-z_][\w-]*)""")
        private val LINKS = Regex("""\[\[([^\[\]\n]+?)(?:\]\[([^\[\]\n]*))?\]\]""")
        fun parse(source: String): StoryPack {
            val root = JSONObject(source)
            require(root.getInt("schema_version") == 1) { "Unsupported story pack version" }
            require(root.getString("format") == "SugarCube") { "Expected a SugarCube story pack" }
            val entries = root.getJSONArray("passages")
            val passages = buildMap {
                repeat(entries.length()) { index ->
                    val item = entries.getJSONObject(index)
                    val id = item.getString("id")
                    require(id.isNotBlank() && !containsKey(id)) { "Invalid or duplicate passage ID" }
                    put(id, PackedPassage(id, item.getString("name"), item.getString("source")))
                }
            }
            val start = root.getString("start_id")
            require(passages.containsKey(start)) { "Missing start passage" }
            return StoryPack(start, passages)
        }
    }
}

internal data class StoryChoice(val label: String, val targetId: String, val entryVariables: Map<String, Int>, val strings: Map<String, String>)
internal data class StaticPassage(val text: String, val choices: List<StoryChoice>, val variables: Map<String, Int>, val meters: Map<String, StoryMeter>, val images: List<StoryImage>, val audio: List<StoryAudioCue>, val fields: List<StoryField>, val actions: List<StoryAction>, val popups: List<StoryPopup>, val reveals: List<StoryReveal>, val strings: Map<String, String>, val headings: List<StoryHeading>)

internal data class PopupView(val text: String, val variables: Map<String, Int>)
