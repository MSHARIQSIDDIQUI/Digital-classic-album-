package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.Size
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VideoStudioEngineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage = LocalMediaStorage(context)
    private val inputs = LocalVideoAudioStorage(context)
    private val copies = mutableListOf<AlbumMedia>()
    private var chosen: AlbumMusic? = null
    private lateinit var fixtures: MediaFixtures
    @Before fun before() { fixtures = MediaFixtures(context) }
    @After fun after() = runBlocking { storage.delete(copies); chosen?.let { inputs.delete(it.fileName) }; fixtures.close() }
    private fun uri(file: java.io.File) = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", file).toString()
    @Test fun timedOverlayHasTransparentOutsideFramesAndCorrectVerticalPlacement() {
        val overlay = VideoCaptionOverlay(listOf(VideoCaption("Hello", 500, 1500, CaptionPosition.TOP, CaptionSize.LARGE)))
        overlay.configure(Size(320, 480))
        try {
            assertEquals(0, Color.alpha(overlay.getBitmap(499_000).getPixel(160, 40)))
            val active = overlay.getBitmap(500_000)
            assertTrue(Color.alpha(active.getPixel(160, 40)) > 0); assertEquals(0, Color.alpha(active.getPixel(160, 440)))
            assertEquals(0, Color.alpha(overlay.getBitmap(1_500_000).getPixel(160, 40)))
        } finally { overlay.release() }
    }
    @Test fun pcmFadeUsesOneContinuousFrameClockForStereoAcrossInputBuffersAndResetsOnFlush() {
        val processor = VideoAudioFadeProcessor(VideoAudioEdit("test.audio", fadeInMs = 2, fadeOutMs = 2), 8)
        processor.configure(AudioProcessor.AudioFormat(1000, 2, C.ENCODING_PCM_16BIT)); processor.flush()
        fun chunk(): List<Short> {
            val buffer = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()); repeat(8) { buffer.putShort(10_000) }; buffer.flip()
            processor.queueInput(buffer); val result = processor.output.order(ByteOrder.nativeOrder())
            return List(result.remaining() / 2) { result.short }
        }
        assertEquals(listOf<Short>(0, 0, 5000, 5000, 10000, 10000, 10000, 10000), chunk())
        assertEquals(listOf<Short>(10000, 10000, 10000, 10000, 10000, 10000, 5000, 5000), chunk())
        processor.flush(); assertEquals(0.toShort(), chunk().first()); processor.reset()
    }
    @Test fun captionAndLoopedAudioFadeAreEncodedTogetherAndOriginalFilesRemainIntact() = runBlocking {
        val source = storage.importMedia(uri(fixtures.video())).also { copies += it }; val original = storage.file(source).readBytes()
        val input = inputs.importAudio(uri(fixtures.audio(500))).also { chosen = it }; val originalAudio = inputs.file(input.fileName).readBytes()
        val edit = VideoStudioEdit(VideoAudioEdit(input.fileName, fadeInMs = 500, fadeOutMs = 500),
            listOf(VideoCaption("HELLO", 700, 1600, size = CaptionSize.LARGE)))
        val copy = withTimeout(90_000) { storage.editVideo(source, edit) {} }.also { copies += it }
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(storage.file(copy).path)
            val before = reader.getFrameAtTime(200_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
            val during = reader.getFrameAtTime(1_200_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
            try {
                var changed = 0
                for (y in before.height * 2 / 3 until before.height) for (x in 0 until before.width)
                    if (kotlin.math.abs(Color.red(before.getPixel(x, y)) - Color.red(during.getPixel(x, y))) > 25) changed++
                assertTrue("Saved video must contain visible caption pixels", changed > 5)
            } finally { before.recycle(); during.recycle() }
        } finally { reader.release() }
        val middle = ExportAudioAssertions.audioRms(storage.file(copy), 800_000, 1_100_000)
        assertTrue(middle > 100)
        assertTrue(ExportAudioAssertions.audioRms(storage.file(copy), 0, 150_000) < middle * .65)
        assertTrue(ExportAudioAssertions.audioRms(storage.file(copy), 1_800_000, 1_950_000) < middle * .65)
        assertArrayEquals(original, storage.file(source).readBytes()); assertArrayEquals(originalAudio, inputs.file(input.fileName).readBytes())
    }
    @Test fun captionOnlyCompositionKeepsOriginalAudioTrackAndInvalidTimingCreatesNoFile() = runBlocking {
        val source = storage.importMedia(uri(fixtures.video())).also { copies += it }
        val input = inputs.importAudio(uri(fixtures.audio())).also { chosen = it }
        val audible = withTimeout(90_000) { storage.replaceVideoAudio(source, VideoAudioEdit(input.fileName)) {} }.also { copies += it }
        val original = storage.file(audible).readBytes()
        val copy = withTimeout(90_000) { storage.editVideo(audible, VideoStudioEdit(captions = listOf(VideoCaption("Hello", 0, 1000)))) {} }.also { copies += it }
        val before = ExportAudioAssertions.lateAudioRms(storage.file(audible)); val after = ExportAudioAssertions.lateAudioRms(storage.file(copy))
        assertTrue(after in before * .8..before * 1.2); assertArrayEquals(original, storage.file(audible).readBytes())
        val files = storage.file(source).parentFile!!.list()!!.toSet()
        try { storage.editVideo(source, VideoStudioEdit(captions = listOf(VideoCaption("Late", 0, 100_000)))) {}; fail("Out-of-range caption accepted") }
        catch (_: IllegalArgumentException) { }
        assertEquals(files, storage.file(source).parentFile!!.list()!!.toSet())
    }
}
