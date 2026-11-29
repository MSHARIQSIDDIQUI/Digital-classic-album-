package com.classicmoments.albums

enum class EventType(val label: String) {
    WEDDING("Wedding"), BIRTHDAY("Birthday"), REUNION("Reunion"), FAMILY("Family"),
    MOTHERS_DAY("Mother's Day"), FATHERS_DAY("Father's Day"), ANNIVERSARY("Anniversary"),
    ENGAGEMENT("Engagement"), GRADUATION("Graduation"), BABY_SHOWER("Baby shower"),
    BABY_WELCOME("Baby welcome"), TRAVEL("Travel & vacation"), FRIENDSHIP_DAY("Friendship Day"),
    TEACHERS_DAY("Teacher's Day"), WOMENS_DAY("Women's Day"), VALENTINES_DAY("Valentine's Day"),
    EID("Eid celebration"), DIWALI("Diwali"), CHRISTMAS("Christmas"), NEW_YEAR("New Year"),
    OTHER("Other"), CUSTOM("Custom occasion")
}

data class Album(val id: String, val title: String, val eventType: EventType, val createdAt: Long,
    val customEventName: String? = null,
    val media: List<AlbumMedia> = emptyList(), val coverMediaId: String? = null,
    val theme: AlbumTheme = AlbumTheme.CLASSIC, val music: AlbumMusic? = null,
    val messages: AlbumMessages = AlbumMessages(), val transition: AlbumTransition = AlbumTransition.FADE,
    val photoDuration: PhotoDuration = PhotoDuration.FIVE) {
    val eventLabel: String get() = if (eventType == EventType.CUSTOM) customEventName!! else eventType.label

    init {
        require(id.isNotBlank()) { "Album ID is required" }
        require(title.isNotBlank() && title.length <= 80) { "Use a title of 1–80 characters" }
        require(createdAt >= 0) { "Creation time must be positive" }
        require(if (eventType == EventType.CUSTOM) {
            customEventName != null && customEventName.isNotBlank() && customEventName.length <= 60
        } else customEventName == null) { "A custom occasion requires a name of 1–60 characters" }
        require(media.map { it.id }.distinct().size == media.size) { "Media IDs must be unique" }
        require(coverMediaId == null || media.any { it.id == coverMediaId }) { "Cover must belong to this album" }
    }
}

interface AlbumRepository {
    suspend fun load(): List<Album>
    suspend fun save(albums: List<Album>)
}
