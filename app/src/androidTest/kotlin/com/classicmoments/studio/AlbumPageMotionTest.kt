package com.classicmoments.studio

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.AlbumTransition
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AlbumPageMotionTest {
    @get:Rule val compose = createComposeRule()
    @Test fun slideEntersFromNavigationDirectionAndSettlesWithinViewport() {
        var direction by mutableIntStateOf(1)
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme {
            AlbumPageMotion(AlbumTransition.SLIDE, direction, Modifier.size(240.dp).testTag("motion-viewport")) {
                Text("Page", it.testTag("motion-content"))
            }
        } }
        compose.mainClock.advanceTimeBy(32)
        val viewport = compose.onNodeWithTag("motion-viewport").fetchSemanticsNode().boundsInRoot
        assertTrue(compose.onNodeWithTag("motion-content").fetchSemanticsNode().boundsInRoot.left > viewport.left)
        compose.mainClock.advanceTimeBy(400)
        assertEquals(viewport.left, compose.onNodeWithTag("motion-content").fetchSemanticsNode().boundsInRoot.left, 0.5f)
        compose.runOnIdle { direction = -1 }
        compose.mainClock.advanceTimeBy(32)
        assertTrue(compose.onNodeWithTag("motion-content").fetchSemanticsNode().boundsInRoot.right < viewport.right)
        compose.mainClock.advanceTimeBy(400)
        assertEquals(viewport.right, compose.onNodeWithTag("motion-content").fetchSemanticsNode().boundsInRoot.right, 0.5f)
        compose.mainClock.autoAdvance = true
    }
}
