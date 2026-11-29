package com.classicmoments.studio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.nio.ByteOrder
import kotlin.math.sqrt

class VideoAudioExportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage = LocalMediaStorage(context)
    private val inputs = LocalVideoAudioStorage(context)
    private lateinit var fixtures: MediaFixtures
    private val copies = mutableListOf<AlbumMedia>()
    private var selected: AlbumMusic? = null
    @Before fun before() { fixtures = MediaFixtures(context) }
    @After fun after() { runBlocking { storage.delete(copies); selected?.let { inputs.delete(it.fileName) } }; fixtures.close() }
    private fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", file).toString()

    @Test fun replacementAudioLoopsOrFallsSilentAndVolumeAffectsEncodedSound() = runBlocking<Unit> {
        val source = storage.importMedia(uri(fixtures.video())).also { copies += it }
        val original = storage.file(source).readBytes()
        val selectedFile = fixtures.audio(500)
        val selectedBytes = selectedFile.readBytes()
        val input = inputs.importAudio(uri(selectedFile)).also { selected = it }
        val edit = VideoAudioEdit(input.fileName)
        suspend fun export(settings: VideoAudioEdit, base: AlbumMedia = source) = withTimeout(90_000) {
            storage.replaceVideoAudio(base, settings) {}
        }.also { copies += it }
        val loop = export(edit)
        val alreadyAudibleSource = storage.file(loop).readBytes()
        // Replace a video that already has sound: mixing it accidentally would fail both checks below.
        val quiet = export(edit.copy(volumePercent = 25), loop)
        val once = export(edit.copy(loopShortAudio = false), loop)
        for (output in listOf(loop, quiet, once)) {
            assertTrue(VideoTrimEngine.duration(storage.file(output)) in 1800L..2300L)
            assertNotEquals(source.fileName, output.fileName)
        }
        val loopEnergy = lateAudioRms(storage.file(loop))
        val quietEnergy = lateAudioRms(storage.file(quiet))
        val onceEnergy = lateAudioRms(storage.file(once))
        assertTrue("Loop should contain late audio: $loopEnergy", loopEnergy > 100)
        assertTrue("Encoded volume should fall: $loopEnergy / $quietEnergy", quietEnergy in loopEnergy * 0.12..loopEnergy * 0.45)
        assertTrue("Non-looped tail should be silent: $onceEnergy", onceEnergy < 30)
        assertArrayEquals(original, storage.file(source).readBytes())
        assertArrayEquals(alreadyAudibleSource, storage.file(loop).readBytes())
        assertArrayEquals(selectedBytes, selectedFile.readBytes())
        assertArrayEquals(selectedBytes, inputs.file(input.fileName).readBytes())
    }

    @Test fun missingSelectedAudioFailsWithoutChangingVideo() = runBlocking<Unit> {
        val source = storage.importMedia(uri(fixtures.video())).also { copies += it }
        val original = storage.file(source).readBytes()
        val before = storage.file(source).parentFile!!.list()!!.toSet()
        try { storage.replaceVideoAudio(source, VideoAudioEdit("missing-${System.nanoTime()}.audio")) {}; fail("Missing audio accepted") }
        catch (_: IllegalArgumentException) { }
        assertEquals(before, storage.file(source).parentFile!!.list()!!.toSet())
        assertArrayEquals(original, storage.file(source).readBytes())
    }

    private fun lateAudioRms(file: File) = ExportAudioAssertions.lateAudioRms(file)
}
