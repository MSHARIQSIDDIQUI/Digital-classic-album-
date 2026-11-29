package com.classicmoments.studio

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ViewerHomeNavigationTest {
    @get:Rule val compose = createComposeRule()
    @Test fun homeLeavesBothViewingModesAndReopeningKeepsAlbumMedia() {
        val fixtures = MediaFixtures(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val file = fixtures.photo()
            val bytes = file.readBytes()
            val photo = AlbumMedia("home-photo", file.name, "image/jpeg", file.name, file.length(), 0)
            val album = Album("home-album", "Home navigation album", EventType.FAMILY, 0, media = listOf(photo))
            compose.setContent { StudioTheme {
                AlbumLibrary(AlbumState(listOf(album), busy = false), { _, _, _ -> }, {}, mediaFile = { file })
            } }
            fun openAlbum() {
                compose.onNodeWithTag("album-content").performScrollToNode(hasText(album.title))
                compose.onNodeWithText(album.title).performClick()
            }
            openAlbum()
            compose.onNodeWithTag("album-content").performScrollToNode(hasText(photo.displayName))
            compose.onNodeWithText(photo.displayName).performClick()
            compose.onNodeWithText("Show controls").assertIsDisplayed()
            compose.onNodeWithTag("viewer-home").assertIsDisplayed().performClick()
            compose.onNodeWithText("Your library").assertIsDisplayed()
            compose.onNodeWithTag("viewer-media-pager").assertDoesNotExist()
            openAlbum()
            compose.onNodeWithTag("album-content").performScrollToNode(hasText("Play album"))
            compose.onNodeWithText("Play album").performClick()
            compose.onNodeWithText("Begin album").performClick()
            compose.onNodeWithText("Show controls").assertIsDisplayed()
            compose.onNodeWithTag("album-player-home").assertIsDisplayed().performClick()
            compose.onNodeWithText("Your library").assertIsDisplayed()
            compose.onNodeWithTag("album-player-surface").assertDoesNotExist()
            openAlbum()
            compose.onNodeWithTag("album-content").performScrollToNode(hasText(photo.displayName))
            compose.onNodeWithText(photo.displayName).assertIsDisplayed()
            assertArrayEquals(bytes, file.readBytes())
            assertEquals(listOf(photo), album.media)
        } finally { fixtures.close() }
    }
}
