package com.arena.wasteland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CanteenTest {
    @Test fun drinkingClampsHealthAndConsumesWater() {
        assertEquals(DrinkResult("almost empty", 100, -10), drinkFromCanteen("half full", 95, 100, 20, 20))
        assertEquals(DrinkResult("empty", 60, 10), drinkFromCanteen("almost empty", 30, 100, 40, 30))
    }

    @Test fun emptyCanteenDoesNotAlterStats() {
        assertNull(drinkFromCanteen("empty", 20, 100, 40, 20))
    }
}
