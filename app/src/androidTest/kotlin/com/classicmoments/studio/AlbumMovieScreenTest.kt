package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.*
import org.junit.Rule
import org.junit.Test

class AlbumMovieScreenTest {
    @get:Rule val compose = createComposeRule()
    @Test fun selectionCanBeClearedRestoredAndReselectedWithoutChangingAlbum() {
        val album = Album("movie-ui", "Family", EventType.FAMILY, 0, media = listOf(
            AlbumMedia("p", "Photo.jpg", "image/jpeg", "p.jpg", 1, 0),
            AlbumMedia("v", "Clip.mp4", "video/mp4", "v.mp4", 1, 0)))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme { AlbumMovieScreen(album, { null }, { null }, {}) } }
        compose.onNodeWithText("2 memories selected").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Clear selection").performScrollTo().performClick()
        compose.onNodeWithText("Create MP4").assertIsNotEnabled()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("0 memories selected").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Select all").performScrollTo().performClick()
        compose.onNodeWithText("Create MP4").assertIsEnabled()
        compose.onNodeWithText("2 memories selected").performScrollTo().assertIsDisplayed()
    }
    @Test fun cinemaDraftRestoresAndBlankTitleDisablesCreation() {
        val album = Album("story-ui", "Our family", EventType.FAMILY, 0, media = listOf(
            AlbumMedia("p", "Photo.jpg", "image/jpeg", "p.jpg", 1, 0)))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme { AlbumMovieScreen(album, { null }, { null }, {}) } }
        compose.onNodeWithText("Classic Cinema").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("story-title").performScrollTo().performTextReplacement("")
        compose.onNodeWithText("Create MP4").assertIsNotEnabled()
        compose.onNodeWithTag("story-title").performTextReplacement("A day together")
        compose.onNodeWithTag("story-closing").performScrollTo().performTextReplacement("Until next time")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("story-title").performScrollTo().assertTextContains("A day together")
        compose.onNodeWithTag("story-closing").performScrollTo().assertTextContains("Until next time")
        compose.onNodeWithText("Create MP4").assertIsEnabled()
        compose.onNodeWithText("Simple sequence").performScrollTo().performClick()
        compose.onNodeWithTag("story-title").assertDoesNotExist()
        compose.onNodeWithText("Story templates").performClick()
        compose.onNodeWithTag("story-title").performScrollTo().assertTextContains("A day together")
    }
    @Test fun templateChoiceCustomTextAndClosingPreviewSurviveRecreation() {
        val album = Album("templates-ui", "Our day", EventType.BIRTHDAY, 0,
            media = listOf(AlbumMedia("p", "Photo.jpg", "image/jpeg", "p.jpg", 1, 0)))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme { AlbumMovieScreen(album, { null }, { null }, {}) } }
        compose.onNodeWithTag("story-template-WEDDING").performScrollTo().performClick()
        compose.onNodeWithTag("story-subtitle").performScrollTo().assertTextContains("A day of love, a lifetime of memories.")
        compose.onNodeWithTag("story-title").performScrollTo().performTextReplacement("My title")
        compose.onNodeWithTag("story-closing").performScrollTo().performTextReplacement("My ending")
        compose.onNodeWithTag("story-template-BIRTHDAY").performScrollTo().performClick()
        compose.onNodeWithTag("story-title").performScrollTo().assertTextContains("My title")
        compose.onNodeWithTag("story-closing").performScrollTo().assertTextContains("My ending")
        compose.onNodeWithText("Closing preview").performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("story-template-BIRTHDAY").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Closing preview").performScrollTo().assertIsSelected()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Closing card preview for Birthday").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("story-closing").performScrollTo().assertTextContains("My ending")
        compose.onNodeWithText("Create MP4").assertIsEnabled()
    }

}
