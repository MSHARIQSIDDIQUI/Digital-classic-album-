package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PhotoEditsTest {
    @Test fun settingsRejectInvalidRangesAndAcceptEndpoints() {
        PhotoEdits(3, PhotoCrop.SQUARE, -0.5f, 0.5f, 0f, PhotoFilter.MONO)
        PhotoEdits(brightness = 0.5f, contrast = 1.5f, saturation = 2f)
        listOf<() -> PhotoEdits>({ PhotoEdits(quarterTurns = 4) }, { PhotoEdits(brightness = Float.NaN) },
            { PhotoEdits(contrast = 0f) }, { PhotoEdits(saturation = 3f) },
            { PhotoEdits(cropX = -1f) }, { PhotoEdits(cropY = Float.NaN) }).forEach { construct ->
            try { construct(); fail("Invalid edits accepted") } catch (_: IllegalArgumentException) { }
        }
    }
}
