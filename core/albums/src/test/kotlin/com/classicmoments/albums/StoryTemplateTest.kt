package com.classicmoments.albums

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.abs

class StoryTemplateTest {
    private val album = Album("album", "Our day", EventType.CUSTOM, 1, "Spring picnic")
    @Test fun everyTemplateBuildsValidEditableDraftWithoutChangingAlbum() {
        val drafts = StoryTemplate.entries.map { it.draft(album) }
        assertEquals(4, drafts.map { it.template }.distinct().size)
        assertEquals(4, drafts.map { it.subtitle }.distinct().size)
        assertEquals(4, drafts.map { it.closing }.distinct().size)
        drafts.forEach { assertEquals(album.title, it.title); assertTrue(it.photoMotion) }
        assertEquals("Spring picnic", album.eventLabel); assertTrue(album.media.isEmpty())
    }
    @Test fun styleSwitchKeepsCustomTextAndPhotoMotionButRefreshesUntouchedSuggestions() {
        val classic = StoryTemplate.CLASSIC.draft(album)
        val wedding = StoryTemplate.WEDDING.applyTo(classic, album)
        assertEquals(StoryTemplate.WEDDING.draft(album), wedding)
        val edited = wedding.copy(title = "My title", subtitle = "My words", closing = "My ending", photoMotion = false)
        val birthday = StoryTemplate.BIRTHDAY.applyTo(edited, album)
        assertEquals(edited.copy(template = StoryTemplate.BIRTHDAY), birthday)
    }
    @Test fun existingPersonalClosingIsPreservedForEveryTemplate() {
        val personal = album.copy(messages = AlbumMessages(closing = "From all of us"))
        StoryTemplate.entries.forEach { assertEquals("From all of us", it.draft(personal).closing) }
    }
    @Test fun allTemplateMotionsAreFiniteBoundedAndRetainCompletePhoto() {
        StoryTemplate.entries.forEach { style ->
            for (index in 0..1) for (step in -1..101) {
                val frame = style.photoFrame(step / 100f, index)
                assertTrue(frame.scale in .89f..1.00001f)
                assertTrue(abs(frame.x) + frame.scale <= 1.00001f)
                assertTrue(abs(frame.y) + frame.scale <= 1.00001f)
            }
            assertEquals(1f, style.photoFrame(1f, 0).scale, .00001f)
            assertThrows(IllegalArgumentException::class.java) { style.photoFrame(Float.NaN, 0) }
        }
        assertTrue(StoryTemplate.WEDDING.photoFrame(0f, 0).scale > StoryTemplate.BIRTHDAY.photoFrame(0f, 0).scale)
        assertNotEquals(0f, StoryTemplate.FAMILY.photoFrame(0f, 0).y)
    }
    @Test fun originalClassicMotionAndStoryDefaultsRemainCompatible() {
        assertEquals(StoryTemplate.CLASSIC, EventStory("Title", "", "End").template)
        for (step in 0..100) assertEquals(EventStory.photoScale(step / 100f), StoryTemplate.CLASSIC.photoFrame(step / 100f, 0).scale, .00001f)
    }
}
