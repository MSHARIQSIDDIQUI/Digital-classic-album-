package com.classicmoments.albums

/** Hardware-reported limits, never invented zoom/EV ranges. */
data class CameraLimits(val minZoom: Float = 1f, val maxZoom: Float = 1f,
    val minExposure: Int = 0, val maxExposure: Int = 0, val exposureStep: Float = 0f) {
    init { require(minZoom.isFinite() && maxZoom.isFinite() && minZoom > 0 && maxZoom >= minZoom)
        require(minExposure <= maxExposure && exposureStep.isFinite() && exposureStep >= 0) }
    val canZoom get() = maxZoom > minZoom
    val canExpose get() = maxExposure > minExposure && exposureStep > 0
    val resetZoom get() = 1f.coerceIn(minZoom, maxZoom)
    val neutralExposure get() = 0.coerceIn(minExposure, maxExposure)
    fun zoom(current: Float, factor: Float): Float {
        val safe = if (current.isFinite()) current.coerceIn(minZoom, maxZoom) else resetZoom
        if (!factor.isFinite() || factor <= 0) return safe
        return (safe.toDouble() * factor).coerceIn(minZoom.toDouble(), maxZoom.toDouble()).toFloat()
    }
    fun exposure(index: Int) = index.coerceIn(minExposure, maxExposure)
    companion object {
        fun tap(x: Float, y: Float, width: Int, height: Int): Pair<Float, Float>? =
            if (!x.isFinite() || !y.isFinite() || width <= 0 || height <= 0 || x < 0 || y < 0 || x >= width || y >= height) null
            else x / width to y / height
    }
}

/** Main-thread coordinator: one request in flight, only the newest waiting value retained. */
class LatestCameraCommand<T : Any>(private val send: (T, (Result<Unit>) -> Unit) -> Unit,
    private val onBusy: (Boolean) -> Unit, private val onResult: (T, Result<Unit>) -> Unit) {
    private var waiting: T? = null
    private var active = false
    private var closed = false
    private var ticket = 0L
    fun submit(value: T) { if (!closed) { waiting = value; pump() } }
    private fun pump() {
        if (active || closed) return
        val value = waiting ?: return; waiting = null; active = true; val id = ++ticket
        onBusy(true)
        var completed = false
        val callback: (Result<Unit>) -> Unit = callback@ { result ->
            if (closed || id != ticket || completed) return@callback
            completed = true; active = false; onResult(value, result)
            if (waiting == null) onBusy(false) else pump()
        }
        try { send(value, callback) } catch (failure: Exception) { callback(Result.failure(failure)) }
    }
    fun clearWaiting() { waiting = null }
    fun close() { closed = true; waiting = null; ticket++; active = false; onBusy(false) }
}
