package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class VideoTrimTest {
    @Test fun validSelectionKeepsMillisecondsAndChecksSourceBounds() {
        val trim = VideoTrim(1250, 3250)
        assertEquals(2000L, trim.durationMs)
        trim.validateDuration(3250)
        VideoTrim(0, 500).validateDuration(500)
    }
    @Test fun invalidSelectionsCannotReachAnExporter() {
        listOf<() -> Unit>({ VideoTrim(-1, 1000) }, { VideoTrim(1000, 500) }, { VideoTrim(0, 499) },
            { VideoTrim(0, 2000).validateDuration(1999) }, { VideoTrim(Long.MAX_VALUE, Long.MAX_VALUE) }).forEach {
            try { it(); fail("Invalid trim accepted") } catch (_: IllegalArgumentException) { }
        }
    }
}
