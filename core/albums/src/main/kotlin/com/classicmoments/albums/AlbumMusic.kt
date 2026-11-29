package com.classicmoments.albums

data class AlbumMusic(val fileName: String, val displayName: String, val volumePercent: Int = 35) {
    init {
        require(fileName.matches(Regex("[a-zA-Z0-9-]+\\.audio")))
        require(displayName.isNotBlank() && displayName.length <= 200)
        require(volumePercent in 0..100)
    }
}

interface AlbumMusicStorage {
    suspend fun importMusic(source: String): AlbumMusic
    suspend fun delete(tracks: List<AlbumMusic>)
    suspend fun prune(retained: Set<String>)
}
