package com.classicmoments.studio

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.mlkit.common.MlKitException
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal interface PhotoBackgroundRemover {
    suspend fun isReady(): Boolean
    suspend fun download(onStatus: (String) -> Unit)
    suspend fun remove(source: File): File
}

internal class MlKitPhotoBackgroundRemover(private val context: Context) : PhotoBackgroundRemover {
    private fun client(): SubjectSegmenter {
        check(GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS) {
            "Google Play services is missing or needs updating. Update it, then retry. Other album tools still work."
        }
        return SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build())
    }
    override suspend fun isReady(): Boolean = withContext(Dispatchers.Main.immediate) {
        val segmenter = client()
        try { await(ModuleInstall.getClient(context).areModulesAvailable(segmenter)).areModulesAvailable() }
        catch (failure: ApiException) { throw IOException("Could not check the AI model. Check Google Play services and internet, then retry.", failure) }
        finally { runCatching { segmenter.close() } }
    }
    override suspend fun download(onStatus: (String) -> Unit) = withContext(Dispatchers.Main.immediate) {
        val segmenter = client()
        val installer = ModuleInstall.getClient(context)
        try {
            if (await(installer.areModulesAvailable(segmenter)).areModulesAvailable()) return@withContext
            onStatus("Requesting AI model download through Google Play services...")
            val request = ModuleInstallRequest.newBuilder().addApi(segmenter).build()
            // A successful request only starts installation; poll real availability before enabling processing.
            withTimeout(120_000) {
                await(installer.installModules(request))
                var seconds = 0
                while (!await(installer.areModulesAvailable(segmenter)).areModulesAvailable()) {
                    onStatus("Downloading or preparing AI model (${seconds}s). Keep internet connected.")
                    delay(2000); seconds += 2
                }
            }
            onStatus("AI model ready. Background removal can now run offline.")
        } catch (error: TimeoutCancellationException) {
            throw IOException("Model setup is taking longer than expected. Check internet and free storage, then retry. Google Play services may continue downloading.", error)
        } catch (failure: ApiException) {
            throw IOException("Could not download the AI model. Check internet, free storage and Google Play services, then retry.", failure)
        } finally { runCatching { segmenter.close() } }
    }
    // Bound peak bitmap/model memory if the tool is closed and quickly reopened during native work.
    override suspend fun remove(source: File): File = inference.withLock { removeImage(source) }

    private suspend fun removeImage(source: File): File {
        require(source.isFile) { "The source photo is missing." }
        val segmenter = withContext(Dispatchers.Main.immediate) { client() }
        var decoded: Bitmap? = null
        var result: Bitmap? = null
        var destination: File? = null
        var complete = false
        try {
            check(withContext(Dispatchers.Main.immediate) {
                await(ModuleInstall.getClient(context).areModulesAvailable(segmenter)).areModulesAvailable()
            }) { "Download the AI model first, then try removing the background again." }
            decoded = withContext(Dispatchers.IO) {
                PhotoCutoutFiles.prune(context)
                check(PhotoCutoutFiles.directory(context).usableSpace > 32L * 1024 * 1024) { "Free at least 32 MB to create a cutout." }
                PhotoEditorEngine.decode(source, 2048)
            }
            val input = checkNotNull(decoded)
            // ML Kit processing has no cancellation token. Do not recycle its input or close its client
            // until the native Task has finished, even if the UI is closed or rotated meanwhile.
            val segmentation = withContext(NonCancellable + Dispatchers.Main.immediate) {
                await(segmenter.process(InputImage.fromBitmap(input, 0)))
            }
            currentCoroutineContext().ensureActive()
            result = withContext(Dispatchers.Default) {
                PhotoCutoutRenderer.mask(input, checkNotNull(segmentation.foregroundConfidenceMask) { "AI returned no foreground mask." })
            }
            destination = PhotoCutoutFiles.file(context, "${UUID.randomUUID()}.png")
            val output = checkNotNull(destination)
            val cutout = checkNotNull(result)
            withContext(Dispatchers.IO) {
                output.outputStream().use { check(cutout.compress(Bitmap.CompressFormat.PNG, 100, it)); it.fd.sync() }
            }
            currentCoroutineContext().ensureActive()
            check(output.length() > 0) { "Could not encode the cutout PNG." }
            complete = true
            return output
        } catch (failure: MlKitException) {
            throw IOException("AI could not process this photo. Check model setup and Google Play services, then retry or choose another photo.", failure)
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) { runCatching { segmenter.close() } }
            result?.recycle(); decoded?.recycle()
            if (!complete) withContext(NonCancellable + Dispatchers.IO) { destination?.delete() }
        }
    }
    private companion object { val inference = Mutex() }

    private suspend fun <T> await(task: Task<T>): T = suspendCancellableCoroutine { continuation ->
        task.addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
            .addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
            .addOnCanceledListener { continuation.cancel() }
    }
}
