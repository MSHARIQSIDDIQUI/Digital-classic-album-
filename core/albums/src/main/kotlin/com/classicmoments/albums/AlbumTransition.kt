package com.classicmoments.albums

enum class AlbumTransition(val storageId: String, val label: String) {
    FADE("fade", "Fade"), SLIDE("slide", "Slide");
    companion object {
        fun fromStorageId(value: String?): AlbumTransition = entries.find { it.storageId == value } ?: FADE
    }
}
