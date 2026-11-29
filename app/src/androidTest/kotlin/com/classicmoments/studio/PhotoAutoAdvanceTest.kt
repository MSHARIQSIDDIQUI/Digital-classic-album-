package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PhotoAutoAdvanceTest {
    @get:Rule val compose = createComposeRule()
    private val photo = AlbumMedia("first", "First.jpg", "image/jpeg", "first.jpg", 10, 0)
    private val second = photo.copy(id = "second", displayName = "Second.jpg", fileName = "second.jpg")
    private val video = photo.copy(id = "video", displayName = "Video.mp4", fileName = "video.mp4", mimeType = "video/mp4")
    private val album = Album("auto", "Story", EventType.FAMILY, 0, media = listOf(photo, video, second), photoDuration = PhotoDuration.THREE)
    private val requests = Channel<Pair<Long, CompletableDeferred<Unit>>>(Channel.UNLIMITED)
    private val waitForTick: suspend (Long) -> Unit = { milliseconds ->
        val gate = CompletableDeferred<Unit>()
        requests.trySend(milliseconds to gate)
        try { gate.await() } finally { gate.cancel() }
    }
    private fun tick(): Pair<Long, CompletableDeferred<Unit>> {
        var request: Pair<Long, CompletableDeferred<Unit>>? = null
        // Let Compose process the Play click and launch its effect before awaiting
        // the fake timer. Blocking this test thread also stops its frame clock.
        compose.waitUntil(10_000) {
            if (request == null) {
                var candidate = requests.tryReceive().getOrNull()
                while (candidate != null && candidate.second.isCancelled) candidate = requests.tryReceive().getOrNull()
                request = candidate
            }
            request != null
        }
        return requireNotNull(request)
    }
    private fun start() {
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.onNodeWithText("Play photos").performClick()
    }

    @Test fun hideControlsStartsPhotosAndShowingControlsPausesThem() {
        compose.setContent { MaterialTheme {
            AlbumPlayerScreen(album.copy(media = listOf(photo, second)), { null }, {}, awaitPhotoDelay = waitForTick,
                page = { _, _, modifier -> Text("Photo page", modifier) })
        } }
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.onNodeWithText("Story").assertDoesNotExist()
        compose.onNodeWithText("Hide controls").performClick()
        tick().second.complete(Unit)
        val pending = tick().second
        compose.onNodeWithText("Show controls").performClick()
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
        pending.complete(Unit)
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Hide controls").performClick()
        tick().second.complete(Unit)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Until the next memory").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun hiddenPlaybackContinuesFromPhotoThroughVideoToNextPhoto() {
        val fixtures = MediaFixtures(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val image = fixtures.photo(); val clip = fixtures.video()
            compose.setContent { MaterialTheme {
                AlbumPlayerScreen(album, { if (it.isVideo) clip else image }, {}, awaitPhotoDelay = waitForTick)
            } }
            compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
            compose.onNodeWithText("Hide controls").performClick()
            tick().second.complete(Unit)
            // No timer is requested for video: its real player completion must advance to photo 3.
            val lastPhoto = tick().second
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Item 3 of 3").assertIsDisplayed()
            lastPhoto.complete(Unit)
            compose.onNodeWithText("Item 3 of 3").assertIsDisplayed()
            compose.onNodeWithText("Close album player").performClick()
        } finally { fixtures.close() }
    }

    @Test fun photosAdvanceButVideosWaitForManualNavigationAndLastPhotoEnds() {
        compose.setContent { MaterialTheme {
            AlbumPlayerScreen(album, { null }, {}, awaitPhotoDelay = waitForTick,
                page = { _, _, modifier -> Text("Media page", modifier) })
        } }
        start()
        val first = tick()
        assertEquals(3000L, first.first)
        first.second.complete(Unit)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Item 2 of 3").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Videos use manual controls.").assertIsDisplayed()
        compose.onNodeWithText("Pause photos").assertDoesNotExist()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Play photos").assertIsDisplayed()
        compose.runOnIdle { assertTrue(requests.tryReceive().isFailure) }
        compose.onNodeWithText("Play photos").performClick()
        tick().second.complete(Unit)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Until the next memory").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun pauseAndPhotoTouchCancelPendingAdvance() {
        compose.setContent { MaterialTheme {
            AlbumPlayerScreen(album.copy(media = listOf(photo, second)), { null }, {}, awaitPhotoDelay = waitForTick,
                page = { _, _, modifier -> Text("Photo page", modifier) })
        } }
        start()
        val pending = tick().second
        compose.onNodeWithText("Pause photos").performClick()
        pending.complete(Unit)
        compose.onNodeWithText("Item 1 of 2").assertIsDisplayed()
        compose.onNodeWithText("Play photos").performClick()
        val touched = tick().second
        compose.onNodeWithText("Photo page").performTouchInput { click() }
        compose.onNodeWithText("Play photos").assertIsDisplayed()
        touched.complete(Unit)
        compose.onNodeWithText("Item 1 of 2").assertIsDisplayed()
    }

    @Test fun backgroundStopsTimerAndResumeRequiresPlay() {
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { MaterialTheme {
            AlbumPlayerScreen(album, { null }, {}, awaitPhotoDelay = waitForTick,
                page = { _, _, modifier -> Text("Media page", modifier) })
        } } }
        start()
        val pending = tick().second
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        pending.complete(Unit)
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.onNodeWithText("Play photos").assertIsDisplayed()
        compose.onNodeWithText("Item 1 of 3").assertIsDisplayed()
    }
}
