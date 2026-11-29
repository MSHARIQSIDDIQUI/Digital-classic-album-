package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.nio.FloatBuffer
import java.util.UUID

class PhotoCutoutStorageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun softMaskKeepsSourceAlphaAndSolidCompositeMatchesSavedPng() = runBlocking<Unit> {
        val source = Bitmap.createBitmap(3, 1, Bitmap.Config.ARGB_8888)
        source.setPixels(intArrayOf(Color.RED, Color.GREEN, Color.argb(64, 0, 0, 255)), 0, 3, 0, 0, 3, 1)
        val before = IntArray(3).also { source.getPixels(it, 0, 3, 0, 0, 3, 1) }
        var result: Bitmap? = null; var solid: Bitmap? = null
        try {
            try { PhotoCutoutRenderer.mask(source, FloatBuffer.wrap(floatArrayOf(0f, 0f, 0f))); fail("Empty foreground accepted") }
            catch (_: IllegalStateException) { }
            result = PhotoCutoutRenderer.mask(source, FloatBuffer.wrap(floatArrayOf(0f, 0.5f, 1f)))
            assertEquals(0, result.getPixel(0, 0))
            assertEquals(128, Color.alpha(result.getPixel(1, 0)))
            assertEquals(64, Color.alpha(result.getPixel(2, 0)))
            solid = PhotoCutoutRenderer.composite(result, Color.WHITE)
            assertEquals(Color.WHITE, solid.getPixel(0, 0))
            assertEquals(255, Color.alpha(solid.getPixel(1, 0)))
            assertArrayEquals(before, IntArray(3).also { source.getPixels(it, 0, 3, 0, 0, 3, 1) })
        } finally { solid?.recycle(); result?.recycle(); source.recycle() }
    }
    @Test fun savingCutoutCreatesIndependentTransparentPngAndMissingDraftDoesNotOverwriteSource() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context); val storage = LocalMediaStorage(context)
        val copies = mutableListOf<AlbumMedia>()
        val draft = PhotoCutoutFiles.file(context, "test-${UUID.randomUUID()}.png")
        try {
            val sourceFile = fixtures.photo()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", sourceFile)
            val source = storage.importMedia(uri.toString()).also { copies += it }
            val original = storage.file(source).readBytes()
            val bitmap = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888)
            try { bitmap.setPixel(1, 0, Color.RED); draft.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            finally { bitmap.recycle() }
            val output = storage.savePhotoCutout(source, PhotoCutout(draft.name)).also { copies += it }
            val decoded = BitmapFactory.decodeFile(storage.file(output).path)
            try { assertEquals(0, Color.alpha(decoded.getPixel(0, 0))); assertEquals(255, Color.alpha(decoded.getPixel(1, 0))) }
            finally { decoded.recycle() }
            assertEquals("image/png", output.mimeType)
            assertNotEquals(source.fileName, output.fileName)
            assertArrayEquals(original, storage.file(source).readBytes())
            val folder = storage.file(source).parentFile!!
            val before: Set<String> = folder.list()!!.toSet()
            try { storage.savePhotoCutout(source, PhotoCutout("missing-${UUID.randomUUID()}.png")); fail("Missing draft accepted") }
            catch (_: IllegalArgumentException) { }
            assertEquals(before, folder.list()!!.toSet())
            assertArrayEquals(original, storage.file(source).readBytes())
        } finally { storage.delete(copies); draft.delete(); fixtures.close() }
    }
}
