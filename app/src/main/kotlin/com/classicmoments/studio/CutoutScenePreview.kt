package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.min

private class CutoutPreviewImages(val foreground: Bitmap, val background: Bitmap?) {
    fun close() { background?.recycle(); foreground.recycle() }
}

/** Preview shares the still renderer and motion math with PNG/MP4 export. */
@Composable
internal fun CutoutScenePreview(foreground: File, background: File?, settings: PhotoCutout, pose: CutoutPose, modifier: Modifier) {
    var images by remember(foreground.path, background?.path) { mutableStateOf<CutoutPreviewImages?>(null) }
    var error by remember(foreground.path, background?.path) { mutableStateOf<String?>(null) }
    LaunchedEffect(foreground.path, background?.path) {
        var pending: CutoutPreviewImages? = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                val cutout = PhotoEditorEngine.decode(foreground, 1024)
                try { CutoutPreviewImages(cutout, background?.let { PhotoEditorEngine.decode(it, 1024) }).also { pending = it } }
                catch (failure: Throwable) { cutout.recycle(); throw failure }
            }
            currentCoroutineContext().ensureActive(); images = loaded; pending = null
        } catch (canceled: CancellationException) { throw canceled }
        catch (_: OutOfMemoryError) { error = "Not enough memory for this preview. Choose a smaller background." }
        catch (_: Exception) { error = "Preview unavailable. Choose the background again or run removal again." }
        finally { pending?.close() }
    }
    DisposableEffect(images) { val owned = images; onDispose { owned?.close() } }
    Box(modifier.testTag("cutout-scene-preview").semantics { contentDescription = "Cutout composition preview" }, contentAlignment = Alignment.Center) {
        val scene = images
        if (scene == null) Text(error ?: "Preparing scene preview...")
        else Canvas(Modifier.fillMaxSize()) {
            val w = scene.foreground.width; val h = scene.foreground.height
            val fit = min(size.width / w, size.height / h)
            drawIntoCanvas { draw ->
                val canvas = draw.nativeCanvas; val checkpoint = canvas.save()
                try {
                    canvas.translate((size.width - w * fit) / 2, (size.height - h * fit) / 2)
                    canvas.scale(fit, fit); canvas.clipRect(0, 0, w, h)
                    if (settings.background.argb == null && scene.background == null) {
                        val tile = 16f / fit.coerceAtLeast(0.01f)
                        val paint = Paint(); var y = 0
                        while (y * tile < h) { var x = 0; while (x * tile < w) {
                            paint.color = if ((x + y) % 2 == 0) android.graphics.Color.WHITE else 0xFFD5D5D5.toInt()
                            canvas.drawRect(x * tile, y * tile, (x + 1) * tile, (y + 1) * tile, paint); x++
                        }; y++ }
                    }
                    CutoutSceneRenderer.draw(canvas, scene.foreground, scene.background, settings, w, h, pose)
                } finally { canvas.restoreToCount(checkpoint) }
            }
        }
    }
}
