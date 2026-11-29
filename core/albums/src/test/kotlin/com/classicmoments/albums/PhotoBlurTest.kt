package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PhotoBlurTest {
    @Test fun validatesBlurAndFocusRanges() {
        PhotoEdits(blurStrength = 1f, focusEnabled = true, focusX = 0f, focusY = 1f, focusRadius = 0.75f)
        listOf<() -> PhotoEdits>({ PhotoEdits(blurStrength = Float.NaN) }, { PhotoEdits(blurStrength = -1f) },
            { PhotoEdits(focusX = 2f) }, { PhotoEdits(focusY = -1f) }, { PhotoEdits(focusRadius = 0f) }).forEach {
            try { it(); fail("Invalid blur accepted") } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun blurAndFocusParticipateInUndoAndReset() {
        val blur = PhotoEdits(blurStrength = 0.8f, focusEnabled = true, focusX = 0.2f)
        val history = PhotoEditHistory().record(blur).record(PhotoEdits())
        assertEquals(blur, history.undo().current)
        assertEquals(PhotoEdits(), history.undo().undo().current)
        assertEquals(blur, history.undo().undo().redo().current)
    }
}
