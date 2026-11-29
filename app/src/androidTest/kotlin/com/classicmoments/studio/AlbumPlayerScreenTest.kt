package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AlbumPlayerScreenTest {
    @get:Rule val compose = createComposeRule()
    private val video = AlbumMedia("video", "First video.mp4", "video/mp4", "video.mp4", 20, 0)
    private val photo = AlbumMedia("photo", "Second photo.jpg", "image/jpeg", "photo.jpg", 12, 0)
    private val album = Album("story", "Family story", EventType.FAMILY, 0, media = listOf(video, photo))

    @Test fun mediaFillsViewportAndControlsRestoreWithoutDisposingPage() {
        var created = 0; var disposed = 0
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme {
            AlbumPlayerScreen(album, { null }, {}, page = { media, _, modifier ->
                DisposableEffect(media.id) { created++; onDispose { disposed++ } }
                Text("Full viewport content", modifier)
            })
        } }
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        val root = compose.onNodeWithTag("album-player-surface").fetchSemanticsNode().boundsInRoot
        val page = compose.onNodeWithTag("album-fullscreen-media").fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, page.width, 1f)
        assertEquals(root.height, page.height, 1f)
        compose.onNodeWithText("Fit whole frame").performClick()
        compose.onNodeWithText("Hide controls").performClick()
        compose.onNodeWithText("Next").assertDoesNotExist()
        compose.onNodeWithText("Show controls").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, created); assertEquals(0, disposed) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Show controls").performClick()
        compose.onNodeWithText("Fill screen").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
    }

    @Test fun beginHidesControlsAndTemporaryRevealAutomaticallyResumes() {
        compose.setContent { MaterialTheme {
            AlbumPlayerScreen(album, { null }, {}, page = { _, _, modifier -> Text("Media", modifier) })
        } }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Begin album").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Next").assertDoesNotExist()
        compose.onNodeWithText("Show controls").performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Next").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(4100)
        compose.onNodeWithText("Next").assertDoesNotExist()
        compose.onNodeWithText("Show controls").performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Keep controls visible").performClick()
        compose.mainClock.advanceTimeBy(4500)
        compose.onNodeWithText("Next").assertIsDisplayed()
    }

    @Test fun selectedThemeAppliesPlayerPalette() {
        var surface: Color? = null
        compose.setContent { MaterialTheme {
            AlbumPlayerScreen(album.copy(theme = AlbumTheme.MIDNIGHT), { null }, {}, page = { _, _, modifier ->
                val color = MaterialTheme.colorScheme.surface
                SideEffect { surface = color }
                Text("Themed page", modifier)
            })
        } }
        compose.onNodeWithText("Theme: Midnight").assertIsDisplayed()
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.runOnIdle { assertEquals(Color(0xFF111827), surface) }
    }

    @Test fun savedSequenceNavigationRestorationAndPageDisposal() {
        val active = mutableSetOf<String>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme {
            AlbumPlayerScreen(album.copy(transition = AlbumTransition.SLIDE), { null }, {}, page = { media, _, modifier ->
                DisposableEffect(media.id) {
                    active.add(media.id)
                    onDispose { active.remove(media.id) }
                }
                Text("Page ${media.id}", modifier)
            })
        } }
        compose.onNodeWithText("A story to remember").assertIsDisplayed()
        compose.runOnIdle { assertTrue(active.isEmpty()) }
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.onNodeWithText("Item 1 of 2").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Next").assertIsEnabled()
        compose.runOnIdle { assertEquals(setOf("photo"), active) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Previous").performClick()
        compose.onNodeWithText("Item 1 of 2").assertIsDisplayed()
        compose.runOnIdle { assertEquals(setOf("video"), active) }
    }

    @Test fun missingCopyDoesNotPreventNavigationOrClosing() {
        var closed = false
        compose.setContent { MaterialTheme { AlbumPlayerScreen(album, { null }, { closed = true }) } }
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.onNodeWithText("This private copy is missing.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Close album player").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun emptyAlbumHasCloseActionAndNoNavigation() {
        compose.setContent { MaterialTheme { AlbumPlayerScreen(album.copy(media = emptyList()), { null }, {}) } }
        compose.onNodeWithText("This album has no media yet.").assertIsDisplayed()
        compose.onNodeWithText("Next").assertDoesNotExist()
        compose.onNodeWithText("Close album player").assertIsDisplayed()
    }

    @Test fun singleItemClosingRestoresAndRestartReturnsToOpening() {
        val active = mutableSetOf<String>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme {
            AlbumPlayerScreen(album.copy(media = listOf(video)), { null }, {}, page = { media, _, modifier ->
                DisposableEffect(media.id) { active.add(media.id); onDispose { active.remove(media.id) } }
                Text("Video page", modifier)
            })
        } }
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.onNodeWithText("Previous").performClick()
        compose.onNodeWithText("A story to remember").assertIsDisplayed()
        compose.runOnIdle { assertTrue(active.isEmpty()) }
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Until the next memory").assertIsDisplayed()
        compose.runOnIdle { assertTrue(active.isEmpty()) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Until the next memory").assertIsDisplayed()
        compose.onNodeWithText("Previous").performClick()
        compose.onNodeWithText("Item 1 of 1").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Restart album").performClick()
        compose.onNodeWithText("A story to remember").assertIsDisplayed()
        compose.runOnIdle { assertTrue(active.isEmpty()) }
    }
}
