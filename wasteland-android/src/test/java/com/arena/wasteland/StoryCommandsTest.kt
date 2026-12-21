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
        assertEquals("", StoryCommands.evaluate("<<if \$missing gt 1>>Hi<</if>>", emptyMap())?.text)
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
        assertEquals(mapOf("GameDay" to 2, "CurHr" to 0, "CurMn" to 5, "CurSc" to 5,
            "SunriseHour" to 6, "SunriseMinute" to 0, "SunsetHour" to 18, "SunsetMinute" to 0), result?.variables)
        assertEquals("Tuesday, Jan. 2nd", result?.strings?.get("DateDescription"))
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
    @Test fun preparesOnlyActiveTextFields() {
        val source = "<<textbox \"\$name\" \"\">><<if \$show is 1>><<textbox '\$surname' 'Example'>><</if>>"
        assertEquals(listOf(StoryField("name", "")), StoryCommands.evaluate(source, mapOf("show" to 0))?.fields)
        assertEquals(listOf(StoryField("name", ""), StoryField("surname", "Example")),
            StoryCommands.evaluate(source, mapOf("show" to 1))?.fields)
        assertNull(StoryCommands.evaluate("<<textbox '\$name' ''>><<textbox '\$name' ''>>", emptyMap()))
    }
    @Test fun adjustsIntegerValuesInSourceOrder() {
        val source = "<<set \$x to 6, \$x++, \$x -= 3, \$x--, \$x += -2>>"
        assertEquals(mapOf("x" to 1), StoryCommands.evaluate(source, emptyMap())?.variables)
    }

    @Test fun rejectsArithmeticOverflowAndUnknownVariables() {
        assertNull(StoryCommands.evaluate("<<set \$x++>>", mapOf("x" to Int.MAX_VALUE)))
        assertNull(StoryCommands.evaluate("<<set \$x -= 1>>", emptyMap()))
    }
    @Test fun computesInPlaceActionWithoutMutatingTheCurrentPassage() {
        val source = "Points: <<print \$x>> <<if \$x lt 2>><<link 'Increase'>><<set \$x++>><</link>><</if>>"
        val before = requireNotNull(StoryCommands.evaluate(source, mapOf("x" to 1)))
        assertEquals(1, before.variables["x"])
        val after = requireNotNull(StoryCommands.evaluate(source, before.actions.single().variables))
        assertEquals("Points: 2 ", after.text)
        assertEquals(emptyList<StoryAction>(), after.actions)
    }

    @Test fun blocksActionPagesNeedingReplayProtection() {
        val source = "<<set \$x to 1>><<link 'Increase'>><<set \$x++>><</link>>"
        assertNull(StoryCommands.evaluate(source, emptyMap()))
    }
    @Test fun combinesConditionsWithPrecedenceAndShortCircuiting() {
        val vars = mapOf("points" to 5, "score" to 10)
        val source = "<<if \$points gt 0 and \$score lt 10 or \$score is 10 or \$unknown gt 0>>yes<<else>>no<</if>>"
        assertEquals("yes", StoryCommands.evaluate(source, vars)?.text)
        assertNull(StoryCommands.evaluate("<<if \$points gt 0 or nonsense>>yes<</if>>", vars))
    }
    @Test fun actionCanApplySeveralGuardedAssignmentsWithoutLeakingState() {
        val source = "<<link 'Increase'>><<if \$points gt 0 and \$score lt 10>>" +
            "<<set \$score++>><<set \$points-->><</if>><</link>>"
        val vars = mapOf("points" to 1, "score" to 9)
        val before = requireNotNull(StoryCommands.evaluate(source, vars))
        val after = mapOf("points" to 0, "score" to 10)
        assertEquals(vars, before.variables)
        assertEquals(after, before.actions.single().variables)
        assertEquals(after, StoryCommands.evaluate(source, after)?.actions?.single()?.variables)
        assertNull(StoryCommands.evaluate("<<link 'Unsafe'>><<run unknown()>><</link>>", vars))
    }
    @Test fun safelyRefreshesANumericSpanThroughAReplacement() {
        val source = "Score: <span id=\"scoreStat\">5</span> " +
            "<<link 'Increase'>><<set \$score++>><<replace '#scoreStat'>>" +
            "<<print \$score>><</replace>><</link>>"
        val before = requireNotNull(StoryCommands.evaluate(source, mapOf("score" to 5)))
        assertEquals("Score: 5 ", before.text)
        assertEquals("Score: 6 ", StoryCommands.evaluate(source, before.actions.single().variables)?.text)
        assertNull(StoryCommands.evaluate(source.replace("id=\"scoreStat\"", "id=\"wrong\""), mapOf("score" to 5)))
    }
    @Test fun incrementsGameDayWithoutOverwritingTimeOfDay() {
        val vars = StoryCommands.initialClock + mapOf("CurHr" to 1, "CurMn" to 50)
        val result = requireNotNull(StoryCommands.evaluate("<<IncGameDay>>", vars))
        assertEquals(2, result.variables["GameDay"])
        assertEquals(1, result.variables["CurHr"])
        assertEquals(50, result.variables["CurMn"])
        assertEquals("Tuesday, Jan. 2nd", result.strings["DateDescription"])
        assertNull(StoryCommands.evaluate("<<IncGameDay>>", vars + ("GameDay" to 365)))
    }
    @Test fun comparesIntegerVariablesAndLeavesUnscheduledNogasAlarmInactive() {
        val source = "<<if AlarmRinging(\"nogasbarprofit\")>><<run ClearAlarm(\"nogasbarprofit\")>><</if>>" +
            "<<if \$count lt \$limit>>Available<<else>>Closed<</if>>"
        assertEquals("Available", StoryCommands.evaluate(source, mapOf("count" to 1, "limit" to 2))?.text)
        assertEquals("Closed", StoryCommands.evaluate(source, mapOf("limit" to 2))?.text)
        assertNull(StoryCommands.evaluate("<<run ClearAlarm(\"nogasbarprofit\")>>", emptyMap()))
    }
}
