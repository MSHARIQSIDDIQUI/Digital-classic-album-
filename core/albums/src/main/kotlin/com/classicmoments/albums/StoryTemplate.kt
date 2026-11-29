package com.classicmoments.albums

/** Original project palettes and layouts; no remote templates, fonts or media assets. */
enum class StoryTemplate(val label: String, val description: String,
    val backgroundStart: Int, val backgroundEnd: Int, val accent: Int, val titleColor: Int,
    val bodyColor: Int, val serif: Boolean, val openingLabel: String, val closingLabel: String) {
    CLASSIC("Classic Cinema", "Charcoal and champagne, fine rules and a gentle reveal.",
        0xFF303940.toInt(), 0xFF121B21.toInt(), 0xFFE6CBA6.toInt(), -1, 0xFFE0DCD5.toInt(), true, "OUR STORY", "A STORY TO KEEP"),
    WEDDING("Wedding", "Ivory, antique gold and an elegant double frame. Slow, centred photo movement.",
        0xFFFFFAF1.toInt(), 0xFFF0E4D0.toInt(), 0xFF8C6A34.toInt(), 0xFF302B25.toInt(), 0xFF62574B.toInt(), true, "A CELEBRATION OF LOVE", "TOGETHER, ALWAYS"),
    BIRTHDAY("Birthday", "Midnight plum, bright celebration accents and a playful photo reveal.",
        0xFF342248.toInt(), 0xFF16142B.toInt(), 0xFFFFD36E.toInt(), -1, 0xFFF0DFF4.toInt(), false, "LET'S CELEBRATE", "MAKE A LITTLE WISH"),
    FAMILY("Family memories", "Warm paper, terracotta and a keepsake card. Gentle vertical photo movement.",
        0xFFFFF7ED.toInt(), 0xFFECDCC7.toInt(), 0xFF995C42.toInt(), 0xFF3C342C.toInt(), 0xFF66564A.toInt(), true, "THE LITTLE THINGS", "ALWAYS CLOSE TO HOME");

    fun draft(album: Album): EventStory = EventStory(album.title, when (this) {
        CLASSIC -> album.eventLabel
        WEDDING -> "A day of love, a lifetime of memories."
        BIRTHDAY -> "Another year of wonderful memories."
        FAMILY -> "The moments that bring us together."
    }, album.messages.closing?.take(120) ?: when (this) {
        CLASSIC -> "Moments become memories."
        WEDDING -> "Our forever starts here."
        BIRTHDAY -> "Here's to many more happy moments."
        FAMILY -> "Wherever we go, we belong together."
    }, template = this)

    /** Switch the look and untouched suggestions, preserving user-written text and motion choice. */
    fun applyTo(story: EventStory, album: Album): EventStory {
        val old = story.template.draft(album); val next = draft(album)
        return story.copy(template = this,
            subtitle = if (story.subtitle == old.subtitle) next.subtitle else story.subtitle,
            closing = if (story.closing == old.closing) next.closing else story.closing)
    }
    fun photoFrame(progress: Float, index: Int): StoryPhotoFrame {
        require(progress.isFinite() && index >= 0)
        val p = progress.coerceIn(0f, 1f); val smooth = p * p * (3 - 2 * p)
        val inset = when (this) { CLASSIC, FAMILY -> .06f; WEDDING -> .03f; BIRTHDAY -> .10f }
        val scale = 1f - inset + inset * smooth
        val drift = (if (index % 2 == 0) .3f else -.3f) * (1f - scale)
        return StoryPhotoFrame(scale, if (this == CLASSIC || this == BIRTHDAY) drift else 0f,
            if (this == FAMILY) drift else 0f)
    }
}
data class StoryPhotoFrame(val scale: Float, val x: Float, val y: Float)
