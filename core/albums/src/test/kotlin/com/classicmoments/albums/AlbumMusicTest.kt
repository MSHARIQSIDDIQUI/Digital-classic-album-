package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class AlbumMusicTest {
    @Test fun volumeDefaultsAndBounds() {
        assertEquals(35, AlbumMusic("song.audio", "Song").volumePercent)
        listOf(0, 100).forEach { assertEquals(it, AlbumMusic("song.audio", "Song", it).volumePercent) }
        listOf(-1, 101).forEach {
            try { AlbumMusic("song.audio", "Song", it); fail("Invalid volume accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun privateFileNamesCannotEscapeMusicDirectory() {
        assertEquals("song.audio", AlbumMusic("song.audio", "Our song").fileName)
        listOf("../song.audio", "folder/song.audio", "C:\\song.audio", "", "song.mp3").forEach {
            try { AlbumMusic(it, "Song"); fail("Unsafe filename accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
