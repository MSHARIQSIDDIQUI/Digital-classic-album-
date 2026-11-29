package com.classicmoments.studio

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VideoPlaybackControlsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun centralPlayPauseAndReplayWorkWhenDetailedControlsAreHidden() {
        val fixtures = MediaFixtures(context)
        val playing = AtomicBoolean(false)
        lateinit var player: ExoPlayer
        try {
            val file = fixtures.video(); val original = file.readBytes()
            compose.setContent { MaterialTheme {
                VideoPlayer(file, Modifier.fillMaxSize(), showControls = false, playerFactory = { ctx ->
                    ExoPlayer.Builder(ctx).build().also {
                        player = it
                        it.repeatMode = Player.REPEAT_MODE_ONE
                        it.addListener(object : Player.Listener {
                            override fun onIsPlayingChanged(isPlaying: Boolean) { playing.set(isPlaying) }
                        })
                    }
                })
            } }
            compose.onNodeWithContentDescription("Play video").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { playing.get() }
            compose.onNodeWithTag("video-play-button").assertDoesNotExist()
            compose.runOnIdle { player.pause() }
            compose.onNodeWithContentDescription("Play video").assertIsDisplayed().performClick()
            compose.runOnIdle { player.repeatMode = Player.REPEAT_MODE_OFF; player.seekTo((player.duration - 200).coerceAtLeast(0)) }
            compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Replay video").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Replay video").performClick()
            compose.waitUntil(10_000) { playing.get() }
            compose.onNodeWithTag("video-play-button").assertDoesNotExist()
            assertArrayEquals(original, file.readBytes())
        } finally { fixtures.close() }
    }

    @Test fun backgroundingPausesManualVideoAndDoesNotSilentlyRestartIt() {
        val fixtures = MediaFixtures(context)
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        val playing = AtomicBoolean(false)
        try {
            val file = fixtures.video()
            compose.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { MaterialTheme {
                VideoPlayer(file, Modifier.fillMaxSize(), showControls = false, playerFactory = { ctx ->
                    ExoPlayer.Builder(ctx).build().apply {
                        repeatMode = Player.REPEAT_MODE_ONE
                        addListener(object : Player.Listener {
                            override fun onIsPlayingChanged(isPlaying: Boolean) { playing.set(isPlaying) }
                        })
                    }
                })
            } } }
            compose.onNodeWithContentDescription("Play video").performClick()
            compose.waitUntil(10_000) { playing.get() }
            compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
            compose.runOnIdle { assertFalse(playing.get()) }
            compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
            compose.onNodeWithContentDescription("Play video").assertIsDisplayed()
            compose.runOnIdle { assertFalse(playing.get()) }
        } finally { fixtures.close() }
    }

    @Test fun centralPlayAfterAlbumSwipeResumesVideoThenAdvancesToNextPhoto() {
        val fixtures = MediaFixtures(context)
        try {
            val file = fixtures.photo(); val clip = fixtures.video()
            val first = AlbumMedia("first", "First photo", "image/jpeg", file.name, file.length(), 0)
            val video = AlbumMedia("video", "Video", "video/mp4", clip.name, clip.length(), 0)
            val last = first.copy(id = "last", displayName = "Last photo")
            val album = Album("play-resume", "Story", EventType.FAMILY, 0, media = listOf(first, video, last))
            compose.setContent { MaterialTheme {
                AlbumPlayerScreen(album, { if (it.isVideo) clip else file }, {}, awaitPhotoDelay = { awaitCancellation() })
            } }
            compose.onNodeWithText("Begin album").performClick()
            compose.onNodeWithTag("album-media-pager").performTouchInput { swipeLeft() }
            compose.onNodeWithContentDescription("Play video").assertIsDisplayed().performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(last.displayName).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription(last.displayName).assertIsDisplayed()
            compose.onNodeWithTag("video-player").assertDoesNotExist()
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Item 3 of 3").assertIsDisplayed()
        } finally { fixtures.close() }
    }
}
