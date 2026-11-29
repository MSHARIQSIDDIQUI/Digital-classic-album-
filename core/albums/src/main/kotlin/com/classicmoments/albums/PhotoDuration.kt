package com.classicmoments.albums

enum class PhotoDuration(val seconds: Int) {
    THREE(3), FIVE(5), EIGHT(8);
    companion object { fun fromSeconds(value: Int?) = entries.find { it.seconds == value } ?: FIVE }
}
