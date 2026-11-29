package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SwipeMediaNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val photo = AlbumMedia("photo", "First.jpg", "image/jpeg", "first.jpg", 12, 0)
    private val video = AlbumMedia("video", "Middle.mp4", "video/mp4", "middle.mp4", 20, 0)
    private val last = photo.copy(id = "last", displayName = "Last.jpg", fileName = "last.jpg")
    private val items = listOf(photo, video, last)

    @Test fun albumPlayerSwipesBothDirectionsAndKeepsManualSelectionPaused() {
        val album = Album("swipe", "Swipe story", EventType.FAMILY, 0, media = items)
        compose.setContent { MaterialTheme {
            AlbumPlayerScreen(album, { null }, {}, awaitPhotoDelay = { awaitCancellation() },
                page = { media, _, modifier -> Text("Active ${media.id}", modifier) })
        } }
        compose.onNodeWithText("Begin album").performClick()
        compose.onNodeWithTag("album-media-pager").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Active video").assertIsDisplayed()
        compose.onNodeWithTag("album-media-pager").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Active last").assertIsDisplayed()
        compose.onNodeWithTag("album-media-pager").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Active last").assertIsDisplayed()
        compose.onNodeWithTag("album-media-pager").performTouchInput { swipeRight() }
        compose.onNodeWithText("Active video").assertIsDisplayed()
        compose.onNodeWithText("Show controls").performClick()
        compose.onNodeWithText("Item 2 of 3").assertIsDisplayed()
        compose.onNodeWithText("Keep controls visible").performClick()
        compose.onNodeWithText("Hide controls").assertIsDisplayed()
    }

    @Test fun thumbnailViewerSwipesPhotosAndVideoAndToolsTargetSettledSelection() {
        val fixtures = MediaFixtures(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val files = mapOf(photo.id to fixtures.photo(), video.id to fixtures.video(), last.id to fixtures.photo("last.jpg"))
            var selected by mutableStateOf(photo)
            var edited: String? = null
            var trimmed: String? = null
            compose.setContent { MaterialTheme {
                MediaViewer(selected, files[selected.id], true, false, {}, {}, {},
                    onEdit = { edited = selected.id }, onTrim = { trimmed = selected.id },
                    mediaItems = items, mediaFile = { files[it.id] }, onSelect = { selected = it })
            } }
            compose.onNodeWithTag("viewer-media-pager").performTouchInput { swipeLeft() }
            compose.runOnIdle { assertEquals(video.id, selected.id) }
            compose.onNodeWithContentDescription("Play video").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("video-play-button").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Trim video").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(video.id, trimmed); assertNull(edited) }
            compose.onNodeWithText("Hide controls").performClick()
            compose.onNodeWithTag("viewer-media-pager").performTouchInput { swipeLeft() }
            compose.runOnIdle { assertEquals(last.id, selected.id) }
            compose.onNodeWithTag("video-player").assertDoesNotExist()
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Edit photo").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(last.id, edited) }
            compose.onNodeWithText("Hide controls").performClick()
            compose.onNodeWithTag("viewer-media-pager").performTouchInput { swipeRight() }
            compose.runOnIdle { assertEquals(video.id, selected.id) }
            compose.onNodeWithTag("viewer-media-pager").performTouchInput { swipeRight() }
            compose.runOnIdle { assertEquals(photo.id, selected.id) }
        } finally { fixtures.close() }
    }
}
