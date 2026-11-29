package com.classicmoments.studio

import android.content.Context
import com.classicmoments.albums.AlbumMusic
import com.classicmoments.albums.VideoAudioEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Draft audio is kept in a separate cache, never in album soundtrack storage. */
internal class LocalVideoAudioStorage(context: Context) {
    private val directory = File(context.cacheDir, "video-audio-inputs")
    private val delegate = LocalAlbumMusicStorage(context, directory)
    suspend fun importAudio(source: String): AlbumMusic = delegate.importMusic(source)
    fun file(name: String): File {
        VideoAudioEdit(name) // validate a leaf filename before resolving it
        return File(directory, name)
    }
    suspend fun delete(name: String) = withContext(Dispatchers.IO) { file(name).delete(); Unit }
    suspend fun pruneOldInputs() = withContext(Dispatchers.IO) {
        directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
    }
}
