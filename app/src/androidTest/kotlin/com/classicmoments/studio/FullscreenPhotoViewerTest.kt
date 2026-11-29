package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.AlbumMedia
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FullscreenPhotoViewerTest {
    @get:Rule val compose = createComposeRule()
    private val photo = AlbumMedia("fullscreen", "Portrait.jpg", "image/jpeg", "portrait.jpg", 12, 0)

    @Test fun photoStartsFullViewportAndToolsOverlayWithoutShrinkingIt() {
        val fixtures = MediaFixtures(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val file = fixtures.photo()
            val original = file.readBytes()
            var edited = false
            val restore = StateRestorationTester(compose)
            restore.setContent { MaterialTheme {
                MediaViewer(photo, file, true, false, {}, {}, {}, onEdit = { edited = true })
            } }
            compose.onNodeWithText("Show controls").assertIsDisplayed()
            compose.onNodeWithText("Edit photo").assertDoesNotExist()
            fun assertFullSize() {
                val surface = compose.onNodeWithTag("single-photo-surface").fetchSemanticsNode().boundsInRoot
                val image = compose.onNodeWithTag("single-photo-media").fetchSemanticsNode().boundsInRoot
                assertEquals(surface.width, image.width, 1f)
                assertEquals(surface.height, image.height, 1f)
            }
            assertFullSize()
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Fit whole frame").performScrollTo().performClick()
            assertFullSize()
            compose.onNodeWithText("Hide controls").performClick()
            restore.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Fill screen").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Edit photo").performScrollTo().performClick()
            compose.runOnIdle { assertTrue(edited) }
            assertArrayEquals(original, file.readBytes())
        } finally { fixtures.close() }
    }

    @Test fun missingPhotoShowsRecoveryToolsAndRemovalRequiresConfirmation() {
        var removed = false; var closed = false
        compose.setContent { MaterialTheme {
            MediaViewer(photo, null, true, false, { closed = true }, {}, { removed = true })
        } }
        compose.onNodeWithText("This private copy is missing.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Edit photo").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Share photo").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Remove item").performScrollTo().performClick()
        compose.runOnIdle { assertFalse(removed) }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Close viewer").performClick()
        compose.runOnIdle { assertTrue(closed); assertFalse(removed) }
    }
}
