package com.arena.wasteland

internal data class StoryImage(val path: String, val description: String)
internal data class StoryHeading(val text: String, val level: Int)
internal data class StoryMarkup(val text: String, val images: List<StoryImage>, val headings: List<StoryHeading>)

/** Safe projection for the preview, not an HTML renderer. */
internal fun projectStoryMarkup(source: String): StoryMarkup? {
    val images = mutableListOf<StoryImage>()
    val imageTag = Regex("""<img\b([^<>]*)>""", RegexOption.IGNORE_CASE)
    val attribute = Regex("""\s+([A-Za-z]+)\s*=\s*(["'])(.*?)\2""")
    var invalid = false
    var text = imageTag.replace(source) { match ->
        val raw = match.groupValues[1]
        val attributes = attribute.findAll(raw).toList()
        val values = attributes.associate { it.groupValues[1].lowercase() to it.groupValues[3] }
        val path = values["src"]?.removePrefix("./")
        if (attribute.replace(raw, "").trim().removeSuffix("/").isNotBlank() ||
            values.size != attributes.size || values.keys.any { it !in setOf("src", "alt", "width", "height") } ||
            path == null || !path.startsWith("Assets/img/") ||
            path.split('/').any { it == "." || it == ".." || it.isBlank() } ||
            !path.matches(Regex("""[A-Za-z0-9_ /.-]+"""))) {
            invalid = true
        } else {
            images += StoryImage(path, values["alt"].orEmpty())
        }
        "\n"
    }
    // Preserve external link labels without opening URLs or creating clickable spans.
    text = Regex("""<a\s+href=(['"])https://[^<>\s"']+\1(?:\s+(?:target|rel)=(['"])[^<>"']*\2)*\s*>([^<>]*)</a>""",
        RegexOption.IGNORE_CASE).replace(text) { it.groupValues[3] }
    val headings = mutableListOf<StoryHeading>()
    text = Regex("""<h([1-6])>\s*([^<>\r\n]+?)\s*</h\1>""", RegexOption.IGNORE_CASE).replace(text) { match ->
        val label = match.groupValues[2]
        headings += StoryHeading(label, match.groupValues[1].toInt())
        "\n$label\n"
    }
    text = Regex("""<br\s*/?>|</(?:p|h[1-6])>""", RegexOption.IGNORE_CASE).replace(text, "\n")
    text = Regex("""</?(?:p|h[1-6]|b|strong|i|em)>""", RegexOption.IGNORE_CASE).replace(text, "")
    // Basic Twine emphasis is shown as plain text; no HTML or external actions are executed.
    text = Regex("''([^\n]*?)''").replace(text) { it.groupValues[1] }
    if (invalid || Regex("""<(?!-)""").containsMatchIn(text)) return null
    return StoryMarkup(text, images, headings)
}
