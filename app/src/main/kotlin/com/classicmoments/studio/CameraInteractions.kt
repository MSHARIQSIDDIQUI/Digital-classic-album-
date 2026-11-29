package com.classicmoments.studio

import androidx.camera.core.Camera
import androidx.camera.core.CameraControl
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ZoomState
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.classicmoments.albums.*
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

internal enum class FocusPhase { SEARCHING, READY, UNCONFIRMED, UNAVAILABLE }
internal data class FocusMark(val id: Long, val x: Float, val y: Float, val phase: FocusPhase, val text: String)
internal data class CameraInteractionState(val limits: CameraLimits = CameraLimits(), val zoom: Float = 1f,
    val exposure: Int = 0, val zoomBusy: Boolean = false, val exposureBusy: Boolean = false,
    val focus: FocusMark? = null, val feedback: String? = null) {
    val adjusting get() = zoomBusy || exposureBusy
}

/** CameraX adapter owns no camera binding; every late callback is checked against the current binding. */
internal class CameraInteractions(private val preview: PreviewView, private val executor: Executor) {
    var state by mutableStateOf(CameraInteractionState()); private set
    var enabled = false
    private var camera: Camera? = null
    private var observer: Observer<ZoomState>? = null
    private var generation = 0L; private var focusId = 0L
    private var zoomWanted = 1f
    private var exposureWanted = 0
    private var zoomQueue: LatestCameraCommand<Float>? = null
    private var exposureQueue: LatestCameraCommand<Int>? = null
    private fun <T> finish(future: ListenableFuture<T>, token: Long, result: (Result<T>) -> Unit) {
        future.addListener({ if (token == generation) result(runCatching { future.get() }.mapError()) }, executor)
    }
    private fun <T> Result<T>.mapError(): Result<T> = fold({ Result.success(it) }, {
        Result.failure((it as? java.util.concurrent.ExecutionException)?.cause ?: it)
    })
    fun bind(value: Camera, owner: LifecycleOwner) {
        unbind(); camera = value; val token = generation
        val zoom = value.cameraInfo.zoomState.value
        val exposure = value.cameraInfo.exposureState
        val range = exposure.exposureCompensationRange
        val limits = CameraLimits(zoom?.minZoomRatio ?: 1f, zoom?.maxZoomRatio ?: 1f,
            if (exposure.isExposureCompensationSupported) range.lower else 0,
            if (exposure.isExposureCompensationSupported) range.upper else 0,
            if (exposure.isExposureCompensationSupported) exposure.exposureCompensationStep.toFloat().coerceAtLeast(0f) else 0f)
        zoomWanted = (zoom?.zoomRatio ?: limits.resetZoom).coerceIn(limits.minZoom, limits.maxZoom)
        exposureWanted = limits.exposure(exposure.exposureCompensationIndex)
        state = CameraInteractionState(limits, zoomWanted, exposureWanted)
        observer = Observer<ZoomState> { update -> if (token == generation) {
            val updatedLimits = state.limits.copy(minZoom = update.minZoomRatio, maxZoom = update.maxZoomRatio)
            if (!state.zoomBusy) zoomWanted = update.zoomRatio
            zoomWanted = zoomWanted.coerceIn(updatedLimits.minZoom, updatedLimits.maxZoom)
            state = state.copy(limits = updatedLimits, zoom = if (state.zoomBusy) zoomWanted else update.zoomRatio)
        } }.also { value.cameraInfo.zoomState.observe(owner, it) }
        zoomQueue = LatestCameraCommand(send = { ratio, done -> finish(value.cameraControl.setZoomRatio(ratio), token) { done(it.map { Unit }) } },
            onBusy = { state = state.copy(zoomBusy = it) }, onResult = { ratio, result ->
                commandResult(result, "Zoom could not be changed.")
                if (result.isFailure && ratio == zoomWanted) zoomWanted = value.cameraInfo.zoomState.value?.zoomRatio ?: state.zoom
                state = state.copy(zoom = zoomWanted)
            })
        exposureQueue = LatestCameraCommand(send = { index, done -> finish(value.cameraControl.setExposureCompensationIndex(index), token) { done(it.map { Unit }) } },
            onBusy = { state = state.copy(exposureBusy = it) }, onResult = { index, result ->
                commandResult(result, "Brightness could not be changed.")
                if (result.isFailure && index == exposureWanted) exposureWanted = state.limits.exposure(value.cameraInfo.exposureState.exposureCompensationIndex)
                state = state.copy(exposure = exposureWanted)
            })
    }
    private fun commandResult(result: Result<Unit>, message: String) {
        if (result.isSuccess) state = state.copy(feedback = null)
        val failure = result.exceptionOrNull()
        if (failure != null && failure !is CameraControl.OperationCanceledException && failure !is java.util.concurrent.CancellationException)
            state = state.copy(feedback = message)
    }
    fun unbind() {
        generation++; enabled = false
        observer?.let { camera?.cameraInfo?.zoomState?.removeObserver(it) }; observer = null
        zoomQueue?.close(); exposureQueue?.close(); zoomQueue = null; exposureQueue = null
        camera = null; state = CameraInteractionState()
    }
    fun refresh() {
        val current = camera ?: return
        zoomQueue?.clearWaiting(); exposureQueue?.clearWaiting()
        val ratio = current.cameraInfo.zoomState.value?.zoomRatio ?: state.limits.resetZoom
        zoomWanted = ratio
        exposureWanted = state.limits.exposure(current.cameraInfo.exposureState.exposureCompensationIndex)
        state = state.copy(zoom = ratio, exposure = exposureWanted, focus = null, feedback = null)
    }
    fun pause() { enabled = false; zoomQueue?.clearWaiting(); exposureQueue?.clearWaiting(); state = state.copy(focus = null) }
    fun zoomBy(factor: Float) { if (enabled && state.limits.canZoom) zoomTo(state.limits.zoom(zoomWanted, factor)) }
    fun zoomTo(ratio: Float) {
        if (!enabled || !ratio.isFinite() || !state.limits.canZoom) return
        zoomWanted = ratio.coerceIn(state.limits.minZoom, state.limits.maxZoom)
        state = state.copy(zoom = zoomWanted, feedback = null); zoomQueue?.submit(zoomWanted)
    }
    fun expose(index: Int) {
        if (!enabled || !state.limits.canExpose) return
        val safe = state.limits.exposure(index); exposureWanted = safe; state = state.copy(exposure = safe, feedback = null); exposureQueue?.submit(safe)
    }
    fun focus(x: Float, y: Float) {
        val current = camera ?: return
        if (!enabled) return
        val location = CameraLimits.tap(x, y, preview.width, preview.height) ?: return
        val id = ++focusId; val token = generation
        fun mark(phase: FocusPhase, text: String) { state = state.copy(focus = FocusMark(id, location.first, location.second, phase, text)) }
        try {
            val point = preview.meteringPointFactory.createPoint(x, y)
            // MeteringPoint coordinates are library-restricted; CameraX validates the action below.
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .setAutoCancelDuration(3, TimeUnit.SECONDS).build()
            if (!current.cameraInfo.isFocusMeteringSupported(action)) { mark(FocusPhase.UNAVAILABLE, "Focus is unavailable here. Try tapping inside the camera image."); return }
            mark(FocusPhase.SEARCHING, "Focusing...")
            finish(current.cameraControl.startFocusAndMetering(action), token) { result ->
                if (state.focus?.id == id) {
                    if (result.getOrNull()?.isFocusSuccessful == true) mark(FocusPhase.READY, "Focus ready")
                    else mark(FocusPhase.UNCONFIRMED, "Focus not confirmed. Try another area.")
                }
            }
        } catch (_: Exception) { mark(FocusPhase.UNAVAILABLE, "Focus could not be adjusted.") }
    }
    fun hideFocus(id: Long) { if (state.focus?.id == id) state = state.copy(focus = null) }
}
