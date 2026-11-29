package com.classicmoments.studio

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.Effect
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.Size
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import com.classicmoments.albums.*
import kotlin.math.roundToInt

/** One bounded transparent canvas, rerendered only when the active caption changes. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class VideoCaptionOverlay(private val captions: List<VideoCaption>) : BitmapOverlay() {
    private var image: Bitmap? = null
    private var settings: OverlaySettings = StaticOverlaySettings.Builder().build()
    private var current = -2
    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        image?.recycle()
        val ratio = minOf(1f, 1280f / maxOf(videoSize.width, videoSize.height))
        val width = (videoSize.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (videoSize.height * ratio).roundToInt().coerceAtLeast(1)
        image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888); current = -2
        settings = StaticOverlaySettings.Builder().setScale(videoSize.width.toFloat() / width, videoSize.height.toFloat() / height).build()
    }
    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val result = checkNotNull(image)
        val index = captions.indexOfFirst { it.visibleAt(presentationTimeUs / 1000) }
        if (index != current) { render(result, captions.getOrNull(index)); current = index }
        return result
    }
    override fun getOverlaySettings(presentationTimeUs: Long) = settings
    override fun release() { try { super.release() } finally { image?.recycle(); image = null } }
    companion object {
        fun effects(captions: List<VideoCaption>): List<Effect> = if (captions.isEmpty()) emptyList()
            else listOf(OverlayEffect(listOf(VideoCaptionOverlay(captions))))
        internal fun render(image: Bitmap, caption: VideoCaption?) {
            image.eraseColor(Color.TRANSPARENT); if (caption == null) return
            val canvas = Canvas(image); val width = image.width.toFloat(); val height = image.height.toFloat()
            val margin = width * .07f; val padding = minOf(width, height) * .025f
            val textWidth = (width - 2 * margin - 2 * padding).toInt().coerceAtLeast(1)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = caption.color.argb; textSize = minOf(width, height) * caption.size.fraction
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            fun layout() = StaticLayout.Builder.obtain(caption.text, 0, caption.text.length, paint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
            var text = layout()
            while (text.height > height * .28f && paint.textSize > 2f) { paint.textSize *= .9f; text = layout() }
            val boxHeight = text.height + padding * 2
            val top = when (caption.position) {
                CaptionPosition.TOP -> height * .07f
                CaptionPosition.CENTER -> (height - boxHeight) / 2
                CaptionPosition.BOTTOM -> height * .93f - boxHeight
            }.coerceAtLeast(0f)
            canvas.drawRoundRect(margin, top, width - margin, top + boxHeight, padding, padding,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC0000000.toInt() })
            val saved = canvas.save(); canvas.translate(margin + padding, top + padding); text.draw(canvas); canvas.restoreToCount(saved)
        }
    }
}
