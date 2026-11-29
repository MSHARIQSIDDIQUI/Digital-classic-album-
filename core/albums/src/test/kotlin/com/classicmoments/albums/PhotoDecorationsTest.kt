package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PhotoDecorationsTest {
    @Test fun captionsAndDecorationRangesAreValidated() {
        PhotoEdits(overlayText = "Family | \"memories\"\nعيد", textSize = 0.15f, textX = 1f, textY = 0f,
            textColor = PhotoTextColor.GOLD, frame = PhotoFrame.WHITE, frameWidth = 0.1f)
        listOf<() -> PhotoEdits>({ PhotoEdits(overlayText = "x".repeat(121)) },
            { PhotoEdits(overlayText = "1\n2\n3\n4") }, { PhotoEdits(textSize = 0f) },
            { PhotoEdits(textX = Float.NaN) }, { PhotoEdits(textY = 2f) }, { PhotoEdits(frameWidth = -1f) }).forEach {
            try { it(); fail("Invalid decoration accepted") } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun captionsFramesAndResetUseExistingHistory() {
        val caption = PhotoEdits(overlayText = "Our day")
        val framed = caption.copy(frame = PhotoFrame.GOLD, frameWidth = 0.05f)
        val history = PhotoEditHistory().record(caption).record(framed).record(PhotoEdits())
        assertEquals(framed, history.undo().current)
        assertEquals(caption, history.undo().undo().current)
        assertEquals(PhotoEdits(), history.undo().redo().current)
    }
}
