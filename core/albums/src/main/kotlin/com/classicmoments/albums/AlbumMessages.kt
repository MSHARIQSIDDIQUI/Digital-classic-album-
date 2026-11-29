package com.classicmoments.albums

/** Null uses the built-in message; only plain, trimmed text is stored. */
data class AlbumMessages(val opening: String? = null, val closing: String? = null) {
    init {
        listOf(opening, closing).forEach {
            require(it == null || (it.isNotBlank() && it == it.trim() && it.length <= MAX_LENGTH))
        }
    }
    companion object { const val MAX_LENGTH = 300 }
}
