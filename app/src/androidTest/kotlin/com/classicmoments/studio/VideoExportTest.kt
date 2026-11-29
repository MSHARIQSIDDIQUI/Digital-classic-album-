package com.classicmoments.studio

import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

class VideoExportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var fixtures: MediaFixtures
    private val cleanup = mutableListOf<File>()
    private fun media(file: File) = AlbumMedia("video-export", "Video.mp4", "video/mp4", "video.mp4", file.length(), 0)
    @Before fun before() { fixtures = MediaFixtures(context) }
    @After fun after() { cleanup.forEach { it.delete() }; fixtures.close() }

    @Test fun videoDocumentCopyPreservesBytesAndMissingSourceDoesNotOverwriteDestination() = runBlocking<Unit> {
        val source = fixtures.video(); val original = source.readBytes()
        val folder = File(context.cacheDir, "video-shares").apply { mkdirs() }
        val target = File.createTempFile("video-save-test", ".mp4", folder).also { cleanup += it }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.videoexports", target)
        VideoExport.write(context, source, uri)
        assertArrayEquals(original, target.readBytes())
        assertArrayEquals(original, source.readBytes())
        try { VideoExport.write(context, File(folder, "missing-${System.nanoTime()}.mp4"), uri); fail("Missing source accepted") }
        catch (_: IllegalArgumentException) { }
        assertArrayEquals(original, target.readBytes())
    }

    @Test fun videoSharingUsesDistinctProviderAndReadOnlyIndependentCopy() = runBlocking<Unit> {
        val provider = context.packageManager.resolveContentProvider("${context.packageName}.videoexports", 0)!!
        assertEquals(VideoExportFileProvider::class.java.name, provider.name)
        for (authority in listOf("captures", "photoexports")) {
            assertNotEquals(provider.name, context.packageManager.resolveContentProvider("${context.packageName}.$authority", 0)!!.name)
        }
        val source = fixtures.video(); val original = source.readBytes()
        val intent = VideoExport.share(context, source, media(source))
        val uri = intent.clipData!!.getItemAt(0).uri
        try {
            assertEquals(Intent.ACTION_SEND, intent.action)
            assertEquals("video/mp4", intent.type)
            assertEquals("content", uri.scheme)
            assertEquals("${context.packageName}.videoexports", uri.authority)
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertArrayEquals(original, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
            assertArrayEquals(original, source.readBytes())
        } finally { context.contentResolver.delete(uri, null, null) }
        assertTrue(source.isFile)
        try {
            FileProvider.getUriForFile(context, "${context.packageName}.videoexports", File(context.filesDir, "media/private.mp4"))
            fail("Private album exposed")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun modernGalleryVideoIsPublishedWithExactBytes() = runBlocking<Unit> {
        Assume.assumeTrue("MediaStore publication requires API29+", Build.VERSION.SDK_INT >= 29)
        if (Build.VERSION.SDK_INT < 29) return@runBlocking
        val source = fixtures.video(); val original = source.readBytes()
        val uri = VideoExport.saveToGallery(context, source, media(source))
        try {
            context.contentResolver.query(uri, arrayOf(MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.RELATIVE_PATH, MediaStore.Video.Media.IS_PENDING), null, null, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals("video/mp4", it.getString(0))
                assertTrue(it.getString(1).startsWith("Movies/Classic Moments Studio"))
                assertEquals(0, it.getInt(2))
            }
            assertArrayEquals(original, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
            assertArrayEquals(original, source.readBytes())
        } finally { context.contentResolver.delete(uri, null, null) }
    }
}
