package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.*
import org.junit.Rule
import org.junit.Test

class StudioNavigationDesignTest {
    @get:Rule val compose = createComposeRule()
    private val family = Album("family", "A lifetime together", EventType.MOTHERS_DAY, 0)
    private val wedding = Album("wedding", "Wedding weekend", EventType.WEDDING, 1)

    @Test fun occasionSearchRestoresAndCreationRemainsAvailableWhenNothingMatches() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { StudioTheme {
            AlbumLibrary(AlbumState(listOf(family, wedding), busy = false), { _, _, _ -> }, {})
        } }
        compose.onNodeWithTag("library-search").performTextInput("mother")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("library-search").assertTextContains("mother", substring = true)
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(family.title))
        compose.onNodeWithText(family.title).performClick()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithTag("library-search").assertTextContains("mother", substring = true)
        compose.onNodeWithTag("library-search").performTextReplacement("nothing matches")
        compose.onNodeWithTag("album-content").performScrollToNode(hasText("No matching albums"))
        compose.onNodeWithText("Create album").assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithText("Create an album").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Clear search").performClick()
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(wedding.title))
        compose.onNodeWithText(wedding.title).assertIsDisplayed()
        compose.onNodeWithText("Create album").assertIsDisplayed()
    }

    @Test fun fixedSectionShortcutsReachToolsAndGalleryWithLargeFontsAndStatusRows() {
        val photos = (0..20).map { AlbumMedia("photo-$it", "Memory $it.jpg", "image/jpeg", "photo-$it.jpg", 1, 0) }
        val album = family.copy(media = photos)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.4f)) {
                StudioTheme { Box(Modifier.width(320.dp).height(640.dp)) {
                    AlbumLibrary(AlbumState(listOf(album), busy = false, notice = "Album saved"), { _, _, _ -> }, {})
                } }
            }
        }
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(album.title))
        compose.onNodeWithText(album.title).performClick()
        compose.onNodeWithTag("album-section-1").performScrollTo().performClick()
        compose.onNodeWithText("Build your story").assertIsDisplayed()
        compose.onNodeWithText("Import photos & videos").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("album-section-2").performScrollTo().performClick()
        compose.onNodeWithText("Presentation").assertIsDisplayed()
        compose.onNodeWithTag("album-section-0").performScrollTo().performClick()
        compose.onNodeWithText("Memories").assertIsDisplayed()
        compose.onNodeWithText("Home").assertIsDisplayed().performClick()
        compose.onNodeWithText("Your library").assertIsDisplayed()
        compose.onNodeWithText("Create album").assertIsDisplayed()
    }
}
