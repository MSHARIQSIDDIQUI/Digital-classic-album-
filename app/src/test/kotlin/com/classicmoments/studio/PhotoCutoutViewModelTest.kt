package com.classicmoments.studio

import com.classicmoments.albums.*
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PhotoCutoutViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { Dispatchers.resetMain() }
    private val photo = AlbumMedia("original", "Photo.jpg", "image/jpeg", "original.jpg", 10, 0)
    private val copy = photo.copy(id = "cutout", mimeType = "image/png", fileName = "cutout.png")
    private val movie = copy.copy(mimeType = "video/mp4", fileName = "animation.mp4")
    private val original = Album("album", "Family", EventType.FAMILY, 0, media = listOf(photo), coverMediaId = photo.id)
    private inner class Repository : AlbumRepository {
        var data = listOf(original); var fail = false
        override suspend fun load() = data
        override suspend fun save(albums: List<Album>) { if (fail) throw IOException("Full storage"); data = albums }
    }
    private inner class Storage : MediaStorage {
        val deleted = mutableListOf<AlbumMedia>()
        var suspendAnimation = false
        var received: Pair<PhotoCutout, CutoutAnimation>? = null
        override suspend fun animatePhotoCutout(source: AlbumMedia, cutout: PhotoCutout, animation: CutoutAnimation, onProgress: (Int?) -> Unit): AlbumMedia {
            received = cutout to animation; onProgress(42)
            if (suspendAnimation) awaitCancellation()
            return movie
        }
        override suspend fun savePhotoCutout(source: AlbumMedia, cutout: PhotoCutout): AlbumMedia = copy
        override suspend fun importMedia(source: String): AlbumMedia = error("Not used")
        override suspend fun delete(media: List<AlbumMedia>) { deleted += media }
        override suspend fun prune(referencedFiles: Set<String>) { }
    }
    @Test fun successfulCutoutAppendsPngAndPreservesSourceCoverAndSettings() = runTest(dispatcher) {
        val repo = Repository(); val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        assertTrue(model.savePhotoCutout("album", photo.id, PhotoCutout("draft.png")))
        advanceUntilIdle()
        assertEquals(original.copy(media = listOf(photo, copy)), repo.data.single())
        assertEquals(repo.data, model.state.value.albums)
        assertTrue(storage.deleted.isEmpty())
    }
    @Test fun failedAlbumCommitRollsBackOnlyGeneratedCopy() = runTest(dispatcher) {
        val repo = Repository(); val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); repo.fail = true
        assertTrue(model.savePhotoCutout("album", photo.id, PhotoCutout("draft.png")))
        advanceUntilIdle()
        assertEquals(listOf(original), model.state.value.albums)
        assertEquals(listOf(original), repo.data)
        assertEquals(listOf(copy), storage.deleted)
        assertNotNull(model.state.value.error)
    }
    @Test fun animationAppendsVideoAndForwardsCompositionWithoutChangingSourceOrCover() = runTest(dispatcher) {
        val repo = Repository(); val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        val scene = PhotoCutout("draft.png", CutoutBackground.WHITE, "background.jpg", CutoutPlacement(.2f, -.3f, .8f))
        val motion = CutoutAnimation(3, CutoutMotion.SWAY)
        assertTrue(model.saveAnimatedCutout("album", photo.id, scene, motion)); advanceUntilIdle()
        assertEquals(scene to motion, storage.received)
        assertEquals(original.copy(media = listOf(photo, movie)), repo.data.single())
        assertTrue(storage.deleted.isEmpty())
    }
    @Test fun animationCommitFailureRollsBackVideoAndCancelKeepsAlbumUnchanged() = runTest(dispatcher) {
        val repo = Repository(); val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle(); repo.fail = true
        assertTrue(model.saveAnimatedCutout("album", photo.id, PhotoCutout("draft.png"), CutoutAnimation()))
        advanceUntilIdle()
        assertEquals(listOf(movie), storage.deleted); assertEquals(listOf(original), repo.data)
        repo.fail = false; model.reload(); advanceUntilIdle(); storage.suspendAnimation = true
        assertTrue(model.saveAnimatedCutout("album", photo.id, PhotoCutout("draft.png"), CutoutAnimation()))
        runCurrent(); assertEquals(42, model.state.value.trimProgress)
        model.cancelVideoTrim(); advanceUntilIdle()
        assertFalse(model.state.value.busy); assertFalse(model.state.value.trimCanCancel)
        assertEquals(listOf(original), repo.data); assertEquals(listOf(movie), storage.deleted)
    }
}
