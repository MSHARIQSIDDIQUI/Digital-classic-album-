package com.classicmoments.studio

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

class AudioExtractionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val storage = LocalMediaStorage(context)
    private val inputs = LocalVideoAudioStorage(context)
    private lateinit var fixtures: MediaFixtures
    private val media = mutableListOf<AlbumMedia>()
    private val audioInputs = mutableListOf<AlbumMusic>()
    private val temporary = mutableListOf<File>()
    @Before fun before() { fixtures = MediaFixtures(context) }
    @After fun after() { runBlocking {
        storage.delete(media); audioInputs.forEach { inputs.delete(it.fileName) }; temporary.forEach { it.delete() }
    }; fixtures.close() }
    private fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", file).toString()

    @Test fun extractedM4aContainsOnlyAudioAndCanBeSavedAndReused() = runBlocking<Unit> {
        val original = storage.importMedia(uri(fixtures.video())).also { media += it }
        val input = inputs.importAudio(uri(fixtures.audio())).also { audioInputs += it }
        val source = withTimeout(90_000) { storage.replaceVideoAudio(original, VideoAudioEdit(input.fileName)) {} }.also { media += it }
        val sourceBytes = storage.file(source).readBytes()
        val extracted = withTimeout(90_000) { AudioExtraction.extract(context, storage.file(source)) {} }.also { temporary += it }
        assertEquals("m4a", extracted.extension)
        assertTrue(VideoTrimEngine.duration(extracted) in 1800L..2300L)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(extracted.path)
            assertEquals(1, extractor.trackCount)
            assertEquals("audio/mp4a-latm", extractor.getTrackFormat(0).getString(MediaFormat.KEY_MIME))
            extractor.selectTrack(0)
            assertTrue(extractor.readSampleData(java.nio.ByteBuffer.allocate(64 * 1024), 0) > 0)
        } finally { extractor.release() }
        val folder = File(context.cacheDir, "photo-shares").apply { mkdirs() }
        val saved = File.createTempFile("extracted-test", ".m4a", folder).also { temporary += it }
        val savedUri = FileProvider.getUriForFile(context, "${context.packageName}.photoexports", saved)
        PhotoExport.write(context, extracted, savedUri)
        assertArrayEquals(extracted.readBytes(), saved.readBytes())
        val reusable = inputs.importAudio(savedUri.toString()).also { audioInputs += it }
        val reused = withTimeout(90_000) { storage.replaceVideoAudio(original, VideoAudioEdit(reusable.fileName)) {} }.also { media += it }
        assertTrue(VideoTrimEngine.duration(storage.file(reused)) in 1800L..2300L)
        assertArrayEquals(sourceBytes, storage.file(source).readBytes())
    }

    @Test fun silentVideoReportsNoTrackWithoutLeavingOutputOrChangingSource() = runBlocking<Unit> {
        val source = fixtures.video(); val bytes = source.readBytes()
        val folder = File(context.cacheDir, "extracted-audio")
        val before: Set<String> = folder.list()?.toSet() ?: emptySet<String>()
        try { AudioExtraction.extract(context, source) {}; fail("Silent video accepted") }
        catch (error: AudioExtractionException) { assertTrue(error.message!!.contains("no audio track")) }
        val after: Set<String> = folder.list()?.toSet() ?: emptySet<String>()
        assertEquals(before, after)
        assertArrayEquals(bytes, source.readBytes())
    }
}
