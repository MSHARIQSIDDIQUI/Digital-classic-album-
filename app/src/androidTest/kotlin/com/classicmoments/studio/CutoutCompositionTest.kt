package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class CutoutCompositionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun save(file: File, bitmap: Bitmap) {
        try { file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { bitmap.recycle() }
    }
    private fun draft(): File = PhotoCutoutFiles.file(context, "composition-${UUID.randomUUID()}.png").also {
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawRect(96f, 96f, 160f, 160f, Paint().apply { color = Color.RED })
        save(it, bitmap)
    }
    private fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", file)

    @Test fun pickedBackgroundAndPositionAreBakedIntoIndependentPngWithoutChangingInputs() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context); val storage = LocalMediaStorage(context)
        val copies = mutableListOf<AlbumMedia>(); val foreground = draft(); var background: File? = null
        try {
            val source = storage.importMedia(uri(fixtures.photo()).toString()).also { copies += it }
            val original = storage.file(source).readBytes(); val draftBytes = foreground.readBytes()
            val galleryBackground = File(fixtures.directory, "blue.png")
            save(galleryBackground, Bitmap.createBitmap(300, 150, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) })
            val galleryBytes = galleryBackground.readBytes()
            background = CutoutBackgroundStorage(context).importPhoto(uri(galleryBackground))
            val scene = PhotoCutout(foreground.name, backgroundImageFileName = background.name,
                placement = CutoutPlacement(.5f, 0f, .5f), backdrop = CutoutBackdrop(-1f, 1f, 2f))
            val copy = storage.savePhotoCutout(source, scene).also { copies += it }
            val image = BitmapFactory.decodeFile(storage.file(copy).path)
            try {
                assertEquals(Color.RED, image.getPixel(192, 128))
                assertTrue(Color.blue(image.getPixel(128, 128)) > 240)
                assertEquals(255, Color.alpha(image.getPixel(0, 0)))
            } finally { image.recycle() }
            assertNotEquals(source.fileName, copy.fileName)
            assertArrayEquals(original, storage.file(source).readBytes())
            assertArrayEquals(draftBytes, foreground.readBytes()); assertArrayEquals(galleryBytes, galleryBackground.readBytes())
        } finally { storage.delete(copies); foreground.delete(); background?.delete(); fixtures.close() }
    }
    @Test fun exportedSwayMp4HasMovingForegroundOpaqueBackgroundAndNoAudio() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context); val storage = LocalMediaStorage(context)
        val copies = mutableListOf<AlbumMedia>(); val foreground = draft()
        try {
            val source = storage.importMedia(uri(fixtures.photo()).toString()).also { copies += it }
            val original = storage.file(source).readBytes(); val draftBytes = foreground.readBytes()
            val result = withTimeout(90_000) { storage.animatePhotoCutout(source,
                PhotoCutout(foreground.name, CutoutBackground.BLACK), CutoutAnimation(3, CutoutMotion.SWAY)) {} }.also { copies += it }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(storage.file(result).path)
                assertTrue(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() in 2800L..3300L)
                assertNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                val start = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST)!!
                val quarter = retriever.getFrameAtTime(750_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
                fun redCenter(image: Bitmap): Float {
                    var sum = 0L; var count = 0
                    for (y in 0 until image.height) for (x in 0 until image.width) {
                        val pixel = image.getPixel(x, y)
                        if (Color.red(pixel) > 150 && Color.green(pixel) < 90 && Color.blue(pixel) < 90) { sum += x; count++ }
                    }
                    assertTrue("Export lost the foreground", count > 100)
                    return sum.toFloat() / count
                }
                try {
                    assertTrue("Sway should move foreground to the right", redCenter(quarter) > redCenter(start) + 6f)
                    assertTrue(Color.red(quarter.getPixel(5, 5)) < 20)
                } finally { start.recycle(); quarter.recycle() }
            } finally { retriever.release() }
            assertEquals("video/mp4", result.mimeType)
            assertArrayEquals(original, storage.file(source).readBytes()); assertArrayEquals(draftBytes, foreground.readBytes())
        } finally { storage.delete(copies); foreground.delete(); fixtures.close() }
    }
    @Test fun transparentMovieIsRejectedWithoutLeavingPrivateOutput() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context); val storage = LocalMediaStorage(context)
        val copies = mutableListOf<AlbumMedia>(); val foreground = draft()
        try {
            val source = storage.importMedia(uri(fixtures.photo()).toString()).also { copies += it }
            val directory = storage.file(source).parentFile!!; val before = directory.list()!!.toSet()
            try { storage.animatePhotoCutout(source, PhotoCutout(foreground.name), CutoutAnimation()) {}; fail("Transparent MP4 accepted") }
            catch (_: IllegalArgumentException) { }
            assertEquals(before, directory.list()!!.toSet())
        } finally { storage.delete(copies); foreground.delete(); fixtures.close() }
    }
    @Test fun backgroundPanReachesBothEdgesWithoutGaps() {
        val backdrop = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        Canvas(backdrop).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, 100f, 100f, Paint().apply { color = Color.RED })
        }
        try {
            val left = CutoutSceneRenderer.background(backdrop, PhotoCutout("draft.png", backdrop = CutoutBackdrop(x = 1f)), 100, 100)
            val right = CutoutSceneRenderer.background(backdrop, PhotoCutout("draft.png", backdrop = CutoutBackdrop(x = -1f)), 100, 100)
            try {
                assertEquals(Color.RED, left.getPixel(0, 50)); assertEquals(Color.RED, left.getPixel(98, 50))
                assertEquals(Color.BLUE, right.getPixel(1, 50)); assertEquals(Color.BLUE, right.getPixel(99, 50))
            } finally { left.recycle(); right.recycle() }
        } finally { backdrop.recycle() }
    }
}
