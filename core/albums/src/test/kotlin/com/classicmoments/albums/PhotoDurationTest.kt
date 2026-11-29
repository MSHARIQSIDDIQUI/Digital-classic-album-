package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PhotoDurationTest {
    @Test fun supportedDurationsRoundTripAndOldAlbumsDefaultToFive() {
        PhotoDuration.entries.forEach { assertEquals(it, PhotoDuration.fromSeconds(it.seconds)) }
        assertEquals(PhotoDuration.FIVE, PhotoDuration.fromSeconds(null))
        assertEquals(PhotoDuration.FIVE, PhotoDuration.fromSeconds(-1))
        assertEquals(PhotoDuration.FIVE, Album("old", "Old", EventType.FAMILY, 0).photoDuration)
    }
}
