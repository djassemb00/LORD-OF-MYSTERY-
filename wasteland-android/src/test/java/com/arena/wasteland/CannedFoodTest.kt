package com.arena.wasteland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CannedFoodTest {
    @Test fun tunaConsumesOneCanAndCapsHealing() {
        assertEquals(FoodResult(1, 100, 5), eatCannedFood(CannedFood.TUNA, 2, 75, 100, 20, 30))
    }

    @Test fun soupHealsWithinItsOwnRange() {
        assertEquals(FoodResult(0, 55, 25), eatCannedFood(CannedFood.SOUP, 1, 20, 100, 40, 35))
    }

    @Test fun noStockCannotHeal() {
        assertNull(eatCannedFood(CannedFood.SOUP, 0, 20, 100, 40, 25))
    }
}
