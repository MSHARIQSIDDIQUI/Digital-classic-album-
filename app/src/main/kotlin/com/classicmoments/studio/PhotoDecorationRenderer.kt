package com.classicmoments.studio

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.classicmoments.albums.*
import kotlin.math.ceil
import kotlin.math.min

/** Decorations use final cropped-image coordinates; preview and export call the same code. */
internal object PhotoDecorationRenderer {
    fun draw(canvas: Canvas, width: Int, height: Int, edits: PhotoEdits) {
        val shortEdge = min(width, height).toFloat()
        val border = if (edits.frame == PhotoFrame.NONE) 0f else (shortEdge * edits.frameWidth).coerceAtLeast(1f)
        if (border > 0f) {
            val paint = Paint().apply { color = edits.frame.argb.toInt() }
            canvas.drawRect(0f, 0f, width.toFloat(), border, paint)
            canvas.drawRect(0f, height - border, width.toFloat(), height.toFloat(), paint)
            canvas.drawRect(0f, 0f, border, height.toFloat(), paint)
            canvas.drawRect(width - border, 0f, width.toFloat(), height.toFloat(), paint)
        }
        val text = edits.overlayText.trim()
        if (text.isEmpty()) return
        val padding = shortEdge * 0.04f
        val inset = border + padding
        val availableWidth = (width - inset * 2).toInt().coerceAtLeast(1)
        val availableHeight = (height - inset * 2).coerceAtLeast(1f)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = edits.textColor.argb.toInt()
            typeface = Typeface.DEFAULT_BOLD
            textSize = (shortEdge * edits.textSize).coerceAtLeast(1f)
        }
        fun buildTextLayout(): StaticLayout {
            val textWidth = ceil(Layout.getDesiredWidth(text, paint).toDouble()).toInt().coerceIn(1, availableWidth)
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
        }
        var layout = buildTextLayout()
        while (layout.height > availableHeight && paint.textSize > 1f) {
            paint.textSize = (paint.textSize * 0.85f).coerceAtLeast(1f)
            layout = buildTextLayout()
        }
        val x = inset + (availableWidth - layout.width).coerceAtLeast(0) * edits.textX
        val y = inset + (availableHeight - layout.height).coerceAtLeast(0f) * edits.textY
        canvas.save()
        try {
            canvas.clipRect(border, border, width - border, height - border)
            if (edits.textBacking) {
                val backdrop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 0, 0, 0) }
                canvas.drawRoundRect(x - padding / 2, y - padding / 2, x + layout.width + padding / 2,
                    y + layout.height + padding / 2, padding / 3, padding / 3, backdrop)
            }
            canvas.translate(x, y)
            layout.draw(canvas)
        } finally { canvas.restore() }
    }
}
