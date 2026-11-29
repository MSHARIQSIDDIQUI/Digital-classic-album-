package com.classicmoments.studio

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException

/** Stage one independent batch; never expose album storage or delete original media. */
internal object AlbumShare {
    suspend fun prepare(context: Context, items: List<Pair<AlbumMedia, File>>): Intent = withContext(Dispatchers.IO) {
        require(items.isNotEmpty()) { "Select at least one memory." }
        require(items.all { it.second.isFile }) { "A selected private copy is missing. Reimport it or deselect it." }
        val folder = File(context.cacheDir, "album-shares").apply { check(mkdirs() || isDirectory) }
        folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
        val bytes = items.fold(0L) { total, item -> Math.addExact(total, item.second.length()) }
        if (bytes > folder.usableSpace - 32L * 1024 * 1024) throw IOException("Not enough free space to prepare this selection. Share fewer items.")
        val staged = mutableListOf<File>()
        try {
            val uris = ArrayList<android.net.Uri>()
            for ((media, source) in items) {
                currentCoroutineContext().ensureActive()
                val target = File(folder, PhotoExport.name(media))
                staged += target
                source.inputStream().use { input -> target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                } }
                check(target.length() == source.length()) { "Copy incomplete. Try again." }
                uris += FileProvider.getUriForFile(context, "${context.packageName}.albumshares", target)
            }
            currentCoroutineContext().ensureActive()
            val types = items.map { it.first.mimeType }.distinct()
            val mime = when {
                types.size == 1 -> types.first()
                types.all { it.startsWith("image/") } -> "image/*"
                types.all { it.startsWith("video/") } -> "video/*"
                else -> "*/*"
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = ClipData.newUri(context.contentResolver, "Album memories", uris.first()).apply {
                    uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (error: Exception) {
            staged.forEach { it.delete() }
            throw error
        }
    }
}
