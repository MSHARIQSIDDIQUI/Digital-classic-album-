package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PresentationPresetTest {
    @Test fun presetsHaveUniqueIdsAndReusableCombinations() {
        assertEquals(PresentationPreset.entries.size, PresentationPreset.entries.map { it.storageId }.toSet().size)
        val album = Album("album", "Family", EventType.FAMILY, 0)
        PresentationPreset.entries.forEach { assertTrue(it.matches(it.applyTo(album))) }
        assertFalse(PresentationPreset.entries.any { it.matches(album.copy(theme = AlbumTheme.GARDEN, transition = AlbumTransition.SLIDE)) })
    }
    @Test fun applicationPreservesEverythingExceptThemeAndTransition() {
        val media = AlbumMedia("photo", "Photo.jpg", "image/jpeg", "photo.jpg", 10, 0)
        val album = Album("album", "Family", EventType.FAMILY, 0, media = listOf(media), coverMediaId = media.id,
            music = AlbumMusic("song.audio", "Song", 65), messages = AlbumMessages("Welcome", "Thanks"))
        assertEquals(album.copy(theme = AlbumTheme.MIDNIGHT, transition = AlbumTransition.SLIDE),
            PresentationPreset.MIDNIGHT_CINEMA.applyTo(album))
    }
}
