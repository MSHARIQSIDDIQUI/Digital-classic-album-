package com.classicmoments.albums

/** Millisecond selection; the minimum avoids empty/accidental sub-frame exports. */
data class VideoTrim(val startMs: Long, val endMs: Long) {
    init { require(startMs >= 0 && endMs >= MIN_DURATION_MS && startMs <= endMs - MIN_DURATION_MS) }
    val durationMs: Long get() = endMs - startMs
    fun validateDuration(sourceDurationMs: Long) { require(endMs <= sourceDurationMs) { "Trim exceeds video duration" } }
    companion object { const val MIN_DURATION_MS = 500L }
}
