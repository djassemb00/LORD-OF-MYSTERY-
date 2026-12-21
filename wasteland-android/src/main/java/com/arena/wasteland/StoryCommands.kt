package com.arena.wasteland

internal data class StoryMeter(val current: Int, val max: Int)
internal data class StoryAudioCue(val track: String?, val volume: Double = 1.0, val loop: Boolean = false)
internal data class StoryAction(val label: String, val variables: Map<String, Int>, val updatedSlots: Set<String> = emptySet(), val strings: Map<String, String> = emptyMap())
internal data class StoryReveal(val label: String, val content: String)
internal data class StoryPopup(val label: String, val title: String, val passage: String)
internal data class StoryField(val key: String, val default: String)
internal data class CommandResult(
    val text: String, val variables: Map<String, Int>, val meters: Map<String, StoryMeter> = emptyMap(),
    val audio: List<StoryAudioCue> = emptyList(),
    val fields: List<StoryField> = emptyList(),
    val actions: List<StoryAction> = emptyList(),
    val popups: List<StoryPopup> = emptyList(),
    val reveals: List<StoryReveal> = emptyList(),
    val strings: Map<String, String> = emptyMap()
)

/** Strict integer-only subset. No JavaScript evaluation or side effects outside the returned state. */
internal object StoryCommands {
    private val revealBlock = Regex("""<<linkreplace\s+(['"])([^'"<>\r\n]+)\1(?:\s+t8n)?\s*>>([\s\S]*?)<</linkreplace>>""")
    private val actionBlock = Regex("""<<link\s+(['"])([^'"<>\r\n]+)\1\s*>>([\s\S]*?)<</link>>""")
    private val numericReplacement = Regex("""<<replace\s+(['"])#([A-Za-z][\w-]*)\1\s*>>\s*<<print\s+\$([A-Za-z_]\w*)\s*>>\s*<</replace>>""")
    private val numericSlot = Regex("""<span\s+id=(['"])([A-Za-z][\w-]*)\1\s*>\s*(-?\d+)\s*</span>""")
    private val popup = Regex("""\s*<<popup\s+(['"])([^'"<>]+)\1\s+(['"])([^'"<>]+)\3\s*>>\s*""")
    private val actionCommand = Regex("""(?:set|if|elseif)\s+.+|else|/if""")
    private val emptyLinkButton = Regex("""<<button\s+(\[\[[^\[\]\n]+\]\])\s*>>\s*<</button>>""")
    val initialClock = mapOf("GameDay" to 1, "CurHr" to 0, "CurMn" to 0, "CurSc" to 0)
    private val time = Regex("""IncTime\s+(\d+)(?:\.(\d{1,2}))?(?:\s+minutes)?""")
    private val playAudio = Regex("""audio\s+(['"])([A-Za-z][\w-]*)\1(?:\s+volume\s+(0(?:\.\d+)?|1(?:\.0+)?))?(\s+loop)?\s+play""")
    private val stopAudio = Regex("""audio\s+(['"]):all\1\s+stop""")
    private val meter = Regex("""(?:showmeter|updatemeter)\s+(['"])([A-Za-z][\w-]*)\1\s+`\$([A-Za-z_]\w*)\s*/\s*\$([A-Za-z_]\w*)`""")
    private val textbox = Regex("""textbox\s+(['"])\$([A-Za-z_]\w*)\1\s+(['"])([^'"\r\n]*)\3""")
    private val printVariable = Regex("""\$([A-Za-z_]\w*)""")
    private val command = Regex("""<<((?:(?!<<|>>)[\s\S])*)>>""")
    private val clampedLoss = Regex("""\$([A-Za-z_]\w*)\s+(?:to|=)\s+Math\.clamp\(\s*\$([A-Za-z_]\w*)\s*-=\s*(\d+)\s*,\s*0\s*,\s*\$([A-Za-z_]\w*)\s*\)""")
    private val stringAssignment = Regex("""\$([A-Za-z_]\w*)\s+(?:to|=)\s+(['"])([^'"<>,\r\n]*)\2""")
    private val incGameDay = Regex("""IncGameDay(?:\s+(\d+))?""")
    private val setDay = Regex("""SetDay\s+(\d+)""")
    private val assignment = Regex("""\$([A-Za-z_]\w*)\s+(?:to|=)\s+(-?\d+)""")
    private val adjustment = Regex("""\$([A-Za-z_]\w*)\s*(\+=|-=)\s*(-?\d+)""")
    private val increment = Regex("""\$([A-Za-z_]\w*)\s*(\+\+|--)""")
    private val condition = Regex("""\$([A-Za-z_]\w*)\s+(isnot|is|eq|neq|gte|lte|gt|lt|===|!==|==|!=|>=|<=|>|<)\s+(-?\d+|\$[A-Za-z_]\w*)""")
    private data class ActionDefinition(val label: String, val statements: String, val updatedSlots: Set<String>)
    private data class Frame(val parentActive: Boolean, var matched: Boolean, var inElse: Boolean = false)

    private val stringCondition = Regex("""\$([A-Za-z_]\w*)\s+(isnot|is|eq|neq|===|!==|==|!=)\s+(['"])([^'"<>\r\n]*)\3""")
    private data class Comparison(val name: String, val operator: String, val right: Int? = null, val text: String? = null, val rightKey: String? = null)
    private fun evaluateCondition(expression: String, variables: Map<String, Int>, strings: Map<String, String>, active: Boolean): Boolean? {
        // The imported route has no active Nogas investment alarm. Scheduling and payouts
        // are deliberately not emulated by this preview.
        if (expression == "AlarmRinging(\"nogasbarprofit\")") return false
        val alternatives = expression.split(Regex("""\s+(?:or|\|\|)\s+""")).map { group ->
            group.split(Regex("""\s+(?:and|&&)\s+""")).map { clause ->
                val raw = clause.trim()
                val match = condition.matchEntire(raw)
                if (match != null) {
                    val (name, op, rhs) = match.destructured
                    if (rhs.startsWith('$')) Comparison(name, op, rightKey = rhs.drop(1))
                    else Comparison(name, op, rhs.toIntOrNull() ?: return null)
                } else {
                    val text = stringCondition.matchEntire(raw) ?: return null
                    Comparison(text.groupValues[1], text.groupValues[2], text = text.groupValues[4])
                }
            }
        }
        if (!active) return false
        for (group in alternatives) {
            var matched = true
            for ((name, op, number, text, rightKey) in group) {
                if (text != null) {
                    val equal = strings[name] == text
                    matched = if (op in setOf("isnot", "neq", "!=", "!==")) !equal else equal
                    if (!matched) break
                    continue
                }
                val right = if (rightKey == null) number else variables[rightKey]
                val left = variables[name]
                matched = when (op) {
                    "is", "eq", "==", "===" -> left == right
                    "isnot", "neq", "!=", "!==" -> left != right
                    "gt", ">" -> left != null && right != null && left > right
                    "lt", "<" -> left != null && right != null && left < right
                    "gte", ">=" -> left != null && right != null && left >= right
                    "lte", "<=" -> left != null && right != null && left <= right
                    else -> return null
                }
                if (!matched) break
            }
            if (matched) return true
        }
        return false
    }

    private fun splitStatements(source: String): List<String>? {
        val result = mutableListOf<String>()
        var start = 0
        var depth = 0
        var quote: Char? = null
        source.forEachIndexed { index, ch ->
            if (quote != null) {
                if (ch == quote) quote = null
            } else when (ch) {
                '\'', '"' -> quote = ch
                '(' -> depth++
                ')' -> if (--depth < 0) return null
                ',' -> if (depth == 0) {
                    result += source.substring(start, index)
                    start = index + 1
                }
            }
        }
        if (depth != 0 || quote != null) return null
        result += source.substring(start)
        return result
    }

    private fun applySet(part: String, variables: MutableMap<String, Int>, strings: MutableMap<String, String>, active: Boolean): Boolean {
        clampedLoss.matchEntire(part)?.let { match ->
            val (name, source, amount, maximum) = match.destructured
            if (name != source) return false
            val loss = amount.toIntOrNull() ?: return false
            if (!active) return true
            val current = variables[name] ?: return false
            val cap = variables[maximum]?.takeIf { it >= 0 } ?: return false
            variables[name] = (current.toLong() - loss).coerceIn(0L, cap.toLong()).toInt()
            return true
        }
        stringAssignment.matchEntire(part)?.let { match ->
            if (active) {
                variables.remove(match.groupValues[1])
                strings[match.groupValues[1]] = match.groupValues[3]
            }
            return true
        }
        assignment.matchEntire(part)?.let { match ->
            val (name, raw) = match.destructured
            val value = raw.toIntOrNull() ?: return false
            if (active) { strings.remove(name); variables[name] = value }
            return true
        }
        val adjustmentMatch = adjustment.matchEntire(part)
        val incrementMatch = increment.matchEntire(part)
        val name: String
        val delta: Long
        if (adjustmentMatch != null) {
            val (target, op, raw) = adjustmentMatch.destructured
            name = target
            val value = raw.toIntOrNull()?.toLong() ?: return false
            delta = if (op == "+=") value else -value
        } else if (incrementMatch != null) {
            val (target, op) = incrementMatch.destructured
            name = target
            delta = if (op == "++") 1L else -1L
        } else return false
        if (!active) return true
        val before = variables[name] ?: return false
        val result = before + delta
        if (result !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) return false
        variables[name] = result.toInt()
        return true
    }

    private fun updateCalendar(day: Int, variables: MutableMap<String, Int>, strings: MutableMap<String, String>) {
        val startDays = listOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val month = startDays.indexOfLast { it < day }
        val date = day - startDays[month]
        val suffix = when (date) { 1, 21, 31 -> "st"; 2, 22 -> "nd"; 3, 23 -> "rd"; else -> "th" }
        val weekday = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")[day % 7]
        val monthName = listOf("Jan.", "Feb.", "Mar.", "Apr.", "May", "June", "July", "Aug.", "Sept.", "Oct.", "Nov.", "Dec.")[month]
        strings["DateDescription"] = "$weekday, $monthName $date$suffix"
        variables.putAll(mapOf("SunriseHour" to 6, "SunriseMinute" to 0, "SunsetHour" to 18, "SunsetMinute" to 0))
    }

    private fun advanceTime(variables: MutableMap<String, Int>, strings: MutableMap<String, String>, minutes: Int, fraction: Int): Boolean {
        val day = variables["GameDay"] ?: return false
        val hour = variables["CurHr"] ?: return false
        val minute = variables["CurMn"] ?: return false
        val subMinute = variables["CurSc"] ?: return false
        if (day < 1 || hour !in 0..23 || minute !in 0..59 || subMinute !in 0..99) return false
        val sum = (hour * 60L + minute + minutes) * 100 + subMinute + fraction
        val nextDay = day + sum / 144_000
        if (nextDay !in 1..365) return false
        variables["GameDay"] = nextDay.toInt()
        variables["CurHr"] = (sum / 6000 % 24).toInt()
        variables["CurMn"] = (sum / 100 % 60).toInt()
        variables["CurSc"] = (sum % 100).toInt()
        if (nextDay != day.toLong()) updateCalendar(nextDay.toInt(), variables, strings)
        return true
    }

    fun evaluate(rawSource: String, initial: Map<String, Int>, initialStrings: Map<String, String> = emptyMap()): CommandResult? {
        // A synthetic command is internal to this evaluator and cannot be injected by a pack.
        if (rawSource.contains("__previewAction") || rawSource.contains("__previewReveal")) return null
        val definitions = mutableListOf<ActionDefinition>()
        val revealDefinitions = mutableListOf<StoryReveal>()
        val withReveals = revealBlock.replace(rawSource) { match ->
            revealDefinitions += StoryReveal(match.groupValues[2], match.groupValues[3])
            "<<__previewReveal ${revealDefinitions.lastIndex}>>"
        }
        val reveals = mutableListOf<StoryReveal>()
        val bindings = mutableMapOf<String, String>()
        var inconsistentBinding = false
        val prepared = actionBlock.replace(withReveals) { match ->
            val updatedSlots = mutableSetOf<String>()
            val statements = numericReplacement.replace(match.groupValues[3]) { replacement ->
                val slot = replacement.groupValues[2]
                val key = replacement.groupValues[3]
                updatedSlots += slot
                if (bindings.put(slot, key)?.let { it != key } == true) inconsistentBinding = true
                ""
            }
            definitions += ActionDefinition(match.groupValues[2], statements, updatedSlots.toSet())
            "<<__previewAction ${definitions.lastIndex}>>"
        }
        if (inconsistentBinding) return null
        val seenSlots = mutableSetOf<String>()
        val bound = numericSlot.replace(prepared) { slot ->
            val id = slot.groupValues[2]
            val variable = bindings[id]
            if (variable == null) slot.value else {
                if (!seenSlots.add(id)) inconsistentBinding = true
                "<<print ${'$'}$variable>>"
            }
        }
        if (inconsistentBinding || seenSlots != bindings.keys) return null
        val source = emptyLinkButton.replace(bound) { it.groupValues[1] }
        val activeActions = mutableListOf<Int>()
        var hasEntryEffect = false
        val entryConstants = mutableSetOf<String>()
        val variables = initial.toMutableMap()
        val strings = initialStrings.toMutableMap()
        val meters = mutableMapOf<String, StoryMeter>()
        val audio = mutableListOf<StoryAudioCue>()
        val fields = linkedMapOf<String, StoryField>()
        val stack = ArrayDeque<Frame>()
        val text = StringBuilder()
        var active = true
        var end = 0
        for (token in command.findAll(source)) {
            val literal = source.substring(end, token.range.first)
            if (literal.contains("<<") || literal.contains(">>")) return null
            if (active) text.append(literal)
            val body = token.groupValues[1].trim()
            when {
                body.startsWith("__previewReveal ") -> {
                    val index = body.substringAfter(' ').toIntOrNull() ?: return null
                    val reveal = revealDefinitions.getOrNull(index) ?: return null
                    if (reveal.content.contains("<<") || reveal.content.contains("[[")) return null
                    val projected = projectStoryMarkup(reveal.content) ?: return null
                    if (projected.images.isNotEmpty()) return null
                    if (active) reveals += reveal.copy(content = projected.text.trim())
                }
                body.startsWith("__previewAction ") -> {
                    val index = body.substringAfter(' ').toIntOrNull() ?: return null
                    if (index !in definitions.indices) return null
                    if (active) activeActions += index
                }
                body == "run ClearAlarm(\"nogasbarprofit\")" && !active -> Unit
                body.startsWith("set ") -> {
                    val assignments = splitStatements(body.removePrefix("set ")) ?: return null
                    for (part in assignments) {
                        val statement = part.trim()
                        val constant = assignment.matchEntire(statement)
                        if (constant == null || stack.isNotEmpty()) hasEntryEffect = true
                        else entryConstants += constant.groupValues[1]
                        if (!applySet(statement, variables, strings, active)) return null
                    }
                }
                body == "IncGameDay" || body.startsWith("IncGameDay ") -> {
                    hasEntryEffect = true
                    val match = incGameDay.matchEntire(body) ?: return null
                    val days = (match.groups[1]?.value ?: "1").toIntOrNull() ?: return null
                    if (active) {
                        val day = variables["GameDay"] ?: return null
                        val next = day.toLong() + days
                        if (next !in 1..365) return null
                        variables["GameDay"] = next.toInt()
                        updateCalendar(next.toInt(), variables, strings)
                    }
                }
                body.startsWith("SetDay ") -> {
                    hasEntryEffect = true
                    val day = setDay.matchEntire(body)?.groupValues?.get(1)?.toIntOrNull() ?: return null
                    if (day !in 1..365) return null
                    if (active) {
                        updateCalendar(day, variables, strings)
                    }
                }
                body.startsWith("IncTime ") || body.startsWith("IncTime\t") -> {
                    hasEntryEffect = true
                    val match = time.matchEntire(body) ?: return null
                    val whole = match.groupValues[1].toIntOrNull() ?: return null
                    val fraction = match.groupValues[2].padEnd(2, '0').toInt()
                    if (active && !advanceTime(variables, strings, whole, fraction)) return null
                }
                body.startsWith("audio ") -> {
                    hasEntryEffect = true
                    val match = playAudio.matchEntire(body)
                    when {
                        stopAudio.matches(body) -> if (active) audio += StoryAudioCue(null)
                        match != null -> if (active) audio += StoryAudioCue(
                            match.groupValues[2], match.groupValues[3].toDoubleOrNull() ?: 1.0,
                            match.groups[4] != null)
                        else -> return null
                    }
                }
                body.startsWith("showmeter ") || body.startsWith("updatemeter ") -> {
                    val match = meter.matchEntire(body) ?: return null
                    if (active) {
                        val (_, name, current, max) = match.destructured
                        val value = variables[current] ?: return null
                        val limit = variables[max] ?: return null
                        if (limit <= 0) return null
                        meters[name] = StoryMeter(value, limit)
                    }
                }
                body.startsWith("textbox ") -> {
                    val match = textbox.matchEntire(body) ?: return null
                    if (active) {
                        val key = match.groupValues[2]
                        if (key in variables || key in fields) return null
                        fields[key] = StoryField(key, match.groupValues[4])
                    }
                }
                body.startsWith("print ") -> {
                    val match = printVariable.matchEntire(body.removePrefix("print ").trim()) ?: return null
                    if (active) text.append(variables[match.groupValues[1]]?.toString() ?: strings[match.groupValues[1]] ?: return null)
                }
                body.startsWith("if ") || body.startsWith("elseif ") -> {
                    val alternative = body.startsWith("elseif ")
                    val frame = if (alternative) stack.lastOrNull() ?: return null else null
                    if (frame?.inElse == true) return null
                    val eligible = if (frame == null) active else frame.parentActive && !frame.matched
                    val matches = evaluateCondition(body.substringAfter(' ').trim(), variables, strings, eligible) ?: return null
                    if (frame == null) stack.addLast(Frame(active, matches))
                    else if (matches) frame.matched = true
                    active = matches
                }
                body == "else" -> {
                    val frame = stack.lastOrNull() ?: return null
                    if (frame.inElse) return null
                    frame.inElse = true
                    active = frame.parentActive && !frame.matched
                }
                body == "/if" -> {
                    val frame = stack.removeLastOrNull() ?: return null
                    active = frame.parentActive
                }
                else -> return null
            }
            end = token.range.last + 1
        }
        val tail = source.substring(end)
        if (stack.isNotEmpty() || tail.contains("<<") || tail.contains(">>")) return null
        text.append(tail)
        // Repainting an action page must not replay entry assignments, events, or time advances.
        if (definitions.isNotEmpty() && hasEntryEffect) return null
        val popups = mutableListOf<StoryPopup>()
        val actions = activeActions.mapNotNull { index ->
            val (label, statements, updatedSlots) = definitions[index]
            popup.matchEntire(statements)?.let { match ->
                popups += StoryPopup(label, match.groupValues[2], match.groupValues[4])
                return@mapNotNull null
            }
            if (command.replace(statements, "").isNotBlank() ||
                command.findAll(statements).any { !actionCommand.matches(it.groupValues[1].trim()) }) return null
            val next = evaluate(statements, variables, strings) ?: return null
            if (entryConstants.any { next.variables[it] != variables[it] }) return null
            StoryAction(label, next.variables, updatedSlots, next.strings)
        }
        return CommandResult(text.toString(), variables.toMap(), meters.toMap(), audio.toList(), fields.values.toList(), actions, popups, reveals, strings.toMap())
    }
}
