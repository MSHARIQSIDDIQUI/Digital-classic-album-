package com.classicmoments.studio

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.io.OutputStream

internal object VideoExport {
    private suspend fun copy(source: File, output: OutputStream) {
        require(source.isFile) { "The private video is missing." }
        source.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
            }
        }
    }

    suspend fun write(context: Context, source: File, target: Uri) = withContext(Dispatchers.IO) {
        require(source.isFile)
        context.contentResolver.openOutputStream(target, "w")?.use { copy(source, it) }
            ?: throw IOException("Cannot open the selected destination.")
    }

    @androidx.annotation.RequiresApi(29)
    suspend fun saveToGallery(context: Context, source: File, media: AlbumMedia): Uri = withContext(Dispatchers.IO) {
        require(media.isVideo && source.isFile)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, PhotoExport.name(media))
            put(MediaStore.Video.Media.MIME_TYPE, media.mimeType)
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Classic Moments Studio")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Cannot create a gallery video.")
        try {
            write(context, source, uri)
            currentCoroutineContext().ensureActive()
            check(resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) == 1)
            uri
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    suspend fun share(context: Context, source: File, media: AlbumMedia): Intent = withContext(Dispatchers.IO) {
        require(media.isVideo && source.isFile)
        val folder = File(context.cacheDir, "video-shares").apply { check(mkdirs() || isDirectory) }
        folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
        if (folder.usableSpace < source.length() + 32L * 1024 * 1024) throw IOException("Not enough space to prepare video sharing")
        val staged = File(folder, PhotoExport.name(media))
        var complete = false
        try {
            staged.outputStream().use { copy(source, it) }
            currentCoroutineContext().ensureActive()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.videoexports", staged)
            Intent(Intent.ACTION_SEND).apply {
                type = media.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, "Video", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.also { complete = true }
        } finally { if (!complete) staged.delete() }
    }
}
