package com.classicmoments.albums

/** Export timing is independent of the interactive album player. No clip overlap or duration loss. */
class AlbumMoviePlan(durationsMs: List<Long>) {
    val durationsMs = durationsMs.toList()
    val endsMs: List<Long>
    val durationMs: Long
    init {
        require(durationsMs.isNotEmpty() && durationsMs.all { it > 0 }) { "Choose nonempty supported media." }
        var end = 0L
        endsMs = durationsMs.map { end = Math.addExact(end, it); end }
        durationMs = end
    }
    /** Fade the final/first 250ms around each cut, plus opening/ending, without overlapping clips. */
    fun brightness(timeMs: Long): Float {
        val t = timeMs.coerceIn(0, durationMs)
        val index = endsMs.indexOfFirst { t < it }.let { if (it < 0) endsMs.lastIndex else it }
        val start = if (index == 0) 0L else endsMs[index - 1]
        val end = endsMs[index]
        val fade = minOf(250L, durationsMs[index] / 2).coerceAtLeast(1)
        return minOf(1f, (t - start).toFloat() / fade, (end - t).toFloat() / fade).coerceIn(0f, 1f)
    }
}
