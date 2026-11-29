package com.classicmoments.studio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class CaptureSaveState(val pending: File? = null, val saving: Boolean = false,
    val saved: Boolean = false, val discarded: Boolean = false, val error: String? = null)

class CaptureSaveViewModel(private val albumId: String, private val repository: AlbumRepository,
    private val storage: MediaStorage, private val sourceUri: (File) -> String,
    private val handle: SavedStateHandle = SavedStateHandle(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    stagingDirectory: File? = null,
    private val photoProcessor: suspend (File, CameraLook) -> File? = { _, look ->
        check(look == CameraLook.ORIGINAL) { "Photo filter processing is unavailable" }; null
    }) : ViewModel() {
    private val restored = handle.get<String>("pendingCapture")?.let(::File)?.takeIf { it.exists() }
        ?: stagingDirectory?.listFiles()?.filter { it.isFile &&
            (it.name.startsWith("Photo") || it.name.startsWith("Video")) }?.minByOrNull { it.lastModified() }
    private val mutable = MutableStateFlow(CaptureSaveState(pending = restored,
        error = restored?.let { "An unfinished capture is ready. Retry saving or discard it." }))
    val state = mutable.asStateFlow()

    private fun derivative(file: File): File? = if (CameraLook.fromCaptureName(file.name) == CameraLook.ORIGINAL) null
        else File(file.parentFile, CameraLook.filteredName(file.name))

    fun save(file: File) {
        if (mutable.value.saving || mutable.value.saved) return
        handle["pendingCapture"] = file.path
        mutable.value = CaptureSaveState(pending = file, saving = true)
        viewModelScope.launch {
            val imported = mutableListOf<AlbumMedia>()
            var committed = false
            try {
                val albums = repository.load()
                val album = albums.singleOrNull { it.id == albumId } ?: error("Album no longer exists")
                val look = CameraLook.fromCaptureName(file.name)
                val filtered = derivative(file)
                val originalLabel = if (filtered == null) file.name else "Original ${file.name}"
                val expected = listOf(file to originalLabel) + listOfNotNull(filtered?.let { it to it.name })
                val missing = expected.filter { (_, label) -> album.media.none { it.displayName == label } }
                if (missing.any { it.first == filtered }) {
                    val generated = photoProcessor(file, look)
                    check(generated?.canonicalFile == filtered?.canonicalFile && generated?.isFile == true) { "Filtered capture was not prepared" }
                }
                for ((input, label) in missing) {
                    currentCoroutineContext().ensureActive()
                    val item = storage.importMedia(sourceUri(input)).also { imported += it }
                    // Only the display label changes; private filenames and original bytes are untouched.
                    imported[imported.lastIndex] = item.copy(displayName = label)
                }
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable) {
                    if (imported.isNotEmpty()) repository.save(albums.map { if (it.id == albumId) it.copy(media = it.media + imported) else it })
                    committed = true
                    withContext(ioDispatcher) { expected.forEach { it.first.delete() } }
                }
                handle.remove<String>("pendingCapture")
                mutable.value = CaptureSaveState(saved = true)
            } catch (cancel: CancellationException) {
                mutable.value = CaptureSaveState(pending = file, error = "Saving was interrupted. Retry saving or discard this capture.")
                throw cancel
            } catch (_: OutOfMemoryError) {
                mutable.value = CaptureSaveState(pending = file, error = "Not enough memory to save this photo. Original capture is kept. Close other apps, then retry or discard.")
            } catch (_: Exception) {
                mutable.value = CaptureSaveState(pending = file,
                    error = "Capture was not saved. Check free storage, then retry. Original and any prepared filtered copy are kept until you discard them.")
            } finally {
                if (!committed && imported.isNotEmpty()) withContext(NonCancellable) { runCatching { storage.delete(imported) } }
            }
        }
    }

    fun discard() {
        if (mutable.value.saving) return
        val pending = mutable.value.pending
        viewModelScope.launch {
            withContext(ioDispatcher) { pending?.let { derivative(it)?.delete(); it.delete() } }
            handle.remove<String>("pendingCapture")
            mutable.value = CaptureSaveState(discarded = true)
        }
    }
}
