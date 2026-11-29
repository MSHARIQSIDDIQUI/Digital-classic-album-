package com.classicmoments.albums

import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumTest {
    @Test fun customOccasionUsesItsOwnDisplayName() {
        assertEquals("Mehndi night", Album("id", "Memories", EventType.CUSTOM, 0, "Mehndi night").eventLabel)
        assertEquals("Mother's Day", Album("id", "For Mum", EventType.MOTHERS_DAY, 0).eventLabel)
    }

    @Test(expected = IllegalArgumentException::class)
    fun customOccasionRequiresAName() { Album("id", "Memories", EventType.CUSTOM, 0) }

    @Test(expected = IllegalArgumentException::class)
    fun customOccasionRejectsOversizedName() { Album("id", "Memories", EventType.CUSTOM, 0, "a".repeat(61)) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankTitle() { Album("id", "  ", EventType.FAMILY, 0) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedTitle() { Album("id", "a".repeat(81), EventType.FAMILY, 0) }

    @Test fun acceptsMaximumTitle() {
        assertEquals(80, Album("id", "a".repeat(80), EventType.WEDDING, 0).title.length)
    }
}
