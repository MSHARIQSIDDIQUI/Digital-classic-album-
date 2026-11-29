package com.classicmoments.studio

import android.content.Context
import android.graphics.*
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

internal object CutoutRepairEngine {
    fun draw(canvas: Canvas, original: Bitmap, cutout: Bitmap, strokes: List<RepairStroke>) {
        require(original.width == cutout.width && original.height == cutout.height)
        canvas.drawBitmap(cutout, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        for (stroke in strokes) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                strokeWidth = 2 * stroke.radius * minOf(original.width, original.height)
                if (stroke.mode == RepairMode.RESTORE) {
                    shader = BitmapShader(original, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
                } else xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            val first = stroke.points.first(); val radius = paint.strokeWidth / 2
            if (stroke.points.size == 1) {
                paint.style = Paint.Style.FILL; canvas.drawCircle(first.x * original.width, first.y * original.height, radius, paint)
            } else {
                val path = Path().apply { moveTo(first.x * original.width, first.y * original.height)
                    stroke.points.drop(1).forEach { lineTo(it.x * original.width, it.y * original.height) } }
                canvas.drawPath(path, paint)
            }
        }
    }
    fun render(original: Bitmap, cutout: Bitmap, strokes: List<RepairStroke>): Bitmap {
        require(strokes.size <= CutoutRepair.MAX_STROKES)
        val output = Bitmap.createBitmap(cutout.width, cutout.height, Bitmap.Config.ARGB_8888)
        try { draw(Canvas(output), original, cutout, strokes); return output }
        catch (failure: Throwable) { output.recycle(); throw failure }
    }
    suspend fun save(context: Context, source: File, draft: File, strokes: List<RepairStroke>): File {
        require(strokes.isNotEmpty())
        var produced: File? = null; var delivered = false
        try {
            val result = withContext(Dispatchers.IO) {
                require(source.isFile && draft.isFile) { "Source or cutout is missing. Run background removal again." }
                check(PhotoCutoutFiles.directory(context).usableSpace > 32L * 1024 * 1024) { "Free at least 32 MB to apply corrections." }
                val original = PhotoEditorEngine.decode(source, 2048)
                try {
                    val input = PhotoEditorEngine.decode(draft, 2048)
                    try {
                        require(original.width == input.width && original.height == input.height) { "Photo dimensions changed. Run background removal again before correcting." }
                        val output = render(original, input, strokes)
                        try {
                            val target = PhotoCutoutFiles.file(context, "${UUID.randomUUID()}.png"); produced = target
                            currentCoroutineContext().ensureActive()
                            target.outputStream().use { check(output.compress(Bitmap.CompressFormat.PNG, 100, it)); it.fd.sync() }
                            currentCoroutineContext().ensureActive(); target
                        } finally { output.recycle() }
                    } finally { input.recycle() }
                } finally { original.recycle() }
            }
            currentCoroutineContext().ensureActive(); delivered = true; return result
        } finally { if (!delivered) withContext(NonCancellable + Dispatchers.IO) { produced?.delete() } }
    }
}
