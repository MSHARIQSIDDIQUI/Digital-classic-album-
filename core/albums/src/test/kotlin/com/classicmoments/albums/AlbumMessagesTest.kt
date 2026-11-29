package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class AlbumMessagesTest {
    @Test fun defaultsAndMaximumLengthAreSupported() {
        assertNull(AlbumMessages().opening)
        assertNull(AlbumMessages().closing)
        assertEquals(300, AlbumMessages(opening = "x".repeat(300)).opening!!.length)
        assertEquals("Hello\nFamily", AlbumMessages(closing = "Hello\nFamily").closing)
    }
    @Test fun blankUntrimmedAndOverlongValuesAreRejected() {
        listOf("", "   ", " hello ", "x".repeat(301)).forEach {
            try { AlbumMessages(opening = it); fail("Invalid message accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
