package com.classicmoments.studio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.*
import com.classicmoments.albums.VideoTrim
import kotlinx.coroutines.*
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object VideoTrimEngine {
    fun duration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            require(duration > 0) { "Video is empty or unsupported" }
            return duration
        } finally { retriever.release() }
    }

    fun item(file: File, trim: VideoTrim): MediaItem = MediaItem.Builder().setUri(Uri.fromFile(file))
        .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(trim.startMs).setEndPositionMs(trim.endMs).build()).build()

    suspend fun export(context: Context, source: File, destination: File, trim: VideoTrim,
        onProgress: (Int?) -> Unit) = exportComposition(context, destination,
            Composition.Builder(EditedMediaItemSequence.Builder(EditedMediaItem.Builder(item(source, trim)).build()).build()).build(), onProgress)

    suspend fun exportComposition(context: Context, destination: File, composition: Composition,
        onProgress: (Int?) -> Unit, maxBytes: Long = LocalMediaStorage.MAX_BYTES) = withContext(Dispatchers.Main.immediate) {
        var transformer: Transformer? = null
        val polling = launch {
            val progress = ProgressHolder()
            while (isActive) {
                delay(250)
                onProgress(if (transformer?.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) progress.progress else null)
                if (destination.length() > maxBytes || destination.parentFile!!.usableSpace < 8L * 1024 * 1024)
                    throw java.io.IOException("Not enough storage for exported video")
            }
        }
        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                val active = Transformer.Builder(context.applicationContext)
                    .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            if (continuation.isActive) continuation.resumeWithException(exportException)
                        }
                    }).build()
                transformer = active
                try { active.start(composition, destination.path) }
                catch (error: Exception) { if (continuation.isActive) continuation.resumeWithException(error) }
            }
        } finally {
            polling.cancel()
            transformer?.cancel()
        }
    }
}
