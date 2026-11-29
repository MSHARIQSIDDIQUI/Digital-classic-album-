package com.classicmoments.studio

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import java.util.UUID

internal class LocalAlbumBackupStore(private val context: Context,
    private val media: LocalMediaStorage = LocalMediaStorage(context),
    private val music: LocalAlbumMusicStorage = LocalAlbumMusicStorage(context)) : AlbumBackupStore {
    private fun reporter(callback: (BackupProgress) -> Unit): (BackupProgress) -> Unit {
        var last = 0L; var phase = ""
        return { value -> val now = System.nanoTime()
            if (value.phase != phase || now - last > 100_000_000 || value.completed == value.total) {
                phase = value.phase; last = now; callback(value)
            }
        }
    }
    override suspend fun write(album: Album, destination: String, progress: (BackupProgress) -> Unit) {
        val uri = Uri.parse(destination); require(uri.scheme == "content")
        var complete = false
        try {
            withContext(Dispatchers.IO) {
                val coroutine = currentCoroutineContext(); val report = reporter(progress)
                context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                    AlbumArchive.write(album, AlbumArchive.payloads(album, media::file, music::file), output,
                        { coroutine.ensureActive() }, report)
                } ?: error("Cannot open the selected backup destination.")
            }
            currentCoroutineContext().ensureActive(); complete = true
        } finally {
            if (!complete) withContext(NonCancellable + Dispatchers.IO) {
                // The URI comes only from this feature's CreateDocument picker; never delete the input backup.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            }
        }
    }
    override suspend fun restore(source: String, progress: (BackupProgress) -> Unit): Album {
        val uri = Uri.parse(source); require(uri.scheme == "content")
        var prepared: Album? = null; var delivered = false
        try {
            val restored = withContext(Dispatchers.IO) {
                val root = File(context.cacheDir, "album-backup-work").apply { check(mkdirs() || isDirectory) }
                prune(root)
                val work = File(root, UUID.randomUUID().toString()); require(work.mkdirs()); active.add(work.absolutePath)
                val input = File(work, "input.zip"); val stage = File(work, "files")
                val moved = mutableListOf<File>(); var complete = false
                val coroutine = currentCoroutineContext(); val report = reporter(progress)
                try {
                    check(stage.mkdirs())
                    var reportedSize = 0L
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst() && !cursor.isNull(0)) reportedSize = cursor.getLong(0).coerceAtLeast(0)
                    }
                    require(reportedSize <= AlbumArchive.MAX_ARCHIVE) { "Backup is too large." }
                    var copied = 0L
                    context.contentResolver.openInputStream(uri)?.use { sourceStream -> input.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024); var nextSpaceCheck = 0L
                        while (true) {
                            coroutine.ensureActive(); val count = sourceStream.read(buffer); if (count < 0) break
                            copied += count; require(copied <= AlbumArchive.MAX_ARCHIVE) { "Backup is too large." }
                            if (copied >= nextSpaceCheck) { check(work.usableSpace > 32L * 1024 * 1024) { "Not enough free space to read backup." }; nextSpaceCheck = copied + 8L * 1024 * 1024 }
                            output.write(buffer, 0, count); report(BackupProgress("Reading backup", copied, reportedSize))
                        }
                        output.fd.sync()
                    } } ?: error("Cannot open the selected backup.")
                    val data = AlbumArchive.restore(input, stage, { coroutine.ensureActive() }, report)
                    report(BackupProgress("Checking restored media"))
                    data.album.media.forEach { item ->
                        coroutine.ensureActive(); val file = File(stage, item.fileName)
                        if (item.isVideo) validateVideo(file) else {
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(file.path, bounds)
                            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Backup contains an unsupported photo." }
                        }
                    }
                    data.album.music?.let { track ->
                        val reader = MediaMetadataRetriever()
                        try { reader.setDataSource(File(stage, track.fileName).path)
                            require(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" &&
                                (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0) { "Backup contains unsupported music." }
                        } finally { reader.release() }
                    }
                    val targets = data.album.media.map { File(stage, it.fileName) to media.file(it) } +
                        listOfNotNull(data.album.music?.let { File(stage, it.fileName) to music.file(it) })
                    for ((from, target) in targets) {
                        coroutine.ensureActive(); check(target.parentFile!!.mkdirs() || target.parentFile!!.isDirectory)
                        Files.move(from.toPath(), target.toPath()); moved += target
                    }
                    coroutine.ensureActive(); prepared = data.album; complete = true; data.album
                } finally {
                    if (!complete) moved.forEach { it.delete() }
                    stage.listFiles()?.forEach { it.delete() }; stage.delete(); input.delete(); work.delete(); active.remove(work.absolutePath)
                }
            }
            currentCoroutineContext().ensureActive(); delivered = true; return restored
        } finally { if (!delivered) withContext(NonCancellable) { prepared?.let { discard(it) } } }
    }
    private fun prune(root: File) {
        root.listFiles()?.filter { it.isDirectory && it.absolutePath !in active &&
            it.name.matches(Regex("[a-f0-9-]{36}")) && System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { old ->
            val files = File(old, "files"); files.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
            files.delete(); File(old, "input.zip").delete(); old.delete()
        }
    }
    private companion object { val active = java.util.concurrent.ConcurrentHashMap.newKeySet<String>() }
    private fun validateVideo(file: File) {
        val reader = MediaMetadataRetriever()
        try { reader.setDataSource(file.path)
            require((reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0) > 0 &&
                (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0) { "Backup contains an unsupported video." }
        } finally { reader.release() }
    }
    override suspend fun discard(album: Album) = withContext(Dispatchers.IO) {
        album.media.forEach { media.file(it).delete() }; album.music?.let { music.file(it).delete() }; Unit
    }
}
