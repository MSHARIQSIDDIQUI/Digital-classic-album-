package com.classicmoments.studio

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.Album
import com.classicmoments.albums.EventType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.UUID

class LocalAlbumRepositoryTest {
    @Test fun albumSurvivesRepositoryRecreation() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "repository-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) {
            override fun getFilesDir(): File = directory
        }
        try {
            val album = Album("test", "Family ♥ reunion", EventType.REUNION, 123)
            val custom = Album("custom", "Family memories", EventType.CUSTOM, 124, "Grandparents' Day")
            val mother = Album("mum", "For Mum", EventType.MOTHERS_DAY, 125)
            LocalAlbumRepository(context).save(listOf(album, custom, mother))
            assertEquals(listOf(album, custom, mother), LocalAlbumRepository(context).load())
        } finally { directory.deleteRecursively() }
    }

    @Test fun readsOriginalAlbumsWithoutCustomOccasionField() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "legacy-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) { override fun getFilesDir(): File = directory }
        try {
            File(directory, "albums.json").writeText("""[{"id":"old","title":"Original album","eventType":"OTHER","createdAt":123}]""")
            val album = LocalAlbumRepository(context).load().single()
            assertEquals(EventType.OTHER, album.eventType)
            assertEquals("Other", album.eventLabel)
        } finally { directory.deleteRecursively() }
    }
}
