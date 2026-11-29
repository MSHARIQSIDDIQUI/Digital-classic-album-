package com.classicmoments.studio

import android.graphics.*
import android.view.View
import android.view.ViewGroup
import android.view.TextureView
import com.classicmoments.albums.CameraLook
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

internal object CameraFilterEngine {
    /** Apply to the TextureView's own layer; no SurfaceView tint or camera rebind is involved. */
    fun preview(view: View, look: CameraLook) {
        when (view) {
            is TextureView -> {
                val paint = if (look == CameraLook.ORIGINAL) null else Paint().apply { colorFilter = ColorMatrixColorFilter(look.matrix()) }
                view.setLayerPaint(paint); view.invalidate()
            }
            is ViewGroup -> for (index in 0 until view.childCount) preview(view.getChildAt(index), look)
        }
    }
    internal fun render(source: Bitmap, look: CameraLook): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(look.matrix()) }
            Canvas(result).drawBitmap(source, 0f, 0f, paint); return result
        } catch (failure: Throwable) { result.recycle(); throw failure }
    }
    suspend fun filteredCopy(source: File, look: CameraLook): File? = withContext(Dispatchers.IO) {
        if (look == CameraLook.ORIGINAL) return@withContext null
        require(source.isFile && CameraLook.fromCaptureName(source.name) == look)
        val target = File(source.parentFile, CameraLook.filteredName(source.name))
        if (target.isFile && target.length() > 0) return@withContext target
        val work = File(source.parentFile, "Filter-work-${UUID.randomUUID()}.jpg")
        var complete = false
        try {
            check(source.parentFile!!.usableSpace > 48L * 1024 * 1024) { "Not enough storage for a filtered copy" }
            val original = PhotoEditorEngine.decode(source, 2048)
            try {
                currentCoroutineContext().ensureActive()
                val output = render(original, look)
                try { work.outputStream().use { stream -> check(output.compress(Bitmap.CompressFormat.JPEG, 94, stream)); stream.fd.sync() } }
                finally { output.recycle() }
            } finally { original.recycle() }
            currentCoroutineContext().ensureActive()
            // Replace only this capture's own staged derivative, never the source or an album file.
            java.nio.file.Files.move(work.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            complete = true; target
        } finally { if (!complete) work.delete() }
    }
}
