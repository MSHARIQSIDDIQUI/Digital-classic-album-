package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID

class ZoomableAlbumPhotoTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var file: File
    private lateinit var original: ByteArray
    private val photo = AlbumMedia("zoom-photo", "Test photo.png", "image/png", "zoom.png", 10, 0)

    @Before fun fixture() {
        file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "zoom-${UUID.randomUUID()}.png")
        val bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(android.graphics.Color.BLUE)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bitmap.recycle() }
        original = file.readBytes()
    }
    @After fun cleanup() {
        if (::file.isInitialized) file.delete()
    }
    private fun waitForPhoto() {
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasText("Zoom in") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun controlsClampZoomAndResetWithoutEditingFile() {
        compose.setContent { MaterialTheme { ZoomableAlbumPhoto(photo, file, Modifier.fillMaxSize()) } }
        waitForPhoto()
        compose.onNodeWithText("Zoom out").assertIsNotEnabled()
        compose.onNodeWithText("Reset view").assertIsNotEnabled()
        repeat(6) { compose.onNodeWithText("Zoom in").performClick() }
        compose.onNodeWithText("Zoom: 400%").assertIsDisplayed()
        compose.onNodeWithText("Zoom in").assertIsNotEnabled()
        compose.onNodeWithText("Zoom out").performClick()
        compose.onNodeWithText("Zoom: 350%").assertIsDisplayed()
        compose.onNodeWithText("Reset view").performClick()
        compose.onNodeWithText("Zoom: 100%").assertIsDisplayed()
        assertArrayEquals(original, file.readBytes())
    }

    @Test fun pinchPanAndPageNavigationResetViewingTransform() {
        val second = photo.copy(id = "second-photo", displayName = "Second photo.png")
        val album = Album("zoom-album", "Zoom story", EventType.FAMILY, 0, media = listOf(photo, second))
        compose.setContent { MaterialTheme { AlbumPlayerScreen(album, { file }, {}) } }
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        waitForPhoto()
        val rootBounds = compose.onNodeWithTag("album-player-surface").fetchSemanticsNode().boundsInRoot
        val photoBounds = compose.onNodeWithTag("photo-viewport").fetchSemanticsNode().boundsInRoot
        assertEquals(rootBounds.height, photoBounds.height, 1f)
        assertEquals(rootBounds.width, photoBounds.width, 1f)
        compose.onNodeWithText("Fit whole frame").performClick()
        compose.onNodeWithTag("photo-viewport").performTouchInput {
            pinch(center - Offset(40f, 0f), center + Offset(40f, 0f),
                center - Offset(100f, 0f), center + Offset(100f, 0f), durationMillis = 400)
        }
        compose.onNodeWithText("Zoom: 100%").assertDoesNotExist()
        compose.onNodeWithTag("photo-viewport").performTouchInput {
            swipe(center, center + Offset(60f, 40f), durationMillis = 300)
        }
        compose.onNodeWithText("Item 1 of 2").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        waitForPhoto()
        compose.onNodeWithText("Zoom: 100%").assertIsDisplayed()
        compose.onNodeWithText("Previous").performClick()
        waitForPhoto()
        compose.onNodeWithText("Zoom: 100%").assertIsDisplayed()
        assertArrayEquals(original, file.readBytes())
    }
}
