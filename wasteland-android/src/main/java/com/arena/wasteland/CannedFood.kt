package com.arena.wasteland

internal enum class CannedFood(val label: String, val key: String, val healing: IntRange) {
    TUNA("Canned Tuna", "inventory.cannedTuna", 30..40),
    SOUP("Canned Tomato Soup", "inventory.cannedTomatoSoup", 25..35)
}

internal data class FoodResult(val stock: Int, val health: Int, val hunger: Int)

internal fun eatCannedFood(
    food: CannedFood, stock: Int, health: Int, maxHealth: Int, hunger: Int, healing: Int
): FoodResult? {
    if (stock <= 0) return null
    require(healing in food.healing)
    return FoodResult(stock - 1, (health + healing).coerceIn(0, maxHealth), hunger - 15)
}
