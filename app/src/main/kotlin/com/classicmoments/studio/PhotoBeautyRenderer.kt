package com.classicmoments.studio

import android.graphics.Bitmap
import com.classicmoments.albums.*

internal object PhotoBeautyRenderer {
    fun render(source: Bitmap, edits: BeautyEdits, checkCancelled: () -> Unit = {}): Bitmap {
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        val output = BeautyRetouch.render(pixels, source.width, source.height, edits, checkCancelled)
        checkCancelled()
        return Bitmap.createBitmap(output, source.width, source.height, Bitmap.Config.ARGB_8888)
    }
}
