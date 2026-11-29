package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Test

class PhotoBlurRendererTest {
    private fun stripes() = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until height) for (x in 0 until width) setPixel(x, y, if (x % 2 == 0) Color.BLACK else Color.WHITE)
    }
    @Test fun blurSmoothsPixelsAndKeepsSourceAndDecorations() {
        val source = stripes()
        val output = PhotoEditorEngine.render(source, PhotoEdits(blurStrength = 1f, frame = PhotoFrame.GOLD))
        try {
            assertEquals(Color.BLACK, source.getPixel(60, 60))
            assertTrue(Color.red(output.getPixel(60, 60)) in 60..190)
            assertEquals(PhotoFrame.GOLD.argb.toInt(), output.getPixel(0, 0))
        } finally { output.recycle(); source.recycle() }
    }
    @Test fun focusPreservesCenterAndMovesWithPosition() {
        val source = stripes()
        val centered = PhotoEditorEngine.render(source, PhotoEdits(blurStrength = 1f, focusEnabled = true, focusRadius = 0.1f))
        val moved = PhotoEditorEngine.render(source, PhotoEdits(blurStrength = 1f, focusEnabled = true, focusRadius = 0.1f, focusX = 0.1f, focusY = 0.1f))
        try {
            assertEquals(source.getPixel(60, 60), centered.getPixel(60, 60))
            assertTrue(Color.red(centered.getPixel(20, 20)) in 60..190)
            assertTrue(Color.red(moved.getPixel(60, 60)) in 60..190)
            assertEquals(source.getPixel(12, 12), moved.getPixel(12, 12))
        } finally { centered.recycle(); moved.recycle(); source.recycle() }
    }
}
