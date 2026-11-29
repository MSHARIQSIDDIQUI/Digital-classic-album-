package com.classicmoments.studio

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.webkit.MimeTypeMap
import com.classicmoments.albums.CreativeReference
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

internal class CreativeReferenceStorage(private val context: Context) {
    private val directory = File(context.cacheDir, "creative-references")
    fun file(reference: CreativeReference) = File(directory, reference.fileName)
    suspend fun importReference(uri: Uri): CreativeReference {
        var produced: File? = null; var delivered = false
        try {
            val reference = withContext(Dispatchers.IO) {
                check(directory.mkdirs() || directory.isDirectory)
                require(uri.scheme == "content") { "Choose a reference with the file picker." }
                directory.listFiles()?.filter { it.isFile && System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
                val mime = context.contentResolver.getType(uri)?.lowercase()
                val knownImage = mime?.startsWith("image/") == true
                require(mime == null || knownImage || mime.startsWith("video/")) { "Choose an image or video reference." }
                val id = UUID.randomUUID().toString(); val input = File(directory, "$id.input")
                var output: File? = null; var complete = false
                try {
                    context.contentResolver.openInputStream(uri)?.use { source -> input.outputStream().use { target ->
                        val bytes = ByteArray(64 * 1024); var total = 0L; var nextSpaceCheck = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = source.read(bytes); if (count < 0) break
                            total += count
                            require(total <= (if (knownImage) 50L else 500L) * 1024 * 1024) { "Reference limit: 50 MB per image or 500 MB per video." }
                            if (total >= nextSpaceCheck) {
                                check(directory.usableSpace > 32L * 1024 * 1024) { "Free at least 32 MB for this reference." }
                                nextSpaceCheck = total + 8L * 1024 * 1024
                            }
                            target.write(bytes, 0, count)
                        }
                        target.fd.sync()
                    } } ?: error("This reference cannot be opened.")
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(input.path, bounds)
                    val image = knownImage || (mime == null && bounds.outWidth > 0)
                    val result = if (image) {
                        require(input.length() <= 50L * 1024 * 1024) { "Choose an image up to 50 MB." }
                        val target = File(directory, "$id.jpg").also { output = it }
                        val decoded = PhotoEditorEngine.decode(input, 2048)
                        try {
                            val opaque = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(opaque).apply { drawColor(Color.WHITE); drawBitmap(decoded, 0f, 0f, null) }
                                target.outputStream().use { check(opaque.compress(Bitmap.CompressFormat.JPEG, 94, it)); it.fd.sync() }
                            } finally { opaque.recycle() }
                        } finally { decoded.recycle() }
                        CreativeReference(target.name, "image/jpeg")
                    } else {
                        val reader = MediaMetadataRetriever()
                        try {
                            reader.setDataSource(input.path)
                            require((reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0) > 0 &&
                                (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0) {
                                "Unsupported or damaged reference video."
                            }
                        } finally { reader.release() }
                        val type = mime ?: "video/mp4"
                        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
                            ?.takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "mp4"
                        val target = File(directory, "$id.$extension").also { output = it }
                        check(input.renameTo(target)) { "Could not stage the reference video." }
                        CreativeReference(target.name, type)
                    }
                    currentCoroutineContext().ensureActive(); produced = output; complete = true; result
                } finally { input.delete(); if (!complete) output?.delete() }
            }
            currentCoroutineContext().ensureActive(); delivered = true; return reference
        } finally { if (!delivered) withContext(NonCancellable + Dispatchers.IO) { produced?.delete() } }
    }
}
