package com.arena.wasteland

internal data class StoryMeter(val current: Int, val max: Int)
internal data class CommandResult(
    val text: String, val variables: Map<String, Int>, val meters: Map<String, StoryMeter> = emptyMap()
)

/** Strict integer-only subset. No JavaScript evaluation or side effects outside the returned state. */
internal object StoryCommands {
    private val emptyLinkButton = Regex("""<<button\s+(\[\[[^\[\]\n]+\]\])\s*>>\s*<</button>>""")
    val initialClock = mapOf("GameDay" to 1, "CurHr" to 0, "CurMn" to 0, "CurSc" to 0)
    private val time = Regex("""IncTime\s+(\d+)(?:\.(\d{1,2}))?(?:\s+minutes)?""")
    private val meter = Regex("""(?:showmeter|updatemeter)\s+(['"])([A-Za-z][\w-]*)\1\s+`\$([A-Za-z_]\w*)\s*/\s*\$([A-Za-z_]\w*)`""")
    private val printVariable = Regex("""\$([A-Za-z_]\w*)""")
    private val command = Regex("<<([^<>]*)>>")
    private val assignment = Regex("""\$([A-Za-z_]\w*)\s+(?:to|=)\s+(-?\d+)""")
    private val condition = Regex("""\$([A-Za-z_]\w*)\s+(isnot|is|eq|neq|gte|lte|gt|lt)\s+(-?\d+)""")
    private data class Frame(val parentActive: Boolean, val matches: Boolean, var inElse: Boolean = false)

    private fun advanceTime(variables: MutableMap<String, Int>, minutes: Int, fraction: Int): Boolean {
        val day = variables["GameDay"] ?: return false
        val hour = variables["CurHr"] ?: return false
        val minute = variables["CurMn"] ?: return false
        val subMinute = variables["CurSc"] ?: return false
        if (day < 1 || hour !in 0..23 || minute !in 0..59 || subMinute !in 0..99) return false
        val sum = (hour * 60L + minute + minutes) * 100 + subMinute + fraction
        val nextDay = day + sum / 144_000
        if (nextDay > Int.MAX_VALUE) return false
        variables["GameDay"] = nextDay.toInt()
        variables["CurHr"] = (sum / 6000 % 24).toInt()
        variables["CurMn"] = (sum / 100 % 60).toInt()
        variables["CurSc"] = (sum % 100).toInt()
        return true
    }

    fun evaluate(rawSource: String, initial: Map<String, Int>): CommandResult? {
        val source = emptyLinkButton.replace(rawSource) { it.groupValues[1] }
        val variables = initial.toMutableMap()
        val meters = mutableMapOf<String, StoryMeter>()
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
                body.startsWith("set ") -> {
                    val assignments = body.removePrefix("set ").split(',')
                    for (part in assignments) {
                        val match = assignment.matchEntire(part.trim()) ?: return null
                        val number = match.groupValues[2].toIntOrNull() ?: return null
                        if (active) variables[match.groupValues[1]] = number
                    }
                }
                body.startsWith("IncTime ") || body.startsWith("IncTime\t") -> {
                    val match = time.matchEntire(body) ?: return null
                    val whole = match.groupValues[1].toIntOrNull() ?: return null
                    val fraction = match.groupValues[2].padEnd(2, '0').toInt()
                    if (active && !advanceTime(variables, whole, fraction)) return null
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
                body.startsWith("print ") -> {
                    val match = printVariable.matchEntire(body.removePrefix("print ").trim()) ?: return null
                    if (active) text.append(variables[match.groupValues[1]] ?: return null)
                }
                body.startsWith("if ") -> {
                    val match = condition.matchEntire(body.removePrefix("if ").trim()) ?: return null
                    val (name, operator, rhs) = match.destructured
                    val right = rhs.toIntOrNull() ?: return null
                    val left = variables[name]
                    if (active && left == null) return null
                    val matches = if (left == null) false else when (operator) {
                        "is", "eq" -> left == right
                        "isnot", "neq" -> left != right
                        "gt" -> left > right
                        "lt" -> left < right
                        "gte" -> left >= right
                        "lte" -> left <= right
                        else -> return null
                    }
                    stack.addLast(Frame(active, matches))
                    active = active && matches
                }
                body == "else" -> {
                    val frame = stack.lastOrNull() ?: return null
                    if (frame.inElse) return null
                    frame.inElse = true
                    active = frame.parentActive && !frame.matches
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
        return CommandResult(text.toString(), variables.toMap(), meters.toMap())
    }
}
