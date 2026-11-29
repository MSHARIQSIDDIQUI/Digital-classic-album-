package com.classicmoments.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import com.classicmoments.albums.PhotoCutout
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

internal class CutoutBackgroundStorage(private val context: Context) {
    private val directory get() = File(context.cacheDir, "cutout-backgrounds").apply { check(mkdirs() || isDirectory) }
    fun file(name: String): File { PhotoCutout("validate.png", backgroundImageFileName = name); return File(directory, name) }
    suspend fun importPhoto(uri: Uri): File {
        var produced: File? = null
        var delivered = false
        try {
            val result = withContext(Dispatchers.IO) {
                require(uri.scheme == "content") { "Choose a background using the photo picker." }
                directory.listFiles()?.filter { it.isFile && System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
                val id = UUID.randomUUID().toString()
                val input = File(directory, "$id.input")
                val output = File(directory, "$id.jpg")
                var complete = false
                try {
                    context.contentResolver.openInputStream(uri)?.use { source -> input.outputStream().use { target ->
                        val bytes = ByteArray(64 * 1024); var total = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = source.read(bytes); if (count < 0) break
                            total += count
                            require(total <= 50L * 1024 * 1024) { "Choose a background photo up to 50 MB." }
                            check(directory.usableSpace > 32L * 1024 * 1024) { "Not enough free space for this background." }
                            target.write(bytes, 0, count)
                        }
                    } } ?: error("Cannot open this background photo.")
                    val decoded = PhotoEditorEngine.decode(input, 2048)
                    try {
                        val opaque = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(opaque).apply { drawColor(Color.WHITE); drawBitmap(decoded, 0f, 0f, null) }
                            output.outputStream().use { check(opaque.compress(Bitmap.CompressFormat.JPEG, 94, it)); it.fd.sync() }
                        } finally { opaque.recycle() }
                    } finally { decoded.recycle() }
                    currentCoroutineContext().ensureActive(); complete = true; produced = output; output
                } finally { input.delete(); if (!complete) output.delete() }
            }
            currentCoroutineContext().ensureActive(); delivered = true; return result
        } finally {
            if (!delivered) withContext(NonCancellable + Dispatchers.IO) { produced?.delete() }
        }
    }
}
