package com.classicmoments.studio

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class RoomAlbumRepositoryTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun migrationRetainsLegacyFileAndDoesNotResurrectDeletedAlbums() = runBlocking {
        val directory = File(target.cacheDir, "migration-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) { override fun getFilesDir() = directory }
        val db = Room.inMemoryDatabaseBuilder(target, AlbumDatabase::class.java).build()
        val legacy = File(directory, "albums.json")
        val json = """[{"id":"old","title":"For Mum","eventType":"MOTHERS_DAY","createdAt":1}]"""
        legacy.writeText(json)
        try {
            val repository = RoomAlbumRepository(context, db)
            assertEquals("Mother's Day", repository.load().single().eventLabel)
            assertEquals(AlbumTheme.CLASSIC, repository.load().single().theme)
            assertEquals(json, legacy.readText())
            repository.save(emptyList())
            assertTrue(repository.load().isEmpty())
            assertEquals(json, legacy.readText())
        } finally { db.close(); directory.deleteRecursively() }
    }

    @Test fun corruptLegacyFileIsPreservedAndMigrationCanRetry() = runBlocking {
        val directory = File(target.cacheDir, "migration-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(target) { override fun getFilesDir() = directory }
        val db = Room.inMemoryDatabaseBuilder(target, AlbumDatabase::class.java).build()
        val legacy = File(directory, "albums.json").apply { writeText("corrupt") }
        try {
            val repository = RoomAlbumRepository(context, db)
            try { repository.load(); fail("Corrupt JSON must not be silently dropped") } catch (_: org.json.JSONException) {}
            assertEquals("corrupt", legacy.readText())
            assertNull(db.albums().metadata("legacy_imported"))
            legacy.writeText("[]")
            assertTrue(repository.load().isEmpty())
            assertEquals("true", db.albums().metadata("legacy_imported"))
        } finally { db.close(); directory.deleteRecursively() }
    }

    @Test fun albumMediaAndCoverSurviveDatabaseReopeningAndDeleteCascades() = runBlocking {
        val databaseName = "test-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(target, AlbumDatabase::class.java, databaseName).build()
        val photo = AlbumMedia("photo", "photo.jpg", "image/jpeg", "photo.jpg", 12, 0)
        val video = AlbumMedia("video", "video.mp4", "video/mp4", "video.mp4", 30, 0)
        val album = Album("test", "Our memories", EventType.CUSTOM, 1, "Mehndi", listOf(photo, video), photo.id)
        try {
            RoomAlbumRepository(target, db).save(listOf(album))
            db.close()
            db = Room.databaseBuilder(target, AlbumDatabase::class.java, databaseName).build()
            var repository = RoomAlbumRepository(target, db)
            assertEquals(listOf(album), repository.load())
            val renamed = album.copy(title = "New title", media = listOf(video, photo), theme = AlbumTheme.MIDNIGHT,
                music = AlbumMusic("song.audio", "Our song", 65),
                messages = AlbumMessages("Welcome to our story", "Thanks for joining us"), transition = AlbumTransition.SLIDE,
                photoDuration = PhotoDuration.EIGHT)
            repository.save(listOf(renamed))
            db.close()
            db = Room.databaseBuilder(target, AlbumDatabase::class.java, databaseName).build()
            repository = RoomAlbumRepository(target, db)
            assertEquals(listOf(renamed), repository.load())
            repository.save(listOf(renamed.copy(messages = AlbumMessages())))
            assertEquals(AlbumMessages(), repository.load().single().messages)
            assertTrue(db.albums().messages().isEmpty())
            repository.save(listOf(renamed))
            repository.save(emptyList())
            assertTrue(repository.load().isEmpty())
            assertTrue(db.albums().themes().isEmpty())
            assertTrue(db.albums().transitions().isEmpty())
            assertTrue(db.albums().photoDurations().isEmpty())
            assertTrue(db.albums().music().isEmpty())
            assertTrue(db.albums().messages().isEmpty())
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM media").use {
                assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
            }
        } finally { db.close(); target.deleteDatabase(databaseName) }
    }

    @Test fun missingOrUnknownThemeMetadataUsesClassicWithoutChangingMedia() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(target, AlbumDatabase::class.java).build()
        try {
            val repo = RoomAlbumRepository(target, db)
            val album = Album("theme-test", "Old album", EventType.FAMILY, 0)
            repo.save(listOf(album))
            db.albums().deleteUnusedThemes(emptyList())
            db.albums().deleteUnusedTransitions(emptyList())
            db.albums().deleteUnusedPhotoDurations(emptyList())
            assertEquals(listOf(album), repo.load())
            db.albums().setMetadata(MetadataEntity("album_photo_duration:theme-test", "invalid"))
            assertEquals(PhotoDuration.FIVE, repo.load().single().photoDuration)
            db.albums().setMetadata(MetadataEntity("album_transition:theme-test", "unknown-future-transition"))
            assertEquals(AlbumTransition.FADE, repo.load().single().transition)
            db.albums().setMetadata(MetadataEntity("album_theme:theme-test", "unknown-future-id"))
            assertEquals(listOf(album), repo.load())
            assertEquals("true", db.albums().metadata("legacy_imported"))
        } finally { db.close() }
    }

    @Test fun oldMusicMetadataDefaultsTo35Percent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(target, AlbumDatabase::class.java).build()
        try {
            val repo = RoomAlbumRepository(target, db)
            repo.save(listOf(Album("old-song", "Old album", EventType.FAMILY, 0)))
            db.albums().setMetadata(MetadataEntity("album_music:old-song",
                """{"fileName":"old.audio","displayName":"Old song"}"""))
            assertEquals(35, repo.load().single().music!!.volumePercent)
        } finally { db.close() }
    }
}
