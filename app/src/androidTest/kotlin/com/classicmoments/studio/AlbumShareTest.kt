package com.classicmoments.studio

import android.content.Intent
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AlbumShareTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun mixedBatchHasIndependentOrderedCopiesReadOnlyGrantsAndNarrowProvider() = runBlocking<Unit> {
        val photo = File.createTempFile("batch-photo", ".jpg", context.cacheDir).apply { writeBytes(byteArrayOf(1,2,3)) }
        val video = File.createTempFile("batch-video", ".mp4", context.cacheDir).apply { writeBytes(byteArrayOf(4,5,6,7)) }
        val a = AlbumMedia("a", "Photo.jpg", "image/jpeg", photo.name, photo.length(), 0)
        val b = AlbumMedia("b", "Video.mp4", "video/mp4", video.name, video.length(), 0)
        try {
            val intent = AlbumShare.prepare(context, listOf(a to photo, b to video))
            assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
            assertEquals("*/*", intent.type)
            assertEquals(2, intent.clipData!!.itemCount)
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            listOf(photo, video).forEachIndexed { i, source ->
                val uri = intent.clipData!!.getItemAt(i).uri
                try {
                    assertEquals("${context.packageName}.albumshares", uri.authority)
                    assertArrayEquals(source.readBytes(), context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                } finally { context.contentResolver.delete(uri, null, null) }
                assertTrue(source.isFile)
            }
            try {
                FileProvider.getUriForFile(context, "${context.packageName}.albumshares", File(context.filesDir, "media/private.jpg"))
                fail("Private storage exposed")
            } catch (_: IllegalArgumentException) { }
        } finally { photo.delete(); video.delete() }
    }

    @Test fun emptyOrMissingBatchDoesNotLeaveStagedCopies() = runBlocking<Unit> {
        val folder = File(context.cacheDir, "album-shares")
        val before: Set<String> = folder.list()?.toSet() ?: emptySet()
        try { AlbumShare.prepare(context, emptyList()); fail("Empty batch accepted") }
        catch (_: IllegalArgumentException) { }
        val missing = File(context.cacheDir, "missing-${System.nanoTime()}.jpg")
        val media = AlbumMedia("missing", "Missing.jpg", "image/jpeg", missing.name, 1, 0)
        try { AlbumShare.prepare(context, listOf(media to missing)); fail("Missing copy accepted") }
        catch (_: IllegalArgumentException) { }
        val after: Set<String> = folder.list()?.toSet() ?: emptySet()
        assertEquals(before, after)
    }
}
