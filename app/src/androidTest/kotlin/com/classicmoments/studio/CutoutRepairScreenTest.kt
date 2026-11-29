package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

class CutoutRepairScreenTest {
    @get:Rule val compose = createComposeRule()
    @Test fun brushUndoRedoAndDraftRestorationApplyToNewPreviewFile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext; val fixtures = MediaFixtures(context)
        val draft = PhotoCutoutFiles.file(context, "repair-ui-${UUID.randomUUID()}.png"); val applied = AtomicReference<File?>()
        try {
            val source = fixtures.photo()
            val blank = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
            try { draft.outputStream().use { blank.compress(Bitmap.CompressFormat.PNG, 100, it) } } finally { blank.recycle() }
            val restoration = StateRestorationTester(compose)
            restoration.setContent { StudioTheme { CutoutRepairScreen(source, draft, { applied.set(it) }, {}) } }
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("cutout-repair-canvas").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("cutout-repair-canvas").performTouchInput { click(center) }
            compose.onNodeWithText("Undo correction").assertIsEnabled().performClick()
            compose.onNodeWithText("Apply corrections").assertIsNotEnabled()
            compose.onNodeWithText("Redo correction").performClick()
            restoration.emulateSavedInstanceStateRestore()
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("cutout-repair-canvas").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Apply corrections").assertIsEnabled().performClick()
            compose.waitUntil(15_000) { applied.get() != null }
            assertTrue(applied.get()!!.isFile); assertTrue(source.isFile); assertTrue(draft.isFile)
        } finally { applied.get()?.delete(); draft.delete(); fixtures.close() }
    }
}
