package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class AlbumTransitionTest {
    @Test fun stableIdsAndOldAlbumsDefaultToFade() {
        AlbumTransition.entries.forEach { assertEquals(it, AlbumTransition.fromStorageId(it.storageId)) }
        assertEquals(AlbumTransition.FADE, AlbumTransition.fromStorageId(null))
        assertEquals(AlbumTransition.FADE, AlbumTransition.fromStorageId("future-transition"))
        assertEquals(AlbumTransition.FADE, Album("old", "Old", EventType.FAMILY, 0).transition)
    }
}
