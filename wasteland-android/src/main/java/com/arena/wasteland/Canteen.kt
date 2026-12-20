package com.arena.wasteland

internal data class DrinkResult(val water: String, val health: Int, val thirst: Int)

// Starting canteen only: filters and later perks are not yet part of the port.
internal fun drinkFromCanteen(
    water: String, health: Int, maxHealth: Int, thirst: Int, healing: Int
): DrinkResult? {
    val remaining = when (water) {
        "full" -> "half full"
        "half full" -> "almost empty"
        "almost empty" -> "empty"
        else -> return null
    }
    require(healing in 20..30)
    return DrinkResult(remaining, (health + healing).coerceIn(0, maxHealth), thirst - 30)
}
