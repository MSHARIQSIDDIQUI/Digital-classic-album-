package com.classicmoments.studio

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.core.content.FileProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class VideoAudioScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var fixtures: MediaFixtures
    private var saved: VideoStudioEdit? = null
    @Before fun before() { fixtures = MediaFixtures(context); Intents.init() }
    @After fun after() { saved?.audio?.let { runBlocking { LocalVideoAudioStorage(context).delete(it.audioFileName) } }; Intents.release(); fixtures.close() }
    @Test fun selectedAudioAndSettingsRestoreBeforeSave() {
        val video = fixtures.video(); val audio = fixtures.audio()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", audio)
        Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
        val media = AlbumMedia("audio-ui", "Video.mp4", "video/mp4", "video.mp4", video.length(), 0)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { StudioTheme {
            VideoAudioScreen(media, video, 1, false, null, false, null, { edit: VideoStudioEdit -> saved = edit; false }, {}, {}, {})
        } }
        compose.onNodeWithText("Save edited video").assertIsNotEnabled()
        compose.onNodeWithText("Choose audio").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Save edited video") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("video-audio-volume").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        compose.onNodeWithTag("video-audio-loop").performScrollTo().performClick()
        compose.onNodeWithTag("video-audio-fade-in").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(500f) }
        compose.onNodeWithTag("video-audio-fade-out").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(500f) }
        restoration.emulateSavedInstanceStateRestore()
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Save edited video") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Save edited video").performClick()
        compose.runOnIdle { assertNotNull(saved); assertEquals(40, saved!!.audio!!.volumePercent); assertFalse(saved!!.audio!!.loopShortAudio); assertEquals(500L, saved!!.audio!!.fadeInMs); assertEquals(500L, saved!!.audio!!.fadeOutMs) }
        assertTrue(audio.exists() && video.exists())
    }
    @Test fun captionDraftRestoresAndCaptionOnlyExportKeepsOriginalAudioChoice() {
        val video = fixtures.video(); val media = AlbumMedia("captions-ui", "Video.mp4", "video/mp4", "video.mp4", video.length(), 0)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { StudioTheme { VideoAudioScreen(media, video, 1, false, null, false, null, { edit: VideoStudioEdit -> saved = edit; false }, {}, {}, {}) } }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Add a caption or choose replacement audio to enable saving.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("video-save-guidance").assertIsDisplayed()
        compose.onNodeWithText("e.g. A day to remember").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Whole video").performScrollTo().performClick()
        compose.onNodeWithTag("video-caption-range").assertExists()
        compose.onNodeWithTag("video-caption-text").performScrollTo().performTextInput("Our memories")
        compose.onNodeWithText("Save edited video").assertIsNotEnabled()
        compose.onNodeWithTag("video-save-guidance").assertTextContains("Tap Add caption")
        compose.onNodeWithText("Enter exact times").performScrollTo().performClick()
        compose.onNodeWithTag("video-caption-end").performScrollTo().performTextReplacement("1.5")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("video-caption-text").performScrollTo().assertTextContains("Our memories")
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Add caption") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Add caption").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Save edited video") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("video-save-guidance").assertDoesNotExist()
        compose.onNodeWithText("Save edited video").performClick()
        compose.runOnIdle { assertNull(saved!!.audio); assertEquals("Our memories", saved!!.captions.single().text); assertEquals(1500L, saved!!.captions.single().endMs) }
    }

}
