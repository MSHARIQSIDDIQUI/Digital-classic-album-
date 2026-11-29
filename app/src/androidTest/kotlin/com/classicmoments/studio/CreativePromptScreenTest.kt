package com.classicmoments.studio

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.FileProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.isInternal
import org.hamcrest.Matchers.not
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

class CreativePromptScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun videoReferenceDraftRestoresCopiesPromptAndImportsResultIntoCurrentAlbum() {
        val fixtures = MediaFixtures(context)
        val folder = File(context.cacheDir, "creative-references"); val before = folder.list()?.toSet() ?: emptySet()
        Intents.init()
        try {
            val photo = fixtures.photo(); val originalBytes = photo.readBytes(); val video = fixtures.video()
            val videoUri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", video)
            Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(videoUri)))
            val source = AlbumMedia("p", "Original portrait.jpg", "image/jpeg", "original.jpg", photo.length(), 0)
            var album by mutableStateOf(Album("creative", "Family", EventType.FAMILY, 0, media = listOf(source)))
            var imported: String? = null
            val restoration = StateRestorationTester(compose)
            restoration.setContent { StudioTheme {
                CreativePromptScreen(album, source.id, { photo }, false, null, { result ->
                    imported = result
                    album = album.copy(media = album.media + source.copy(id = "result", fileName = "result.jpg"))
                }, {}, {})
            } }
            compose.onNodeWithText("Copy professional prompt").assertIsNotEnabled()
            compose.onNodeWithText("Choose reference image or video").performScrollTo().performClick()
            compose.waitUntil(15_000) { compose.onAllNodes(hasText("Reference ready", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Preview reference").performScrollTo().performClick()
            compose.onNodeWithTag("video-play-button").assertIsDisplayed()
            compose.onNodeWithText("Close preview").performClick()
            compose.onNodeWithText("Animate the moment").performScrollTo().performClick()
            compose.onNodeWithText("8s").performScrollTo().performClick()
            compose.onNodeWithTag("creative-subjects").performScrollTo().performTextReplacement("all family members")
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithTag("creative-video-output").performScrollTo().assertIsOn()
            compose.onNodeWithText("Review prompt").performScrollTo().performClick()
            compose.onNodeWithTag("creative-prompt").assertTextContains("REFERENCE VIDEO", substring = true)
            compose.onNodeWithText("Copy professional prompt").performClick()
            compose.runOnIdle {
                val text = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!.getItemAt(0).text.toString()
                assertTrue(text.contains("8-second video")); assertTrue(text.contains("all family members"))
            }
            val resultUri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", photo)
            Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(resultUri)))
            compose.onNodeWithText("Import finished result").performClick()
            compose.runOnIdle { assertEquals(resultUri.toString(), imported); assertEquals(source, album.media.first()) }
            compose.onNodeWithText("Finished result added", substring = true).assertIsDisplayed()
            assertArrayEquals(originalBytes, photo.readBytes())
        } finally {
            Intents.release(); folder.listFiles()?.filter { it.name !in before }?.forEach { it.delete() }; fixtures.close()
        }
    }
    @Test fun linkModeRequiresDescriptionAndValidLinkWithoutAReferenceFile() {
        val fixtures = MediaFixtures(context)
        try {
            val file = fixtures.photo()
            val source = AlbumMedia("link-source", "Original.jpg", "image/jpeg", "original.jpg", file.length(), 0)
            val album = Album("link-album", "Family", EventType.FAMILY, 0, media = listOf(source))
            compose.setContent { StudioTheme { CreativePromptScreen(album, source.id, { file }, false, null, {}, {}, {}) } }
            compose.onNodeWithText("Link or description").performScrollTo().performClick()
            compose.onNodeWithTag("creative-link").performScrollTo().performTextReplacement("https://example.com/post")
            compose.onNodeWithText("Copy professional prompt").assertIsNotEnabled()
            compose.onNodeWithTag("creative-details").performScrollTo().performTextReplacement("Slow camera orbit with warm lighting")
            compose.onNodeWithText("Copy professional prompt").assertIsEnabled()
            compose.onNodeWithTag("creative-link").performScrollTo().performTextReplacement("not a link")
            compose.onNodeWithText("Copy professional prompt").assertIsNotEnabled()
            compose.onNodeWithTag("creative-link").performTextReplacement("")
            compose.onNodeWithText("Copy professional prompt").assertIsEnabled()
        } finally { fixtures.close() }
    }
    @Test fun galleryOriginalIsImportedThenSelectedAndFreeGeneratorGuidanceIsReachable() {
        val fixtures = MediaFixtures(context); Intents.init()
        try {
            val file = fixtures.photo(); val video = fixtures.video()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", video)
            Intents.intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
            val original = AlbumMedia("old", "Original.jpg", "image/jpeg", "original.jpg", file.length(), 0)
            val added = AlbumMedia("new", "Gallery clip.mp4", "video/mp4", "clip.mp4", video.length(), 0)
            var album by mutableStateOf(Album("gallery-studio", "Family", EventType.FAMILY, 0, media = listOf(original)))
            var selectedUri: String? = null
            compose.setContent { StudioTheme { CreativePromptScreen(album, original.id, { if (it.isVideo) video else file }, false, null, {
                selectedUri = it; album = album.copy(media = album.media + added)
            }, {}, {}) } }
            compose.onNodeWithText("Choose from gallery").performScrollTo().performClick()
            compose.waitUntil(15_000) { compose.onAllNodes(hasText("Gallery original added", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            compose.runOnIdle { assertEquals(uri.toString(), selectedUri); assertEquals(original, album.media.first()) }
            compose.onNodeWithTag("creative-controls").performScrollToNode(hasText("Gallery clip.mp4"))
            compose.onNodeWithText("Gallery clip.mp4").assertIsDisplayed()
            compose.onNodeWithTag("creative-video-output").performScrollTo().assertIsOn()
            compose.onNodeWithText("Choose an AI app - free options first").performScrollTo().performClick()
            compose.onNodeWithText("Open Google Vids").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Required: Video-to-video editing").performScrollTo().assertIsDisplayed()
        } finally { Intents.release(); fixtures.close() }
    }
}
