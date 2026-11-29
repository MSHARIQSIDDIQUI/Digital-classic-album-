package com.classicmoments.studio

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.classicmoments.albums.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

class MediaImportException(message: String) : IOException(message)

class LocalMediaStorage(private val context: Context) : MediaStorage {
    private val directory = File(context.filesDir, "media")
    fun file(media: AlbumMedia): File = File(directory, media.fileName)

    override suspend fun animatePhotoCutout(source: AlbumMedia, cutout: PhotoCutout, animation: CutoutAnimation,
        onProgress: (Int?) -> Unit): AlbumMedia {
        require(!source.isVideo && file(source).isFile)
        val staged = PhotoCutoutFiles.file(context, cutout.fileName)
        val background = cutout.backgroundImageFileName?.let { CutoutBackgroundStorage(context).file(it) }
        val id = UUID.randomUUID().toString(); val output = File(directory, "$id.mp4")
        var complete = false
        try {
            CutoutAnimationEngine.export(context, staged, background, cutout, animation, output, onProgress)
            val item = withContext(Dispatchers.IO) {
                check(output.length() in 1..MAX_BYTES)
                VideoTrimEngine.duration(output)
                java.io.RandomAccessFile(output, "rw").use { it.fd.sync() }
                AlbumMedia(id, "Animated cutout ${source.displayName.substringBeforeLast('.')}".take(185) + ".mp4", "video/mp4",
                    output.name, output.length(), System.currentTimeMillis())
            }
            currentCoroutineContext().ensureActive(); complete = true; return item
        } catch (failure: OutOfMemoryError) { throw IOException("Not enough memory to animate this cutout.", failure) }
        finally { if (!complete) withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { output.delete() } }
    }

    override suspend fun savePhotoCutout(source: AlbumMedia, cutout: PhotoCutout): AlbumMedia = withContext(Dispatchers.IO) {
        require(!source.isVideo && file(source).isFile) { "The source photo is unavailable" }
        val staged = PhotoCutoutFiles.file(context, cutout.fileName)
        require(staged.isFile) { "The temporary cutout is missing. Remove the background again." }
        check(directory.mkdirs() || directory.isDirectory)
        if (directory.usableSpace < 32L * 1024 * 1024) throw IOException("Not enough free storage")
        val id = UUID.randomUUID().toString()
        val output = File(directory, "$id.png")
        var complete = false
        try {
            val input = PhotoEditorEngine.decode(staged, 2048)
            var background: android.graphics.Bitmap? = null
            try {
                background = cutout.backgroundImageFileName?.let { name ->
                    val file = CutoutBackgroundStorage(context).file(name)
                    require(file.isFile) { "Background image is missing. Choose it again." }
                    PhotoEditorEngine.decode(file, 2048)
                }
                val rendered = CutoutSceneRenderer.photo(input, background, cutout)
                try {
                    currentCoroutineContext().ensureActive()
                    output.outputStream().use { check(rendered.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)); it.fd.sync() }
                } finally { rendered.recycle() }
            } finally { background?.recycle(); input.recycle() }
            currentCoroutineContext().ensureActive()
            check(output.length() in 1..MAX_BYTES)
            AlbumMedia(id, "Cutout ${source.displayName.substringBeforeLast('.')}".take(190) + ".png", "image/png", output.name,
                output.length(), System.currentTimeMillis()).also { complete = true }
        } catch (failure: OutOfMemoryError) { throw IOException("Not enough memory to save this composition.", failure) }
        finally { if (!complete) output.delete() }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override suspend fun replaceVideoAudio(source: AlbumMedia, edit: VideoAudioEdit, onProgress: (Int?) -> Unit): AlbumMedia =
        editVideo(source, VideoStudioEdit(audio = edit), onProgress)

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override suspend fun editVideo(source: AlbumMedia, edit: VideoStudioEdit, onProgress: (Int?) -> Unit): AlbumMedia {
        require(source.isVideo && edit.hasChanges)
        val id = UUID.randomUUID().toString()
        val destination = File(directory, "$id.mp4")
        var complete = false
        try {
            val composition = withContext(Dispatchers.IO) {
                check(directory.mkdirs() || directory.isDirectory)
                val video = file(source)
                val audio = edit.audio?.let { LocalVideoAudioStorage(context).file(it.audioFileName).also { file -> require(file.isFile) { "Choose the audio again" } } }
                if (directory.usableSpace < video.length() + 32L * 1024 * 1024) throw IOException("Not enough free storage")
                VideoStudioEngine.composition(video, audio, edit, VideoTrimEngine.duration(video), audio?.let(VideoTrimEngine::duration))
            }
            VideoTrimEngine.exportComposition(context, destination, composition, onProgress)
            val result = withContext(Dispatchers.IO) {
                check(destination.length() in 1..MAX_BYTES)
                VideoTrimEngine.duration(destination)
                java.io.RandomAccessFile(destination, "rw").use { it.fd.sync() }
                AlbumMedia(id, "Edited ${source.displayName.substringBeforeLast('.')}.mp4".take(200), "video/mp4",
                    destination.name, destination.length(), System.currentTimeMillis())
            }
            currentCoroutineContext().ensureActive(); complete = true
            return result
        } finally { if (!complete) withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { destination.delete() } }
    }

    override suspend fun trimVideo(source: AlbumMedia, trim: VideoTrim, onProgress: (Int?) -> Unit): AlbumMedia {
        require(source.isVideo) { "Choose a video" }
        val id = UUID.randomUUID().toString()
        val destination = File(directory, "$id.mp4")
        var complete = false
        try {
            withContext(Dispatchers.IO) {
                check(directory.mkdirs() || directory.isDirectory)
                trim.validateDuration(VideoTrimEngine.duration(file(source)))
                if (directory.usableSpace < file(source).length() + 32L * 1024 * 1024) throw IOException("Not enough free storage")
            }
            VideoTrimEngine.export(context, file(source), destination, trim, onProgress)
            val result = withContext(Dispatchers.IO) {
                check(destination.length() in 1..MAX_BYTES) { "Invalid trimmed output" }
                VideoTrimEngine.duration(destination)
                java.io.RandomAccessFile(destination, "rw").use { it.fd.sync() }
                AlbumMedia(id, "Trimmed ${source.displayName.substringBeforeLast('.')}.mp4".take(200),
                    "video/mp4", destination.name, destination.length(), System.currentTimeMillis())
            }
            currentCoroutineContext().ensureActive()
            complete = true
            return result
        } finally {
            if (!complete) withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { destination.delete() }
        }
    }

    override suspend fun editPhoto(source: AlbumMedia, edits: PhotoEdits): AlbumMedia = withContext(Dispatchers.IO) {
        require(!source.isVideo) { "Choose a photo" }
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Cannot create media storage")
        if (directory.usableSpace < 32L * 1024 * 1024) throw IOException("Not enough free storage")
        val id = UUID.randomUUID().toString()
        val destination = File(directory, "$id.jpg")
        var complete = false
        try {
            val decoded = PhotoEditorEngine.decode(file(source), 2048)
            try {
                currentCoroutineContext().ensureActive()
                val renderContext = currentCoroutineContext()
                val output = PhotoEditorEngine.render(decoded, edits) { renderContext.ensureActive() }
                try {
                    destination.outputStream().use {
                        if (!output.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it)) throw IOException("Cannot encode photo")
                        it.fd.sync()
                    }
                } finally { output.recycle() }
            } finally { decoded.recycle() }
            currentCoroutineContext().ensureActive()
            AlbumMedia(id, "Edited ${source.displayName.substringBeforeLast('.')}.jpg".take(200), "image/jpeg",
                destination.name, destination.length(), System.currentTimeMillis()).also { complete = true }
        } catch (error: OutOfMemoryError) {
            throw IOException("Not enough memory to edit this photo", error)
        } finally { if (!complete) destination.delete() }
    }

    override suspend fun importMedia(source: String): AlbumMedia = withContext(Dispatchers.IO) {
        val uri = Uri.parse(source)
        require(uri.scheme == "content") { "Choose media using the system picker" }
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: throw MediaImportException("Unknown media type")
        require(mime.startsWith("image/") || mime.startsWith("video/")) { "Choose a photo or video" }
        var displayName = "Imported memory"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameColumn >= 0) displayName = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() }?.take(200) ?: displayName
                val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn) && cursor.getLong(sizeColumn) > MAX_BYTES)
                    throw MediaImportException("Each item must be 500 MB or smaller")
            }
        }
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Cannot create media storage")
        val id = UUID.randomUUID().toString()
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            ?.takeIf { it.matches(Regex("[a-zA-Z0-9]+")) } ?: if (mime.startsWith("video/")) "mp4" else "jpg"
        val destination = File(directory, "$id.$extension")
        var committed = false
        try {
            var bytes = 0L
            var nextSpaceCheck = 0L
            resolver.openInputStream(uri)?.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > MAX_BYTES) throw MediaImportException("Each item must be 500 MB or smaller")
                        if (bytes >= nextSpaceCheck) {
                            if (directory.usableSpace < 32L * 1024 * 1024) throw MediaImportException("Not enough free storage")
                            nextSpaceCheck = bytes + 8L * 1024 * 1024
                        }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            } ?: throw IOException("Cannot read selected media")
            if (bytes == 0L) throw MediaImportException("The selected file is empty")
            if (mime.startsWith("image/")) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(destination.path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw MediaImportException("Unsupported or damaged photo")
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(destination.path)
                    if ((retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0) <= 0)
                        throw MediaImportException("Unsupported or damaged video")
                } finally { retriever.release() }
            }
            AlbumMedia(id, displayName, mime, destination.name, bytes, System.currentTimeMillis()).also { committed = true }
        } finally { if (!committed) destination.delete() }
    }

    override suspend fun delete(media: List<AlbumMedia>) = withContext(Dispatchers.IO) {
        media.forEach { file(it).delete() }
    }

    override suspend fun prune(referencedFiles: Set<String>) = withContext(Dispatchers.IO) {
        directory.listFiles()?.filter { it.isFile && it.name !in referencedFiles }?.forEach { it.delete() }
        Unit
    }

    override suspend fun clearCaptureStaging(albumIds: Set<String>) = withContext(Dispatchers.IO) {
        albumIds.forEach { id ->
            val staging = CaptureStaging.directory(context, id)
            staging.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
            staging.delete()
        }
    }

    companion object { const val MAX_BYTES = 500L * 1024 * 1024 }
}
