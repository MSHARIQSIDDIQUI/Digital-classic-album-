package com.classicmoments.studio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.util.UUID

class LocalAlbumMusicStorage(private val context: Context,
    private val directory: File = File(context.filesDir, "album-music")) : AlbumMusicStorage {
    fun file(track: AlbumMusic): File = File(directory, track.fileName)

    override suspend fun importMusic(source: String): AlbumMusic = withContext(Dispatchers.IO) {
        val uri = Uri.parse(source)
        require(uri.scheme == "content") { "Choose audio using the system picker" }
        val resolver = context.contentResolver
        require(resolver.getType(uri)?.startsWith("audio/") == true) { "Choose an audio file" }
        var name = "Album music"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0)?.takeIf(String::isNotBlank)?.take(200) ?: name
        }
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Cannot create music storage")
        val destination = File(directory, "${UUID.randomUUID()}.audio")
        var complete = false
        try {
            var bytes = 0L
            resolver.openInputStream(uri)?.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > MAX_BYTES) throw IOException("Music must be 50 MB or smaller")
                        if (directory.usableSpace < 32L * 1024 * 1024) throw IOException("Not enough free storage")
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            } ?: throw IOException("Cannot read selected audio")
            if (bytes == 0L) throw IOException("Selected audio is empty")
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(destination.path)
                require(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" &&
                    (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0) {
                    "Unsupported or damaged audio"
                }
            } finally { retriever.release() }
            AlbumMusic(destination.name, name).also { complete = true }
        } finally { if (!complete) destination.delete() }
    }

    override suspend fun delete(tracks: List<AlbumMusic>) = withContext(Dispatchers.IO) {
        tracks.forEach { if (file(it).exists() && !file(it).delete()) throw IOException("Music cleanup failed") }
    }
    override suspend fun prune(retained: Set<String>) = withContext(Dispatchers.IO) {
        directory.listFiles()?.filter { it.isFile && it.name !in retained }?.forEach {
            if (!it.delete()) throw IOException("Music cleanup failed")
        }
        Unit
    }
    companion object { const val MAX_BYTES = 50L * 1024 * 1024 }
}
