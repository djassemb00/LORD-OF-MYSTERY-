package com.arena.wasteland

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in: uses the user's ignored pack, never committed to or uploaded by CI. */
class OriginalOpeningTest {
    @Test fun importedOpeningReachesCharacterCreationAndUpdatesStats() {
        val path = System.getenv("WASTELAND_STORY_PACK")
        assumeTrue("Set WASTELAND_STORY_PACK to the original exported JSON pack", !path.isNullOrBlank())
        val source = File(requireNotNull(path)).readText()
        val pack = StoryPack.parse(source)
        assertEquals(2119, pack.passages.size)
        val entry = requireNotNull(pack.staticPassage(pack.startId, pack.initialVariables)) {
            pack.blockedHint(pack.startId, pack.initialVariables)
        }
        assertTrue(entry.images.any { it.path == "Assets/img/events/cover.png" && it.description == "cover" })
        assertTrue(entry.audio.contains(StoryAudioCue("ghost_town", volume = 0.3, loop = true)))
        assertTrue("Assets/audio/ghost_town.mp3" in pack.audioTracks["ghost_town"].orEmpty())
        val begin = entry.choices.single { pack.passages.getValue(it.targetId).name == "character creation" }
        val form = requireNotNull(pack.staticPassage(begin.targetId, begin.entryVariables)) {
            pack.blockedHint(begin.targetId, begin.entryVariables)
        }
        assertEquals(7, form.fields.size)
        assertTrue(form.fields.any { it.key == "name" })
        assertEquals(5, form.variables["dexterity"])
        assertEquals(5, form.variables["totalPoints"])
        val increase = form.actions.single { it.variables["dexterity"] == 6 }
        assertEquals(setOf("dexterityStat", "pointsStat"), increase.updatedSlots)
        val updated = requireNotNull(pack.staticPassage(begin.targetId, increase.variables))
        assertEquals(6, updated.variables["dexterity"])
        assertEquals(4, updated.variables["totalPoints"])
        assertEquals(5, form.variables["dexterity"])
        val stats = listOf("dexterity", "intelligence", "charisma", "constitution", "keensense", "strength")
        for (stat in stats) {
            val plus = form.actions.single { it.variables[stat] == 6 && it.variables["totalPoints"] == 4 }
            val minus = form.actions.single { it.variables[stat] == 4 && it.variables["totalPoints"] == 6 }
            for (other in stats.filter { it != stat }) {
                assertEquals(5, plus.variables[other])
                assertEquals(5, minus.variables[other])
            }
        }
        val reset = updated.actions.single { it.label == "[Reset Points]" }
        assertTrue(stats.all { reset.variables[it] == 5 })
        assertEquals(5, reset.variables["totalPoints"])
        assertTrue(pack.popupText(form.popups.single().passage)?.contains("Dexterity") == true)
        assertTrue(updated.text.contains("Dexterity: 6"))
        val next = updated.choices.single { pack.passages.getValue(it.targetId).name == "hunger and thirst system" }
        val survival = requireNotNull(pack.staticPassage(next.targetId, next.entryVariables))
        assertTrue(survival.reveals.single().content.contains("hunger", ignoreCase = true))
        val popup = survival.popups.single()
        val disabled = requireNotNull(pack.popupView(popup.passage, survival.variables))
        assertEquals(2, disabled.variables["thsystem"])
        assertEquals(6, disabled.variables["dexterity"])
        assertTrue(survival.variables["thsystem"] != 2)
        val continueLink = survival.choices.single { pack.passages.getValue(it.targetId).name == "choose trait" }
        val traits = requireNotNull(pack.staticPassage(continueLink.targetId, disabled.variables))
        assertEquals(10, traits.choices.size)
        val money = traits.choices.single { it.label == "Hedge Your Bets" }
        val summary = requireNotNull(pack.staticPassage(money.targetId, money.entryVariables, mapOf("name" to "Tester")))
        assertEquals(100, summary.variables["gunpowder"])
        assertTrue(summary.text.contains("Tester"))
        val finish = summary.choices.single { it.label == "Finish" }
        val tower = requireNotNull(pack.staticPassage(finish.targetId, finish.entryVariables, strings = finish.strings))
        assertEquals(8, tower.variables["CurHr"])
        assertEquals(53, tower.variables["CurMn"])
        assertEquals("Monday, Jan. 1st", tower.strings["DateDescription"])
        assertEquals("Clean Clothes", tower.strings["equipedarmour"])
        assertEquals("Shoes", tower.strings["equipedfootwear"])
        val onward = tower.choices.single()
        val questIntro = requireNotNull(pack.staticPassage(onward.targetId, onward.entryVariables, strings = onward.strings))
        assertEquals(1, questIntro.variables["questfindparents"])
        assertEquals(1, questIntro.variables["questtowercpu"])
        assertEquals("Clean Clothes", questIntro.strings["equipedarmour"])

        fun follow(from: StaticPassage, targetId: String): StaticPassage {
            val choice = from.choices.single { it.targetId == targetId }
            return requireNotNull(pack.staticPassage(targetId, choice.entryVariables, strings = choice.strings)) {
                pack.blockedHint(targetId, choice.entryVariables)
            }
        }
        val waste = follow(questIntro, "8")
        assertEquals(10, waste.variables["CurHr"])
        assertEquals(23, waste.variables["CurMn"])
        assertTrue(waste.choices.isNotEmpty())
        assertEquals(1, waste.variables["questfindparents"])
        assertEquals(1, waste.variables["questtowercpu"])
    }
}
