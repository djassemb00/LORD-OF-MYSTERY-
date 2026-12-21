package com.arena.wasteland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryMarkupTest {
    @Test fun projectsHeadingsAndCollectsLocalImage() {
        val source = "<img src=\"./Assets/img/events/cover.png\" width=\"630\" alt=\"Cover\"><h1>Title</h1>''Bold'' [[Next]]"
        val projected = requireNotNull(projectStoryMarkup(source))
        assertEquals("Title\nBold [[Next]]", projected.text.trim())
        assertEquals(listOf(StoryHeading("Title", 1)), projected.headings)
        assertEquals(listOf(StoryImage("Assets/img/events/cover.png", "Cover")), projected.images)
    }

    @Test fun rejectsExecutableAndExternalMarkup() {
        assertNull(projectStoryMarkup("<script>alert(1)</script>"))
        assertNull(projectStoryMarkup("<img src='https://example.com/image.png'>"))
        assertNull(projectStoryMarkup("<img src='Assets/img/../secret.png'>"))
        assertNull(projectStoryMarkup("<img src='Assets/img/cover.png' onerror='fail()'>"))
    }
}
