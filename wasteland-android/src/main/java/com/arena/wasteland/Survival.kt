package com.arena.wasteland

internal data class SurvivalTick(val hunger: Int, val thirst: Int, val nextAlarm: Int?) {
    val fatal: Boolean get() = hunger >= 100 || thirst >= 100
}

internal fun survivalTick(from: Int, to: Int, alarm: Int?, hunger: Int, thirst: Int): SurvivalTick {
    val due = alarm ?: from + 480
    return if (to >= due) SurvivalTick(hunger.coerceAtLeast(0) + 4, thirst.coerceAtLeast(0) + 10, null)
    else SurvivalTick(hunger.coerceAtLeast(0), thirst.coerceAtLeast(0), due)
}

internal fun survivalModifier(attribute: Attribute, hunger: Int, thirst: Int): Int {
    val meter = when (attribute) {
        Attribute.DEXTERITY, Attribute.CONSTITUTION, Attribute.STRENGTH -> hunger
        Attribute.KEEN_SENSE, Attribute.CHARISMA, Attribute.INTELLIGENCE -> thirst
    }
    return when {
        meter < 20 -> 1
        meter >= 80 -> -1
        else -> 0
    }
}
