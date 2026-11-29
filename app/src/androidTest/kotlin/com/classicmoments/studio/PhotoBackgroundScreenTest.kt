package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.UUID

class PhotoBackgroundScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val media = AlbumMedia("screen-photo", "Photo.jpg", "image/jpeg", "source.jpg", 10, 0)
    private inner class FakeRemover(var ready: Boolean) : PhotoBackgroundRemover {
        var failDownload = false
        var output: File? = null
        override suspend fun isReady() = ready
        override suspend fun download(onStatus: (String) -> Unit) {
            if (failDownload) throw IOException("Offline: connect to internet, then retry.")
            ready = true; onStatus("Model installed")
        }
        override suspend fun remove(source: File): File {
            val file = PhotoCutoutFiles.file(context, "screen-${UUID.randomUUID()}.png")
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            try { bitmap.setPixel(4, 4, Color.RED); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            finally { bitmap.recycle() }
            output = file
            return file
        }
    }
    @Test fun downloadFailureOffersRetryAndNeverEnablesSaveBeforeACutoutExists() {
        val fixtures = MediaFixtures(context); val service = FakeRemover(false).apply { failDownload = true }
        try {
            val source = fixtures.photo()
            compose.setContent { MaterialTheme {
                PhotoBackgroundScreen(media, source, 1, false, null, { false }, {}, {}, service)
            } }
            compose.onNodeWithText("Download / check AI model").performScrollTo().performClick()
            compose.onNodeWithText("Offline:", substring = true).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Save cutout copy").assertIsNotEnabled()
            compose.runOnIdle { service.failDownload = false }
            compose.onNodeWithText("Download / check AI model").performScrollTo().performClick()
            compose.onNodeWithText("Remove background now").performScrollTo().assertIsEnabled()
            compose.onNodeWithText("Save cutout copy").assertIsNotEnabled()
        } finally { fixtures.close() }
    }
    @Test fun previewBackgroundAndCompletedDraftRestoreAndSaveUsesSelectedBackground() {
        val fixtures = MediaFixtures(context); val service = FakeRemover(true)
        try {
            val source = fixtures.photo(); val before = source.readBytes()
            var saved: PhotoCutout? = null
            val restore = StateRestorationTester(compose)
            restore.setContent { MaterialTheme {
                PhotoBackgroundScreen(media, source, 1, false, null, { saved = it; false }, {}, {}, service)
            } }
            compose.onNodeWithText("Remove background now").performScrollTo().performClick()
            compose.onNodeWithText("Black").performScrollTo().performClick()
            compose.onNodeWithText("Show original").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Original photo").assertIsDisplayed()
            compose.onNodeWithText("Show cutout").performScrollTo().performClick()
            restore.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Black").performScrollTo().assertIsSelected()
            compose.onNodeWithText("Save cutout copy").performClick()
            compose.runOnIdle { assertEquals(CutoutBackground.BLACK, saved!!.background); assertEquals(service.output!!.name, saved!!.fileName) }
            assertArrayEquals(before, source.readBytes())
        } finally { service.output?.delete(); fixtures.close() }
    }
    @Test fun animationRequiresOpaqueBackgroundAndRestoresMotionPlacementAndDuration() {
        val fixtures = MediaFixtures(context); val service = FakeRemover(true)
        try {
            val source = fixtures.photo(); var saved: Pair<PhotoCutout, CutoutAnimation>? = null
            val restore = StateRestorationTester(compose)
            restore.setContent { MaterialTheme {
                PhotoBackgroundScreen(media, source, 1, false, null, { false }, {}, {}, service,
                    onAnimate = { scene, animation -> saved = scene to animation; false })
            } }
            compose.onNodeWithText("Remove background now").performScrollTo().performClick()
            compose.onNodeWithTag("animate-cutout").performScrollTo().performClick()
            compose.onNodeWithText("Save animated MP4 copy").assertIsNotEnabled()
            compose.onNodeWithText("White").performScrollTo().performClick()
            compose.onNodeWithTag("cutout-x").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(.5f) }
            compose.onNodeWithText("Gentle sway").performScrollTo().performClick()
            compose.onNodeWithText("3s").performScrollTo().performClick()
            restore.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Gentle sway").performScrollTo().assertIsSelected()
            compose.onNodeWithText("3s").performScrollTo().assertIsSelected()
            compose.onNodeWithText("Save animated MP4 copy").performClick()
            compose.runOnIdle {
                assertEquals(CutoutBackground.WHITE, saved!!.first.background)
                assertEquals(.5f, saved!!.first.placement.x, .001f)
                assertEquals(CutoutAnimation(3, CutoutMotion.SWAY), saved!!.second)
            }
        } finally { service.output?.delete(); fixtures.close() }
    }
}
