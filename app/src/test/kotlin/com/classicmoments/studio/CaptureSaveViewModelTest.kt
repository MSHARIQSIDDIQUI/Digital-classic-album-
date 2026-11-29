package com.classicmoments.studio

import androidx.lifecycle.SavedStateHandle
import com.classicmoments.albums.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureSaveViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var file: File
    @Before fun before() { Dispatchers.setMain(dispatcher); file = File.createTempFile("capture-test-", ".jpg").apply { writeText("fixture") } }
    @After fun after() { Dispatchers.resetMain(); file.delete() }
    private class Repository : AlbumRepository {
        var albums = listOf(Album("album", "Family", EventType.FAMILY, 0))
        var fail = false
        override suspend fun load() = albums
        override suspend fun save(albums: List<Album>) { if (fail) throw IOException("Full"); this.albums = albums }
    }
    private inner class Storage : MediaStorage {
        var imports = 0
        var deletes = 0
        override suspend fun importMedia(source: String): AlbumMedia {
            imports++
            return AlbumMedia("captured", file.name, "image/jpeg", "captured.jpg", 10, 0)
        }
        override suspend fun delete(media: List<AlbumMedia>) { deletes += media.size }
        override suspend fun prune(referencedFiles: Set<String>) {}
    }
    @Test fun successfulCaptureAttachesToAlbumAndRemovesStagingFile() = runTest(dispatcher) {
        val repo = Repository()
        val model = CaptureSaveViewModel("album", repo, Storage(), { "source" }, ioDispatcher = dispatcher)
        model.save(file)
        advanceUntilIdle()
        assertTrue(model.state.value.saved)
        assertEquals(1, repo.albums.single().media.size)
        assertFalse(file.exists())
    }
    @Test fun failedSaveKeepsCaptureAndRetryDoesNotDuplicateIt() = runTest(dispatcher) {
        val repo = Repository().apply { fail = true }
        val storage = Storage()
        val model = CaptureSaveViewModel("album", repo, storage, { "source" }, ioDispatcher = dispatcher)
        model.save(file)
        advanceUntilIdle()
        assertTrue(file.exists())
        assertNotNull(model.state.value.error)
        assertEquals(1, storage.deletes)
        assertTrue(repo.albums.single().media.isEmpty())
        repo.fail = false
        model.save(file)
        advanceUntilIdle()
        assertEquals(1, repo.albums.single().media.size)
        assertTrue(model.state.value.saved)
    }
    @Test fun restoredAlreadySavedCaptureDoesNotImportAgain() = runTest(dispatcher) {
        val repo = Repository()
        val storage = Storage()
        repo.albums = listOf(repo.albums.single().copy(media = listOf(storage.importMedia("source"))))
        val model = CaptureSaveViewModel("album", repo, storage, { "source" }, SavedStateHandle(mapOf("pendingCapture" to file.path)), ioDispatcher = dispatcher)
        assertNotNull(model.state.value.pending)
        model.save(file)
        advanceUntilIdle()
        assertEquals(1, storage.imports)
        assertTrue(model.state.value.saved)
    }
    @Test fun deletedAlbumLeavesCaptureAvailableUntilDiscard() = runTest(dispatcher) {
        val repo = Repository().apply { albums = emptyList() }
        val storage = Storage()
        val model = CaptureSaveViewModel("album", repo, storage, { "source" }, ioDispatcher = dispatcher)
        model.save(file)
        advanceUntilIdle()
        assertTrue(file.exists())
        assertEquals(0, storage.imports)
        model.discard()
        advanceUntilIdle()
        assertFalse(file.exists())
        assertTrue(model.state.value.discarded)
    }
    @Test fun coldStartFindsUnfinishedCaptureWithoutSavedState() = runTest(dispatcher) {
        val directory = File(file.path + ".dir").apply { mkdirs() }
        val pending = File(directory, "Photo.jpg").apply { writeText("pending") }
        try {
            val model = CaptureSaveViewModel("album", Repository(), Storage(), { "source" },
                ioDispatcher = dispatcher, stagingDirectory = directory)
            assertEquals(pending, model.state.value.pending)
            model.discard()
            advanceUntilIdle()
            assertFalse(pending.exists())
        } finally { directory.deleteRecursively() }
    }
}
