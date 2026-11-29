package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PresentationPresetDialogTest {
    @get:Rule val compose = createComposeRule()
    private val album = Album("preset", "Family story", EventType.FAMILY, 0)

    @Test fun previewRestoresAndOnlyExplicitApplyReturnsPreset() {
        var applied: PresentationPreset? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme { PresentationPresetDialog(album, true, {}, { applied = it }) } }
        compose.onNodeWithText("Apply preset").assertIsNotEnabled()
        compose.onNodeWithText("Midnight Cinema").performClick()
        compose.onNodeWithText("Preview: Midnight / Slide").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Replay preview").performScrollTo().performClick()
        compose.runOnIdle { assertNull(applied) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Preview: Midnight / Slide").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Apply preset").performClick()
        compose.runOnIdle { assertEquals(PresentationPreset.MIDNIGHT_CINEMA, applied) }
    }

    @Test fun customStyleCanPreviewAndCancelWithoutApply() {
        var applied = false
        var dismissed = false
        compose.setContent { MaterialTheme {
            PresentationPresetDialog(album.copy(theme = AlbumTheme.GARDEN, transition = AlbumTransition.SLIDE), true,
                { dismissed = true }, { applied = true })
        } }
        compose.onNodeWithText("Current style: Custom").assertIsDisplayed()
        compose.onNodeWithText("Apply preset").assertIsNotEnabled()
        compose.onNodeWithText("Classic Elegance").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(dismissed); assertFalse(applied) }
    }
}
