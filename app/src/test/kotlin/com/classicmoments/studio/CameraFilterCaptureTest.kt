package com.classicmoments.studio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class CameraFilterCaptureTest {
    @get:Rule val temp = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    private lateinit var raw: File
    private val old = AlbumMedia("old", "Existing.jpg", "image/jpeg", "existing.jpg", 12, 1)
    @Before fun before() { Dispatchers.setMain(dispatcher); raw = File(temp.root, "Photo-MONO-test.jpg").apply { writeText("original") } }
    @After fun after() { Dispatchers.resetMain() }
    private fun filtered() = File(raw.parentFile, CameraLook.filteredName(raw.name))
    private suspend fun prepare(file: File, look: CameraLook): File = filtered().apply { assertEquals(CameraLook.MONO, look); writeText("filtered") }
    private inner class Repo : AlbumRepository {
        var albums = listOf(Album("album", "Family", EventType.FAMILY, 1, media = listOf(old), coverMediaId = old.id, theme = AlbumTheme.GARDEN))
        var fail = false
        override suspend fun load() = albums
        override suspend fun save(albums: List<Album>) { if (fail) throw IOException("full"); this.albums = albums }
    }
    private class Store : MediaStorage {
        var imports = 0; var failAt = 0; var afterImport: (() -> Unit)? = null
        val deleted = mutableListOf<AlbumMedia>()
        override suspend fun importMedia(source: String): AlbumMedia {
            imports++; if (imports == failAt) throw IOException("copy failed")
            return AlbumMedia("new-$imports", File(source).name, "image/jpeg", "new-$imports.jpg", 10, 1).also { afterImport?.invoke() }
        }
        override suspend fun delete(media: List<AlbumMedia>) { deleted += media }
        override suspend fun prune(referencedFiles: Set<String>) {}
    }
    @Test fun filteredCaptureCommitsOriginalAndCopyTogetherWithExistingCoverAndSettings() = runTest(dispatcher) {
        val repo = Repo(); val before = repo.albums.single(); val store = Store()
        val model = CaptureSaveViewModel("album", repo, store, { it.path }, ioDispatcher = dispatcher, photoProcessor = ::prepare)
        model.save(raw); advanceUntilIdle()
        assertTrue(model.state.value.saved); assertEquals(3, repo.albums.single().media.size)
        assertEquals(before, repo.albums.single().copy(media = before.media))
        assertTrue(repo.albums.single().media[1].displayName.startsWith("Original "))
        assertEquals(filtered().name, repo.albums.single().media[2].displayName)
        assertFalse(raw.exists()); assertFalse(filtered().exists()); assertTrue(store.deleted.isEmpty())
    }
    @Test fun secondImportFailureRollsBackFirstAndKeepsBothStagedFilesForRetry() = runTest(dispatcher) {
        val repo = Repo(); val before = repo.albums; val store = Store().apply { failAt = 2 }
        val model = CaptureSaveViewModel("album", repo, store, { it.path }, ioDispatcher = dispatcher, photoProcessor = ::prepare)
        model.save(raw); advanceUntilIdle()
        assertEquals(before, repo.albums); assertEquals(1, store.deleted.size); assertTrue(raw.exists() && filtered().exists())
        store.failAt = 0; model.save(raw); advanceUntilIdle(); assertEquals(3, repo.albums.single().media.size); assertTrue(model.state.value.saved)
    }
    @Test fun failedCommitDeletesOnlyNewImportsAndRetryDoesNotDuplicatePair() = runTest(dispatcher) {
        val repo = Repo().apply { fail = true }; val before = repo.albums; val store = Store()
        val model = CaptureSaveViewModel("album", repo, store, { it.path }, ioDispatcher = dispatcher, photoProcessor = ::prepare)
        model.save(raw); advanceUntilIdle(); assertEquals(before, repo.albums); assertEquals(2, store.deleted.size)
        assertTrue(raw.exists() && filtered().exists()); repo.fail = false
        model.save(raw); advanceUntilIdle(); model.save(raw); advanceUntilIdle(); assertEquals(3, repo.albums.single().media.size)
    }
    @Test fun restoredAlreadyCommittedPairCleansStagingWithoutImportingAgain() = runTest(dispatcher) {
        prepare(raw, CameraLook.MONO); val store = Store(); val repo = Repo()
        repo.albums = listOf(repo.albums.single().copy(media = listOf(old,
            old.copy(id = "raw", fileName = "raw.jpg", displayName = "Original ${raw.name}"),
            old.copy(id = "filtered", fileName = "filtered.jpg", displayName = filtered().name))))
        val model = CaptureSaveViewModel("album", repo, store, { it.path }, SavedStateHandle(mapOf("pendingCapture" to raw.path)), dispatcher,
            photoProcessor = { _, _ -> error("Committed pair must not rerender") })
        model.save(raw); advanceUntilIdle(); assertTrue(model.state.value.saved); assertEquals(0, store.imports); assertFalse(raw.exists() || filtered().exists())
    }
    @Test fun coldRecoveryChoosesRawNotDerivativeAndDiscardRemovesThePair() = runTest(dispatcher) {
        prepare(raw, CameraLook.MONO); filtered().setLastModified(0)
        File(temp.root, "Filter-work-old.jpg").writeText("partial")
        val model = CaptureSaveViewModel("album", Repo(), Store(), { it.path }, ioDispatcher = dispatcher, stagingDirectory = temp.root, photoProcessor = ::prepare)
        assertEquals(raw, model.state.value.pending); model.discard(); advanceUntilIdle()
        assertFalse(raw.exists() || filtered().exists()); assertTrue(model.state.value.discarded)
    }
    @Test fun memoryFailureKeepsOriginalAndCanRetry() = runTest(dispatcher) {
        var fail = true; val repo = Repo(); val store = Store()
        val model = CaptureSaveViewModel("album", repo, store, { it.path }, ioDispatcher = dispatcher,
            photoProcessor = { file, look -> if (fail) throw OutOfMemoryError(); prepare(file, look) })
        model.save(raw); advanceUntilIdle(); assertFalse(model.state.value.saving); assertTrue(raw.exists()); assertNotNull(model.state.value.error)
        assertEquals(1, repo.albums.single().media.size); fail = false; model.save(raw); advanceUntilIdle(); assertTrue(model.state.value.saved)
    }
    @Test fun canceledImportDoesNotAttachHalfPairOrLoseRawCapture() = runTest(dispatcher) {
        val repo = Repo(); val store = Store(); val handle = SavedStateHandle()
        val model = CaptureSaveViewModel("album", repo, store, { it.path }, handle, dispatcher, photoProcessor = ::prepare)
        store.afterImport = { if (store.imports == 2) model.viewModelScope.cancel() }
        model.save(raw); advanceUntilIdle(); assertEquals(1, repo.albums.single().media.size); assertEquals(2, store.deleted.size)
        assertTrue(raw.exists() && filtered().exists()); assertFalse(model.state.value.saving)
    }
}
