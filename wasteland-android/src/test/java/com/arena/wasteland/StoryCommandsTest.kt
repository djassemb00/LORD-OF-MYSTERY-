package com.arena.wasteland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryCommandsTest {
    @Test fun setsIntegersAndSelectsOnlyTheMatchingBranch() {
        val source = "<<set \$points to 5, \$health to 20>><<if \$points gte 5>>[[Next]]<<else>><<set \$health to 0>>[[Wrong]]<</if>>"
        assertEquals(CommandResult("[[Next]]", mapOf("points" to 5, "health" to 20)),
            StoryCommands.evaluate(source, emptyMap()))
    }

    @Test fun preservesCallerStateWhenUnsupportedCommandAppears() {
        val initial = mutableMapOf("points" to 1)
        assertNull(StoryCommands.evaluate("<<set \$points to 8>><<run unknown()>>", initial))
        assertEquals(mapOf("points" to 1), initial)
    }

    @Test fun rejectsMissingAndMalformedConditions() {
        assertNull(StoryCommands.evaluate("<<if \$missing is 1>>Hi<</if>>", emptyMap()))
        assertNull(StoryCommands.evaluate("<<if \$x is 1>>Hi", mapOf("x" to 1)))
    }
    @Test fun printsIntegersAndNormalizesEmptyNavigationButtons() {
        val source = "<<set \$points to 5>>Points: <<print \$points>> <<button [[Next|Destination]]>><</button>>"
        assertEquals(CommandResult("Points: 5 [[Next|Destination]]", mapOf("points" to 5)),
            StoryCommands.evaluate(source, emptyMap()))
        assertNull(StoryCommands.evaluate("<<button [[Next]]>><<set \$points to 1>><</button>>", emptyMap()))
    }
    @Test fun advancesTimeAcrossMidnightAndCarriesFraction() {
        val before = mapOf("GameDay" to 1, "CurHr" to 23, "CurMn" to 59, "CurSc" to 80)
        val result = StoryCommands.evaluate("<<IncTime 0.25 minutes>><<IncTime 5 minutes>>", before)
        assertEquals(mapOf("GameDay" to 2, "CurHr" to 0, "CurMn" to 5, "CurSc" to 5), result?.variables)
    }

    @Test fun rejectsCalculatedTimeAndDoesNotAdvanceInactiveBranches() {
        assertNull(StoryCommands.evaluate("<<IncTime random(1, 10)>>", StoryCommands.initialClock))
        val before = StoryCommands.initialClock + ("flag" to 0)
        assertEquals(before, StoryCommands.evaluate("<<if \$flag is 1>><<IncTime 10 minutes>><</if>>", before)?.variables)
    }
    @Test fun evaluatesMeterOnlyForSelectedBranch() {
        val vars = mapOf("health" to 55, "maxHealth" to 100)
        val source = "<<if \$health gt 0>><<updatemeter 'health' `\$health / \$maxHealth`>><<else>><<showmeter 'enemy' `\$missing / \$missingMax`>><</if>>"
        assertEquals(CommandResult("", vars, mapOf("health" to StoryMeter(55, 100))),
            StoryCommands.evaluate(source, vars))
    }

    @Test fun rejectsMetersWithoutAValidDenominator() {
        val source = "<<showmeter 'health' `\$health / \$maxHealth`>>"
        assertNull(StoryCommands.evaluate(source, mapOf("health" to 0, "maxHealth" to 0)))
        assertNull(StoryCommands.evaluate(source, mapOf("health" to 0)))
    }
}
