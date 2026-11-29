package com.classicmoments.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.*
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object AlbumMovieEngine {
    fun file(context: Context, name: String): File {
        require(Regex("[a-f0-9-]+\\.mp4").matches(name))
        return File(context.cacheDir, "album-movies/$name")
    }

    suspend fun export(context: Context, items: List<Pair<AlbumMedia, File>>, photoDurationMs: Long,
        music: File?, volume: Int, fade: Boolean, portrait: Boolean, story: EventStory? = null,
        onProgress: (Int?) -> Unit): File {
        val id = UUID.randomUUID().toString()
        val output = file(context, "$id.mp4")
        val scratch = File(context.cacheDir, "album-movie-inputs/$id")
        var complete = false
        try {
            val composition = withContext(Dispatchers.IO) {
                require(items.isNotEmpty() && items.map { it.first.id }.distinct().size == items.size)
                require(photoDurationMs > 0 && volume in 0..100)
                require(items.all { it.second.isFile }) { "A selected private copy is missing. Import it again or deselect it." }
                require(music == null || music.isFile) { "Album music is missing. Replace it or turn music off." }
                check(output.parentFile!!.mkdirs() || output.parentFile!!.isDirectory)
                check(scratch.mkdirs() || scratch.isDirectory)
                output.parentFile!!.listFiles()?.filter { it.extension == "mp4" && System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
                check(output.parentFile!!.usableSpace > 64L * 1024 * 1024) { "Free at least 64 MB before exporting." }
                val durations = items.map { (media, source) ->
                    currentCoroutineContext().ensureActive()
                    if (media.isVideo) VideoTrimEngine.duration(source) else photoDurationMs
                }
                val plan = AlbumMoviePlan(if (story == null) durations else listOf(EventStory.TITLE_DURATION_MS) + durations + EventStory.TITLE_DURATION_MS)
                val edited = items.mapIndexed { index, (media, source) ->
                    currentCoroutineContext().ensureActive()
                    val input = if (media.isVideo) source else File(scratch, "$index.jpg").also { target ->
                        val bitmap = PhotoEditorEngine.decode(source, 1280)
                        try { target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) } }
                        finally { bitmap.recycle() }
                    }
                    val item = MediaItem.Builder().setUri(Uri.fromFile(input)).apply {
                        if (!media.isVideo) setImageDurationMs(photoDurationMs)
                    }.build()
                    val presentation = Presentation.createForWidthAndHeight(if (portrait) 720 else 1280,
                        if (portrait) 1280 else 720, Presentation.LAYOUT_SCALE_TO_FIT)
                    val planIndex = index + if (story == null) 0 else 1
                    val clipStartMs = if (planIndex == 0) 0L else plan.endsMs[planIndex - 1]
                    val effects = mutableListOf<androidx.media3.common.Effect>()
                    if (!media.isVideo && story?.photoMotion == true) effects += object : MatrixTransformation {
                        override fun getMatrix(presentationTimeUs: Long): Matrix {
                            val p = EventStory.photoProgress(presentationTimeUs, clipStartMs, photoDurationMs)
                            val frame = story.template.photoFrame(p, index)
                            // Template motion keeps the complete photo inside the output frame.
                            return Matrix().apply { setScale(frame.scale, frame.scale); postTranslate(frame.x, frame.y) }
                        }
                    }
                    effects += presentation
                    EditedMediaItem.Builder(item).setRemoveAudio(true).setEffects(Effects(emptyList(), effects)).apply {
                        if (!media.isVideo) setFrameRate(30)
                    }.build()
                }
                val sequence = if (story == null) edited else {
                    fun title(closing: Boolean): EditedMediaItem {
                        val input = File(scratch, if (closing) "closing.png" else "opening.png")
                        val bitmap = StoryTitleRenderer.render(story, closing, portrait)
                        try { input.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
                        finally { bitmap.recycle() }
                        return EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(input))
                            .setImageDurationMs(EventStory.TITLE_DURATION_MS).build()).setFrameRate(30).setRemoveAudio(true).build()
                    }
                    listOf(title(false)) + edited + title(true)
                }
                val video = EditedMediaItemSequence.Builder(sequence).build()
                val builder = if (music == null) Composition.Builder(video) else {
                    val duration = VideoTrimEngine.duration(music)
                    val mix = ChannelMixingAudioProcessor().apply {
                        for (channels in 1..8) putChannelMixingMatrix(ChannelMixingMatrix.create(channels, channels).scaleBy(volume / 100f))
                    }
                    val audio = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(music))
                        .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(minOf(duration, plan.durationMs)).build()).build())
                        .setRemoveVideo(true).setEffects(Effects(listOf(mix), emptyList())).build()
                    Composition.Builder(video, EditedMediaItemSequence.Builder(audio).setIsLooping(true).build())
                }
                val visualEffects = if (fade || story != null) listOf(object : RgbMatrix {
                    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
                        val scale = plan.brightness(presentationTimeUs / 1000)
                        return floatArrayOf(scale,0f,0f,0f, 0f,scale,0f,0f, 0f,0f,scale,0f, 0f,0f,0f,1f)
                    }
                }) else emptyList()
                builder.setEffects(Effects(if (story != null && music != null) listOf(StoryAudioFadeProcessor(plan.durationMs)) else emptyList(), visualEffects))
                builder.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
            }
            VideoTrimEngine.exportComposition(context, output, composition, onProgress)
            withContext(Dispatchers.IO) {
                check(output.length() in 1..LocalMediaStorage.MAX_BYTES) { "Output is empty or exceeds 500 MB. Select fewer or shorter videos." }
                VideoTrimEngine.duration(output)
                java.io.RandomAccessFile(output, "rw").use { it.fd.sync() }
            }
            currentCoroutineContext().ensureActive()
            complete = true
            return output
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                scratch.listFiles()?.forEach { it.delete() }; scratch.delete()
                if (!complete) output.delete()
            }
        }
    }
}
