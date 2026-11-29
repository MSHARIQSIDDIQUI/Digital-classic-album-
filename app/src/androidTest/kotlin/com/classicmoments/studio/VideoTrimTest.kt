package com.classicmoments.studio

import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

class VideoTrimTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var fixtures: MediaFixtures
    private val storage = LocalMediaStorage(context)
    private val copies = mutableListOf<AlbumMedia>()
    @Before fun before() { fixtures = MediaFixtures(context) }
    @After fun after() { runBlocking { storage.delete(copies) }; fixtures.close() }
    private suspend fun source(): AlbumMedia {
        val fixture = fixtures.video()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", fixture)
        return storage.importMedia(uri.toString()).also { copies += it }
    }
    @Test fun trimmedMp4IsShorterPlayableAndLeavesSourceBytesUnchanged() = runBlocking<Unit> {
        val source = source(); val bytes = storage.file(source).readBytes()
        val output = withTimeout(90_000) { storage.trimVideo(source, VideoTrim(500, 1500)) {} }.also { copies += it }
        assertEquals("video/mp4", output.mimeType)
        assertNotEquals(source.fileName, output.fileName)
        assertArrayEquals(bytes, storage.file(source).readBytes())
        val duration = VideoTrimEngine.duration(storage.file(output))
        assertTrue("Expected about 1s, got $duration ms", duration in 800L..1200L)
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(storage.file(output).path)
            val frame = retriever.getFrameAtTime(0)
            assertNotNull(frame); frame?.recycle()
        } finally { retriever.release() }
    }
    @Test fun invalidSourceBoundsDoNotCreateAnOutputOrAlterTheSource() = runBlocking {
        val source = source(); val bytes = storage.file(source).readBytes()
        val directory = storage.file(source).parentFile!!
        val before = directory.list()!!.toSet()
        try { storage.trimVideo(source, VideoTrim(0, 20_000)) {}; fail("Out-of-bounds trim accepted") }
        catch (_: IllegalArgumentException) { }
        assertEquals(before, directory.list()!!.toSet())
        assertArrayEquals(bytes, storage.file(source).readBytes())
    }
}
