package com.classicmoments.studio

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.FileProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

class AudioExtractionScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun extractedResultRestoresAndSavesThroughDestinationPicker() {
        val fixtures = MediaFixtures(context)
        val storage = LocalMediaStorage(context); val inputs = LocalVideoAudioStorage(context)
        val copies = mutableListOf<AlbumMedia>(); var input: AlbumMusic? = null
        val folder = File(context.cacheDir, "photo-shares").apply { mkdirs() }
        val saved = File.createTempFile("extraction-screen", ".m4a", folder)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.photoexports", saved)
        Intents.init()
        try {
            val source = runBlocking {
                val videoUri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", fixtures.video())
                val audioUri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", fixtures.audio())
                val video = storage.importMedia(videoUri.toString()).also { copies += it }
                val chosen = inputs.importAudio(audioUri.toString()).also { input = it }
                withTimeout(90_000) { storage.replaceVideoAudio(video, VideoAudioEdit(chosen.fileName)) {} }.also { copies += it }
            }
            val original = storage.file(source).readBytes()
            Intents.intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
            var closed = false
            val restoration = StateRestorationTester(compose)
            restoration.setContent { StudioTheme { AudioExtractionScreen(source, storage.file(source)) { closed = true } } }
            compose.onNodeWithText("Extract audio file").performClick()
            compose.waitUntil(90_000) { compose.onAllNodesWithText("Save M4A audio").fetchSemanticsNodes().isNotEmpty() }
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Save M4A audio").performClick()
            compose.waitUntil(15_000) { compose.onAllNodes(hasText("Audio saved.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(saved.length() > 0)
            assertTrue(VideoTrimEngine.duration(saved) > 0)
            assertArrayEquals(original, storage.file(source).readBytes())
            compose.onNodeWithText("Close extraction").performClick()
            compose.runOnIdle { assertTrue(closed) }
        } finally {
            Intents.release(); runBlocking { storage.delete(copies); input?.let { inputs.delete(it.fileName) } }
            saved.delete(); fixtures.close()
        }
    }
}
