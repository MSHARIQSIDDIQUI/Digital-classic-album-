package com.classicmoments.studio

import com.classicmoments.albums.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AlbumViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun customOccasionIsTrimmedAndSaved() = runTest(dispatcher) {
        val repository = FakeRepository()
        val model = AlbumViewModel(repository)
        advanceUntilIdle()
        model.create("Family", EventType.CUSTOM, "  Grandparents' Day  ")
        advanceUntilIdle()
        assertEquals("Grandparents' Day", repository.saved!!.single().eventLabel)
    }

    @Test fun blankCustomOccasionDoesNotSave() = runTest(dispatcher) {
        val repository = FakeRepository()
        val model = AlbumViewModel(repository)
        advanceUntilIdle()
        model.create("Family", EventType.CUSTOM, "  ")
        advanceUntilIdle()
        assertNull(repository.saved)
        assertFalse(model.state.value.busy)
    }

    @Test fun savesTrimmedTitleBeforePublishingAlbum() = runTest(dispatcher) {
        val repository = FakeRepository()
        val model = AlbumViewModel(repository)
        advanceUntilIdle()
        model.create("  Our wedding  ", EventType.WEDDING)
        assertTrue(model.state.value.busy)
        assertTrue(model.state.value.albums.isEmpty())
        advanceUntilIdle()
        assertEquals("Our wedding", model.state.value.albums.single().title)
        assertEquals(repository.saved, model.state.value.albums)
        assertFalse(model.state.value.busy)
    }

    @Test fun failedLoadCannotOverwriteExistingStorage() = runTest(dispatcher) {
        val repository = FakeRepository().apply { failLoad = true }
        val model = AlbumViewModel(repository)
        advanceUntilIdle()
        model.create("New album", EventType.FAMILY)
        advanceUntilIdle()
        assertNotNull(model.state.value.error)
        assertNull(repository.saved)
        repository.failLoad = false
        model.reload()
        advanceUntilIdle()
        assertNull(model.state.value.error)
    }

    @Test fun failedSaveDoesNotPublishUnsavedAlbum() = runTest(dispatcher) {
        val repository = FakeRepository().apply { failSave = true }
        val model = AlbumViewModel(repository)
        advanceUntilIdle()
        model.create("Birthday", EventType.BIRTHDAY)
        advanceUntilIdle()
        assertTrue(model.state.value.albums.isEmpty())
        assertNotNull(model.state.value.error)
        assertFalse(model.state.value.busy)
    }

    private class FakeRepository : AlbumRepository {
        var failLoad = false
        var failSave = false
        var saved: List<Album>? = null
        override suspend fun load(): List<Album> {
            if (failLoad) throw IOException("Unavailable")
            return saved ?: emptyList()
        }
        override suspend fun save(albums: List<Album>) {
            if (failSave) throw IOException("Storage full")
            saved = albums
        }
    }
}
