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
        val begin = entry.choices.single { pack.passages.getValue(it.targetId).name == "character creation" }
        val form = requireNotNull(pack.staticPassage(begin.targetId, begin.entryVariables)) {
            pack.blockedHint(begin.targetId, begin.entryVariables)
        }
        assertTrue(form.fields.any { it.key == "name" })
        assertEquals(5, form.variables["dexterity"])
        assertEquals(5, form.variables["totalPoints"])
        val increase = form.actions.single { it.variables["dexterity"] == 6 }
        val updated = requireNotNull(pack.staticPassage(begin.targetId, increase.variables))
        assertEquals(6, updated.variables["dexterity"])
        assertEquals(4, updated.variables["totalPoints"])
        assertEquals(5, form.variables["dexterity"])
        assertTrue(updated.text.contains("Dexterity: 6"))
    }
}
