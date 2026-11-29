package com.classicmoments.studio

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.*
import org.junit.Assert.*

class PhotoEditorScreenTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var fixtures: MediaFixtures
    private val media = AlbumMedia("edit-test", "Photo.jpg", "image/jpeg", "photo.jpg", 10, 0)
    @Before fun before() { fixtures = MediaFixtures(InstrumentationRegistry.getInstrumentation().targetContext) }
    @After fun after() { fixtures.close() }
    private fun show(text: String) { compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasText(text)) }
    private fun previewReady() {
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Edited photo preview").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun textAndFrameDraftHistoryRestoreAndSaveTogether() {
        val file = fixtures.photo()
        val caption = "Family | memories\nعيد"
        var saved: PhotoEdits? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent { StudioTheme {
            PhotoEditorScreen(media, file, 1, false, null, { saved = it; false }, {}, {})
        } }
        previewReady()
        compose.onNodeWithText("Decor tools").performClick()
        compose.onNodeWithText("Text tools").performClick()
        show("Add text"); compose.onNodeWithText("Add text").performClick()
        compose.onNodeWithText("Caption").performTextInput(caption)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Undo").assertIsNotEnabled()
        compose.onNodeWithText("Add text").performClick()
        compose.onNodeWithText("Caption").performTextInput(caption)
        compose.onNodeWithText("Apply text").performClick()
        show("Gold text"); compose.onNodeWithText("Gold text").performScrollTo().performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-text-x"))
        compose.onNodeWithTag("edit-text-x").performSemanticsAction(SemanticsActions.SetProgress) { it(0.8f) }
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-text-y"))
        compose.onNodeWithTag("edit-text-y").performSemanticsAction(SemanticsActions.SetProgress) { it(0.2f) }
        compose.onNodeWithText("Decor tools").performClick()
        compose.onNodeWithText("Frame tools").performClick()
        show("White frame"); compose.onNodeWithText("White frame").performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-frame-width"))
        compose.onNodeWithTag("edit-frame-width").performSemanticsAction(SemanticsActions.SetProgress) { it(0.05f) }
        compose.onNodeWithText("Decor tools").performClick()
        compose.onNodeWithText("Blur tools").performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-blur"))
        compose.onNodeWithTag("edit-blur").performSemanticsAction(SemanticsActions.SetProgress) { it(0.7f) }
        show("Clear focus: Off"); compose.onNodeWithText("Clear focus: Off").performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-focus-x"))
        compose.onNodeWithTag("edit-focus-x").performSemanticsAction(SemanticsActions.SetProgress) { it(0.3f) }
        restoration.emulateSavedInstanceStateRestore()
        previewReady()
        compose.onNodeWithText("Save edited copy").performClick()
        compose.runOnIdle {
            assertEquals(caption, saved!!.overlayText)
            assertEquals(PhotoTextColor.GOLD, saved!!.textColor)
            assertEquals(PhotoFrame.WHITE, saved!!.frame)
            assertEquals(0.8f, saved!!.textX, 0.01f)
            assertEquals(0.2f, saved!!.textY, 0.01f)
            assertEquals(0.05f, saved!!.frameWidth, 0.01f)
            assertEquals(0.7f, saved!!.blurStrength, 0.01f)
            assertTrue(saved!!.focusEnabled)
            assertEquals(0.3f, saved!!.focusX, 0.01f)
        }
        compose.onNodeWithText("Filter tools").performClick()
        show("Reset edits"); compose.onNodeWithText("Reset edits").performClick()
        compose.onNodeWithText("Save edited copy").assertIsNotEnabled()
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Save edited copy").performClick()
        compose.runOnIdle { assertEquals(caption, saved!!.overlayText); assertEquals(PhotoFrame.WHITE, saved!!.frame) }
    }

    @Test fun movableCropUndoRedoAndHistorySurviveRestoration() {
        val file = fixtures.photo()
        var saved: PhotoEdits? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent { StudioTheme {
            PhotoEditorScreen(media, file, 1, false, null, { saved = it; false }, {}, {})
        } }
        previewReady()
        compose.onNodeWithText("Undo").assertIsNotEnabled()
        compose.onNodeWithText("Redo").assertIsNotEnabled()
        compose.onNodeWithText("Crop tools").performClick()
        show("Rotate 90°"); compose.onNodeWithText("Rotate 90°").performClick()
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Save edited copy").assertIsNotEnabled()
        compose.onNodeWithText("Redo").performClick()
        show("Crop: Original"); compose.onNodeWithText("Crop: Original").performClick()
        compose.onNodeWithText("Square 1:1").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("crop-position-preview").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-crop-y"))
        compose.onNodeWithTag("edit-crop-y").performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        compose.onNodeWithText("Done positioning").performClick()
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithTag("edit-crop-y").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo,
            androidx.compose.ui.semantics.ProgressBarRangeInfo(0.5f, 0f..1f)))
        compose.onNodeWithText("Redo").performClick()
        compose.onNodeWithText("Filter tools").performClick()
        compose.onNodeWithText("Warm").performClick()
        show("Reset edits"); compose.onNodeWithText("Reset edits").performClick()
        compose.onNodeWithText("Save edited copy").assertIsNotEnabled()
        compose.onNodeWithText("Undo").performClick()
        restoration.emulateSavedInstanceStateRestore()
        previewReady()
        compose.onNodeWithText("Redo").assertIsEnabled().performClick()
        compose.onNodeWithText("Save edited copy").assertIsNotEnabled()
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Filter tools").performClick()
        compose.onNodeWithText("Mono").performClick()
        compose.onNodeWithText("Redo").assertIsNotEnabled()
        compose.onNodeWithText("Save edited copy").performClick()
        compose.runOnIdle {
            assertEquals(1, saved!!.quarterTurns)
            assertEquals(PhotoCrop.SQUARE, saved!!.crop)
            assertEquals(1f, saved!!.cropY, 0.001f)
            assertEquals(PhotoFilter.MONO, saved!!.filter)
        }
    }

    @Test fun draftRestoresBeforeAfterResetAndSavePayload() {
        val file = fixtures.photo()
        var saved: PhotoEdits? = null
        var closed = false
        val restoration = StateRestorationTester(compose)
        restoration.setContent { StudioTheme {
            PhotoEditorScreen(media, file, 1, false, null, { saved = it; false }, {}, { closed = true })
        } }
        previewReady()
        compose.onNodeWithText("Save edited copy").assertIsNotEnabled()
        compose.onNodeWithText("Crop tools").performClick()
        compose.onNodeWithText("Rotate 90°").assertIsDisplayed().performClick()
        show("Crop: Original"); compose.onNodeWithText("Crop: Original").performClick()
        compose.onNodeWithText("Square 1:1").performClick()
        compose.onNodeWithText("Done positioning").performClick()
        compose.onNodeWithText("Color tools").performClick()
        compose.onNodeWithTag("edit-brightness").assertIsDisplayed()
        compose.onNodeWithTag("edit-brightness").performSemanticsAction(SemanticsActions.SetProgress) { it(0.2f) }
        compose.onNodeWithText("Filter tools").performClick()
        compose.onNodeWithText("Warm").assertIsDisplayed().performClick()
        restoration.emulateSavedInstanceStateRestore()
        previewReady()
        compose.onNodeWithText("Show original").performClick()
        compose.onNodeWithContentDescription("Original photo preview").assertIsDisplayed()
        compose.onNodeWithText("Show edited").performClick()
        compose.onNodeWithText("Save edited copy").performClick()
        compose.runOnIdle {
            assertEquals(1, saved!!.quarterTurns)
            assertEquals(PhotoCrop.SQUARE, saved!!.crop)
            assertEquals(PhotoFilter.WARM, saved!!.filter)
            assertEquals(0.2f, saved!!.brightness, 0.01f)
        }
        show("Reset edits"); compose.onNodeWithText("Reset edits").performClick()
        compose.onNodeWithText("Save edited copy").assertIsNotEnabled()
        compose.onNodeWithText("Crop tools").performClick()
        compose.onNodeWithText("Crop: Original").assertIsDisplayed()
        compose.onNodeWithText("Close editor").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun closeRequiresDiscardAndNeverSaves() {
        var closed = false
        var saves = 0
        val file = fixtures.photo()
        compose.setContent { StudioTheme {
            PhotoEditorScreen(media, file, 1, false, null, { saves++; false }, {}, { closed = true })
        } }
        previewReady()
        show("Rotate 90°"); compose.onNodeWithText("Rotate 90°").performClick()
        compose.onNodeWithText("Close editor").performClick()
        compose.onNodeWithText("Keep editing").performClick()
        compose.runOnIdle { assertFalse(closed) }
        compose.onNodeWithText("Close editor").performClick()
        compose.onNodeWithText("Discard edits").performClick()
        compose.runOnIdle { assertTrue(closed); assertEquals(0, saves) }
    }
}
