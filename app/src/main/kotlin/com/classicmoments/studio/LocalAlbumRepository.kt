package com.classicmoments.studio

import android.content.Context
import android.util.AtomicFile
import com.classicmoments.albums.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// Legacy JSON compatibility/migration store. The live app writes through RoomAlbumRepository.
class LocalAlbumRepository(context: Context) : AlbumRepository {
    private val file = AtomicFile(File(context.filesDir, "albums.json"))

    override suspend fun load(): List<Album> = withContext(Dispatchers.IO) {
        val bytes = try { file.openRead().use { it.readBytes() } }
            catch (_: java.io.FileNotFoundException) { return@withContext emptyList() }
        val array = JSONArray(bytes.toString(Charsets.UTF_8))
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            Album(item.getString("id"), item.getString("title"),
                EventType.valueOf(item.getString("eventType")), item.getLong("createdAt"),
                if (item.isNull("customEventName")) null else item.getString("customEventName"))
        }
    }

    override suspend fun save(albums: List<Album>) = withContext(Dispatchers.IO) {
        val array = JSONArray()
        albums.forEach { album -> array.put(JSONObject().apply {
            put("id", album.id); put("title", album.title)
            put("eventType", album.eventType.name); put("createdAt", album.createdAt)
            put("customEventName", album.customEventName ?: JSONObject.NULL)
        }) }
        val stream = file.startWrite()
        try {
            stream.write(array.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }
}
