package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class AlbumMoviePlanTest {
    @Test fun sequenceKeepsAllDurationsAndFadesAtActualCuts() {
        val plan = AlbumMoviePlan(listOf(1000, 2000, 3000))
        assertEquals(listOf(1000L, 3000L, 6000L), plan.endsMs)
        assertEquals(6000L, plan.durationMs)
        for (cut in listOf(0L, 1000L, 3000L, 6000L)) assertEquals(0f, plan.brightness(cut), 0.001f)
        assertEquals(1f, plan.brightness(500), 0.001f)
        assertEquals(0.5f, plan.brightness(875), 0.001f)
        assertEquals(0.5f, plan.brightness(1125), 0.001f)
    }
    @Test fun shortClipsHaveBoundedFadesAndOutOfRangeTimesClamp() {
        val plan = AlbumMoviePlan(listOf(100))
        assertEquals(1f, plan.brightness(50), 0.001f)
        assertEquals(0f, plan.brightness(-1), 0.001f)
        assertEquals(0f, plan.brightness(101), 0.001f)
    }
    @Test fun callerCannotChangeTimingByMutatingInput() {
        val durations = mutableListOf(1000L, 2000L)
        val plan = AlbumMoviePlan(durations)
        durations[0] = 9000
        assertEquals(listOf(1000L, 2000L), plan.durationsMs)
        assertEquals(3000L, plan.durationMs)
    }
    @Test fun rejectsEmptyZeroNegativeAndOverflowingDurations() {
        for (durations in listOf(emptyList(), listOf(0L), listOf(-1L))) {
            try { AlbumMoviePlan(durations); fail("Invalid duration accepted") } catch (_: IllegalArgumentException) { }
        }
        try { AlbumMoviePlan(listOf(Long.MAX_VALUE, 1)); fail("Duration overflow accepted") } catch (_: ArithmeticException) { }
    }
}
