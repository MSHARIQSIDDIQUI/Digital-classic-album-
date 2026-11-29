package com.classicmoments.studio

import com.classicmoments.albums.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class MediaViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val photo = AlbumMedia("photo", "photo.jpg", "image/jpeg", "photo.jpg", 10, 0)
    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { Dispatchers.resetMain() }

    @Test fun beautyOnlyCopyCommitsTheExactDraftAndKeepsSourceAndCover() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media=listOf(photo),coverMediaId=photo.id)) }
        val old = repo.data.single(); val storage = Storage(); val model = AlbumViewModel(repo,storage)
        advanceUntilIdle()
        val edits = PhotoEdits(beauty=BeautyEdits(listOf(BeautyStroke(BeautyTool.UNDER_EYE,listOf(BeautyPoint.at(.5f,.5f))))))
        assertTrue(model.saveEditedPhoto("album",photo.id,edits)); advanceUntilIdle()
        assertEquals(edits,storage.lastEdits); assertEquals(old,repo.data.single().copy(media=old.media))
        assertEquals(listOf(photo.id,"edited"),repo.data.single().media.map { it.id }); assertTrue(storage.deleted.isEmpty())
    }

    @Test fun editedCopyAppendsWithoutChangingSourceCoverOrSettings() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo), coverMediaId = photo.id,
            theme = AlbumTheme.MIDNIGHT, music = AlbumMusic("song.audio", "Song"))) }
        val old = repo.data.single()
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        assertFalse(model.saveEditedPhoto("album", photo.id, PhotoEdits()))
        assertTrue(model.saveEditedPhoto("album", photo.id, PhotoEdits(crop = PhotoCrop.SQUARE)))
        assertFalse(model.saveEditedPhoto("album", photo.id, PhotoEdits(quarterTurns = 1)))
        advanceUntilIdle()
        val saved = repo.data.single()
        assertEquals(old, saved.copy(media = old.media))
        assertEquals(listOf("photo", "edited"), saved.media.map { it.id })
        assertTrue(storage.deleted.isEmpty())
    }

    @Test fun failedEditedCopyCommitDeletesOnlyGeneratedCopy() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo))); failSave = true }
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        assertTrue(model.saveEditedPhoto("album", photo.id, PhotoEdits(brightness = 0.2f)))
        advanceUntilIdle()
        assertEquals(listOf(photo), repo.data.single().media)
        assertEquals(listOf("edited"), storage.deleted.map { it.id })
        assertNotNull(model.state.value.error)
    }

    @Test fun photoDurationSavesWithoutChangingContentAndIgnoresNoOp() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo),
            messages = AlbumMessages("Hello", "Thanks"))) }
        val old = repo.data.single()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        model.setPhotoDuration("album", PhotoDuration.EIGHT)
        advanceUntilIdle()
        assertEquals(old.copy(photoDuration = PhotoDuration.EIGHT), repo.data.single())
        model.setPhotoDuration("album", PhotoDuration.EIGHT)
        model.setPhotoDuration("missing", PhotoDuration.THREE)
        advanceUntilIdle()
        assertEquals(1, repo.saveCalls)
    }

    @Test fun failedDurationSaveKeepsOldValue() = runTest(dispatcher) {
        val repo = Repository()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        repo.failSave = true
        model.setPhotoDuration("album", PhotoDuration.THREE)
        advanceUntilIdle()
        assertEquals(PhotoDuration.FIVE, model.state.value.albums.single().photoDuration)
        assertEquals(PhotoDuration.FIVE, repo.data.single().photoDuration)
        assertNotNull(model.state.value.error)
    }

    @Test fun applyingPresetWritesBothSettingsOnceAndIgnoresNoOp() = runTest(dispatcher) {
        val repo = Repository()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        model.applyPreset("album", PresentationPreset.MIDNIGHT_CINEMA)
        advanceUntilIdle()
        assertEquals(AlbumTheme.MIDNIGHT, repo.data.single().theme)
        assertEquals(AlbumTransition.SLIDE, repo.data.single().transition)
        model.applyPreset("album", PresentationPreset.MIDNIGHT_CINEMA)
        model.applyPreset("missing", PresentationPreset.CLASSIC_ELEGANCE)
        advanceUntilIdle()
        assertEquals(1, repo.saveCalls)
    }

    @Test fun failedPresetSaveRetainsBothSettingsAndCanRetry() = runTest(dispatcher) {
        val repo = Repository()
        val old = repo.data.single()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        repo.failSave = true
        model.applyPreset("album", PresentationPreset.MIDNIGHT_CINEMA)
        advanceUntilIdle()
        assertEquals(old, model.state.value.albums.single())
        assertEquals(old, repo.data.single())
        repo.failSave = false
        model.reload()
        advanceUntilIdle()
        model.applyPreset("album", PresentationPreset.MIDNIGHT_CINEMA)
        advanceUntilIdle()
        assertEquals(PresentationPreset.MIDNIGHT_CINEMA.applyTo(old), repo.data.single())
    }

    @Test fun transitionChangesPreserveOtherSettingsAndIgnoreNoOps() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo), coverMediaId = photo.id,
            theme = AlbumTheme.MIDNIGHT, messages = AlbumMessages("Welcome", "Thanks"), music = AlbumMusic("song.audio", "Song", 65))) }
        val old = repo.data.single()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        model.setTransition("album", AlbumTransition.SLIDE)
        advanceUntilIdle()
        assertEquals(old.copy(transition = AlbumTransition.SLIDE), repo.data.single())
        model.setTransition("album", AlbumTransition.SLIDE)
        model.setTransition("missing", AlbumTransition.FADE)
        advanceUntilIdle()
        assertEquals(1, repo.saveCalls)
    }

    @Test fun failedTransitionSaveCanBeRetriedWithoutLosingOldChoice() = runTest(dispatcher) {
        val repo = Repository()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        repo.failSave = true
        model.setTransition("album", AlbumTransition.SLIDE)
        advanceUntilIdle()
        assertEquals(AlbumTransition.FADE, model.state.value.albums.single().transition)
        assertNotNull(model.state.value.error)
        repo.failSave = false
        model.reload()
        advanceUntilIdle()
        model.setTransition("album", AlbumTransition.SLIDE)
        advanceUntilIdle()
        assertEquals(AlbumTransition.SLIDE, repo.data.single().transition)
    }

    @Test fun messagesTrimResetAndPreserveOtherAlbumSettings() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo), coverMediaId = photo.id,
            music = AlbumMusic("song.audio", "Song", 65), theme = AlbumTheme.MIDNIGHT)) }
        val original = repo.data.single()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        model.setMessages("album", "  Welcome\nFamily  ", "  Thank you  ")
        advanceUntilIdle()
        assertEquals(original.copy(messages = AlbumMessages("Welcome\nFamily", "Thank you")), repo.data.single())
        model.setMessages("album", "x".repeat(301), null)
        model.setMessages("missing", "Other", null)
        advanceUntilIdle()
        assertEquals(1, repo.saveCalls)
        model.setMessages("album", "   ", null)
        advanceUntilIdle()
        assertEquals(original, repo.data.single())
    }

    @Test fun failedMessageSaveKeepsPreviousTextAndCanRetry() = runTest(dispatcher) {
        val repo = Repository()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        repo.failSave = true
        model.setMessages("album", "Welcome", "Thank you")
        advanceUntilIdle()
        assertEquals(AlbumMessages(), model.state.value.albums.single().messages)
        assertNotNull(model.state.value.error)
        repo.failSave = false
        model.reload()
        advanceUntilIdle()
        model.setMessages("album", "Welcome", "Thank you")
        advanceUntilIdle()
        assertEquals(AlbumMessages("Welcome", "Thank you"), repo.data.single().messages)
    }

    @Test fun musicReplacementAndRemovalPreserveAlbumAndCleanPrivateCopies() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo), coverMediaId = photo.id)) }
        val music = MusicStorage()
        val model = AlbumViewModel(repo, Storage(), music)
        advanceUntilIdle()
        model.importMusic("album", "first")
        advanceUntilIdle()
        assertEquals("first.audio", repo.data.single().music?.fileName)
        model.setMusicVolume("album", 65)
        advanceUntilIdle()
        model.importMusic("album", "second")
        advanceUntilIdle()
        assertEquals(65, repo.data.single().music?.volumePercent)
        assertEquals(listOf("first.audio"), music.deleted.map { it.fileName })
        assertEquals(listOf(photo), repo.data.single().media)
        assertEquals(photo.id, repo.data.single().coverMediaId)
        model.removeMusic("album")
        advanceUntilIdle()
        assertNull(repo.data.single().music)
        assertEquals(listOf("first.audio", "second.audio"), music.deleted.map { it.fileName })
    }

    @Test fun failedMusicSaveRollsBackNewCopyAndKeepsPreviousTrack() = runTest(dispatcher) {
        val old = AlbumMusic("old.audio", "Old song")
        val repo = Repository().apply { data = listOf(data.single().copy(music = old)); failSave = true }
        val music = MusicStorage()
        val model = AlbumViewModel(repo, musicStorage = music)
        advanceUntilIdle()
        model.importMusic("album", "new")
        advanceUntilIdle()
        assertEquals(old, repo.data.single().music)
        assertEquals(old, model.state.value.albums.single().music)
        assertEquals(listOf("new.audio"), music.deleted.map { it.fileName })
        assertFalse(model.state.value.busy)
    }

    private class MusicStorage : AlbumMusicStorage {
        val deleted = mutableListOf<AlbumMusic>()
        override suspend fun importMusic(source: String) = AlbumMusic("$source.audio", source)
        override suspend fun delete(tracks: List<AlbumMusic>) { deleted += tracks }
        override suspend fun prune(retained: Set<String>) {}
    }

    @Test fun invalidAndUnchangedVolumesDoNotWrite() = runTest(dispatcher) {
        val track = AlbumMusic("song.audio", "Song")
        val repo = Repository().apply { data = listOf(data.single().copy(music = track)) }
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        listOf(-1, 101, 35).forEach { model.setMusicVolume("album", it); advanceUntilIdle() }
        model.setMusicVolume("missing", 65)
        advanceUntilIdle()
        assertEquals(0, repo.saveCalls)
        assertEquals(track, repo.data.single().music)
    }

    @Test fun failedVolumeSaveRetainsOldSettingAndTrack() = runTest(dispatcher) {
        val track = AlbumMusic("song.audio", "Song")
        val repo = Repository().apply { data = listOf(data.single().copy(music = track)); failSave = true }
        val music = MusicStorage()
        val model = AlbumViewModel(repo, musicStorage = music)
        advanceUntilIdle()
        model.setMusicVolume("album", 65)
        advanceUntilIdle()
        assertEquals(track, repo.data.single().music)
        assertEquals(track, model.state.value.albums.single().music)
        assertNotNull(model.state.value.error)
        assertTrue(music.deleted.isEmpty())
    }

    @Test fun themeChangePreservesMediaCoverAndOtherAlbums() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo), coverMediaId = photo.id),
            Album("other", "Other", EventType.FAMILY, 0)) }
        val original = repo.data
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        model.setTheme("album", AlbumTheme.MIDNIGHT)
        advanceUntilIdle()
        assertEquals(listOf(original.first().copy(theme = AlbumTheme.MIDNIGHT), original.last()), repo.data)
        assertTrue(storage.deleted.isEmpty())
        model.setTheme("album", AlbumTheme.MIDNIGHT)
        model.setTheme("missing", AlbumTheme.GARDEN)
        advanceUntilIdle()
        assertEquals(1, repo.saveCalls)
    }

    @Test fun failedThemeSaveKeepsOldThemeAndCanRetry() = runTest(dispatcher) {
        val repo = Repository()
        val model = AlbumViewModel(repo)
        advanceUntilIdle()
        repo.failSave = true
        model.setTheme("album", AlbumTheme.GARDEN)
        advanceUntilIdle()
        assertEquals(AlbumTheme.CLASSIC, model.state.value.albums.single().theme)
        assertNotNull(model.state.value.error)
        repo.failSave = false
        model.reload()
        advanceUntilIdle()
        model.setTheme("album", AlbumTheme.GARDEN)
        advanceUntilIdle()
        assertEquals(AlbumTheme.GARDEN, repo.data.single().theme)
    }

    @Test fun reorderingMixedMediaPreservesCoverMetadataAndFiles() = runTest(dispatcher) {
        val video = photo.copy(id = "video", displayName = "video.mp4", mimeType = "video/mp4", fileName = "video.mp4")
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo, video), coverMediaId = photo.id)) }
        val original = repo.data.single()
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        model.reorderMedia("album", listOf("video", "photo"))
        advanceUntilIdle()
        assertEquals(original.copy(media = listOf(video, photo)), repo.data.single())
        assertTrue(storage.deleted.isEmpty())
        assertEquals("Album order saved.", model.state.value.notice)
    }

    @Test fun invalidOrdersNeverWriteOrDropMedia() = runTest(dispatcher) {
        val video = photo.copy(id = "video", fileName = "video.mp4", mimeType = "video/mp4")
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo, video))) }
        val original = repo.data
        val model = AlbumViewModel(repo, Storage())
        advanceUntilIdle()
        listOf(listOf("photo"), listOf("photo", "photo"), listOf("photo", "foreign"), listOf("photo", "video", "extra")).forEach {
            model.reorderMedia("album", it)
            advanceUntilIdle()
        }
        model.reorderMedia("missing-album", listOf("video", "photo"))
        advanceUntilIdle()
        assertEquals(original, repo.data)
        assertEquals(0, repo.saveCalls)
    }

    @Test fun unchangedOrderDoesNotWrite() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo))) }
        val model = AlbumViewModel(repo, Storage())
        advanceUntilIdle()
        model.reorderMedia("album", listOf(photo.id))
        advanceUntilIdle()
        assertEquals(0, repo.saveCalls)
        assertFalse(model.state.value.busy)
    }

    @Test fun failedOrderSavePreservesSequenceAndCanBeRetried() = runTest(dispatcher) {
        val video = photo.copy(id = "video", fileName = "video.mp4", mimeType = "video/mp4")
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo, video))) }
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        repo.failSave = true
        model.reorderMedia("album", listOf("video", "photo"))
        advanceUntilIdle()
        assertEquals(listOf(photo, video), model.state.value.albums.single().media)
        assertNotNull(model.state.value.error)
        assertTrue(storage.deleted.isEmpty())
        repo.failSave = false
        model.reload()
        advanceUntilIdle()
        model.reorderMedia("album", listOf("video", "photo"))
        advanceUntilIdle()
        assertEquals(listOf(video, photo), repo.data.single().media)
    }

    @Test fun failedImportSaveRemovesNewCopiesAndPreservesAlbum() = runTest(dispatcher) {
        val repo = Repository()
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        repo.failSave = true
        model.importMedia("album", listOf("photo"))
        advanceUntilIdle()
        assertTrue(model.state.value.albums.single().media.isEmpty())
        assertEquals(listOf(photo), storage.deleted)
        assertNotNull(model.state.value.notice)
    }

    @Test fun singleAndRepeatedBatchesAppendBeyondTwentyAlbumItems() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo), coverMediaId = photo.id)) }
        val storage = Storage(); val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        model.importMedia("album", listOf("many-0")); advanceUntilIdle()
        assertEquals(2, repo.data.single().media.size)
        model.importMedia("album", (1..20).map { "many-$it" }); advanceUntilIdle()
        assertEquals(22, repo.data.single().media.size)
        model.importMedia("album", (21..30).map { "many-$it" }); advanceUntilIdle()
        assertEquals(listOf(photo.id) + (0..30).map { "many-$it" }, repo.data.single().media.map { it.id })
        assertEquals(photo.id, repo.data.single().coverMediaId)
        assertTrue(model.state.value.notice!!.contains("Imported 10 item(s)."))
    }

    @Test fun partialImportKeepsSuccessfulItemsAndReportsFailures() = runTest(dispatcher) {
        val repo = Repository()
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        model.importMedia("album", listOf("bad", "photo"))
        advanceUntilIdle()
        assertEquals(listOf(photo), repo.data.single().media)
        assertTrue(model.state.value.notice!!.contains("1 could not"))
        assertTrue(storage.deleted.isEmpty())
    }

    @Test fun removingCoverClearsCoverAndDeletesOnlyRemovedCopy() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo), coverMediaId = photo.id)) }
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        model.removeMedia("album", photo.id)
        advanceUntilIdle()
        assertNull(repo.data.single().coverMediaId)
        assertTrue(repo.data.single().media.isEmpty())
        assertEquals(listOf(photo), storage.deleted)
    }

    @Test fun failedDeleteDoesNotRemovePrivateFiles() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo))) }
        val storage = Storage()
        val model = AlbumViewModel(repo, storage)
        advanceUntilIdle()
        repo.failSave = true
        model.delete("album")
        advanceUntilIdle()
        assertEquals(1, model.state.value.albums.size)
        assertTrue(storage.deleted.isEmpty())
    }

    @Test fun renameAndCoverPersistWithoutLosingOccasionOrMedia() = runTest(dispatcher) {
        val repo = Repository().apply { data = listOf(data.single().copy(media = listOf(photo))) }
        val model = AlbumViewModel(repo, Storage())
        advanceUntilIdle()
        model.rename("album", "  New title  ")
        advanceUntilIdle()
        model.setCover("album", photo.id)
        advanceUntilIdle()
        assertEquals("New title", repo.data.single().title)
        assertEquals(photo.id, repo.data.single().coverMediaId)
        assertEquals(EventType.MOTHERS_DAY, repo.data.single().eventType)
        assertEquals(listOf(photo), repo.data.single().media)
    }

    private class Repository : AlbumRepository {
        var data = listOf(Album("album", "Memories", EventType.MOTHERS_DAY, 0))
        var failSave = false
        var saveCalls = 0
        override suspend fun load() = data
        override suspend fun save(albums: List<Album>) {
            saveCalls++
            if (failSave) throw IOException("No space")
            data = albums
        }
    }
    private inner class Storage : MediaStorage {
        var lastEdits: PhotoEdits? = null
        override suspend fun editPhoto(source: AlbumMedia, edits: PhotoEdits): AlbumMedia {
            lastEdits=edits; return source.copy(id = "edited", fileName = "edited.jpg")
        }
        val deleted = mutableListOf<AlbumMedia>()
        override suspend fun importMedia(source: String): AlbumMedia {
            if (source == "bad") throw IOException("Unavailable")
            if (source.startsWith("many-")) return photo.copy(id = source, fileName = "$source.jpg")
            return photo
        }
        override suspend fun delete(media: List<AlbumMedia>) { deleted += media }
        override suspend fun prune(referencedFiles: Set<String>) {}
    }
}
