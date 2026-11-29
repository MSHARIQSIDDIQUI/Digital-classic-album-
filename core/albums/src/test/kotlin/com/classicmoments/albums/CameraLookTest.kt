package com.classicmoments.albums

import org.junit.Test
import org.junit.Assert.*

class CameraLookTest {
    private fun rgb(look: CameraLook, r: Float, g: Float, b: Float): List<Float> {
        val m = look.matrix(); return (0..2).map { row -> (m[row * 5] * r + m[row * 5 + 1] * g + m[row * 5 + 2] * b + m[row * 5 + 4]).coerceIn(0f, 255f) }
    }
    @Test fun originalIsIdentityAndMonoUsesEqualRgbWithUnchangedAlpha() {
        assertEquals(listOf(50f, 100f, 150f), rgb(CameraLook.ORIGINAL, 50f, 100f, 150f))
        val mono = rgb(CameraLook.MONO, 50f, 100f, 150f); assertEquals(mono[0], mono[1]); assertEquals(mono[1], mono[2])
        CameraLook.entries.forEach { val m = it.matrix(); assertEquals(20, m.size); assertTrue(m.all { it.isFinite() }); assertEquals(1f, m[18], 0f) }
    }
    @Test fun looksHaveDifferentColourDirectionsAndFreshMatrixArrays() {
        val warm = rgb(CameraLook.WARM, 100f, 100f, 100f); val cool = rgb(CameraLook.COOL, 100f, 100f, 100f)
        assertTrue(warm[0] > warm[2]); assertTrue(cool[2] > cool[0])
        val a = CameraLook.MONO.matrix(); a[0] = 999f; assertNotEquals(a[0], CameraLook.MONO.matrix()[0])
        assertEquals(5, CameraLook.entries.map { rgb(it, 65f, 130f, 190f) }.distinct().size)
    }
    @Test fun sourceFilenamePersistsSelectedLookButVideosAndLegacyNamesRemainOriginal() {
        CameraLook.entries.forEach { assertEquals(it, CameraLook.fromCaptureName(it.capturePrefix() + "abc.jpg")) }
        assertEquals(CameraLook.ORIGINAL, CameraLook.fromCaptureName("Photo-legacy.jpg"))
        assertEquals(CameraLook.ORIGINAL, CameraLook.fromCaptureName("Video-MONO.mp4"))
        assertEquals(CameraLook.ORIGINAL, CameraLook.fromCaptureName("Filtered-Photo-MONO-abc.jpg"))
    }
    @Test fun derivativeNameIsBoundToOneSafeSibling() {
        assertEquals("Filtered-Photo-MONO-abc.jpg", CameraLook.filteredName("Photo-MONO-abc.jpg"))
        for (name in listOf("../photo.jpg", "photo/video.jpg", "video.mp4")) assertThrows(IllegalArgumentException::class.java) { CameraLook.filteredName(name) }
    }
}
