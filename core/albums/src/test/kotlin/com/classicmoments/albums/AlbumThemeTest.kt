package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class AlbumThemeTest {
    @Test fun stableIdsRoundTripAndUnknownIdsFallBack() {
        AlbumTheme.entries.forEach { assertEquals(it, AlbumTheme.fromStorageId(it.storageId)) }
        assertEquals(AlbumTheme.CLASSIC, AlbumTheme.fromStorageId(null))
        assertEquals(AlbumTheme.CLASSIC, AlbumTheme.fromStorageId("future-theme"))
        assertEquals(AlbumTheme.entries.size, AlbumTheme.entries.map { it.storageId }.distinct().size)
    }

    @Test fun existingAlbumsDefaultToClassic() {
        assertEquals(AlbumTheme.CLASSIC, Album("old", "Memories", EventType.FAMILY, 0).theme)
    }
}
