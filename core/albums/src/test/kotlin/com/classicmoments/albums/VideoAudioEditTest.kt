package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class VideoAudioEditTest {
    @Test fun validatesScopedInputAndVolume() {
        VideoAudioEdit("selected.audio", 0); VideoAudioEdit("selected.audio", 100)
        listOf<() -> Unit>({ VideoAudioEdit("../song.audio") }, { VideoAudioEdit("song.mp3") },
            { VideoAudioEdit("song.audio", -1) }, { VideoAudioEdit("song.audio", 101) }).forEach {
            try { it(); fail("Invalid edit accepted") } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun previewPositionsMatchLoopOrSilentTailRules() {
        val loop = VideoAudioEdit("selected.audio")
        assertEquals(0L, loop.audioPosition(2000, 1000))
        assertEquals(250L, loop.audioPosition(2250, 1000))
        val once = loop.copy(loopShortAudio = false)
        assertEquals(999L, once.audioPosition(999, 1000))
        assertNull(once.audioPosition(1000, 1000))
        assertNull(once.audioPosition(5000, 1000))
    }
}
