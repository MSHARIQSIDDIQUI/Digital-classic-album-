package com.classicmoments.albums

data class AlbumMedia(
    val id: String, val displayName: String, val mimeType: String,
    val fileName: String, val sizeBytes: Long, val addedAt: Long
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    init {
        require(id.isNotBlank() && displayName.isNotBlank())
        require(mimeType.startsWith("image/") || mimeType.startsWith("video/"))
        require(fileName.matches(Regex("[a-zA-Z0-9_-]+\\.[a-zA-Z0-9]+"))) { "Invalid private media filename" }
        require(sizeBytes > 0 && addedAt >= 0)
    }
}

interface MediaStorage {
    suspend fun editVideo(source: AlbumMedia, edit: VideoStudioEdit, onProgress: (Int?) -> Unit): AlbumMedia =
        throw UnsupportedOperationException("Video editing is unavailable")
    suspend fun animatePhotoCutout(source: AlbumMedia, cutout: PhotoCutout, animation: CutoutAnimation,
        onProgress: (Int?) -> Unit): AlbumMedia = throw UnsupportedOperationException("Cutout animation is unavailable")
    suspend fun savePhotoCutout(source: AlbumMedia, cutout: PhotoCutout): AlbumMedia =
        throw UnsupportedOperationException("Background removal is unavailable")
    suspend fun replaceVideoAudio(source: AlbumMedia, edit: VideoAudioEdit, onProgress: (Int?) -> Unit): AlbumMedia =
        throw UnsupportedOperationException("Video audio replacement is unavailable")
    suspend fun trimVideo(source: AlbumMedia, trim: VideoTrim, onProgress: (Int?) -> Unit): AlbumMedia =
        throw UnsupportedOperationException("Video trimming is unavailable")
    suspend fun editPhoto(source: AlbumMedia, edits: PhotoEdits): AlbumMedia =
        throw UnsupportedOperationException("Photo editing is unavailable")
    suspend fun importMedia(source: String): AlbumMedia
    suspend fun delete(media: List<AlbumMedia>)
    suspend fun prune(referencedFiles: Set<String>)
    suspend fun clearCaptureStaging(albumIds: Set<String>) {}
}
