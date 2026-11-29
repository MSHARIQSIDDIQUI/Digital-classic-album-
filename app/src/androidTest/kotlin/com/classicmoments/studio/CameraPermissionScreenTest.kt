package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.assertTrue

class CameraPermissionScreenTest {
    @get:Rule val compose = createComposeRule()
    @Test fun deniedAccessKeepsBackAndPermissionActionsAvailable() {
        var requested = false
        var closed = false
        compose.setContent { MaterialTheme { CameraPermissionScreen({ requested = true }, {}, { closed = true }) } }
        compose.onNodeWithText("Camera access").assertIsDisplayed()
        compose.onNodeWithText("Allow camera").performClick()
        compose.onNodeWithText("Back to album").performClick()
        compose.runOnIdle { assertTrue(requested); assertTrue(closed) }
    }
}
