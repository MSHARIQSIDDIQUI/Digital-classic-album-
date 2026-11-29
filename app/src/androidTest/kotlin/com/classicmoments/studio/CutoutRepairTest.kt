package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class CutoutRepairTest {
    @Test fun restoringMissingSubjectUsesOriginalRgbAndAlphaWhileEraseLeavesOtherSubjectsIntact() {
        val original = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val draft = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.BLUE); original.setPixel(20, 50, Color.GREEN); original.setPixel(80, 50, Color.argb(128, 255, 0, 0))
        draft.setPixel(20, 50, Color.GREEN)
        val output = CutoutRepairEngine.render(original, draft, listOf(
            RepairStroke(RepairMode.RESTORE, .1f, listOf(RepairPoint(.8f, .5f))),
            RepairStroke(RepairMode.ERASE, .08f, listOf(RepairPoint(.2f, .5f)))))
        try {
            assertEquals(0, Color.alpha(output.getPixel(20, 50)))
            assertEquals(original.getPixel(80, 50), output.getPixel(80, 50))
            assertEquals(128, Color.alpha(output.getPixel(80, 50)))
            assertEquals(Color.GREEN, draft.getPixel(20, 50)); assertEquals(Color.GREEN, original.getPixel(20, 50))
            assertEquals(0, Color.alpha(draft.getPixel(80, 50)))
        } finally { output.recycle(); original.recycle(); draft.recycle() }
    }
    @Test fun appliedCorrectionsProduceNewPngWithoutOverwritingSourceOrPreviousDraft() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext; val fixtures = MediaFixtures(context)
        val draft = PhotoCutoutFiles.file(context, "repair-test-${UUID.randomUUID()}.png"); var result: File? = null
        try {
            val source = fixtures.photo(); val sourceBytes = source.readBytes()
            val blank = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
            try { draft.outputStream().use { blank.compress(Bitmap.CompressFormat.PNG, 100, it) } } finally { blank.recycle() }
            val draftBytes = draft.readBytes()
            result = CutoutRepairEngine.save(context, source, draft,
                listOf(RepairStroke(RepairMode.RESTORE, .1f, listOf(RepairPoint(.5f, .5f)))))
            val image = PhotoEditorEngine.decode(result, 2048); val original = PhotoEditorEngine.decode(source, 2048)
            try { assertEquals(original.getPixel(80, 60), image.getPixel(80, 60)); assertEquals(0, Color.alpha(image.getPixel(0, 0))) }
            finally { image.recycle(); original.recycle() }
            assertNotEquals(draft.name, result.name); assertArrayEquals(sourceBytes, source.readBytes()); assertArrayEquals(draftBytes, draft.readBytes())
        } finally { result?.delete(); draft.delete(); fixtures.close() }
    }
}
