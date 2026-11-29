package com.classicmoments.studio

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.classicmoments.albums.EventStory
import com.classicmoments.albums.StoryTemplate

internal object StoryTitleRenderer {
    fun render(story: EventStory, closing: Boolean, portrait: Boolean, maxEdge: Int = 1280): Bitmap {
        val width = if (portrait) 720 else 1280
        val height = if (portrait) 1280 else 720
        require(maxEdge in 160..1280)
        val ratio = minOf(1f, maxEdge / 1280f)
        val image = Bitmap.createBitmap((width * ratio).toInt().coerceAtLeast(1), (height * ratio).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            canvas.scale(image.width.toFloat() / width, image.height.toFloat() / height)
            val style = story.template
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(style.backgroundStart, style.backgroundEnd), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null; paint.color = style.accent; paint.strokeWidth = 2f
            val margin = if (portrait) 64f else 120f
            when (style) {
                StoryTemplate.CLASSIC -> {
                    canvas.drawLine(margin, height * .2f, width - margin, height * .2f, paint)
                    canvas.drawLine(margin, height * .8f, width - margin, height * .8f, paint)
                }
                StoryTemplate.WEDDING -> {
                    paint.style = Paint.Style.STROKE
                    canvas.drawRect(32f, 32f, width - 32f, height - 32f, paint)
                    paint.strokeWidth = 1f; canvas.drawRect(44f, 44f, width - 44f, height - 44f, paint)
                    paint.style = Paint.Style.FILL
                    for (y in listOf(height * .18f, height * .82f)) {
                        canvas.drawLine(width * .38f, y, width * .62f, y, paint)
                        val saved = canvas.save(); canvas.rotate(45f, width / 2f, y)
                        canvas.drawRect(width / 2f - 6, y - 6, width / 2f + 6, y + 6, paint); canvas.restoreToCount(saved)
                    }
                }
                StoryTemplate.BIRTHDAY -> {
                    val colors = intArrayOf(style.accent, 0xFFEF8EAE.toInt(), 0xFF91D5C8.toInt())
                    repeat(24) { index ->
                        paint.color = colors[index % colors.size]
                        val x = width * (.07f + .86f * ((index * 37 % 101) / 100f))
                        val y = height * (if (index < 12) .06f + (index % 4) * .035f else .82f + (index % 4) * .035f)
                        val saved = canvas.save(); canvas.rotate((index * 31).toFloat(), x, y)
                        if (index % 2 == 0) canvas.drawCircle(x, y, 4f + index % 3, paint)
                        else canvas.drawRoundRect(x - 3, y - 9, x + 3, y + 9, 2f, 2f, paint)
                        canvas.restoreToCount(saved)
                    }
                }
                StoryTemplate.FAMILY -> {
                    paint.color = 0x88FFFFFF.toInt()
                    canvas.drawRoundRect(margin / 2, height * .16f, width - margin / 2, height * .84f, 28f, 28f, paint)
                    paint.color = style.accent; paint.strokeWidth = 3f
                    canvas.drawLine(margin, height * .21f, width - margin, height * .21f, paint)
                    canvas.drawLine(margin, height * .79f, width - margin, height * .79f, paint)
                    for (x in listOf(margin, width - margin)) {
                        canvas.drawOval(x - 14, height * .21f - 7, x + 14, height * .21f + 7, paint)
                        canvas.drawOval(x - 14, height * .79f - 7, x + 14, height * .79f + 7, paint)
                    }
                }
            }
            val textWidth = (width - margin * 2).toInt()
            fun layout(text: String, size: Float, color: Int, serif: Boolean, lines: Int) =
                StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = size; this.color = color
                    typeface = Typeface.create(if (serif) "serif" else "sans-serif", Typeface.NORMAL)
                }, textWidth).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
                    .setMaxLines(lines).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            val eyebrow = layout(if (closing) style.closingLabel else style.openingLabel, 23f, style.accent, false, 1)
            fun fitted(text: String, size: Float, color: Int, serif: Boolean, lines: Int): StaticLayout {
                var font = size
                var textLayout = layout(text, font, color, serif, lines)
                while (font > 18f && textLayout.lineCount > 0 && textLayout.getEllipsisCount(textLayout.lineCount - 1) > 0) {
                    font -= 2f; textLayout = layout(text, font, color, serif, lines)
                }
                return textLayout
            }
            val title = fitted(if (closing) story.closing else story.title, if (portrait) 60f else 66f,
                style.titleColor, style.serif, if (portrait) 5 else 3)
            val subtitle = fitted(if (closing) story.title else story.subtitle, 28f, style.bodyColor, false, 3)
            val blockHeight = eyebrow.height + title.height + subtitle.height + 72f
            var top = (height - blockHeight) / 2f
            for ((text, gap) in listOf(eyebrow to 28f, title to 44f, subtitle to 0f)) {
                val checkpoint = canvas.save()
                canvas.translate(margin, top); text.draw(canvas); canvas.restoreToCount(checkpoint)
                top += text.height + gap
            }
            return image
        } catch (failure: Throwable) { image.recycle(); throw failure }
    }
}
