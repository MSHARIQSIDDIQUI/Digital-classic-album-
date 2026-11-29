package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class StudioDesignTest {
    @get:Rule val compose = createComposeRule()
    private val title = "Family stories from the places and people we love"
    private val photo = AlbumMedia("design-photo", "Family photo.jpg", "image/jpeg", "photo.jpg", 10, 0)
    private val album = Album("design", title, EventType.MOTHERS_DAY, 0, media = listOf(photo), coverMediaId = photo.id)
    private fun show(text: String) { compose.onNodeWithTag("album-content").performScrollToNode(hasText(text)) }
    private fun screenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.externalCacheDir, "studio-design-validation").apply { mkdirs() }
        File(directory, name).outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun scrollBarReachesBottomAndHomeStaysVisible() {
        compose.setContent { StudioTheme {
            AlbumLibrary(AlbumState(listOf(album), busy = false), { _, _, _ -> }, {})
        } }
        show(title)
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithTag("studio-scrollbar").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(1f) }
        compose.onNodeWithText("Delete album").assertIsDisplayed()
        compose.onNodeWithText("Home").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Top").performClick()
        compose.onNodeWithText("CLASSIC MOMENTS STUDIO").assertIsDisplayed()
        compose.onNodeWithTag("studio-scrollbar").performTouchInput {
            swipe(topCenter + androidx.compose.ui.geometry.Offset(0f, 1f),
                bottomCenter - androidx.compose.ui.geometry.Offset(0f, 1f), durationMillis = 500)
        }
        compose.onNodeWithText("Delete album").assertIsDisplayed()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Your library").assertIsDisplayed()
        compose.onNodeWithText("Home").assertIsNotEnabled()
    }

    @Test fun longTitleLargeFontRetainsAlbumActionsAndPlayerNavigation() {
        var imported: String? = null
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.4f)) {
                StudioTheme {
                    Box(Modifier.width(320.dp).height(640.dp)) {
                        AlbumLibrary(AlbumState(listOf(album), busy = false), { _, _, _ -> }, {}, onImport = { imported = it })
                    }
                }
            }
        }
        show(title)
        compose.onNodeWithText(title).performClick()
        show("Import photos & videos")
        compose.onNodeWithText("Import photos & videos").performClick()
        compose.runOnIdle { assertEquals(album.id, imported) }
        show("Presentation presets")
        compose.onNodeWithText("Presentation presets").performClick()
        compose.onNodeWithText("Cancel").performClick()
        show("Rename album")
        compose.onNodeWithText("Rename album").performClick()
        compose.onNodeWithText("Cancel").performClick()
        show("Play album")
        compose.onNodeWithText("Play album").performClick()
        compose.onNodeWithText("Begin album").assertIsDisplayed()
        compose.onNodeWithText("Close album player").performClick()
        show("Back to albums")
        compose.onNodeWithText("Back to albums").performClick()
        show(title)
        compose.onNodeWithText(title).assertIsDisplayed()
    }

    @Test fun emptyAlbumKeepsCaptureImportAndDisabledPlaybackAvailable() {
        compose.setContent { StudioTheme {
            AlbumLibrary(AlbumState(listOf(album.copy(media = emptyList(), coverMediaId = null)), busy = false), { _, _, _ -> }, {})
        } }
        screenshot("library.png")
        show(title)
        compose.onNodeWithText(title).performClick()
        screenshot("album-detail.png")
        show("Play album")
        compose.onNodeWithText("Play album").assertIsNotEnabled()
        show("Capture photo or video")
        compose.onNodeWithText("Capture photo or video").assertIsEnabled()
        show("Import photos & videos")
        compose.onNodeWithText("Import photos & videos").assertIsEnabled()
        show("Arrange media")
        compose.onNodeWithText("Arrange media").assertIsNotEnabled()
        show("This album is ready for memories.")
        compose.onNodeWithText("This album is ready for memories.").assertIsDisplayed()
        show("Delete album")
        compose.onNodeWithText("Delete album").performClick()
        compose.onNodeWithText("Cancel").performClick()
        show("Back to albums")
        compose.onNodeWithText("Back to albums").assertIsDisplayed()
    }
}
