package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PanoramaScreenTest {
    @get:Rule val compose=createComposeRule()
    @Test fun directionZoomAndResetButtonsControlTheSphericalView() {
        var view by mutableStateOf(PanoramaView())
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { PanoramaControls(view) { view=it } } } }
        compose.onNodeWithText("Look right").performClick();compose.onNodeWithText("Look up").performClick()
        compose.runOnIdle { assertEquals(15f,view.yaw,0f);assertEquals(15f,view.pitch,0f) }
        compose.onNodeWithText("Zoom in").performClick()
        compose.runOnIdle { assertTrue(view.fieldOfView<75f) }
        compose.onNodeWithTag("panorama-reset").performClick()
        compose.runOnIdle { assertEquals(PanoramaView(),view) }
    }
    @Test fun photoActionExplainsUnsupportedFormatDemoRestoresAndBackPreservesTheSource() {
        val fixtures=MediaFixtures(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val file=fixtures.photo();val bytes=file.readBytes()
            val media=AlbumMedia("pano-test",file.name,"image/jpeg",file.name,file.length(),0)
            val restore=StateRestorationTester(compose)
            restore.setContent { StudioTheme { FullscreenMediaViewer(media,file,true,false,{},{},{},{}) } }
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithTag("view-360-photo").performScrollTo().performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText("This image is not in the supported 2:1 full-sphere format. Use a 360 x 180 equirectangular panorama, not an ordinary photo or partial phone panorama.").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("panorama-open").assertIsDisplayed().assertIsNotEnabled()
            compose.onNodeWithTag("panorama-demo").assertIsDisplayed().performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithTag("panorama-gl").fetchSemanticsNodes().isNotEmpty() }
            val initial="Heading 0 degrees, elevation 0 degrees, field of view 75 degrees"
            fun state()=compose.onNodeWithTag("panorama-gl").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            compose.onNodeWithTag("panorama-gl").performTouchInput { swipeLeft() }
            compose.waitUntil(10000) { state()!=initial }
            val moved=state()
            compose.onNodeWithTag("panorama-gl").performTouchInput {
                pinch(center-Offset(30f,0f),center+Offset(30f,0f),center-Offset(80f,0f),center+Offset(80f,0f))
            }
            compose.waitUntil(10000) { state()!=moved }
            val zoomed=state()
            restore.emulateSavedInstanceStateRestore()
            compose.waitUntil(10000) { runCatching { state()==zoomed }.getOrDefault(false) }
            compose.onNodeWithText("360 controls").performClick()
            compose.onNodeWithTag("panorama-reset").performScrollTo().performClick()
            compose.waitUntil(10000) { state()==initial }
            compose.onNodeWithTag("panorama-back").performClick()
            compose.onNodeWithTag("panorama-screen").assertDoesNotExist()
            compose.onNodeWithTag("view-360-photo").assertExists()
            assertArrayEquals(bytes,file.readBytes())
        } finally { fixtures.close() }
    }
}
