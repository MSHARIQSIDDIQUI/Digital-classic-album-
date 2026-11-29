package com.classicmoments.albums

/** Independent staged input; never an album soundtrack reference. */
data class VideoAudioEdit(val audioFileName: String, val volumePercent: Int = 100, val loopShortAudio: Boolean = true,
    val fadeInMs: Long = 0, val fadeOutMs: Long = 0) {
    init {
        require(audioFileName.matches(Regex("[a-zA-Z0-9_-]+\\.audio")))
        require(volumePercent in 0..100)
        require(fadeInMs in 0..10_000 && fadeOutMs in 0..10_000)
    }
    fun fadeGain(positionMs: Long, audibleDurationMs: Long): Float {
        require(audibleDurationMs > 0)
        if (positionMs < 0 || positionMs >= audibleDurationMs) return 0f
        val incoming = if (fadeInMs == 0L) 1f else positionMs.toFloat() / fadeInMs
        val outgoing = if (fadeOutMs == 0L) 1f else (audibleDurationMs - positionMs).toFloat() / fadeOutMs
        return minOf(1f, incoming, outgoing).coerceIn(0f, 1f)
    }
    fun audioPosition(videoPositionMs: Long, audioDurationMs: Long): Long? {
        require(videoPositionMs >= 0 && audioDurationMs > 0)
        return if (loopShortAudio) videoPositionMs % audioDurationMs
        else videoPositionMs.takeIf { it < audioDurationMs }
    }
}
