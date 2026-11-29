package com.classicmoments.studio

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CreativeReferenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", file)
    @Test fun imageAndVideoReferencesStayPrivateAndBothShareCopiesRemainReadableAfterDraftDeletion() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context); val storage = CreativeReferenceStorage(context)
        val references = mutableListOf<CreativeReference>(); val shared = mutableListOf<Uri>()
        try {
            val original = fixtures.video(); val referenceSource = fixtures.photo()
            val originalBytes = original.readBytes(); val refBytes = referenceSource.readBytes()
            val image = storage.importReference(uri(referenceSource)).also { references += it }
            val video = storage.importReference(uri(original)).also { references += it }
            assertEquals("image/jpeg", image.mimeType); assertTrue(video.isVideo)
            assertArrayEquals(originalBytes, storage.file(video).readBytes())
            val meta = AlbumMedia("creative-source", "Original.mp4", "video/mp4", "original.mp4", original.length(), 0)
            val text = CreativePrompt(videoResult = true).build(true, false)
            val intent = CreativePromptActions.share(context, meta, original, image, storage.file(image), text, "both")
            assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action); assertEquals("*/*", intent.type)
            assertEquals(text, intent.getStringExtra(Intent.EXTRA_TEXT))
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(2, intent.clipData!!.itemCount)
            shared += (0..1).map { intent.clipData!!.getItemAt(it).uri }
            assertEquals("${context.packageName}.videoexports", shared[0].authority)
            assertEquals("${context.packageName}.photoexports", shared[1].authority)
            val normalized = storage.file(image).readBytes(); storage.file(image).delete()
            assertArrayEquals(originalBytes, context.contentResolver.openInputStream(shared[0])!!.use { it.readBytes() })
            assertArrayEquals(normalized, context.contentResolver.openInputStream(shared[1])!!.use { it.readBytes() })
            assertArrayEquals(originalBytes, original.readBytes()); assertArrayEquals(refBytes, referenceSource.readBytes())
        } finally {
            references.forEach { storage.file(it).delete() }
            shared.forEach { context.contentResolver.delete(it, null, null) }; fixtures.close()
        }
    }
    @Test fun invalidReferenceDoesNotLeaveIncompleteCacheFiles() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context); val storage = CreativeReferenceStorage(context)
        val folder = File(context.cacheDir, "creative-references")
        val before = folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() <= 86_400_000L }?.map { it.name }?.toSet() ?: emptySet<String>()
        try {
            val broken = File(fixtures.directory, "broken.jpg").apply { writeText("not an image") }
            try { storage.importReference(uri(broken)); fail("Broken image accepted") } catch (_: Exception) { }
            assertEquals(before, folder.list()?.toSet() ?: emptySet<String>())
        } finally { fixtures.close() }
    }
}
