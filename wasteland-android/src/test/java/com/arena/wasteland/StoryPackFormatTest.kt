package com.arena.wasteland

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class StoryPackFormatTest {
    private val source = """
        {"schema_version":1,"format":"SugarCube","start_id":"1","passages":[
          {"id":"1","name":"Départ","source":"[[Continuer|Suite]]"},
          {"id":"2","name":"Suite","source":"وصلت"}
        ]}
    """.trimIndent()

    @Test fun parsesUnicodeAndNavigatesByExactName() {
        val pack = StoryPack.parse(source)
        val first = requireNotNull(pack.staticPassage(pack.startId))
        val choice = first.choices.single()
        assertEquals("Continuer", choice.label)
        assertEquals("وصلت", pack.staticPassage(choice.targetId)?.text)
    }

    @Test fun rejectsAmbiguousIdsAndInvalidEntry() {
        for (invalid in listOf(source.replace("\"id\":\"2\"", "\"id\":\"1\""),
            source.replace("\"start_id\":\"1\"", "\"start_id\":\"9\""), source.replace("SugarCube", "Harlowe"))) {
            try {
                StoryPack.parse(invalid)
                fail("Expected invalid pack to be rejected")
            } catch (_: IllegalArgumentException) {
                // The schema was rejected before any passage could be rendered.
            }
        }
    }
}
