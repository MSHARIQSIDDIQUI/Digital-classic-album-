package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.*
import org.junit.*
import org.junit.Assert.*

class BeautyStudioTest {
    @get:Rule val compose = createComposeRule()
    private fun show(text: String) { compose.onNodeWithText(text).performScrollTo() }
    private fun ready() { compose.waitUntil(10000) { runCatching { compose.onNodeWithTag("beauty-apply").assertIsEnabled(); true }.getOrDefault(false) } }
    @Test fun precisionRetouchUndoRedoAndDraftRestorationPreserveAllThreeTools() {
        val source=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(140,100,80)) }
        var applied: BeautyEdits? = null
        val restore=StateRestorationTester(compose)
        restore.setContent { MaterialTheme { BeautyStudioScreen("test",source,BeautyEdits(),{ applied=it },{}) } }
        show("Precision point controls"); compose.onNodeWithText("Precision point controls").performClick()
        compose.onNodeWithTag("beauty-target-x").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(.25f) }
        compose.waitUntil(10000) { runCatching { compose.onNodeWithText("Sample at crosshair").assertIsEnabled();true }.getOrDefault(false) }
        show("Sample at crosshair"); compose.onNodeWithText("Sample at crosshair").performClick()
        compose.onNodeWithTag("beauty-target-x").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(.65f) }
        show("Retouch at crosshair"); compose.onNodeWithText("Retouch at crosshair").performClick(); ready()
        show("Under-eye"); compose.onNodeWithText("Under-eye").performClick()
        show("Retouch at crosshair"); compose.onNodeWithText("Retouch at crosshair").performClick(); ready()
        show("Skin tone"); compose.onNodeWithText("Skin tone").performClick()
        compose.onNodeWithTag("beauty-lightness").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(.2f) }
        show("Retouch at crosshair"); compose.onNodeWithText("Retouch at crosshair").performClick(); ready()
        compose.onNodeWithText("Undo retouch").performClick(); ready()
        compose.onNodeWithText("Redo retouch").performClick(); ready()
        restore.emulateSavedInstanceStateRestore(); ready()
        compose.onNodeWithText("Before retouch").performClick()
        compose.onNodeWithText("Show retouched").assertIsDisplayed().performClick()
        compose.onNodeWithTag("beauty-apply").performClick()
        compose.runOnIdle {
            assertEquals(listOf(BeautyTool.BLEMISH,BeautyTool.UNDER_EYE,BeautyTool.TONE),applied!!.strokes.map { it.tool })
            assertEquals(BeautyPoint.at(.25f,.5f),applied!!.strokes.first().sample)
            assertEquals(.2f,applied!!.strokes.last().lightness,.001f)
        }
    }
    @Test fun autoSampleRepairsATapWithoutManualSampleAndStoresTheChosenPoint() {
        val source=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(160,120,100)) }
        var applied: BeautyEdits?=null
        compose.setContent { MaterialTheme { BeautyStudioScreen("auto",source,BeautyEdits(),{ applied=it },{}) } }
        show("Precision point controls");compose.onNodeWithText("Precision point controls").performClick()
        compose.waitUntil(10000) { runCatching { compose.onNodeWithText("Retouch at crosshair").assertIsEnabled();true }.getOrDefault(false) }
        show("Retouch at crosshair");compose.onNodeWithText("Retouch at crosshair").performClick();ready()
        compose.onNodeWithTag("beauty-apply").performClick()
        compose.runOnIdle {
            val stroke=applied!!.strokes.single()
            assertEquals(BeautyTool.BLEMISH,stroke.tool);assertNotNull(stroke.sample);assertNotEquals(stroke.points.first(),stroke.sample)
        }
    }

    @Test fun closingWithChangesRequiresDiscardAndDoesNotApply() {
        val source=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        var closed=false; var applied=false
        compose.setContent { MaterialTheme { BeautyStudioScreen("test",source,BeautyEdits(),{ applied=true },{ closed=true }) } }
        show("Skin tone"); compose.onNodeWithText("Skin tone").performClick()
        show("Precision point controls"); compose.onNodeWithText("Precision point controls").performClick()
        compose.waitUntil(10000) { runCatching { compose.onNodeWithText("Retouch at crosshair").assertIsEnabled();true }.getOrDefault(false) }
        show("Retouch at crosshair"); compose.onNodeWithText("Retouch at crosshair").performClick(); ready()
        compose.onNodeWithText("Close retouch").performClick()
        compose.onNodeWithText("Keep retouching").performClick()
        compose.runOnIdle { assertFalse(closed);assertFalse(applied) }
        compose.onNodeWithText("Close retouch").performClick()
        compose.onNodeWithText("Discard retouches").performClick()
        compose.runOnIdle { assertTrue(closed);assertFalse(applied) }
    }
}
