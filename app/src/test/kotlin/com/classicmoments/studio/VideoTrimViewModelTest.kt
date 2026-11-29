package com.classicmoments.studio

import com.classicmoments.albums.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class VideoTrimViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val source = AlbumMedia("video", "Video.mp4", "video/mp4", "video.mp4", 100, 0)
    private val trimmed = source.copy(id = "trimmed", fileName = "trimmed.mp4")
    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { Dispatchers.resetMain() }
    private inner class Repository : AlbumRepository {
        var data = listOf(Album("album", "Event", EventType.MOTHERS_DAY, 0, media = listOf(source), coverMediaId = source.id,
            theme = AlbumTheme.MIDNIGHT, music = AlbumMusic("existing.audio", "Existing album music")))
        var fail = false
        var onSave: (() -> Unit)? = null
        var memoryFailure = false
        override suspend fun load() = data
        override suspend fun save(albums: List<Album>) { onSave?.invoke(); if (memoryFailure) throw OutOfMemoryError("Simulated commit allocation"); if (fail) throw java.io.IOException(); data = albums }
    }
    private inner class Storage : MediaStorage {
        var wait = false
        var memoryFailure = false
        var afterPrepared: (() -> Unit)? = null
        val deleted = mutableListOf<AlbumMedia>()
        override suspend fun trimVideo(source: AlbumMedia, trim: VideoTrim, onProgress: (Int?) -> Unit): AlbumMedia {
            onProgress(70)
            if (wait) awaitCancellation()
            if (memoryFailure) throw OutOfMemoryError("Simulated encoder allocation")
            afterPrepared?.invoke()
            return trimmed
        }
        var studio: VideoStudioEdit? = null
        override suspend fun editVideo(source: AlbumMedia, edit: VideoStudioEdit, onProgress: (Int?) -> Unit): AlbumMedia {
            studio = edit; return trimVideo(source, VideoTrim(0, 500), onProgress)
        }
        override suspend fun replaceVideoAudio(source: AlbumMedia, edit: VideoAudioEdit, onProgress: (Int?) -> Unit): AlbumMedia =
            trimVideo(source, VideoTrim(0, 500), onProgress)
        override suspend fun importMedia(source: String): AlbumMedia = error("unused")
        override suspend fun delete(media: List<AlbumMedia>) { deleted += media }
        override suspend fun prune(referencedFiles: Set<String>) {}
    }
    @Test fun successfulTrimAppendsOnceAndRetainsAlbumSettingsAndSource() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data.single(); val model = AlbumViewModel(repo, Storage())
        advanceUntilIdle()
        assertTrue(model.saveTrimmedVideo("album", source.id, VideoTrim(500, 1500)))
        assertFalse(model.saveTrimmedVideo("album", source.id, VideoTrim(500, 1500)))
        advanceUntilIdle()
        assertEquals(old, repo.data.single().copy(media = old.media))
        assertEquals(listOf(source, trimmed), repo.data.single().media)
        assertFalse(model.state.value.busy)
    }
    @Test fun failedMetadataSaveRollsBackOnlyTheGeneratedVideo() = runTest(dispatcher) {
        val repo = Repository(); val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); val old = repo.data; repo.fail = true
        model.saveTrimmedVideo("album", source.id, VideoTrim(500, 1500)); advanceUntilIdle()
        assertEquals(old, repo.data)
        assertEquals(listOf(trimmed), storage.deleted)
        assertNotNull(model.state.value.error)
    }
    @Test fun cancellationReleasesBusyStateWithoutSavingAndAllowsRetry() = runTest(dispatcher) {
        val repo = Repository(); val storage = Storage().apply { wait = true }; val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        model.saveTrimmedVideo("album", source.id, VideoTrim(500, 1500)); runCurrent()
        assertEquals(70, model.state.value.trimProgress)
        model.cancelVideoTrim(); advanceUntilIdle()
        assertFalse(model.state.value.busy); assertNull(model.state.value.error)
        assertEquals(listOf(source), repo.data.single().media)
        storage.wait = false
        assertTrue(model.saveTrimmedVideo("album", source.id, VideoTrim(500, 1500)))
        advanceUntilIdle(); assertEquals(2, repo.data.single().media.size)
    }
    @Test fun audioReplacementPreservesSourceCoverAndIndependentAlbumSoundtrack() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data.single(); val model = AlbumViewModel(repo, Storage())
        advanceUntilIdle()
        assertTrue(model.saveVideoAudio("album", source.id, VideoAudioEdit("chosen.audio", 40, false)))
        assertFalse(model.saveTrimmedVideo("album", source.id, VideoTrim(0, 500)))
        advanceUntilIdle()
        assertEquals(old, repo.data.single().copy(media = old.media))
        assertEquals(listOf(source, trimmed), repo.data.single().media)
    }
    @Test fun failedAudioReplacementCommitDeletesGeneratedCopyOnly() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data; val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); repo.fail = true
        model.saveVideoAudio("album", source.id, VideoAudioEdit("chosen.audio")); advanceUntilIdle()
        assertEquals(old, repo.data); assertEquals(listOf(trimmed), storage.deleted)
        assertNotNull(model.state.value.error)
    }
    @Test fun audioReplacementCanBeCanceledWithoutChangingAlbum() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data; val storage = Storage().apply { wait = true }; val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        model.saveVideoAudio("album", source.id, VideoAudioEdit("chosen.audio")); runCurrent()
        model.cancelVideoTrim(); advanceUntilIdle()
        assertEquals(old, repo.data); assertFalse(model.state.value.busy); assertNull(model.state.value.error)
    }
    @Test fun combinedEditUsesOneAppendAndPreservesSourceAndAlbumSettings() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data.single(); val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        val edit = VideoStudioEdit(VideoAudioEdit("selected.audio", fadeInMs = 500), listOf(VideoCaption("Hello", 0, 1000)))
        assertTrue(model.saveEditedVideo("album", source.id, edit)); assertFalse(model.saveEditedVideo("album", source.id, edit)); advanceUntilIdle()
        assertEquals(edit, storage.studio); assertEquals(listOf(source, trimmed), repo.data.single().media)
        assertEquals(old, repo.data.single().copy(media = old.media)); assertTrue(storage.deleted.isEmpty())
    }
    @Test fun combinedEditCommitFailureRollsBackAndEmptyEditIsRejected() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data; val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); assertFalse(model.saveEditedVideo("album", source.id, VideoStudioEdit()))
        repo.fail = true; model.saveEditedVideo("album", source.id, VideoStudioEdit(captions = listOf(VideoCaption("Hello", 0, 1000)))); advanceUntilIdle()
        assertEquals(old, repo.data); assertEquals(listOf(trimmed), storage.deleted)
    }
    @Test fun combinedExportCancellationLeavesOriginalAlbumAndCanRetry() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data; val storage = Storage().apply { wait = true }; val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); val edit = VideoStudioEdit(captions = listOf(VideoCaption("Hello", 0, 1000)))
        model.saveEditedVideo("album", source.id, edit); runCurrent(); model.cancelVideoTrim(); advanceUntilIdle()
        assertEquals(old, repo.data); assertFalse(model.state.value.busy); storage.wait = false
        assertTrue(model.saveEditedVideo("album", source.id, edit)); advanceUntilIdle(); assertEquals(2, repo.data.single().media.size)
    }

    @Test fun encoderMemoryFailureReleasesBusyStateAndCanRecoverAfterReload() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data; val storage = Storage().apply { memoryFailure = true }; val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); val edit = VideoStudioEdit(captions = listOf(VideoCaption("Hello", 0, 1000)))
        model.saveEditedVideo("album", source.id, edit); advanceUntilIdle()
        assertFalse(model.state.value.busy); assertEquals(old, repo.data); assertTrue(model.state.value.error!!.contains("memory"))
        storage.memoryFailure = false; model.reload(); advanceUntilIdle()
        assertTrue(model.saveEditedVideo("album", source.id, edit)); advanceUntilIdle(); assertEquals(2, repo.data.single().media.size)
    }
    @Test fun allocationFailureDuringCommitRollsBackNewFileAndKeepsSource() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data; val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); repo.memoryFailure = true
        model.saveEditedVideo("album", source.id, VideoStudioEdit(captions = listOf(VideoCaption("Hello", 0, 1000)))); advanceUntilIdle()
        assertEquals(old, repo.data); assertEquals(listOf(trimmed), storage.deleted); assertFalse(model.state.value.busy)
    }
    @Test fun cancelAfterPreparedOutputDeletesOnlyTheNewFile() = runTest(dispatcher) {
        val repo = Repository(); val old = repo.data; val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); storage.afterPrepared = { model.cancelVideoTrim() }
        model.saveEditedVideo("album", source.id, VideoStudioEdit(captions = listOf(VideoCaption("Hello", 0, 1000)))); advanceUntilIdle()
        assertEquals(old, repo.data); assertEquals(listOf(trimmed), storage.deleted); assertFalse(model.state.value.busy)
    }
    @Test fun cancelDuringNonCancellableCommitDoesNotLoseCompletedOutput() = runTest(dispatcher) {
        val repo = Repository(); val storage = Storage(); val model = AlbumViewModel(repo, storage); advanceUntilIdle()
        repo.onSave = { assertFalse(model.state.value.trimCanCancel); model.cancelVideoTrim() }
        model.saveEditedVideo("album", source.id, VideoStudioEdit(captions = listOf(VideoCaption("Hello", 0, 1000)))); advanceUntilIdle()
        assertEquals(listOf(source, trimmed), repo.data.single().media); assertTrue(storage.deleted.isEmpty()); assertFalse(model.state.value.busy)
    }

}
