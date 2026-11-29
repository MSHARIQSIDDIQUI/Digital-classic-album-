package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.classicmoments.albums.*
import kotlin.math.max
import kotlin.math.min

internal object CutoutSceneRenderer {
    fun draw(canvas: Canvas, foreground: Bitmap, backdrop: Bitmap?, settings: PhotoCutout,
        width: Int, height: Int, pose: CutoutPose = CutoutPose(settings.placement.x, settings.placement.y, settings.placement.scale)) {
        val checkpoint = canvas.save()
        try {
            canvas.clipRect(0, 0, width, height)
            settings.background.argb?.let { canvas.drawColor(it) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (backdrop != null) {
                val scale = max(width.toFloat() / backdrop.width, height.toFloat() / backdrop.height) * settings.backdrop.zoom
                val w = backdrop.width * scale; val h = backdrop.height * scale
                val left = (width - w) / 2f + settings.backdrop.x * (w - width) / 2f
                val top = (height - h) / 2f + settings.backdrop.y * (h - height) / 2f
                canvas.drawBitmap(backdrop, null, RectF(left, top, left + w, top + h), paint)
            }
            canvas.translate(width / 2f + pose.x * width / 2f, height / 2f + pose.y * height / 2f)
            canvas.rotate(pose.rotation)
            canvas.scale(pose.scale, pose.scale)
            val fit = min(width.toFloat() / foreground.width, height.toFloat() / foreground.height)
            val w = foreground.width * fit; val h = foreground.height * fit
            canvas.drawBitmap(foreground, null, RectF(-w / 2, -h / 2, w / 2, h / 2), paint)
        } finally { canvas.restoreToCount(checkpoint) }
    }
    fun photo(foreground: Bitmap, backdrop: Bitmap?, settings: PhotoCutout): Bitmap {
        val output = Bitmap.createBitmap(foreground.width, foreground.height, Bitmap.Config.ARGB_8888)
        try { draw(Canvas(output), foreground, backdrop, settings, output.width, output.height); return output }
        catch (failure: Throwable) { output.recycle(); throw failure }
    }
    fun background(backdrop: Bitmap?, settings: PhotoCutout, width: Int, height: Int): Bitmap {
        val blank = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(output).drawColor(Color.WHITE)
            draw(Canvas(output), blank, backdrop, settings, width, height, CutoutPose(0f, 0f, 1f))
            return output
        } catch (failure: Throwable) { output.recycle(); throw failure }
        finally { blank.recycle() }
    }
    fun foregroundLayer(foreground: Bitmap, width: Int, height: Int): Bitmap {
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            draw(Canvas(output), foreground, null, PhotoCutout("layer.png"), width, height)
            return output
        } catch (failure: Throwable) { output.recycle(); throw failure }
    }
}
