package com.classicmoments.albums

data class PhotoEditHistory(val entries: List<PhotoEdits> = listOf(PhotoEdits()), val position: Int = 0) {
    init { require(entries.isNotEmpty() && entries.size <= MAX_ENTRIES && position in entries.indices) }
    val current: PhotoEdits get() = entries[position]
    val canUndo: Boolean get() = position > 0
    val canRedo: Boolean get() = position < entries.lastIndex
    fun record(edits: PhotoEdits): PhotoEditHistory {
        if (edits == current) return this
        val updated = (entries.take(position + 1) + edits).takeLast(MAX_ENTRIES)
        return PhotoEditHistory(updated, updated.lastIndex)
    }
    fun undo() = if (canUndo) copy(position = position - 1) else this
    fun redo() = if (canRedo) copy(position = position + 1) else this
    companion object { const val MAX_ENTRIES = 51 }
}
