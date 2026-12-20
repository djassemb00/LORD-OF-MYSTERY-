package com.arena.wasteland

internal enum class Trait(val label: String, val talent: Attribute? = null) {
    HEALTH("Buoyant Health"), MONEY("Hedge Your Bets"), EXPERIENCED("Experienced"),
    DEXTERITY("Talented: Dexterity", Attribute.DEXTERITY),
    INTELLIGENCE("Talented: Intelligence", Attribute.INTELLIGENCE),
    CHARISMA("Talented: Charisma", Attribute.CHARISMA),
    CONSTITUTION("Talented: Constitution", Attribute.CONSTITUTION),
    KEEN_SENSE("Talented: Keen Sense", Attribute.KEEN_SENSE),
    STRENGTH("Talented: Strength", Attribute.STRENGTH), NONE("None");

    fun apply(draft: CharacterDraft): StartingStats {
        val scores = draft.scores.toMutableMap()
        talent?.let { scores[it] = scores.getValue(it) + 1 }
        val constitution = scores.getValue(Attribute.CONSTITUTION)
        // The finish passage replaces current/max health at every creation score except five.
        val health = listOf(10, 30, 50, 70, 90, if (this == HEALTH) 130 else 100,
            110, 130, 150, 160, 180, 200)[constitution]
        val companions = when (scores.getValue(Attribute.CHARISMA)) {
            in 0..3 -> 1
            in 4..6 -> 2
            in 7..9 -> 3
            else -> 4
        }
        return StartingStats(scores, health, if (this == MONEY) 100 else 0, companions,
            if (this == EXPERIENCED) mapOf("fucks" to 30, "anals" to 20, "orals" to 50,
                "getorals" to 60, "footjobs" to 10, "getfootjobs" to 10, "masturbate" to 88)
            else emptyMap())
    }
}

internal data class StartingStats(
    val scores: Map<Attribute, Int>, val health: Int, val gunpowder: Int,
    val maxCompanions: Int, val experienceCounters: Map<String, Int>
)
