package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class AlbumMediaTest {
    private val photo = AlbumMedia("photo", "photo.jpg", "image/jpeg", "photo.jpg", 123, 0)
    @Test(expected = IllegalArgumentException::class)
    fun rejectsPathTraversal() { photo.copy(fileName = "../albums.json") }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnrelatedCover() { Album("album", "Album", EventType.FAMILY, 0, media = listOf(photo), coverMediaId = "other") }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateMediaIds() { Album("album", "Album", EventType.FAMILY, 0, media = listOf(photo, photo)) }
    @Test fun recognisesVideo() { assertTrue(photo.copy(mimeType = "video/mp4").isVideo) }
}
