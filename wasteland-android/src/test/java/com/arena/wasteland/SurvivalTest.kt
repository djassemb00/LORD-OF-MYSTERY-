package com.arena.wasteland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SurvivalTest {
    @Test fun alarmWaitsAndFiresOnce() {
        assertEquals(SurvivalTick(20, 20, 580), survivalTick(100, 579, null, 20, 20))
        assertEquals(SurvivalTick(24, 30, null), survivalTick(579, 1200, 580, 20, 20))
    }

    @Test fun thresholdsMatchOriginalAttributes() {
        assertEquals(1, survivalModifier(Attribute.DEXTERITY, 19, 80))
        assertEquals(-1, survivalModifier(Attribute.INTELLIGENCE, 19, 80))
        assertTrue(survivalTick(100, 580, null, 0, 90).fatal)
    }
}
