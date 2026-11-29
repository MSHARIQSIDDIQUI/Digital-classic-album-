package com.classicmoments.studio

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class CameraCaptureTest {
    @get:Rule(order = 0) val permission = GrantPermissionRule.grant(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = RoomAlbumRepository(context)
    private val title = "Camera test ${System.nanoTime()}"
    private var albumId: String? = null
    @After fun cleanup() = runBlocking {
        val albums = repository.load()
        val testAlbums = albums.filter { it.id == albumId || it.title == title }
        repository.save(albums - testAlbums.toSet())
        LocalMediaStorage(context).delete(testAlbums.flatMap { it.media })
        LocalMediaStorage(context).clearCaptureStaging(testAlbums.map { it.id }.toSet())
    }
    private fun openCamera() {
        compose.onNodeWithTag("album-content").performScrollToNode(hasText("Capture photo or video"))
        compose.onNodeWithText("Capture photo or video").performClick()
        // Activity transitions can briefly have no registered Compose root. Keep polling
        // until CaptureActivity attaches instead of failing on that transient gap.
        compose.waitUntil(45_000) {
            compose.onAllNodesWithText("Photo camera ready")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
    private fun createAlbum() {
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Create album") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Create album").performClick()
        compose.onNodeWithText("Album name").performTextInput(title)
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        albumId = runBlocking { repository.load() }.single { it.title == title }.id
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(title))
        compose.onNodeWithText(title).performClick()
    }
    @Test fun actualCameraPhotoAndSilentVideoPersistInSelectedAlbum() {
        createAlbum()
        openCamera()
        compose.onNodeWithText("Take photo").performClick()
        compose.waitUntil(60_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 1 }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("album-content").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        compose.onNodeWithTag("album-content").performScrollToIndex(0)
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Capture saved to album.").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        openCamera()
        compose.onNodeWithText("Video mode").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Video camera ready").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Sound: off").assertIsDisplayed()
        compose.onNodeWithText("Start recording").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Recording: 2s").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Stop & save video").performClick()
        compose.waitUntil(60_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 2 }
        val media = runBlocking { repository.load() }.single { it.id == albumId }.media
        val storage = LocalMediaStorage(context)
        val photo = media.single { !it.isVideo }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(storage.file(photo).path, bounds)
        assertTrue(bounds.outWidth > 0)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(storage.file(media.single { it.isVideo }).path)
            assertTrue(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() >= 1000)
        } finally { retriever.release() }
    }
    @Test fun backgroundingStopsAndSavesRecording() {
        createAlbum()
        openCamera()
        compose.onNodeWithText("Video mode").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Video camera ready").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Start recording").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Recording: 2s").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
        compose.waitUntil(60_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 1 }
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        assertTrue(runBlocking { repository.load() }.single { it.id == albumId }.media.single().isVideo)
    }
    @Test fun audioEnabledRecordingContainsAudioTrack() {
        createAlbum()
        openCamera()
        compose.onNodeWithText("Video mode").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Video camera ready").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Sound: off").performClick()
        compose.onNodeWithText("Sound: on").assertIsDisplayed()
        compose.onNodeWithText("Start recording").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Recording: 2s").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Stop & save video").performClick()
        compose.waitUntil(60_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 1 }
        val media = runBlocking { repository.load() }.single { it.id == albumId }.media.single()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(LocalMediaStorage(context).file(media).path)
            assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
        } finally { retriever.release() }
    }
}
