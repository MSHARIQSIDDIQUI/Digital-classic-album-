package com.classicmoments.studio

import android.content.ContextWrapper
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

class LocalMediaStorageTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun deletingAlbumRemovesOnlyItsPendingCaptures() = runBlocking {
        val directory = File(target.cacheDir, "pending-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) { override fun getFilesDir() = directory }
        val first = CaptureStaging.directory(context, "first").apply { mkdirs() }
        val second = CaptureStaging.directory(context, "second").apply { mkdirs() }
        try {
            File(first, "Photo.jpg").writeText("first")
            val retained = File(second, "Photo.jpg").apply { writeText("second") }
            LocalMediaStorage(context).clearCaptureStaging(setOf("first"))
            assertFalse(first.exists())
            assertTrue(retained.exists())
        } finally { directory.deleteRecursively() }
    }

    @Test fun importedPhotoAndVideoAreIndependentOfflineCopies() = runBlocking {
        val fixture = MediaFixtures(target)
        val directory = File(target.cacheDir, "private-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) { override fun getFilesDir() = directory }
        val storage = LocalMediaStorage(context)
        try {
            val originals = listOf(fixture.photo(), fixture.video())
            val imported = originals.map { source -> storage.importMedia(
                FileProvider.getUriForFile(target, "${target.packageName}.testmedia", source).toString()) }
            imported.zip(originals).forEach { (item, source) ->
                assertArrayEquals(source.readBytes(), storage.file(item).readBytes())
                assertNotEquals(source.path, storage.file(item).path)
            }
            assertTrue(imported.last().isVideo)
            originals.forEach { assertTrue(it.delete()) }
            imported.forEach { assertTrue(storage.file(it).exists()) }
            storage.prune(imported.map { it.fileName }.toSet())
            storage.delete(listOf(imported.first()))
            assertFalse(storage.file(imported.first()).exists())
            assertTrue(storage.file(imported.last()).exists())
            storage.prune(emptySet())
            assertFalse(storage.file(imported.last()).exists())
        } finally { fixture.close(); directory.deleteRecursively() }
    }

    @Test fun rejectsDamagedAndOversizedFilesWithoutLeavingCopies() = runBlocking {
        val fixture = MediaFixtures(target)
        val directory = File(target.cacheDir, "private-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) { override fun getFilesDir() = directory }
        val storage = LocalMediaStorage(context)
        try {
            val damaged = File(fixture.directory, "damaged.jpg").apply { writeText("Not an image") }
            val oversized = File(fixture.directory, "oversized.mp4")
            RandomAccessFile(oversized, "rw").use { it.setLength(LocalMediaStorage.MAX_BYTES + 1) }
            listOf(damaged, oversized).forEach { source ->
                try {
                    storage.importMedia(FileProvider.getUriForFile(target, "${target.packageName}.testmedia", source).toString())
                    fail("Invalid media must not import")
                } catch (_: MediaImportException) {}
                assertTrue(source.exists())
            }
            assertTrue(File(directory, "media").listFiles().isNullOrEmpty())
        } finally { fixture.close(); directory.deleteRecursively() }
    }

}
