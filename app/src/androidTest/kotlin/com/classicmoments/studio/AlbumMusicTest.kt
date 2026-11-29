package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class AlbumMusicTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var fixtures: MediaFixtures
    @Before fun before() { fixtures = MediaFixtures(context) }
    @After fun after() { fixtures.close() }

    @Test fun importedAudioRemainsAfterOriginalDeletionAndCanBeCleaned() = runBlocking {
        val source = fixtures.audio()
        val bytes = source.readBytes()
        val storage = LocalAlbumMusicStorage(context)
        val track = storage.importMusic(FileProvider.getUriForFile(context, "${context.packageName}.testmedia", source).toString())
        try {
            assertArrayEquals(bytes, source.readBytes())
            source.delete()
            assertArrayEquals(bytes, storage.file(track).readBytes())
        } finally { storage.delete(listOf(track)) }
        assertFalse(storage.file(track).exists())
    }

    @Test fun rejectsCorruptAudioWithoutLeavingPrivateFile() = runBlocking {
        val source = fixtures.audio().apply { writeText("not audio") }
        val directory = java.io.File(context.filesDir, "album-music")
        val before = directory.listFiles()?.map { it.name }?.toSet().orEmpty()
        try {
            LocalAlbumMusicStorage(context).importMusic(FileProvider.getUriForFile(context, "${context.packageName}.testmedia", source).toString())
            fail("Corrupt audio must not import")
        } catch (_: IllegalArgumentException) { }
        catch (_: RuntimeException) { }
        assertEquals(before, directory.listFiles()?.map { it.name }?.toSet().orEmpty())
    }

    @Test fun musicPausesForVideoBackgroundAndMute() {
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        var allowed by mutableStateOf(true)
        lateinit var player: ExoPlayer
        val source = fixtures.audio()
        compose.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) {
            MaterialTheme { AlbumMusicControls(source, allowed) { ExoPlayer.Builder(it).build().also { created -> player = created } } }
        } }
        compose.runOnIdle { assertFalse(player.playWhenReady) }
        compose.onNodeWithText("Play music").performClick()
        waitForPlaying()
        compose.runOnIdle { allowed = false }
        compose.onNodeWithText("Music paused for video or ending").assertIsDisplayed()
        compose.runOnIdle { assertFalse(player.playWhenReady) }
        compose.runOnIdle { allowed = true }
        waitForPlaying()
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED; assertFalse(player.playWhenReady) }
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        waitForPlaying()
        compose.onNodeWithText("Mute music").performClick()
        compose.onNodeWithText("Music is off").assertIsDisplayed()
        compose.runOnIdle { assertFalse(player.playWhenReady) }
    }
    private fun waitForPlaying() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Playing album music").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun savedVolumeFadesAtEndingAndCancelsForVideo() {
        val source = fixtures.audio()
        var closing by mutableStateOf(true)
        var allowed by mutableStateOf(true)
        var volume by mutableIntStateOf(65)
        lateinit var player: ExoPlayer
        compose.setContent { MaterialTheme {
            AlbumMusicControls(source, allowed, volumePercent = volume, closing = closing) {
                ExoPlayer.Builder(it).build().also { created -> player = created }
            }
        } }
        compose.onNodeWithText("Play music").performClick()
        compose.runOnIdle { assertFalse(player.playWhenReady) }
        compose.runOnIdle { closing = false }
        waitForPlaying()
        compose.runOnIdle { assertEquals(0.65f, player.volume, 0.001f) }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { closing = true }
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle { assertTrue(player.volume > 0f && player.volume < 0.65f) }
        compose.runOnIdle { allowed = false }
        compose.mainClock.advanceTimeBy(32)
        compose.runOnIdle { assertFalse(player.playWhenReady) }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { closing = false; allowed = true }
        waitForPlaying()
        compose.runOnIdle { assertEquals(0.65f, player.volume, 0.001f) }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { closing = true }
        compose.mainClock.advanceTimeBy(1200)
        compose.runOnIdle {
            assertEquals(0f, player.volume, 0.001f)
            assertFalse(player.playWhenReady)
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { closing = false }
        waitForPlaying()
        compose.runOnIdle { volume = 0 }
        compose.onNodeWithText("Music volume is 0%").assertIsDisplayed()
        compose.runOnIdle { assertFalse(player.playWhenReady); assertEquals(0f, player.volume, 0.001f) }
    }
}
