package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PhotoCutoutTest {
    @Test fun onlyPrivatePngBasenamesAreAccepted() {
        assertEquals("cutout-123.png", PhotoCutout("cutout-123.png").fileName)
        for (name in listOf("../cutout.png", "C:\\photo.png", "a/b.png", "x.jpg", "", "a".repeat(81) + ".png")) {
            try { PhotoCutout(name); fail("Unsafe name accepted") } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun transparentIsDefaultAndSolidBackgroundsAreOpaque() {
        assertEquals(CutoutBackground.TRANSPARENT, PhotoCutout("cutout.png").background)
        assertNull(CutoutBackground.TRANSPARENT.argb)
        CutoutBackground.entries.filter { it != CutoutBackground.TRANSPARENT }.forEach { assertEquals(255, it.argb!! ushr 24) }
    }
}
