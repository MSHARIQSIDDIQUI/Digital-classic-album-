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
import java.io.File
import java.io.IOException
import java.util.UUID

internal object PhotoExport {
    fun name(media: AlbumMedia): String = "ClassicMoments_${UUID.randomUUID()}.${media.fileName.substringAfterLast('.')}"

    fun write(context: Context, source: File, target: Uri) {
        require(source.isFile) { "The private photo is missing." }
        context.contentResolver.openOutputStream(target, "w")?.use { output ->
            source.inputStream().use { it.copyTo(output) }
        } ?: throw IOException("Cannot open the selected destination.")
    }

    @androidx.annotation.RequiresApi(29)
    fun saveToGallery(context: Context, source: File, media: AlbumMedia): Uri {
        require(!media.isVideo)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name(media))
            put(MediaStore.Images.Media.MIME_TYPE, media.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Classic Moments Studio")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Cannot create a gallery photo.")
        try {
            write(context, source, uri)
            check(resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) == 1)
            return uri
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    fun share(context: Context, source: File, media: AlbumMedia): Intent {
        require(!media.isVideo && source.isFile)
        val folder = File(context.cacheDir, "photo-shares").apply { check(mkdirs() || isDirectory) }
        // Keep recent files so a receiving app can finish reading an earlier share.
        folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }
            ?.forEach { it.delete() }
        val copy = File(folder, name(media))
        try { source.inputStream().use { input -> copy.outputStream().use { input.copyTo(it) } } }
        catch (error: Exception) { copy.delete(); throw error }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.photoexports", copy)
        return Intent(Intent.ACTION_SEND).apply {
            type = media.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "Photo", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
