package com.classicmoments.albums

/** Stable storage IDs are independent of display names. */
enum class AlbumTheme(val storageId: String, val label: String) {
    CLASSIC("classic", "Classic"), MIDNIGHT("midnight", "Midnight"), GARDEN("garden", "Garden");

    companion object {
        fun fromStorageId(value: String?): AlbumTheme = entries.find { it.storageId == value } ?: CLASSIC
    }
}
