package com.arena.wasteland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryChoiceTest {
    private fun pack(source: String) = StoryPack("1", mapOf(
        "1" to PackedPassage("1", "Start", source),
        "2" to PackedPassage("2", "Next", "Done")
    ))

    @Test fun choicesCarryIndependentStateThroughElseif() {
        val source = "<<set \$x to 2>><<if \$x is 1>>Wrong<<elseif \$x is 2>>" +
            "[[Left|Next][\$x to 7]] [[Right|Next][\$x to 9]]<<else>>Wrong<</if>>"
        val view = requireNotNull(pack(source).staticPassage("1"))
        assertEquals(mapOf("x" to 2), view.variables)
        assertEquals(listOf("Left", "Right"), view.choices.map { it.label })
        assertEquals(listOf(7, 9), view.choices.map { it.entryVariables["x"] })
    }

    @Test fun rejectsUnsupportedSetterRatherThanShowingBrokenChoice() {
        assertNull(pack("[[Next][\$x *= 2]]").staticPassage("1"))
    }
    @Test fun projectsOpeningWithInertLinkAndLoopingAudioCue() {
        val source = "<h1>Start</h1><a href=\"https://example.com\" target=\"_blank\">Support</a>" +
            "<<button [[Begin|Next]]>><</button>>" +
            "<<if \$playing isnot 1>><<audio \":all\" stop>>" +
            "<<audio \"theme\" volume 0.3 loop play>><<set \$playing to 1>><</if>>"
        val view = requireNotNull(pack(source).staticPassage("1"))
        assertEquals("Start\nSupport", view.text)
        assertEquals(listOf("Begin"), view.choices.map { it.label })
        assertEquals(listOf(StoryAudioCue(null), StoryAudioCue("theme", 0.3, true)), view.audio)
        assertEquals(1, view.choices.single().entryVariables["playing"])
    }
    @Test fun arithmeticSetterChangesOnlyChosenState() {
        val view = requireNotNull(pack("<<set \$x to 5>>[[Next][\$x += 2, \$x--]]").staticPassage("1"))
        assertEquals(5, view.variables["x"])
        assertEquals(6, view.choices.single().entryVariables["x"])
    }
    @Test fun resolvesTextPopupWithoutChangingTheCurrentState() {
        val view = requireNotNull(pack("<<link 'Help'>><<popup 'Instructions' 'Next'>><</link>>").staticPassage("1"))
        assertEquals(listOf(StoryPopup("Help", "Instructions", "Next")), view.popups)
        assertEquals("Done", pack("").popupText("Next"))
        assertNull(pack("<<set \$x to 1>>").popupText("Start"))
    }

    @Test fun entryConstantDoesNotPreventIndependentInPlaceAction() {
        val source = "<<set \$menu to 1>><<link 'Increase'>><<set \$score++>><</link>>"
        val view = requireNotNull(pack(source).staticPassage("1", mapOf("score" to 5)))
        assertEquals(mapOf("menu" to 1, "score" to 6), view.actions.single().variables)
    }
    @Test fun openingChoiceCarriesOriginalShapedInitializersIntoTheForm() {
        val init = "<<set \$dexterity to 5>>\n<<set \$totalPoints to 5>>\n<<set \$unrelated to 99>>"
        val start = "<<set \$Hunger to 20>><<button [[Begin|Create]]>><</button>>"
        val create = "<<set \$inmenu to 1>><<textbox '\$name' ''>>" +
            "Dexterity: <span id=\"dexStat\">5</span>" +
            "<<link 'Increase'>><<if \$totalPoints gt 0 and \$dexterity lt 10>>" +
            "<<set \$dexterity++, \$totalPoints-->><<replace '#dexStat'>><<print \$dexterity>><</replace>>" +
            "<</if>><</link>>"
        val pack = StoryPack("1", listOf(PackedPassage("0", "StoryInit", init),
            PackedPassage("1", "Start", start), PackedPassage("2", "Create", create)).associateBy { it.id })
        val opening = requireNotNull(pack.staticPassage(pack.startId, pack.initialVariables))
        val begin = opening.choices.single()
        val form = requireNotNull(pack.staticPassage(begin.targetId, begin.entryVariables))
        assertEquals(listOf(StoryField("name", "")), form.fields)
        assertEquals(20, form.variables["Hunger"])
        assertNull(form.variables["unrelated"])
        val changed = requireNotNull(pack.staticPassage(begin.targetId, form.actions.single().variables))
        assertEquals("Dexterity: 6", changed.text)
        assertEquals(4, changed.variables["totalPoints"])
    }
    @Test fun rendersStaticRevealWithoutEvaluatingItsContents() {
        val view = requireNotNull(pack("<<linkreplace 'Read more' t8n>>''Details''<</linkreplace>>[[Next]]").staticPassage("1"))
        assertEquals(listOf(StoryReveal("Read more", "Details")), view.reveals)
        assertEquals("Next", view.choices.single().label)
        assertNull(pack("<<linkreplace 'Run'>><<set \$x to 1>><</linkreplace>>").staticPassage("1"))
    }
    @Test fun popupCanSetALiteralWithoutChangingTheCallerMap() {
        val before = mapOf("thsystem" to 1)
        val game = pack("Disabled.<<set \$thsystem to 2>>")
        assertEquals(PopupView("Disabled.", mapOf("thsystem" to 2)), game.popupView("Start", before))
        assertEquals(mapOf("thsystem" to 1), before)
        assertNull(pack("<<IncTime 5 minutes>>").popupView("Start", StoryCommands.initialClock))
    }
    @Test fun handlesClampedPrologueHealthLossOnlyWhenFollowingTheChoice() {
        val vars = mapOf("health" to 15, "maxHealth" to 100)
        val source = "[[Next][\$inmenu to 0, \$health to Math.clamp(\$health -= 20, 0, \$maxHealth)]]"
        val view = requireNotNull(pack(source).staticPassage("1", vars))
        assertEquals(15, view.variables["health"])
        assertEquals(0, view.choices.single().entryVariables["health"])
        assertEquals(0, view.choices.single().entryVariables["inmenu"])
        assertNull(pack("[[Next][\$health to Math.clamp(\$other -= 20, 0, \$maxHealth)]]").staticPassage("1", vars))
    }
    @Test fun onlyShowsWeaponChoiceWhenMatchingTheStringCondition() {
        val game = pack("<<if \$equipedweapon is 'Pipe Gun'>>[[Next]]<<else>>No equipped weapon.<</if>>")
        assertEquals(0, game.staticPassage("1", strings = mapOf("equipedweapon" to "None"))?.choices?.size)
        val equipped = requireNotNull(game.staticPassage("1", strings = mapOf("equipedweapon" to "Pipe Gun")))
        assertEquals("Pipe Gun", equipped.choices.single().strings["equipedweapon"])
    }
    @Test fun indexesOnlyLocalAudioAndRejectsAmbiguousTrackNames() {
        val game = pack("<<cacheaudio \"theme\" \"./Assets/audio/opening.mp3\">>" +
            "<<cacheaudio \"duplicate\" \"Assets/audio/a.mp3\">>" +
            "<<cacheaudio \"duplicate\" \"Assets/audio/b.mp3\">>" +
            "<<cacheaudio \"remote\" \"https://example.com/track.mp3\">>")
        assertEquals(mapOf("theme" to listOf("Assets/audio/opening.mp3")), game.audioTracks)
    }
}
