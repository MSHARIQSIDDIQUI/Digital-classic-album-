package com.classicmoments.studio

import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID

class AlbumBackupStorageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var fixtures: MediaFixtures
    private lateinit var media: LocalMediaStorage
    private lateinit var music: LocalAlbumMusicStorage
    private lateinit var store: LocalAlbumBackupStore
    private val ownedMedia = mutableListOf<AlbumMedia>()
    private val ownedMusic = mutableListOf<AlbumMusic>()
    private fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", file).toString()
    @Before fun before() { fixtures = MediaFixtures(context); media = LocalMediaStorage(context); music = LocalAlbumMusicStorage(context); store = LocalAlbumBackupStore(context, media, music) }
    @After fun after() = runBlocking { media.delete(ownedMedia); music.delete(ownedMusic); fixtures.close() }
    @Test fun realPhotoVideoMusicRoundTripPersistsInRoomAndKeepsSourceFiles() = runBlocking {
        val photo = media.importMedia(uri(fixtures.photo())).also { ownedMedia += it }
        val video = media.importMedia(uri(fixtures.video())).also { ownedMedia += it }
        val track = music.importMusic(uri(fixtures.audio())).copy(volumePercent = 42).also { ownedMusic += it }
        val original = Album(UUID.randomUUID().toString(), "Portable memories", EventType.CUSTOM, 1, "Family picnic",
            listOf(video, photo), photo.id, AlbumTheme.GARDEN, track, AlbumMessages("Hello", "Thank you"), AlbumTransition.SLIDE, PhotoDuration.EIGHT)
        val destination = File(fixtures.directory, "album.cmsalbum.zip").apply { createNewFile() }
        store.write(original, uri(destination)) {}
        val copy = store.restore(uri(destination)) {}.also { ownedMedia += it.media; it.music?.let { m -> ownedMusic += m } }
        assertNotEquals(original.id, copy.id); assertEquals(copy.media[1].id, copy.coverMediaId)
        original.media.zip(copy.media).forEach { (old, new) -> assertArrayEquals(media.file(old).readBytes(), media.file(new).readBytes()) }
        assertArrayEquals(music.file(track).readBytes(), music.file(copy.music!!).readBytes())
        val database = Room.inMemoryDatabaseBuilder(context, AlbumDatabase::class.java).build()
        try {
            database.albums().setMetadata(MetadataEntity("legacy_imported", "true"))
            val repo = RoomAlbumRepository(context, database); repo.save(listOf(original, copy))
            assertEquals(setOf(original, copy), repo.load().toSet())
        } finally { database.close() }
        store.discard(copy); assertTrue(original.media.all { media.file(it).isFile }); assertTrue(music.file(track).isFile); assertTrue(destination.isFile)
    }
    @Test fun invalidMediaInOtherwiseValidArchiveIsRejectedAndPrivateSourcesRemain() = runBlocking {
        val source = media.importMedia(uri(fixtures.photo())).also { ownedMedia += it }
        val badFile = File(fixtures.directory, "not-photo.jpg").apply { writeText("This is not an image") }
        val bad = source.copy(id = UUID.randomUUID().toString(), fileName = "invalid.jpg", sizeBytes = badFile.length())
        val album = Album("invalid-source", "Invalid", EventType.FAMILY, 0, media = listOf(bad))
        val archive = File(fixtures.directory, "invalid.zip")
        AlbumArchive.write(album, listOf(ArchivePayload(AlbumArchive.mediaEntry(0, bad), badFile)), archive.outputStream())
        val before = File(context.filesDir, "media").listFiles()!!.map { it.name }.toSet()
        try { store.restore(uri(archive)) {}; fail("Invalid image accepted") } catch (_: IllegalArgumentException) { }
        assertEquals(before, File(context.filesDir, "media").listFiles()!!.map { it.name }.toSet()); assertTrue(media.file(source).isFile)
        assertTrue(File(context.cacheDir, "album-backup-work").listFiles().orEmpty().isEmpty())
    }
}

