package com.classicmoments.studio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.*
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.util.UUID

internal class AudioExtractionException(message: String) : IOException(message)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object AudioExtraction {
    fun file(context: Context, name: String): File {
        require(name.matches(Regex("[a-zA-Z0-9-]+\\.m4a")))
        return File(File(context.cacheDir, "extracted-audio"), name)
    }

    private fun checkAudio(source: File) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(source.path)
            if ((0 until extractor.trackCount).none {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }) throw AudioExtractionException("This video has no audio track to extract.")
        } finally { extractor.release() }
    }

    suspend fun extract(context: Context, source: File, onProgress: (Int?) -> Unit): File {
        val destination = file(context, "${UUID.randomUUID()}.m4a")
        var complete = false
        try {
            withContext(Dispatchers.IO) {
                require(source.isFile)
                checkAudio(source)
                val directory = destination.parentFile!!
                check(directory.mkdirs() || directory.isDirectory)
                directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
                if (directory.usableSpace < 32L * 1024 * 1024) throw AudioExtractionException("Not enough free space to extract audio.")
            }
            val audio = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(source))).setRemoveVideo(true).build()
            val composition = Composition.Builder(EditedMediaItemSequence.Builder(audio).build()).build()
            VideoTrimEngine.exportComposition(context, destination, composition, onProgress, LocalAlbumMusicStorage.MAX_BYTES)
            withContext(Dispatchers.IO) {
                if (destination.length() !in 1..LocalAlbumMusicStorage.MAX_BYTES)
                    throw AudioExtractionException("Extracted audio must be 50 MB or smaller. Trim the video first.")
                checkAudio(destination)
                VideoTrimEngine.duration(destination)
                java.io.RandomAccessFile(destination, "rw").use { it.fd.sync() }
            }
            currentCoroutineContext().ensureActive(); complete = true
            return destination
        } finally {
            if (!complete) withContext(NonCancellable + Dispatchers.IO) { destination.delete() }
        }
    }
}
