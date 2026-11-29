package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.CameraLook
import org.junit.Rule
import org.junit.Test

class CameraLookControlsTest {
    @get:Rule val compose = createComposeRule()
    @Test fun selectedLookRestoresAndCaptureLockDisablesAllPresets() {
        var blocked by mutableStateOf(false)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme {
            var name by rememberSaveable { mutableStateOf(CameraLook.ORIGINAL.name) }
            CameraLookControls(CameraLook.valueOf(name), !blocked) { name = it.name }
        } }
        compose.onNodeWithTag("camera-look-MONO").performClick()
        compose.onNodeWithTag("camera-look-MONO").assertIsSelected()
        compose.onNodeWithText("Saves original + Mono copy. Filtered copy up to 2048 px; original resolution is kept.").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore(); compose.onNodeWithTag("camera-look-MONO").assertIsSelected()
        compose.runOnIdle { blocked = true }
        CameraLook.entries.forEach { compose.onNodeWithTag("camera-look-${it.name}").assertIsNotEnabled() }
    }
}
