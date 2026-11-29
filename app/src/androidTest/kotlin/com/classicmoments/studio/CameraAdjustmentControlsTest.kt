package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.CameraLimits
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CameraAdjustmentControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun slidersResetToNeutralAndCentreFocusIsAccessible() {
        var state by mutableStateOf(CameraInteractionState(CameraLimits(.6f, 4f, -3, 3, .5f)))
        var focused = false
        compose.setContent { MaterialTheme {
            CameraAdjustmentControls(state, true, { state = state.copy(zoom = it) },
                { state = state.copy(exposure = it) }, { focused = true })
        } }
        compose.onNodeWithTag("camera-adjustments").performClick()
        compose.onNodeWithTag("camera-zoom-slider").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        compose.runOnIdle { assertEquals(3f, state.zoom, .01f) }
        compose.onNodeWithText("1x reset").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1f, state.zoom, 0f) }
        compose.onNodeWithTag("camera-exposure-slider").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        compose.onNodeWithText("Brightness: +1.0 EV").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Reset brightness").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, state.exposure) }
        compose.onNodeWithText("Focus centre").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(focused) }
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Camera adjustments").assertDoesNotExist()
    }

    @Test fun unsupportedControlsExplainLimitsAndRestoredPanelHonoursCaptureLock() {
        var enabled by mutableStateOf(true)
        val restore = StateRestorationTester(compose)
        restore.setContent { MaterialTheme {
            CameraAdjustmentControls(CameraInteractionState(), enabled, { error("Unsupported zoom") },
                { error("Unsupported exposure") }, {})
        } }
        compose.onNodeWithTag("camera-adjustments").performClick()
        compose.onNodeWithText("Zoom adjustment is unavailable on this camera.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("camera-zoom-slider").assertDoesNotExist()
        compose.onNodeWithText("Exposure adjustment is unavailable on this camera.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("camera-exposure-slider").assertDoesNotExist()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Camera adjustments").assertIsDisplayed()
        compose.runOnIdle { enabled = false }
        compose.onNodeWithText("Focus centre").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Reset brightness").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("camera-adjustments").assertIsNotEnabled()
    }
}
