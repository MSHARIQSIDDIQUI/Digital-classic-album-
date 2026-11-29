package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StoryTemplateRenderTest {
    private val album = Album("templates", "Our special day", EventType.CUSTOM, 1, "Together")
    // Standards-based sRGB EOTF -> SMPTE170M OETF, matching pinned Media3's SDR image pipeline.
    private fun videoChannel(channel: Int): Int {
        val electrical = channel / 255.0
        val linear = if (electrical <= .04045) electrical / 12.92 else ((electrical + .055) / 1.055).pow(2.4)
        val video = if (linear < .018) 4.5 * linear else 1.099 * linear.pow(.45) - .099
        return (video * 255).roundToInt().coerceIn(0, 255)
    }
    private fun videoColor(color: Int) = Color.rgb(videoChannel(Color.red(color)), videoChannel(Color.green(color)), videoChannel(Color.blue(color)))
    private fun transfer(file: File): Int {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val format = (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .first { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            return if (format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                else MediaFormat.COLOR_TRANSFER_SDR_VIDEO // Media3's explicit SDR default when codec metadata omits it.
        } finally { extractor.release() }
    }
    @Test fun everyPaletteAndLayoutProducesDistinctOpaqueCardsAtBothOrientationsAndPreviewSize() {
        assertEquals(0, videoChannel(0)); assertEquals(255, videoChannel(255))
        assertEquals(115, videoChannel(128)); assertEquals(36, videoChannel(52))
        assertEquals(18, videoChannel(34)); assertEquals(57, videoChannel(72))
        val signatures = mutableSetOf<Int>()
        for (style in StoryTemplate.entries) for (portrait in listOf(true, false)) {
            val story = style.draft(album)
            val image = StoryTitleRenderer.render(story, false, portrait)
            val closing = StoryTitleRenderer.render(story, true, portrait)
            val preview = StoryTitleRenderer.render(story, false, portrait, 480)
            try {
                assertEquals(if (portrait) 720 else 1280, image.width); assertEquals(if (portrait) 1280 else 720, image.height)
                assertEquals(480, maxOf(preview.width, preview.height)); assertEquals(255, Color.alpha(image.getPixel(0, 0)))
                assertTrue(kotlin.math.abs(Color.red(style.backgroundStart) - Color.red(image.getPixel(0, 0))) <= 2)
                fun signature(bitmap: Bitmap): Int { val pixels = IntArray(bitmap.width * bitmap.height); bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height); return pixels.contentHashCode() }
                signatures += signature(preview); assertNotEquals(signature(image), signature(closing))
                val changed = StoryTitleRenderer.render(story.copy(title = "A different title"), false, portrait, 480)
                try { assertNotEquals(signature(preview), signature(changed)) } finally { changed.recycle() }
            } finally { image.recycle(); closing.recycle(); preview.recycle() }
        }
        assertEquals(8, signatures.size)
    }
    @Test fun newTemplateLooksArePresentInEncodedMoviesAndOriginalInputIsUnchanged() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = MediaFixtures(context); val outputs = mutableListOf<File>()
        try {
            val photo = fixtures.photo(); val original = photo.readBytes()
            val media = AlbumMedia("photo", "Photo.jpg", "image/jpeg", "photo.jpg", photo.length(), 0)
            for (style in listOf(StoryTemplate.WEDDING, StoryTemplate.BIRTHDAY, StoryTemplate.FAMILY)) {
                val output = withTimeout(120_000) {
                    AlbumMovieEngine.export(context, listOf(media to photo), 1000, null, 0, true, false, style.draft(album)) {}
                }.also { outputs += it }
                assertTrue(VideoTrimEngine.duration(output) in 6700L..7400L)
                val reader = MediaMetadataRetriever()
                try {
                    reader.setDataSource(output.path)
                    val opening = reader.getFrameAtTime(1_500_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
                    val ending = reader.getFrameAtTime(5_500_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
                    try {
                        assertEquals(1280, opening.width); assertEquals(720, opening.height)
                        val colorTransfer = transfer(output)
                        assertEquals("Template movie should be SDR", MediaFormat.COLOR_TRANSFER_SDR_VIDEO, colorTransfer)
                        val expected = videoColor(style.backgroundStart)
                        for ((index, frame) in listOf(opening, ending).withIndex()) {
                            val pixel = frame.getPixel(5, 5)
                            val label = "${style.name}-${if (index == 0) "opening" else "closing"}"
                            val detail = "$label pixel(5,5) transfer=$colorTransfer source-sRGB=#${Integer.toHexString(style.backgroundStart)} expected-SDR=#${Integer.toHexString(expected)} actual=#${Integer.toHexString(pixel)}"
                            val matches = kotlin.math.abs(Color.red(pixel) - Color.red(expected)) < 15 &&
                                kotlin.math.abs(Color.blue(pixel) - Color.blue(expected)) < 15 &&
                                kotlin.math.abs(Color.green(pixel) - Color.green(expected)) < 15
                            if (!matches) {
                                val diagnostics = File(context.cacheDir, "phase5-diagnostics").apply { mkdirs() }
                                File(diagnostics, "$label.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                val reference = StoryTitleRenderer.render(style.draft(album), index != 0, false)
                                try { File(diagnostics, "$label-reference.png").outputStream().use { reference.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                                finally { reference.recycle() }
                                android.util.Log.e("Phase5Palette", detail)
                            }
                            assertTrue(detail + "; diagnostic PNGs: cache/phase5-diagnostics", matches)
                        }
                    } finally { opening.recycle(); ending.recycle() }
                } finally { reader.release() }
                assertArrayEquals(original, photo.readBytes())
            }
        } finally { outputs.forEach { it.delete() }; fixtures.close() }
    }
}
