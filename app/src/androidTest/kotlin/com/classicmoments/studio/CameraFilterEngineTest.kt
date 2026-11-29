package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.util.UUID

class CameraFilterEngineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun rendererUsesTheSamePresetMatrixAndPreservesSourcePixels() {
        val source = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(50, 100, 150)) }
        try {
            for (look in CameraLook.entries) {
                val result = CameraFilterEngine.render(source, look)
                try {
                    val pixel = result.getPixel(2, 2); val m = look.matrix()
                    for (row in 0..2) {
                        val expected = (m[row * 5] * 50 + m[row * 5 + 1] * 100 + m[row * 5 + 2] * 150 + m[row * 5 + 4]).toInt().coerceIn(0, 255)
                        val actual = listOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))[row]
                        assertTrue("${look.name} channel$row expected=$expected actual=$actual", kotlin.math.abs(actual - expected) <= 1)
                    }
                    assertEquals(Color.rgb(50, 100, 150), source.getPixel(2, 2))
                } finally { result.recycle() }
            }
        } finally { source.recycle() }
    }
    @Test fun nativeFilteredCaptureCommitsBothCopiesAndKeepsOriginalBytesAndCoverInRoom() = runBlocking<Unit> {
        val id = "filter-${UUID.randomUUID()}"
        val directory = CaptureStaging.directory(context, id).apply { mkdirs() }
        val source = File(directory, "Photo-MONO-test.jpg")
        val bitmap = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(80, 140, 200)) }
        try { source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } } finally { bitmap.recycle() }
        val bytes = source.readBytes()
        val database = Room.inMemoryDatabaseBuilder(context, AlbumDatabase::class.java).build()
        val storage = LocalMediaStorage(context); val owned = mutableListOf<AlbumMedia>()
        try {
            database.albums().setMetadata(MetadataEntity("legacy_imported", "true"))
            val repo = RoomAlbumRepository(context, database)
            repo.save(listOf(Album(id, "Camera filter", EventType.FAMILY, 1, theme = AlbumTheme.GARDEN)))
            val prepared = CameraFilterEngine.filteredCopy(source, CameraLook.MONO)!!
            assertArrayEquals(bytes, source.readBytes()); assertEquals(prepared, CameraFilterEngine.filteredCopy(source, CameraLook.MONO))
            val model = withContext(Dispatchers.Main) {
                CaptureSaveViewModel(id, repo, storage, { FileProvider.getUriForFile(context, "${context.packageName}.captures", it).toString() },
                    SavedStateHandle(), stagingDirectory = directory, photoProcessor = CameraFilterEngine::filteredCopy)
            }
            withContext(Dispatchers.Main) { model.save(source) }
            val result = withTimeout(20_000) { model.state.first { it.saved || it.error != null } }
            assertTrue(result.error.orEmpty(), result.saved)
            val album = repo.load().single(); owned += album.media
            assertEquals(2, album.media.size); assertEquals(AlbumTheme.GARDEN, album.theme); assertNull(album.coverMediaId)
            val original = album.media.single { it.displayName.startsWith("Original ") }
            val filtered = album.media.single { it.displayName.startsWith("Filtered-") }
            assertArrayEquals(bytes, storage.file(original).readBytes())
            val image = BitmapFactory.decodeFile(storage.file(filtered).path)
            try { val p = image.getPixel(80, 60); assertTrue(kotlin.math.abs(Color.red(p) - Color.green(p)) <= 2); assertTrue(kotlin.math.abs(Color.green(p) - Color.blue(p)) <= 2) }
            finally { image.recycle() }
            assertFalse(source.exists()); assertFalse(prepared.exists())
        } finally { storage.delete(owned); database.close(); directory.listFiles()?.forEach { it.delete() }; directory.delete() }
    }
}
