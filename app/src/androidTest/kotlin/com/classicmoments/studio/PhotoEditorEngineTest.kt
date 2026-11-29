package com.classicmoments.studio

import android.graphics.*
import androidx.exifinterface.media.ExifInterface
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PhotoEditorEngineTest {
    @Test fun textAndFrameAreRenderedAfterColorFiltersWithoutChangingSource() {
        val bitmap = Bitmap.createBitmap(300, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val output = PhotoEditorEngine.render(bitmap, PhotoEdits(filter = PhotoFilter.MONO,
            overlayText = "OUR DAY", textSize = 0.12f, textY = 0.5f, textBacking = false, frame = PhotoFrame.GOLD))
        try {
            assertEquals(PhotoFrame.GOLD.argb.toInt(), output.getPixel(0, 0))
            assertEquals(Color.BLUE, bitmap.getPixel(0, 0))
            var whitePixels = 0
            for (y in 15 until 165) for (x in 15 until 285) {
                val pixel = output.getPixel(x, y)
                if (Color.red(pixel) > 230 && Color.green(pixel) > 230 && Color.blue(pixel) > 230) whitePixels++
            }
            assertTrue("Caption pixels must be present", whitePixels > 20)
        } finally { output.recycle(); bitmap.recycle() }
    }
    @Test fun textPositionMovesTheRenderedCaption() {
        val bitmap = Bitmap.createBitmap(300, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val base = PhotoEdits(overlayText = "HELLO", textSize = 0.1f, textBacking = false)
        val left = PhotoEditorEngine.render(bitmap, base.copy(textX = 0f, textY = 0f))
        val right = PhotoEditorEngine.render(bitmap, base.copy(textX = 1f, textY = 1f))
        fun centroid(image: Bitmap): Pair<Float, Float> {
            var count = 0; var xSum = 0L; var ySum = 0L
            for (y in 0 until image.height) for (x in 0 until image.width) if (image.getPixel(x, y) != Color.BLUE) {
                count++; xSum += x; ySum += y
            }
            assertTrue(count > 0)
            return xSum.toFloat() / count to ySum.toFloat() / count
        }
        try {
            val first = centroid(left); val last = centroid(right)
            assertTrue(last.first > first.first + 80f)
            assertTrue(last.second > first.second + 60f)
        } finally { left.recycle(); right.recycle(); bitmap.recycle() }
    }
    @Test fun cropPositionSelectsDifferentPixels() {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { drawColor(Color.RED); drawRect(100f, 0f, 200f, 100f, Paint().apply { color = Color.BLUE }) }
        val left = PhotoEditorEngine.render(bitmap, PhotoEdits(crop = PhotoCrop.SQUARE, cropX = 0f))
        val right = PhotoEditorEngine.render(bitmap, PhotoEdits(crop = PhotoCrop.SQUARE, cropX = 1f))
        try {
            assertEquals(Color.RED, left.getPixel(50, 50))
            assertEquals(Color.BLUE, right.getPixel(50, 50))
            assertEquals(Color.RED, bitmap.getPixel(50, 50))
            assertEquals(Color.BLUE, bitmap.getPixel(150, 50))
        } finally { left.recycle(); right.recycle(); bitmap.recycle() }
    }
    @Test fun centerCropRotationAndSourcePixelsArePreserved() {
        val source = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        try {
            val rotated = PhotoEditorEngine.render(source, PhotoEdits(quarterTurns = 1))
            try { assertEquals(40, rotated.width); assertEquals(80, rotated.height); assertEquals(Color.RED, rotated.getPixel(20, 20)) }
            finally { rotated.recycle() }
            val cropped = PhotoEditorEngine.render(source, PhotoEdits(crop = PhotoCrop.SQUARE))
            try { assertEquals(40, cropped.width); assertEquals(40, cropped.height) } finally { cropped.recycle() }
            assertEquals(80, source.width); assertEquals(Color.RED, source.getPixel(0, 0))
        } finally { source.recycle() }
    }
    @Test fun filtersAndAdjustmentsChangeOutputWithoutChangingSource() {
        val source = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(100, 50, 20)) }
        try {
            val mono = PhotoEditorEngine.render(source, PhotoEdits(filter = PhotoFilter.MONO))
            try { val pixel = mono.getPixel(0, 0); assertEquals(Color.red(pixel), Color.green(pixel)); assertEquals(Color.red(pixel), Color.blue(pixel)) }
            finally { mono.recycle() }
            val bright = PhotoEditorEngine.render(source, PhotoEdits(brightness = 0.2f, contrast = 1.1f, saturation = 1.2f, filter = PhotoFilter.WARM))
            try { assertTrue(Color.red(bright.getPixel(0, 0)) > 100) } finally { bright.recycle() }
            assertEquals(Color.rgb(100, 50, 20), source.getPixel(0, 0))
        } finally { source.recycle() }
    }
    @Test fun privateEditedJpegIsIndependentAndReadable() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = MediaFixtures(context)
        val storage = LocalMediaStorage(context)
        val owned = mutableListOf<AlbumMedia>()
        try {
            val original = fixtures.photo()
            val large = Bitmap.createBitmap(2600, 1300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            try { original.outputStream().use { large.compress(Bitmap.CompressFormat.JPEG, 95, it) } } finally { large.recycle() }
            val item = storage.importMedia(FileProvider.getUriForFile(context, "${context.packageName}.testmedia", original).toString()).also { owned += it }
            val bytes = storage.file(item).readBytes()
            val edited = storage.editPhoto(item, PhotoEdits(crop = PhotoCrop.PORTRAIT, quarterTurns = 1)).also { owned += it }
            assertNotEquals(item.id, edited.id)
            assertEquals("image/jpeg", edited.mimeType)
            assertArrayEquals(bytes, storage.file(item).readBytes())
            original.delete()
            val bitmap = requireNotNull(BitmapFactory.decodeFile(storage.file(edited).path))
            try { assertTrue(maxOf(bitmap.width, bitmap.height) <= 2048); assertEquals(0.8f, bitmap.width.toFloat() / bitmap.height, 0.02f) }
            finally { bitmap.recycle() }
        } finally { storage.delete(owned); fixtures.close() }
    }
    @Test fun decodingHonorsJpegExifOrientation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = MediaFixtures(context)
        try {
            val file = fixtures.photo()
            // Avoid the old platform EXIF writer: embed a minimal APP1/TIFF
            // orientation tag in our generated JPEG, then verify it is readable.
            val jpeg = file.readBytes()
            assertEquals(0xff, jpeg[0].toInt() and 0xff)
            assertEquals(0xd8, jpeg[1].toInt() and 0xff)
            val exif = java.nio.ByteBuffer.allocate(36)
            exif.put(0xff.toByte()).put(0xe1.toByte()).putShort(34.toShort())
            exif.put(byteArrayOf(69, 120, 105, 102, 0, 0)) // Exif header
            exif.order(java.nio.ByteOrder.LITTLE_ENDIAN)
            exif.putShort(0x4949.toShort()).putShort(42.toShort()).putInt(8) // TIFF header/IFD offset
            exif.putShort(1.toShort()) // One IFD entry
            exif.putShort(0x0112.toShort()).putShort(3.toShort()).putInt(1) // Orientation, SHORT, count 1
            exif.putShort(6.toShort()).putShort(0.toShort()).putInt(0) // Rotate 90; no next IFD
            file.writeBytes(jpeg.copyOfRange(0, 2) + exif.array() + jpeg.copyOfRange(2, jpeg.size))
            assertEquals(6, ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1))
            val bitmap = PhotoEditorEngine.decode(file, 1024)
            try { assertEquals(120, bitmap.width); assertEquals(160, bitmap.height) } finally { bitmap.recycle() }
        } finally { fixtures.close() }
    }
}
