package com.classicmoments.studio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.classicmoments.albums.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import java.util.UUID

data class BackupStatus(val operation: String? = null, val progress: BackupProgress? = null,
    val canCancel: Boolean = false, val message: String? = null, val restoredAlbumId: String? = null)

data class AlbumState(val albums: List<Album> = emptyList(), val busy: Boolean = true, val error: String? = null,
    val notice: String? = null, val trimProgress: Int? = null, val trimCanCancel: Boolean = false, val backup: BackupStatus = BackupStatus())

class AlbumViewModel(private val repository: AlbumRepository, private val mediaStorage: MediaStorage? = null,
    private val musicStorage: AlbumMusicStorage? = null, private val backupStore: AlbumBackupStore? = null) : ViewModel() {
    private val mutableState = MutableStateFlow(AlbumState())
    val state = mutableState.asStateFlow()
    private var trimJob: Job? = null
    private var backupJob: Job? = null
    init { reload() }

    fun reload(successNotice: String? = null) {
        if (trimJob?.isActive == true || backupJob?.isActive == true) return
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val albums = repository.load()
                var notice: String? = successNotice
                try {
                    mediaStorage?.prune(albums.flatMap { it.media }.map { it.fileName }.toSet())
                    musicStorage?.prune(albums.mapNotNull { it.music?.fileName }.toSet())
                }
                catch (error: Exception) {
                    if (error is CancellationException) throw error
                    notice = "Some unused private copies could not be removed. Restart the app to retry cleanup."
                }
                mutableState.value = AlbumState(albums, busy = false, notice = notice)
            }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = AlbumState(busy = false, error = "Could not read albums. Your saved file has been preserved.")
            }
        }
    }

    fun cancelBackup() { if (mutableState.value.backup.canCancel) backupJob?.cancel() }
    fun clearBackupStatus() { if (!mutableState.value.busy) mutableState.value = mutableState.value.copy(backup = BackupStatus()) }
    fun writeBackup(albumId: String, destination: String): Boolean = runBackup(destination, albumId)
    fun restoreBackup(source: String): Boolean = runBackup(source, null)
    private fun runBackup(uri: String, albumId: String?): Boolean {
        val storage = backupStore ?: return false; val current = mutableState.value
        if (current.busy || current.error != null) return false
        val album = albumId?.let { id -> current.albums.find { it.id == id } ?: return false }
        val operation = if (album == null) "Restore album" else "Back up album"
        mutableState.value = current.copy(busy = true, backup = BackupStatus(operation, canCancel = true))
        backupJob = viewModelScope.launch {
            var restored: Album? = null; var committed = false
            try {
                val progress: (BackupProgress) -> Unit = { value -> mutableState.value = mutableState.value.copy(backup = mutableState.value.backup.copy(progress = value)) }
                if (album != null) {
                    storage.write(album, uri, progress)
                    mutableState.value = current.copy(busy = false, backup = BackupStatus(message = "Backup written to your selected location. Keep it outside app storage."))
                } else {
                    val copy = storage.restore(uri, progress).also { restored = it }
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    require(copy.id !in current.albums.map { it.id })
                    require(copy.media.none { item -> current.albums.any { existing -> existing.media.any { it.id == item.id || it.fileName == item.fileName } } })
                    copy.music?.let { incoming -> require(current.albums.none { it.music?.fileName == incoming.fileName }) }
                    mutableState.value = mutableState.value.copy(backup = mutableState.value.backup.copy(canCancel = false, progress = BackupProgress("Saving restored album")))
                    withContext(NonCancellable) {
                        val albums = listOf(copy) + current.albums
                        repository.save(albums); committed = true
                        mutableState.value = current.copy(albums = albums, busy = false,
                            backup = BackupStatus(message = "Restored ${copy.title} as a separate album.", restoredAlbumId = copy.id))
                    }
                }
            } catch (canceled: CancellationException) {
                if (!committed) mutableState.value = current.copy(busy = false, backup = BackupStatus(message = "Operation canceled. Existing albums are unchanged. An incomplete destination file may need manual removal."))
                throw canceled
            } catch (_: OutOfMemoryError) {
                mutableState.value = current.copy(busy = false, backup = BackupStatus(message = "Not enough memory. Close other apps and try a smaller backup. Existing albums are unchanged."))
            } catch (failure: Exception) {
                mutableState.value = current.copy(busy = false, backup = BackupStatus(message = "Could not finish. Existing albums are unchanged. " + (failure.message?.take(180) ?: "Check file integrity and free storage.") +
                    if (album != null) " Remove any incomplete destination file before retrying." else ""))
            } finally {
                if (!committed) withContext(NonCancellable) { restored?.let { incoming ->
                    val retainedMedia = current.albums.flatMap { it.media }.map { it.fileName }.toSet()
                    val retainedMusic = current.albums.mapNotNull { it.music?.fileName }.toSet()
                    val disposable = incoming.copy(media = incoming.media.filter { it.fileName !in retainedMedia }, coverMediaId = null,
                        music = incoming.music?.takeIf { it.fileName !in retainedMusic })
                    runCatching { storage.discard(disposable) }
                } }
                if (backupJob == kotlinx.coroutines.currentCoroutineContext()[Job]) backupJob = null
            }
        }
        return true
    }

    fun dismissNotice() { mutableState.value = mutableState.value.copy(notice = null) }

    fun cancelVideoTrim() { if (mutableState.value.trimCanCancel) trimJob?.cancel() }

    fun saveTrimmedVideo(albumId: String, mediaId: String, trim: VideoTrim): Boolean =
        saveVideoCopy(albumId, mediaId, "Trimmed") { storage, source, progress -> storage.trimVideo(source, trim, progress) }

    fun saveEditedVideo(albumId: String, mediaId: String, edit: VideoStudioEdit): Boolean {
        if (!edit.hasChanges) return false
        return saveVideoCopy(albumId, mediaId, "Edited") { storage, source, progress -> storage.editVideo(source, edit, progress) }
    }

    fun saveVideoAudio(albumId: String, mediaId: String, edit: VideoAudioEdit): Boolean =
        saveVideoCopy(albumId, mediaId, "New audio") { storage, source, progress -> storage.replaceVideoAudio(source, edit, progress) }

    fun saveAnimatedCutout(albumId: String, mediaId: String, cutout: PhotoCutout, animation: CutoutAnimation): Boolean =
        saveVideoCopy(albumId, mediaId, "Animated cutout", expectVideo = false) { storage, source, progress ->
            storage.animatePhotoCutout(source, cutout, animation, progress)
        }

    private fun saveVideoCopy(albumId: String, mediaId: String, label: String, expectVideo: Boolean = true,
        export: suspend (MediaStorage, AlbumMedia, (Int?) -> Unit) -> AlbumMedia): Boolean {
        val storage = mediaStorage ?: return false
        val current = mutableState.value
        val source = current.albums.find { it.id == albumId }?.media?.find { it.id == mediaId } ?: return false
        if (current.busy || current.error != null || source.isVideo != expectVideo) return false
        mutableState.value = current.copy(busy = true, notice = "Exporting video...", trimProgress = null, trimCanCancel = true)
        trimJob = viewModelScope.launch {
            var generated: AlbumMedia? = null
            var committed = false
            try {
                val item = export(storage, source) { progress ->
                    mutableState.value = mutableState.value.copy(trimProgress = progress?.coerceIn(0, 99))
                }.also { generated = it }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                mutableState.value = mutableState.value.copy(trimCanCancel = false, notice = "Saving video to album...")
                val updated = current.albums.map { if (it.id == albumId) it.copy(media = it.media + item) else it }
                withContext(NonCancellable) {
                    repository.save(updated)
                    committed = true
                    mutableState.value = AlbumState(updated, busy = false, notice = "$label video saved as a new copy.")
                }
            } catch (_: OutOfMemoryError) {
                mutableState.value = current.copy(busy = false, error = "Not enough memory to export video. Your source is unchanged. Close other apps, then Retry loading and try a shorter video.")
            } catch (error: Exception) {
                if (error is CancellationException) {
                    if (!committed) mutableState.value = current.copy(busy = false, notice = "Video export canceled. Source unchanged.")
                    throw error
                }
                mutableState.value = current.copy(busy = false, error = "Video copy was not saved. Check free storage and media support, then Retry loading. Source unchanged.")
            } finally {
                if (!committed) withContext(NonCancellable) { generated?.let { runCatching { storage.delete(listOf(it)) } } }
                if (trimJob == kotlinx.coroutines.currentCoroutineContext()[Job]) trimJob = null
            }
        }
        return true
    }

    fun saveEditedPhoto(albumId: String, mediaId: String, edits: PhotoEdits): Boolean {
        if (edits == PhotoEdits()) return false
        return savePhotoCopy(albumId, mediaId, "Edited") { storage, source -> storage.editPhoto(source, edits) }
    }

    fun savePhotoCutout(albumId: String, mediaId: String, cutout: PhotoCutout): Boolean =
        savePhotoCopy(albumId, mediaId, "Cutout") { storage, source -> storage.savePhotoCutout(source, cutout) }

    private fun savePhotoCopy(albumId: String, mediaId: String, label: String,
        export: suspend (MediaStorage, AlbumMedia) -> AlbumMedia): Boolean {
        val storage = mediaStorage ?: return false
        val current = mutableState.value
        val source = current.albums.find { it.id == albumId }?.media?.find { it.id == mediaId } ?: return false
        if (current.busy || current.error != null || source.isVideo) return false
        mutableState.value = current.copy(busy = true, notice = "Saving photo copy...")
        viewModelScope.launch {
            var generated: AlbumMedia? = null
            var committed = false
            try {
                val item = export(storage, source).also { generated = it }
                val updated = current.albums.map { if (it.id == albumId) it.copy(media = it.media + item) else it }
                withContext(NonCancellable) {
                    repository.save(updated)
                    committed = true
                    mutableState.value = AlbumState(updated, busy = false, notice = "$label photo saved as a new copy.")
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = current.copy(busy = false, error = "Photo copy was not saved. Your source is unchanged. Retry loading, then save again.")
            } finally {
                if (!committed) withContext(NonCancellable) { generated?.let { runCatching { storage.delete(listOf(it)) } } }
            }
        }
        return true
    }

    fun setPhotoDuration(albumId: String, duration: PhotoDuration) = change(successNotice = "Photo duration saved.") { albums ->
        albums.map { if (it.id == albumId) it.copy(photoDuration = duration) else it }
    }

    fun applyPreset(albumId: String, preset: PresentationPreset) = change(successNotice = "Presentation preset applied.") { albums ->
        albums.map { if (it.id == albumId) preset.applyTo(it) else it }
    }

    fun setTransition(albumId: String, transition: AlbumTransition) = change(successNotice = "Page transition saved.") { albums ->
        albums.map { if (it.id == albumId) it.copy(transition = transition) else it }
    }

    fun setMessages(albumId: String, opening: String?, closing: String?) {
        val start = opening?.trim()?.takeIf { it.isNotEmpty() }
        val end = closing?.trim()?.takeIf { it.isNotEmpty() }
        if ((start?.length ?: 0) > AlbumMessages.MAX_LENGTH || (end?.length ?: 0) > AlbumMessages.MAX_LENGTH) return
        val messages = AlbumMessages(start, end)
        change(successNotice = "Album messages saved.") { albums ->
            albums.map { if (it.id == albumId) it.copy(messages = messages) else it }
        }
    }

    fun removeMusic(albumId: String) = change(successNotice = "Album music removed.") { albums ->
        albums.map { if (it.id == albumId) it.copy(music = null) else it }
    }

    fun setMusicVolume(albumId: String, percent: Int) {
        if (percent !in 0..100) return
        change(successNotice = "Music volume saved.") { albums ->
            albums.map { album -> if (album.id != albumId) album else album.copy(
                music = album.music?.copy(volumePercent = percent)) }
        }
    }

    fun importMusic(albumId: String, source: String) {
        val storage = musicStorage ?: return
        val current = mutableState.value
        if (current.busy || current.error != null || current.albums.none { it.id == albumId }) return
        mutableState.value = current.copy(busy = true, notice = "Importing music...")
        viewModelScope.launch {
            var imported: AlbumMusic? = null
            var committed = false
            try {
                val track = storage.importMusic(source).also { imported = it }.copy(
                    volumePercent = current.albums.single { it.id == albumId }.music?.volumePercent ?: 35)
                val updated = current.albums.map { if (it.id == albumId) it.copy(music = track) else it }
                withContext(NonCancellable) {
                    repository.save(updated)
                    committed = true
                    mutableState.value = AlbumState(updated, busy = false, notice = "Album music saved.")
                    try {
                        storage.delete(current.albums.filter { it.id == albumId }.mapNotNull { it.music }
                            .filter { it.fileName != track.fileName })
                    } catch (_: Exception) {
                        mutableState.value = mutableState.value.copy(notice = "Music saved. Restart to retry unused-file cleanup.")
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = current.copy(busy = false,
                    notice = "Music was not saved. Choose supported audio up to 50 MB and check free storage. Previous music is unchanged.")
            } finally {
                if (!committed) withContext(NonCancellable) {
                    imported?.let { track -> runCatching { storage.delete(listOf(track)) } }
                }
            }
        }
    }

    fun setTheme(albumId: String, theme: AlbumTheme) = change(successNotice = "Album theme saved.") { albums ->
        albums.map { if (it.id == albumId) it.copy(theme = theme) else it }
    }

    fun rename(id: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty() || trimmed.length > 80) return
        change { albums -> albums.map { if (it.id == id) it.copy(title = trimmed) else it } }
    }

    fun delete(id: String) = change { albums -> albums.filterNot { it.id == id } }

    fun removeMedia(albumId: String, mediaId: String) = change { albums ->
        albums.map { album -> if (album.id != albumId) album else album.copy(
            media = album.media.filterNot { it.id == mediaId },
            coverMediaId = album.coverMediaId.takeUnless { it == mediaId }) }
    }

    fun setCover(albumId: String, mediaId: String) = change { albums ->
        albums.map { if (it.id == albumId && it.media.any { media -> media.id == mediaId })
            it.copy(coverMediaId = mediaId) else it }
    }

    fun reorderMedia(albumId: String, orderedIds: List<String>): Boolean {
        val current = mutableState.value
        val album = current.albums.find { it.id == albumId } ?: return false
        if (current.busy || current.error != null || orderedIds.size != album.media.size ||
            orderedIds.toSet() != album.media.map { it.id }.toSet() || orderedIds == album.media.map { it.id }) return false
        val byId = album.media.associateBy { it.id }
        val reordered = album.copy(media = orderedIds.map { byId.getValue(it) })
        change(successNotice = "Album order saved.") { albums -> albums.map { if (it.id == albumId) reordered else it } }
        return true
    }

    private fun change(successNotice: String? = null, transform: (List<Album>) -> List<Album>) {
        val current = mutableState.value
        if (current.busy || current.error != null) return
        val updated = transform(current.albums)
        if (updated == current.albums) return
        mutableState.value = current.copy(busy = true, notice = null)
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    repository.save(updated)
                    mutableState.value = AlbumState(updated, busy = false, notice = successNotice)
                    val retained = updated.flatMap { it.media }.map { it.id }.toSet()
                    try {
                        mediaStorage?.delete(current.albums.flatMap { it.media }.filter { it.id !in retained })
                        val retainedMusic = updated.mapNotNull { it.music?.fileName }.toSet()
                        musicStorage?.delete(current.albums.mapNotNull { it.music }.filter { it.fileName !in retainedMusic })
                        mediaStorage?.clearCaptureStaging(current.albums.map { it.id }.toSet() - updated.map { it.id }.toSet())
                    }
                    catch (_: Exception) {
                        mutableState.value = mutableState.value.copy(notice = "Changes were saved. Some unused private copies could not be removed; restart the app to retry cleanup.")
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = current.copy(busy = false, error = "Could not save changes. Retry loading before making more changes.")
            }
        }
    }

    fun importMedia(albumId: String, sources: List<String>) {
        val storage = mediaStorage ?: return
        val current = mutableState.value
        if (sources.isEmpty() || current.busy || current.error != null || current.albums.none { it.id == albumId }) return
        mutableState.value = current.copy(busy = true, notice = "Importing media…")
        viewModelScope.launch {
            val imported = mutableListOf<AlbumMedia>()
            var persisted = false
            var failed = 0
            var lastReason: String? = null
            try {
                sources.take(20).forEachIndexed { index, source ->
                    mutableState.value = mutableState.value.copy(notice = "Importing ${index + 1} of ${minOf(sources.size, 20)}…")
                    try { imported += storage.importMedia(source) }
                    catch (error: Exception) {
                        if (error is CancellationException) throw error
                        failed++
                        lastReason = when (error) {
                            is MediaImportException -> error.message
                            is SecurityException -> "Access expired. Choose the item again."
                            else -> "The item is unavailable or unsupported. Check free storage and try again."
                        }
                    }
                }
                val albums = current.albums.map { if (it.id == albumId) it.copy(media = it.media + imported) else it }
                if (imported.isNotEmpty()) withContext(NonCancellable) {
                    repository.save(albums)
                    persisted = true
                }
                val result = buildString {
                    append("Imported ${imported.size} item(s).")
                    if (failed > 0) append(" $failed could not be imported. ${lastReason ?: "Try another file."}")
                    if (sources.size > 20) append(" Only the first 20 selections were processed.")
                }
                mutableState.value = AlbumState(albums, busy = false, notice = result)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = current.copy(busy = false, notice = "Import was not saved. Your originals are unchanged. Try again.")
            } finally {
                if (!persisted) withContext(NonCancellable) { storage.delete(imported) }
            }
        }
    }

    fun create(title: String, type: EventType, customEventName: String? = null) {
        val current = mutableState.value
        if (current.busy || current.error != null || title.trim().isEmpty() || title.trim().length > 80) return
        val occasion = if (type == EventType.CUSTOM) customEventName?.trim() else null
        if (type == EventType.CUSTOM && (occasion.isNullOrBlank() || occasion.length > 60)) return
        mutableState.value = current.copy(busy = true)
        viewModelScope.launch {
            try {
                val albums = listOf(Album(UUID.randomUUID().toString(), title.trim(), type, System.currentTimeMillis(), occasion)) + current.albums
                repository.save(albums)
                mutableState.value = AlbumState(albums, busy = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = current.copy(busy = false, error = "Could not save album. Retry loading before creating another.")
            }
        }
    }
}
