package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ClassicCinemaTest {
    @Test fun musicFadeKeepsStereoBalanceAcrossBuffersAndResetsOnFlush() {
        val fade = StoryAudioFadeProcessor(2000)
        fade.configure(AudioProcessor.AudioFormat(1000, 2, C.ENCODING_PCM_16BIT)); fade.flush()
        fun block(): ShortArray {
            val input = ByteBuffer.allocateDirect(4000).order(ByteOrder.nativeOrder())
            repeat(1000) { input.putShort(10000.toShort()); input.putShort((-10000).toShort()) }; input.flip()
            fade.queueInput(input)
            val output = fade.output.order(ByteOrder.nativeOrder())
            return ShortArray(output.remaining() / 2) { output.short }
        }
        val first = block(); val second = block()
        assertEquals(0, first[0].toInt()); assertEquals(5000, first[1000].toInt())
        assertEquals(-5000, first[1001].toInt()); assertEquals(10000, second[0].toInt())
        assertEquals(5000, second[1000].toInt()); assertEquals(-5000, second[1001].toInt())
        assertTrue(kotlin.math.abs(second.last().toInt()) <= 10)
        fade.flush(); assertEquals(0, block()[0].toInt()); fade.reset()
        val floats = StoryAudioFadeProcessor(2000)
        floats.configure(AudioProcessor.AudioFormat(1000, 1, C.ENCODING_PCM_FLOAT)); floats.flush()
        val input = ByteBuffer.allocateDirect(4004).order(ByteOrder.nativeOrder())
        repeat(1001) { input.putFloat(.8f) }; input.flip(); floats.queueInput(input)
        val output = floats.output.order(ByteOrder.nativeOrder())
        assertEquals(0f, output.float, 0f); output.position(4000); assertEquals(.8f, output.float, .0001f)
        floats.reset()
    }

    @Test fun storyExportContainsBothTitleCardsMovingPhotoVideoAndMusicWithoutChangingInputs() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = MediaFixtures(context); var result: File? = null
        try {
            val photo = fixtures.photo()
            val bitmap = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            try { photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } } finally { bitmap.recycle() }
            val video = fixtures.video(); val audio = fixtures.audio(500)
            val sources = listOf(photo, video, audio); val originalBytes = sources.map { it.readBytes() }
            fun media(file: File, video: Boolean) = AlbumMedia(file.name, file.name,
                if (video) "video/mp4" else "image/jpeg", file.name, file.length(), 0)
            val output = withTimeout(150_000) {
                AlbumMovieEngine.export(context, listOf(media(photo, false) to photo, media(video, true) to video),
                    1000, audio, 100, true, false, EventStory("Together", "Family celebration", "Always remembered")) {}
            }.also { result = it }
            assertTrue(VideoTrimEngine.duration(output) in 8700L..9400L)
            assertTrue(ExportAudioAssertions.lateAudioRms(output) > 100)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(output.path)
                fun frame(t: Long) = retriever.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST)!!
                val opening = frame(1_500_000); val earlyPhoto = frame(3_350_000)
                val latePhoto = frame(3_650_000); val closing = frame(7_500_000)
                try {
                    fun redWidth(image: Bitmap): Int = (0 until image.width).count { x ->
                        val p = image.getPixel(x, image.height / 2)
                        Color.red(p) > 150 && Color.green(p) < 80 && Color.blue(p) < 80
                    }
                    assertTrue("Photo must be present", redWidth(earlyPhoto) > 700)
                    assertTrue("Photo should gently expand: early=${redWidth(earlyPhoto)} late=${redWidth(latePhoto)}", redWidth(latePhoto) > redWidth(earlyPhoto) + 10)
                    assertTrue("Opening should be a title card", redWidth(opening) < 50)
                    assertTrue("Closing should be a title card", redWidth(closing) < 50)
                    assertEquals(1280, opening.width); assertEquals(720, opening.height)
                } finally { opening.recycle(); earlyPhoto.recycle(); latePhoto.recycle(); closing.recycle() }
            } finally { retriever.release() }
            sources.forEachIndexed { index, file -> assertArrayEquals(originalBytes[index], file.readBytes()) }
        } finally { result?.delete(); fixtures.close() }
    }
}
