package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.*
import org.junit.*
import org.junit.Assert.*

class ArrangeMediaScreenTest {
    @get:Rule val compose = createComposeRule()
    private val photo = AlbumMedia("photo", "First photo.jpg", "image/jpeg", "photo.jpg", 12, 0)
    private val video = AlbumMedia("video", "Second video.mp4", "video/mp4", "video.mp4", 20, 0)
    private val album = Album("test", "Story", EventType.FAMILY, 0, media = listOf(photo, video), coverMediaId = photo.id)

    @Test fun draftSurvivesRestorationAndBoundaryMovesAreDisabled() {
        var saved: List<String>? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme { ArrangeMediaScreen(album, false, null, { null }, { saved = it; true }, {}, {}) } }
        compose.onNodeWithText("Save order").assertIsNotEnabled()
        compose.onNodeWithTag("earlier-photo").assertIsNotEnabled()
        compose.onNodeWithTag("later-video").assertIsNotEnabled()
        compose.onNodeWithTag("later-photo").performClick()
        compose.onNodeWithTag("position-photo").assertTextEquals("Item 2 of 2")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("position-video").assertTextEquals("Item 1 of 2")
        compose.onNodeWithText("Save order").performClick()
        compose.runOnIdle { assertEquals(listOf("video", "photo"), saved) }
    }

    @Test fun cancelRequiresConfirmationAndDoesNotSaveDraft() {
        var closed = false
        var saveCalls = 0
        compose.setContent { MaterialTheme { ArrangeMediaScreen(album, false, null, { null }, { saveCalls++; true }, {}, { closed = true }) } }
        compose.onNodeWithTag("later-photo").performClick()
        compose.onNodeWithText("Cancel arrangement").performClick()
        compose.onNodeWithText("Keep arranging").performClick()
        compose.onNodeWithTag("position-photo").assertTextEquals("Item 2 of 2")
        compose.onNodeWithText("Cancel arrangement").performClick()
        compose.onNodeWithText("Discard changes").performClick()
        compose.runOnIdle { assertTrue(closed); assertEquals(0, saveCalls) }
    }
}
