package com.classicmoments.studio

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.*
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object CutoutAnimationEngine {
    suspend fun export(context: Context, foreground: File, backdrop: File?, settings: PhotoCutout,
        animation: CutoutAnimation, output: File, onProgress: (Int?) -> Unit) {
        require(foreground.isFile && (backdrop == null || backdrop.isFile)) { "A scene image is missing. Choose it again." }
        require(backdrop != null || settings.background != CutoutBackground.TRANSPARENT) { "Choose a background photo or solid color for MP4." }
        val scratch = File(context.cacheDir, "cutout-animation-inputs/${UUID.randomUUID()}")
        var layer: Bitmap? = null
        var ownedByPipeline = false
        try {
            val composition = withContext(Dispatchers.IO) {
                check(scratch.mkdirs() || scratch.isDirectory)
                check(output.parentFile!!.mkdirs() || output.parentFile!!.isDirectory)
                check(output.parentFile!!.usableSpace > 64L * 1024 * 1024) { "Free at least 64 MB for animation export." }
                val cutout = PhotoEditorEngine.decode(foreground, 1280)
                var background: Bitmap? = null
                try {
                    background = backdrop?.let { PhotoEditorEngine.decode(it, 1280) }
                    val width = max(2, (cutout.width / 2f).roundToInt() * 2)
                    val height = max(2, (cutout.height / 2f).roundToInt() * 2)
                    require(minOf(width, height) >= 64) { "This photo is too small or narrow for MP4. Save a PNG or use a larger/cropped photo." }
                    val base = CutoutSceneRenderer.background(background, settings, width, height)
                    val baseFile = File(scratch, "background.png")
                    try { baseFile.outputStream().use { check(base.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
                    finally { base.recycle() }
                    val foregroundLayer = CutoutSceneRenderer.foregroundLayer(cutout, width, height).also { layer = it }
                    val overlay = object : BitmapOverlay() {
                        override fun getBitmap(presentationTimeUs: Long): Bitmap = foregroundLayer
                        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                            val pose = animation.pose(settings.placement, presentationTimeUs / (animation.seconds * 1_000_000f))
                            return StaticOverlaySettings.Builder().setOverlayFrameAnchor(0f, 0f)
                                .setBackgroundFrameAnchor(pose.x, -pose.y).setScale(pose.scale, pose.scale)
                                .setRotationDegrees(-pose.rotation).build()
                        }
                        override fun release() { try { super.release() } finally { foregroundLayer.recycle() } }
                    }
                    val input = MediaItem.Builder().setUri(Uri.fromFile(baseFile)).setImageDurationMs(animation.seconds * 1000L).build()
                    val item = EditedMediaItem.Builder(input).setFrameRate(24).setRemoveAudio(true)
                        .setEffects(Effects(emptyList(), listOf(OverlayEffect(listOf(overlay))))).build()
                    Composition.Builder(EditedMediaItemSequence.Builder(item).build()).build()
                } finally { background?.recycle(); cutout.recycle() }
            }
            currentCoroutineContext().ensureActive()
            ownedByPipeline = true
            VideoTrimEngine.exportComposition(context, output, composition, onProgress)
        } finally {
            // The GL overlay releases its bitmap after the pipeline stops. If startup fails before
            // GL ownership, reclaim it here; otherwise GC also covers an uninitialized pipeline.
            if (!ownedByPipeline) layer?.recycle()
            withContext(NonCancellable + Dispatchers.IO) { scratch.listFiles()?.forEach { it.delete() }; scratch.delete() }
        }
    }
}
