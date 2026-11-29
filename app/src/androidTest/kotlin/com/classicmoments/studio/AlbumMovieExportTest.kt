package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AlbumMovieExportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun media(file: File, video: Boolean = false) = AlbumMedia(file.name, file.name,
        if (video) "video/mp4" else "image/jpeg", file.name, file.length(), 0)

    @Test fun selectedPhotosAndVideoRenderInOrderWithFadesAndLoopingAudibleMusic() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context)
        var result: File? = null
        try {
            fun photo(name: String, color: Int) = File(fixtures.directory, name).also { target ->
                val bitmap = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
                try { bitmap.eraseColor(color); target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } }
                finally { bitmap.recycle() }
            }
            val first = photo("red.jpg", Color.RED)
            val last = photo("green.jpg", Color.GREEN)
            val video = fixtures.video()
            val audio = fixtures.audio(500)
            val files = listOf(first, video, last, audio)
            val originals = files.map { it.readBytes() }
            val output = withTimeout(120_000) {
                AlbumMovieEngine.export(context, listOf(media(first) to first, media(video, true) to video, media(last) to last),
                    1000, audio, 100, fade = true, portrait = false) {}
            }.also { result = it }
            assertTrue("About four seconds expected", VideoTrimEngine.duration(output) in 3700L..4400L)
            assertTrue("Looped music must contain audible PCM late in output", ExportAudioAssertions.lateAudioRms(output) > 100)
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(output.path)
                assertEquals("1280", reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals("720", reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                fun center(timeUs: Long): Int {
                    val frame = reader.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)!!
                    return try { frame.getPixel(frame.width / 2, frame.height / 2) } finally { frame.recycle() }
                }
                val red = center(500_000); val green = center(3_500_000)
                assertTrue(Color.red(red) > Color.green(red) + 80)
                assertTrue(Color.green(green) > Color.red(green) + 80)
                assertTrue("Fade darkens opening", Color.red(center(0)) < Color.red(red) / 2)
            } finally { reader.release() }
            files.forEachIndexed { i, file -> assertArrayEquals(originals[i], file.readBytes()) }
        } finally { result?.delete(); fixtures.close() }
    }

    @Test fun missingInputAndCancellationLeaveNoCompletedMovieOrStagedPhotos() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context)
        val folder = File(context.cacheDir, "album-movies")
        val before: Set<String> = folder.list()?.toSet() ?: emptySet()
        try {
            val missing = File(fixtures.directory, "missing.jpg")
            val entry = AlbumMedia("missing", "Missing.jpg", "image/jpeg", missing.name, 1, 0)
            try { AlbumMovieEngine.export(context, listOf(entry to missing), 1000, null, 0, false, true) {}; fail("Missing input accepted") }
            catch (_: IllegalArgumentException) { }
            val photo = fixtures.photo()
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                AlbumMovieEngine.export(context, listOf(media(photo) to photo), 5000, null, 0, false, true) {}
            }
            job.cancelAndJoin()
            val after: Set<String> = folder.list()?.toSet() ?: emptySet()
            assertTrue("Cancellation left a new movie", after.all { it in before })
            assertTrue(photo.isFile)
        } finally { fixtures.close() }
    }
    @Test fun cancelAfterTransformerReportsProgressCleansOutputAndScratchButKeepsSource() = runBlocking<Unit> {
        val fixtures = MediaFixtures(context)
        val movies = File(context.cacheDir, "album-movies"); val scratch = File(context.cacheDir, "album-movie-inputs")
        val beforeMovies = movies.list().orEmpty().toSet(); val beforeScratch = scratch.list().orEmpty().toSet()
        var completed: File? = null
        try {
            val photo = fixtures.photo(); val bytes = photo.readBytes(); val started = CompletableDeferred<Unit>()
            val job = launch {
                completed = AlbumMovieEngine.export(context, listOf(media(photo) to photo), 60_000, null, 0, true, true) { started.complete(Unit) }
            }
            try { withTimeout(30_000) { started.await() } } finally { job.cancelAndJoin() }
            assertTrue(started.isCompleted); assertNull("Export should have been canceled before completion", completed)
            assertTrue(movies.list().orEmpty().all { it in beforeMovies })
            assertTrue(scratch.list().orEmpty().all { it in beforeScratch }); assertArrayEquals(bytes, photo.readBytes())
        } finally { completed?.delete(); fixtures.close() }
    }

}
