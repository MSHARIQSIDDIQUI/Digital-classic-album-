package com.classicmoments.albums

import org.junit.Test
import org.junit.Assert.*

class VideoStudioEditTest {
    private fun caption(start: Long = 0, end: Long = 1000) = VideoCaption("Our day", start, end)
    @Test fun timingIsStartInclusiveEndExclusiveAndDurationsAreChecked() {
        val c = caption(1000, 2000)
        assertFalse(c.visibleAt(999)); assertTrue(c.visibleAt(1000)); assertTrue(c.visibleAt(1999)); assertFalse(c.visibleAt(2000))
        VideoStudioEdit(captions = listOf(c)).validateDuration(2000)
        assertThrows(IllegalArgumentException::class.java) { VideoStudioEdit(captions = listOf(c)).validateDuration(1999) }
    }
    @Test fun invalidTextOverlapOrderAndTooManyCaptionsAreRejected() {
        for (text in listOf("", " ", " text", "x".repeat(121))) assertThrows(IllegalArgumentException::class.java) { VideoCaption(text, 0, 1) }
        assertThrows(IllegalArgumentException::class.java) { VideoCaption("Text", 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { VideoStudioEdit(captions = listOf(caption(), caption(500, 2000))) }
        assertThrows(IllegalArgumentException::class.java) { VideoStudioEdit(captions = listOf(caption(2000, 3000), caption())) }
        assertThrows(IllegalArgumentException::class.java) { VideoStudioEdit(captions = List(9) { caption(it * 1000L, it * 1000L + 1000) }) }
        VideoStudioEdit(captions = listOf(caption(), caption(1000, 2000)))
    }
    @Test fun restoredCaptionDraftPreservesUnicodeNewlinesAndStyleAndRejectsMalformedData() {
        val captions = listOf(VideoCaption("Family \u2764\nTogether", 0, 1000, CaptionPosition.TOP, CaptionSize.LARGE, CaptionColor.GOLD))
        assertEquals(captions, VideoStudioEdit.decode(VideoStudioEdit.encode(captions)))
        assertTrue(VideoStudioEdit.decode(listOf("broken")).isEmpty())
        val bad = VideoStudioEdit.encode(captions).apply { this[3] = "invalid" }; assertTrue(VideoStudioEdit.decode(bad).isEmpty())
    }
    @Test fun decimalSecondsParsingIsExactAndRejectsInvalidValues() {
        assertEquals(1250L, VideoStudioEdit.secondsToMs("1.250")); assertEquals(0L, VideoStudioEdit.secondsToMs("0"))
        for (value in listOf("-1", "NaN", "1e2", "1.0001", "1,5", "", "999999999999999999")) assertNull(VideoStudioEdit.secondsToMs(value))
    }
    @Test fun fadesRampAtVideoBoundariesAndDoNotRestartAtLoopBoundary() {
        val edit = VideoAudioEdit("song.audio", fadeInMs = 500, fadeOutMs = 500)
        assertEquals(0f, edit.fadeGain(0, 2000), .001f); assertEquals(.5f, edit.fadeGain(250, 2000), .001f)
        assertEquals(1f, edit.fadeGain(500, 2000), .001f); assertEquals(1f, edit.fadeGain(1000, 2000), .001f)
        assertEquals(.5f, edit.fadeGain(1750, 2000), .001f); assertEquals(0f, edit.fadeGain(2000, 2000), .001f)
        assertEquals(0L, edit.audioPosition(1000, 500)); assertEquals(1f, edit.fadeGain(1000, 2000), .001f)
    }
    @Test fun oneShotFadeMustFitAudioAndLoopFadeMustFitVideo() {
        val audio = VideoAudioEdit("song.audio", fadeInMs = 500, fadeOutMs = 500)
        VideoStudioEdit(audio).validateDuration(2000, 500)
        assertThrows(IllegalArgumentException::class.java) { VideoStudioEdit(audio.copy(loopShortAudio = false)).validateDuration(2000, 500) }
        assertThrows(IllegalArgumentException::class.java) { VideoAudioEdit("song.audio", fadeInMs = -1) }
        assertThrows(IllegalArgumentException::class.java) { VideoAudioEdit("song.audio", fadeOutMs = 10001) }
        assertThrows(IllegalArgumentException::class.java) { VideoStudioEdit(audio).validateDuration(500, 2000) }
        assertFalse(VideoStudioEdit().hasChanges); assertTrue(VideoStudioEdit(captions = listOf(caption())).hasChanges)
    }
}
