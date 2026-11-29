package com.classicmoments.albums

/** Export-only draft; applying a story never changes the saved album settings. */
data class EventStory(val title: String, val subtitle: String, val closing: String,
    val photoMotion: Boolean = true, val template: StoryTemplate = StoryTemplate.CLASSIC) {
    init {
        require(title.isNotBlank() && title.length <= 80)
        require(subtitle.length <= 120)
        require(closing.isNotBlank() && closing.length <= 120)
    }
    companion object {
        const val TITLE_DURATION_MS = 3000L
        /** Media3 effects receive composition timestamps, including preceding title cards/clips. */
        fun photoProgress(presentationTimeUs: Long, clipStartMs: Long, clipDurationMs: Long): Float {
            require(clipStartMs >= 0 && clipDurationMs > 0)
            return ((presentationTimeUs.toDouble() / 1000.0 - clipStartMs) / clipDurationMs).coerceIn(0.0, 1.0).toFloat()
        }
        fun photoScale(progress: Float): Float {
            require(progress.isFinite())
            val p = progress.coerceIn(0f, 1f)
            return .94f + .06f * p * p * (3 - 2 * p)
        }
        /** A single envelope over the final mixed soundtrack, including any loops. */
        fun musicGain(timeMs: Long, durationMs: Long): Float {
            require(durationMs > 0)
            val t = timeMs.coerceIn(0L, durationMs)
            val fade = minOf(1000L, durationMs / 2).coerceAtLeast(1)
            return minOf(1f, t.toFloat() / fade, (durationMs - t).toFloat() / fade).coerceIn(0f, 1f)
        }
    }
}
