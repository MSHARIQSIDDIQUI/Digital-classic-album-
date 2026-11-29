package com.classicmoments.studio

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.FileProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.AlbumMedia
import org.junit.*
import org.junit.Assert.*
import java.io.File

class VideoExportUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun videoActionsOpenChooserAndDocumentPickerAndDisableMissingSource() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = MediaFixtures(context)
        var target: File? = null
        Intents.init()
        try {
            val source = fixtures.video()
            val current = mutableStateOf<File?>(source)
            val media = AlbumMedia("video-ui", "Video.mp4", "video/mp4", "video.mp4", source.length(), 0)
            Intents.intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
            compose.setContent { StudioTheme { MediaExportActions(media, current.value, true) } }
            compose.onNodeWithText("Share video").performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Share sheet opened.").fetchSemanticsNodes().isNotEmpty() }
            Intents.intended(hasAction(Intent.ACTION_CHOOSER))
            if (Build.VERSION.SDK_INT < 29) {
                val folder = File(context.cacheDir, "video-shares").apply { mkdirs() }
                val destination = File.createTempFile("video-picker-test", ".mp4", folder).also { target = it }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.videoexports", destination)
                Intents.intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
                compose.onNodeWithText("Save video").performClick()
                compose.waitUntil(15_000) { compose.onAllNodesWithText("Video saved to the selected folder.").fetchSemanticsNodes().isNotEmpty() }
                assertArrayEquals(source.readBytes(), destination.readBytes())
            }
            compose.runOnIdle { current.value = null }
            compose.onNodeWithText("Share video").assertIsNotEnabled()
            compose.onNodeWithText(if (Build.VERSION.SDK_INT >= 29) "Save to gallery" else "Save video").assertIsNotEnabled()
        } finally { Intents.release(); target?.delete(); fixtures.close() }
    }
}
