package com.classicmoments.studio

import android.content.Context
import androidx.room.*
import com.classicmoments.albums.*

@Entity(tableName = "albums")
data class AlbumEntity(@PrimaryKey val id: String, val title: String, val eventType: String,
    val createdAt: Long, val customEventName: String?, val coverMediaId: String?)

@Entity(tableName = "media", foreignKeys = [ForeignKey(entity = AlbumEntity::class,
    parentColumns = ["id"], childColumns = ["albumId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("albumId")])
data class MediaEntity(@PrimaryKey val id: String, val albumId: String, val displayName: String,
    val mimeType: String, val fileName: String, val sizeBytes: Long, val addedAt: Long, val position: Int)

@Entity(tableName = "metadata")
data class MetadataEntity(@PrimaryKey val key: String, val value: String)

data class StoredAlbum(@Embedded val album: AlbumEntity,
    @Relation(parentColumn = "id", entityColumn = "albumId") val media: List<MediaEntity>) {
    fun domain() = Album(album.id, album.title, EventType.valueOf(album.eventType), album.createdAt,
        album.customEventName, media.sortedBy { it.position }.map {
            AlbumMedia(it.id, it.displayName, it.mimeType, it.fileName, it.sizeBytes, it.addedAt)
        }, album.coverMediaId)
}

@Dao
interface AlbumDao {
    @Transaction @Query("SELECT * FROM albums ORDER BY createdAt DESC, id")
    suspend fun load(): List<StoredAlbum>
    @Upsert suspend fun upsertAlbums(albums: List<AlbumEntity>)
    @Query("DELETE FROM albums WHERE id NOT IN (:retainedIds)") suspend fun deleteExcept(retainedIds: List<String>)
    @Query("DELETE FROM media WHERE albumId = :albumId") suspend fun clearMedia(albumId: String)
    @Insert suspend fun insertMedia(media: List<MediaEntity>)
    @Query("SELECT value FROM metadata WHERE `key` = :key") suspend fun metadata(key: String): String?
    @Upsert suspend fun setMetadata(metadata: MetadataEntity)
    @Query("SELECT * FROM metadata WHERE `key` GLOB 'album_theme:*'")
    suspend fun themes(): List<MetadataEntity>
    @Query("DELETE FROM metadata WHERE `key` GLOB 'album_theme:*' AND `key` NOT IN (:retainedKeys)")
    suspend fun deleteUnusedThemes(retainedKeys: List<String>)
    @Query("SELECT * FROM metadata WHERE `key` GLOB 'album_music:*'")
    suspend fun music(): List<MetadataEntity>
    @Query("DELETE FROM metadata WHERE `key` GLOB 'album_music:*' AND `key` NOT IN (:retainedKeys)")
    suspend fun deleteUnusedMusic(retainedKeys: List<String>)
    @Query("SELECT * FROM metadata WHERE `key` GLOB 'album_messages:*'")
    suspend fun messages(): List<MetadataEntity>
    @Query("DELETE FROM metadata WHERE `key` GLOB 'album_messages:*' AND `key` NOT IN (:retainedKeys)")
    suspend fun deleteUnusedMessages(retainedKeys: List<String>)
    @Query("SELECT * FROM metadata WHERE `key` GLOB 'album_transition:*'")
    suspend fun transitions(): List<MetadataEntity>
    @Query("DELETE FROM metadata WHERE `key` GLOB 'album_transition:*' AND `key` NOT IN (:retainedKeys)")
    suspend fun deleteUnusedTransitions(retainedKeys: List<String>)
    @Query("SELECT * FROM metadata WHERE `key` GLOB 'album_photo_duration:*'")
    suspend fun photoDurations(): List<MetadataEntity>
    @Query("DELETE FROM metadata WHERE `key` GLOB 'album_photo_duration:*' AND `key` NOT IN (:retainedKeys)")
    suspend fun deleteUnusedPhotoDurations(retainedKeys: List<String>)
}

@Database(entities = [AlbumEntity::class, MediaEntity::class, MetadataEntity::class], version = 1, exportSchema = true)
abstract class AlbumDatabase : RoomDatabase() {
    abstract fun albums(): AlbumDao
    companion object {
        @Volatile private var instance: AlbumDatabase? = null
        fun get(context: Context): AlbumDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AlbumDatabase::class.java,
                "classic-moments.db").build().also { instance = it }
        }
    }
}

class RoomAlbumRepository(context: Context, private val database: AlbumDatabase = AlbumDatabase.get(context)) : AlbumRepository {
    private val legacy = LocalAlbumRepository(context)
    override suspend fun load(): List<Album> {
        return database.withTransaction {
            val dao = database.albums()
            if (dao.metadata("legacy_imported") == null) {
                // The JSON file is retained untouched. Failed parsing rolls the transaction back.
                if (dao.load().isEmpty()) writeSnapshot(legacy.load())
                dao.setMetadata(MetadataEntity("legacy_imported", "true"))
            }
            val themes = dao.themes().associate { it.key to it.value }
            val tracks = dao.music().associate { it.key to it.value }
            val messages = dao.messages().associate { it.key to it.value }
            val transitions = dao.transitions().associate { it.key to it.value }
            val durations = dao.photoDurations().associate { it.key to it.value }
            dao.load().map { stored -> stored.domain().copy(
                theme = AlbumTheme.fromStorageId(themes[themeKey(stored.album.id)]),
                music = tracks[musicKey(stored.album.id)]?.let {
                    val json = org.json.JSONObject(it)
                    AlbumMusic(json.getString("fileName"), json.getString("displayName"),
                        json.optInt("volumePercent", 35).coerceIn(0, 100))
                }, messages = messages[messagesKey(stored.album.id)]?.let {
                    val json = org.json.JSONObject(it)
                    AlbumMessages(json.optString("opening").takeIf { text -> text.isNotBlank() },
                        json.optString("closing").takeIf { text -> text.isNotBlank() })
                } ?: AlbumMessages(),
                transition = AlbumTransition.fromStorageId(transitions[transitionKey(stored.album.id)]),
                photoDuration = PhotoDuration.fromSeconds(durations[durationKey(stored.album.id)]?.toIntOrNull())) }
        }
    }

    override suspend fun save(albums: List<Album>) = database.withTransaction {
        writeSnapshot(albums)
        database.albums().setMetadata(MetadataEntity("legacy_imported", "true"))
    }

    private suspend fun writeSnapshot(albums: List<Album>) {
        val dao = database.albums()
        dao.deleteUnusedThemes(albums.map { themeKey(it.id) })
        dao.deleteUnusedMusic(albums.filter { it.music != null }.map { musicKey(it.id) })
        dao.deleteUnusedMessages(albums.filter { it.messages != AlbumMessages() }.map { messagesKey(it.id) })
        dao.deleteUnusedTransitions(albums.map { transitionKey(it.id) })
        dao.deleteUnusedPhotoDurations(albums.map { durationKey(it.id) })
        dao.deleteExcept(albums.map { it.id })
        dao.upsertAlbums(albums.map { AlbumEntity(it.id, it.title, it.eventType.name,
            it.createdAt, it.customEventName, it.coverMediaId) })
        albums.forEach { album ->
            dao.setMetadata(MetadataEntity(durationKey(album.id), album.photoDuration.seconds.toString()))
            dao.setMetadata(MetadataEntity(transitionKey(album.id), album.transition.storageId))
            if (album.messages != AlbumMessages()) {
                val json = org.json.JSONObject()
                album.messages.opening?.let { json.put("opening", it) }
                album.messages.closing?.let { json.put("closing", it) }
                dao.setMetadata(MetadataEntity(messagesKey(album.id), json.toString()))
            }
            dao.setMetadata(MetadataEntity(themeKey(album.id), album.theme.storageId))
            album.music?.let { music -> dao.setMetadata(MetadataEntity(musicKey(album.id),
                org.json.JSONObject().put("fileName", music.fileName).put("displayName", music.displayName)
                    .put("volumePercent", music.volumePercent).toString())) }
            dao.clearMedia(album.id)
            dao.insertMedia(album.media.mapIndexed { index, item -> MediaEntity(item.id, album.id,
                item.displayName, item.mimeType, item.fileName, item.sizeBytes, item.addedAt, index) })
        }
    }

    private fun themeKey(albumId: String) = "album_theme:$albumId"
    private fun musicKey(albumId: String) = "album_music:$albumId"
    private fun messagesKey(albumId: String) = "album_messages:$albumId"
    private fun transitionKey(albumId: String) = "album_transition:$albumId"
    private fun durationKey(albumId: String) = "album_photo_duration:$albumId"
}
