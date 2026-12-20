package com.arena.wasteland

internal enum class Attribute(val label: String) {
    DEXTERITY("Dexterity"), INTELLIGENCE("Intelligence"), CHARISMA("Charisma"),
    CONSTITUTION("Constitution"), KEEN_SENSE("Keen Sense"), STRENGTH("Strength")
}

internal enum class AppearanceField(val label: String) {
    SKIN("Skin colour"), HAIR("Hair colour"), EYES("Eye colour"),
    HEIGHT("Height (cm)"), SIZE("Penis length (cm)")
}

internal data class CharacterDraft(
    val name: String = "",
    val surname: String = "",
    val appearance: Map<AppearanceField, String> = emptyMap(),
    val scores: Map<Attribute, Int> = Attribute.entries.associateWith { 5 }
) {
    val remaining: Int get() = 35 - scores.values.sum()

    fun adjust(attribute: Attribute, delta: Int): CharacterDraft {
        require(delta == 1 || delta == -1)
        val next = scores.getValue(attribute) + delta
        if (next !in 0..10 || (delta == 1 && remaining <= 0)) return this
        return copy(scores = scores + (attribute to next))
    }

    fun resetPoints(): CharacterDraft = copy(scores = CharacterDraft().scores)
}
