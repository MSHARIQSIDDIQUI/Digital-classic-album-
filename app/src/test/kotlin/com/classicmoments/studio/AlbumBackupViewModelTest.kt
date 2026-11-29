package com.classicmoments.studio

import com.classicmoments.albums.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AlbumBackupViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }
    private val original = Album("old", "Original", EventType.FAMILY, 1,
        media = listOf(AlbumMedia("old-media", "Original.jpg", "image/jpeg", "old.jpg", 10, 1)), coverMediaId = "old-media")
    private val restored = original.copy(id = "restored", title = "Restored", media = listOf(original.media[0].copy(id = "new-media", fileName = "new.jpg")), coverMediaId = "new-media")
    private class Repo(var albums: List<Album>) : AlbumRepository {
        var failSave = false; var failLoad = false; var writes = 0
        override suspend fun load(): List<Album> { if (failLoad) throw IOException("Unavailable"); return albums }
        override suspend fun save(albums: List<Album>) { if (failSave) throw IOException("Disk full"); writes++; this.albums = albums }
    }
    private class Store(var result: Album) : AlbumBackupStore {
        val discarded = mutableListOf<Album>(); var exported: Album? = null; var hold = false; var afterPrepared: (() -> Unit)? = null
        override suspend fun write(album: Album, destination: String, progress: (BackupProgress) -> Unit) {
            exported = album; if (hold) awaitCancellation()
        }
        override suspend fun restore(source: String, progress: (BackupProgress) -> Unit): Album {
            if (hold) awaitCancellation(); afterPrepared?.invoke(); return result
        }
        override suspend fun discard(album: Album) { discarded += album }
    }
    @Test fun restoreAddsNewAlbumAndPreservesExistingSnapshot() = runTest(dispatcher) {
        val repo = Repo(listOf(original)); val store = Store(restored); val model = AlbumViewModel(repo, backupStore = store); advanceUntilIdle()
        assertTrue(model.restoreBackup("content://backup")); assertTrue(model.state.value.busy)
        advanceUntilIdle()
        assertEquals(listOf(restored, original), repo.albums); assertEquals(repo.albums, model.state.value.albums)
        assertEquals(restored.id, model.state.value.backup.restoredAlbumId); assertTrue(store.discarded.isEmpty())
    }
    @Test fun databaseFailureRollsBackPreparedFilesWithoutPublishingAlbum() = runTest(dispatcher) {
        val repo = Repo(listOf(original)).apply { failSave = true }; val store = Store(restored)
        val model = AlbumViewModel(repo, backupStore = store); advanceUntilIdle(); model.restoreBackup("content://backup"); advanceUntilIdle()
        assertEquals(listOf(original), repo.albums); assertEquals(repo.albums, model.state.value.albums)
        assertEquals(restored.media, store.discarded.single().media); assertFalse(model.state.value.busy)
        assertTrue(model.state.value.backup.message!!.contains("Disk full"))
    }
    @Test fun cancelAfterFilesPreparedRollsBackAndLeavesDatabaseUntouched() = runTest(dispatcher) {
        val repo = Repo(listOf(original)); val store = Store(restored); val model = AlbumViewModel(repo, backupStore = store); advanceUntilIdle()
        store.afterPrepared = { model.cancelBackup() }; model.restoreBackup("content://backup"); advanceUntilIdle()
        assertEquals(0, repo.writes); assertEquals(listOf(original), model.state.value.albums)
        assertEquals(restored.media, store.discarded.single().media); assertFalse(model.state.value.busy)
    }
    @Test fun exportDoesNotMutateDatabaseAndRejectsConcurrentOperations() = runTest(dispatcher) {
        val repo = Repo(listOf(original)); val store = Store(restored).apply { hold = true }
        val model = AlbumViewModel(repo, backupStore = store); advanceUntilIdle()
        assertTrue(model.writeBackup(original.id, "content://destination")); runCurrent()
        assertFalse(model.restoreBackup("content://backup")); assertFalse(model.writeBackup(original.id, "content://other"))
        model.cancelBackup(); advanceUntilIdle()
        assertEquals(original, store.exported); assertEquals(0, repo.writes); assertTrue(store.discarded.isEmpty()); assertFalse(model.state.value.busy)
        store.hold = false; assertTrue(model.writeBackup(original.id, "content://destination")); advanceUntilIdle()
        assertEquals(0, repo.writes); assertFalse(model.state.value.busy)
    }
    @Test fun collisionRejectionNeverDiscardsRetainedMedia() = runTest(dispatcher) {
        val repo = Repo(listOf(original)); val store = Store(restored.copy(media = original.media, coverMediaId = original.coverMediaId))
        val model = AlbumViewModel(repo, backupStore = store); advanceUntilIdle(); model.restoreBackup("content://backup"); advanceUntilIdle()
        assertEquals(0, repo.writes); assertTrue(store.discarded.single().media.isEmpty()); assertEquals(listOf(original), model.state.value.albums)
    }
    @Test fun failedLoadAndUnknownAlbumCannotStartBackup() = runTest(dispatcher) {
        val repo = Repo(listOf(original)).apply { failLoad = true }; val store = Store(restored)
        val model = AlbumViewModel(repo, backupStore = store); advanceUntilIdle()
        assertFalse(model.restoreBackup("content://backup")); assertFalse(model.writeBackup(original.id, "content://out"))
        repo.failLoad = false; model.reload(); advanceUntilIdle()
        assertFalse(model.writeBackup("missing", "content://out")); assertEquals(0, repo.writes)
    }
}
