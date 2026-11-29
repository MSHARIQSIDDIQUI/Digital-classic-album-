package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PhotoEditHistoryTest {
    @Test fun undoRedoBranchesAndNoOps() {
        val rotated = PhotoEdits(quarterTurns = 1)
        val warm = rotated.copy(filter = PhotoFilter.WARM)
        var history = PhotoEditHistory().record(rotated).record(warm)
        assertEquals(warm, history.current)
        history = history.undo()
        assertEquals(rotated, history.current)
        assertEquals(warm, history.redo().current)
        assertEquals(history, history.record(rotated))
        history = history.record(rotated.copy(crop = PhotoCrop.SQUARE))
        assertFalse(history.canRedo)
        assertEquals(rotated, history.undo().current)
    }
    @Test fun resetIsUndoableAndHistoryIsBounded() {
        val rotated = PhotoEdits(quarterTurns = 1)
        assertEquals(rotated, PhotoEditHistory().record(rotated).record(PhotoEdits()).undo().current)
        var history = PhotoEditHistory()
        repeat(100) { history = history.record(PhotoEdits(brightness = (it + 1) / 200f)) }
        assertEquals(PhotoEditHistory.MAX_ENTRIES, history.entries.size)
        assertEquals(history.entries.lastIndex, history.position)
        repeat(100) { history = history.undo() }
        assertFalse(history.canUndo)
    }
    @Test fun cropPositionsMapToBoundedPixelCoordinates() {
        val square = PhotoEdits(crop = PhotoCrop.SQUARE)
        assertEquals(PhotoCropBounds(0, 0, 100, 100), square.copy(cropX = 0f).cropBounds(200, 100))
        assertEquals(PhotoCropBounds(100, 0, 100, 100), square.copy(cropX = 1f).cropBounds(200, 100))
        assertEquals(PhotoCropBounds(50, 0, 100, 100), square.cropBounds(200, 100))
        assertEquals(PhotoCropBounds(0, 100, 100, 100), square.copy(cropY = 1f).cropBounds(100, 200))
        assertEquals(PhotoCropBounds(0, 0, 200, 100), PhotoEdits(cropX = 1f).cropBounds(200, 100))
    }
}
