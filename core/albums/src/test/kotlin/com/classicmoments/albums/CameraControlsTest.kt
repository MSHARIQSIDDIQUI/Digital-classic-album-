package com.classicmoments.albums

import org.junit.Test
import org.junit.Assert.*

class CameraControlsTest {
    @Test fun zoomRespectsRealLensBoundsIncludingBelowOneAndInvalidGestures() {
        val limits = CameraLimits(.6f, 8f)
        assertEquals(.6f, limits.zoom(1f, .1f), 0f); assertEquals(8f, limits.zoom(4f, 10f), 0f)
        assertEquals(2f, limits.zoom(1f, 2f), 0f); assertEquals(1f, limits.resetZoom, 0f)
        assertEquals(1f, limits.zoom(1f, Float.NaN), 0f); assertEquals(1f, limits.zoom(Float.NaN, 1f), 0f)
        assertEquals(1f, limits.zoom(1f, -1f), 0f); assertEquals(8f, limits.zoom(4f, Float.MAX_VALUE), 0f)
        assertEquals(2f, CameraLimits(2f, 4f).resetZoom, 0f); assertFalse(CameraLimits().canZoom)
    }
    @Test fun exposureUsesReportedStepsAndNeutralRange() {
        val limits = CameraLimits(1f, 4f, -4, 6, 1f / 3)
        assertTrue(limits.canExpose); assertEquals(-4, limits.exposure(-100)); assertEquals(6, limits.exposure(100))
        assertEquals(0, limits.neutralExposure); assertEquals(1f, limits.exposure(3) * limits.exposureStep, .00001f)
        assertFalse(CameraLimits().canExpose); assertFalse(CameraLimits(1f, 2f, -3, 3, 0f).canExpose)
    }
    @Test fun invalidHardwareBoundsAreRejectedAndTapsStayInsideThePreview() {
        for (action in listOf<() -> Unit>({ CameraLimits(0f, 1f) }, { CameraLimits(2f, 1f) }, { CameraLimits(Float.NaN, 1f) }, { CameraLimits(1f, 2f, 1, -1) }))
            assertThrows(IllegalArgumentException::class.java) { action() }
        assertEquals(.25f to .5f, CameraLimits.tap(50f, 50f, 200, 100))
        assertNull(CameraLimits.tap(-1f, 0f, 100, 100)); assertNull(CameraLimits.tap(100f, 0f, 100, 100))
        assertNull(CameraLimits.tap(Float.NaN, 0f, 100, 100)); assertNull(CameraLimits.tap(0f, 0f, 0, 0))
    }
    @Test fun rapidRequestsKeepOneInFlightAndOnlyNewestWaitingValue() {
        val sent = mutableListOf<Int>(); val callbacks = mutableListOf<(Result<Unit>) -> Unit>(); val busy = mutableListOf<Boolean>()
        val queue = LatestCameraCommand<Int>({ value, done -> sent += value; callbacks += done }, { busy += it }, { _, _ -> })
        queue.submit(1); (2..1000).forEach(queue::submit)
        assertEquals(listOf(1), sent); callbacks[0](Result.success(Unit))
        assertEquals(listOf(1, 1000), sent); callbacks[1](Result.success(Unit)); assertEquals(false, busy.last())
    }
    @Test fun closingBindingIgnoresLateResultsAndDoesNotSendQueuedCommands() {
        var callback: ((Result<Unit>) -> Unit)? = null; val sent = mutableListOf<Int>(); var results = 0; var busy = false
        val queue = LatestCameraCommand<Int>({ value, done -> sent += value; callback = done }, { busy = it }, { _, _ -> results++ })
        queue.submit(1); queue.submit(2); queue.close(); callback!!(Result.success(Unit)); queue.submit(3)
        assertEquals(listOf(1), sent); assertEquals(0, results); assertFalse(busy)
    }
    @Test fun failedOrDuplicatedCallbackDoesNotStallLatestRequest() {
        val sent = mutableListOf<Int>(); val callbacks = mutableListOf<(Result<Unit>) -> Unit>(); val results = mutableListOf<Boolean>()
        val queue = LatestCameraCommand<Int>({ value, done -> sent += value; callbacks += done }, {}, { _, result -> results += result.isSuccess })
        queue.submit(1); queue.submit(2); callbacks[0](Result.failure(IllegalStateException()))
        callbacks[0](Result.success(Unit)); callbacks[1](Result.success(Unit))
        assertEquals(listOf(1, 2), sent); assertEquals(listOf(false, true), results)
    }
    @Test fun lifecyclePauseDropsWaitingValueAndSynchronousFailureAllowsRetry() {
        var first = true; val results = mutableListOf<Boolean>()
        val queue = LatestCameraCommand<Int>({ _, done -> if (first) { first = false; throw IllegalStateException() } else done(Result.success(Unit)) }, {}, { _, r -> results += r.isSuccess })
        queue.submit(1); queue.submit(2); assertEquals(listOf(false, true), results)
        var done: ((Result<Unit>) -> Unit)? = null; val sent = mutableListOf<Int>()
        val pending = LatestCameraCommand<Int>({ v, c -> sent += v; done = c }, {}, { _, _ -> })
        pending.submit(1); pending.submit(2); pending.clearWaiting(); done!!(Result.success(Unit)); assertEquals(listOf(1), sent)
    }
}
