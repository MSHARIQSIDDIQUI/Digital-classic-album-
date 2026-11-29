package com.classicmoments.albums

import java.math.BigDecimal

enum class CaptionPosition(val label: String) { TOP("Top"), CENTER("Centre"), BOTTOM("Bottom") }
enum class CaptionSize(val label: String, val fraction: Float) { SMALL("Small", .035f), MEDIUM("Medium", .05f), LARGE("Large", .07f) }
enum class CaptionColor(val label: String, val argb: Int) { WHITE("White", -1), GOLD("Gold", 0xFFE6CBA6.toInt()), YELLOW("Yellow", 0xFFFFE66D.toInt()) }
data class VideoCaption(val text: String, val startMs: Long, val endMs: Long,
    val position: CaptionPosition = CaptionPosition.BOTTOM, val size: CaptionSize = CaptionSize.MEDIUM,
    val color: CaptionColor = CaptionColor.WHITE) {
    init {
        require(text.isNotBlank() && text == text.trim() && text.length <= 120) { "Use 1-120 characters for a caption." }
        require(startMs >= 0 && endMs > startMs) { "Caption end must be after its start." }
    }
    fun visibleAt(positionMs: Long) = positionMs >= startMs && positionMs < endMs
}
/** Draft settings only: exported MP4 pixels/audio are independent from the source and album soundtrack. */
data class VideoStudioEdit(val audio: VideoAudioEdit? = null, val captions: List<VideoCaption> = emptyList()) {
    init {
        require(captions.size <= 8) { "Use up to 8 captions per export." }
        require(captions.zipWithNext().all { (a, b) -> a.endMs <= b.startMs }) { "Captions must be in time order and must not overlap." }
    }
    val hasChanges: Boolean get() = audio != null || captions.isNotEmpty()
    fun validateDuration(durationMs: Long, audioDurationMs: Long? = null) {
        require(durationMs > 0); require(captions.all { it.endMs <= durationMs }) { "A caption extends past the video end." }
        audio?.let {
            require(audioDurationMs != null && audioDurationMs > 0) { "Choose supported replacement audio." }
            val end = if (it.loopShortAudio) durationMs else minOf(durationMs, audioDurationMs)
            require(it.fadeInMs + it.fadeOutMs <= end) { "Combined fades must fit within the audible duration." }
        }
    }
    companion object {
        fun secondsToMs(text: String): Long? = if (!text.matches(Regex("[0-9]{1,7}(\\.[0-9]{1,3})?"))) null
            else runCatching { BigDecimal(text).movePointRight(3).longValueExact() }.getOrNull()
        fun encode(captions: List<VideoCaption>) = ArrayList(captions.flatMap { listOf(it.text, it.startMs.toString(), it.endMs.toString(), it.position.name, it.size.name, it.color.name) })
        fun decode(values: List<String>): List<VideoCaption> = runCatching {
            require(values.size % 6 == 0 && values.size <= 48)
            values.chunked(6).map { VideoCaption(it[0], it[1].toLong(), it[2].toLong(), CaptionPosition.valueOf(it[3]), CaptionSize.valueOf(it[4]), CaptionColor.valueOf(it[5])) }
                .also { VideoStudioEdit(captions = it) }
        }.getOrDefault(emptyList())
    }
}
