package com.classicmoments.studio

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.*
import org.junit.Assert.*

class VideoTrimScreenTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var fixtures: MediaFixtures
    @Before fun before() { fixtures = MediaFixtures(InstrumentationRegistry.getInstrumentation().targetContext) }
    @After fun after() { fixtures.close() }
    @Test fun selectionRestoresAndSaveReceivesExactRange() {
        val file = fixtures.video()
        val media = AlbumMedia("trim-ui", "Video.mp4", "video/mp4", "video.mp4", file.length(), 0)
        var saved: VideoTrim? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent { StudioTheme {
            VideoTrimScreen(media, file, 1, false, null, false, null, { saved = it; false }, {}, {}, {})
        } }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("trim-start").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Save trimmed copy").assertIsNotEnabled()
        compose.onNodeWithTag("trim-start").performSemanticsAction(SemanticsActions.SetProgress) { it(500f) }
        compose.onNodeWithTag("trim-end").performSemanticsAction(SemanticsActions.SetProgress) { it(1500f) }
        restoration.emulateSavedInstanceStateRestore()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("trim-start").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Save trimmed copy").performClick()
        compose.runOnIdle { assertEquals(VideoTrim(500, 1500), saved) }
        compose.onNodeWithText("Reset selection").performScrollTo().performClick()
        compose.onNodeWithText("Save trimmed copy").assertIsNotEnabled()
    }
}
