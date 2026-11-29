package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class EventStoryTest {
    @Test fun motionKeepsPhotoWithinFrameAndSettlesAtOriginalScale() {
        assertEquals(.94f, EventStory.photoScale(-1f), .00001f)
        assertEquals(1f, EventStory.photoScale(2f), .00001f)
        var previous = 0f
        for (i in 0..100) {
            val p = i / 100f; val scale = EventStory.photoScale(p)
            assertTrue(scale >= previous && scale in .94f..1f)
            assertTrue(scale + .3f * (1f - scale) <= 1.00001f)
            previous = scale
        }
    }
    @Test fun musicEnvelopeFadesOnlyAtFinalTimelineEdgesIncludingShortTracks() {
        assertEquals(0f, EventStory.musicGain(0, 10_000), 0f)
        assertEquals(.5f, EventStory.musicGain(500, 10_000), .0001f)
        assertEquals(1f, EventStory.musicGain(4000, 10_000), 0f)
        assertEquals(.5f, EventStory.musicGain(9500, 10_000), .0001f)
        assertEquals(0f, EventStory.musicGain(20_000, 10_000), 0f)
        assertEquals(1f, EventStory.musicGain(200, 400), 0f)
    }
    @Test fun blankOrOversizedTitlesAndInvalidTimelinesAreRejected() {
        val actions = listOf<() -> Unit>({ EventStory(" ", "", "End") },
            { EventStory("Title", "s".repeat(121), "End") }, { EventStory("Title", "", "") },
            { EventStory("t".repeat(81), "", "End") }, { EventStory.musicGain(0, 0) },
            { EventStory.photoScale(Float.NaN) })
        actions.forEach { try { it(); fail("Invalid story accepted") } catch (_: IllegalArgumentException) { } }
    }
    @Test fun photoClockSubtractsOpeningAndEarlierClipDurations() {
        assertEquals(.35f, EventStory.photoProgress(3_350_000, 3000, 1000), .00001f)
        assertEquals(.65f, EventStory.photoProgress(3_650_000, 3000, 1000), .00001f)
        assertEquals(.35f, EventStory.photoProgress(6_350_000, 6000, 1000), .00001f)
        assertEquals(.35f, EventStory.photoProgress(350_000, 0, 1000), .00001f)
        val early = StoryTemplate.CLASSIC.photoFrame(EventStory.photoProgress(3_350_000, 3000, 1000), 0)
        val late = StoryTemplate.CLASSIC.photoFrame(EventStory.photoProgress(3_650_000, 3000, 1000), 0)
        assertTrue(late.scale - early.scale > .02f)
    }
    @Test fun photoClockClampsAndRejectsInvalidDurationsWithoutOverflow() {
        assertEquals(0f, EventStory.photoProgress(0, 3000, 1000), 0f)
        assertEquals(1f, EventStory.photoProgress(Long.MAX_VALUE, 3000, 1000), 0f)
        assertThrows(IllegalArgumentException::class.java) { EventStory.photoProgress(0, -1, 1) }
        assertThrows(IllegalArgumentException::class.java) { EventStory.photoProgress(0, 0, 0) }
    }

}
