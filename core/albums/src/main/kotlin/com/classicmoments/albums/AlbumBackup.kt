package com.classicmoments.albums

data class BackupProgress(val phase: String, val completed: Long = 0, val total: Long = 0) {
    val fraction: Float? get() = if (total > 0) (completed.toDouble() / total).toFloat().coerceIn(0f, 1f) else null
}
interface AlbumBackupStore {
    suspend fun write(album: Album, destination: String, progress: (BackupProgress) -> Unit)
    /** Returns an independent album and its new private files; caller commits or discards it. */
    suspend fun restore(source: String, progress: (BackupProgress) -> Unit): Album
    suspend fun discard(album: Album)
}
