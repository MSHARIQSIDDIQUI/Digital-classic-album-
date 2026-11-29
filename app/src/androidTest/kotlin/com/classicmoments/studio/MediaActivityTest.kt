package com.classicmoments.studio

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.ClipData
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.isInternal
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.hamcrest.CoreMatchers.not
import org.junit.*
import org.junit.Assert.*
import java.io.File

class MediaActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = RoomAlbumRepository(context)
    private val title = "Import test ${System.nanoTime()}"
    private var albumId: String? = null
    private var fixtures: MediaFixtures? = null

    @Before fun before() { Intents.init() }
    @After fun after() {
        Intents.release()
        runBlocking {
            val albums = repository.load()
            val removed = albums.filter { it.id == albumId || it.title == title }
            repository.save(albums - removed.toSet())
            LocalMediaStorage(context).delete(removed.flatMap { it.media })
            LocalAlbumMusicStorage(context).delete(removed.mapNotNull { it.music })
        }
        fixtures?.close()
    }

    private fun createAlbum() {
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasText("Create album") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Create album").performClick()
        compose.onNodeWithText("Album name").performTextInput(title)
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        albumId = runBlocking { repository.load() }.single { it.title == title }.id
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(title))
        compose.onNodeWithText(title).performClick()
    }

    private fun show(text: String) {
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(text))
    }

    @Test fun trimmedVideoSavesToAlbumAndSurvivesRecreation() {
        fixtures = MediaFixtures(context)
        val video = fixtures!!.video()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", video)
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_OK,
            Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)))
        createAlbum()
        show("Import photos & videos"); compose.onNodeWithText("Import photos & videos").performClick()
        compose.waitUntil(30_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 1 }
        val source = runBlocking { repository.load() }.single { it.id == albumId }.media.single()
        val original = LocalMediaStorage(context).file(source).readBytes()
        show(video.name); compose.onNodeWithText(video.name).performClick()
        compose.onNodeWithText("Show controls").performClick()
        compose.onNodeWithText("Use as cover").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Trim video") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Trim video").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("trim-start").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("trim-start").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(500f) }
        compose.onNodeWithTag("trim-end").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(1500f) }
        compose.onNodeWithText("Save trimmed copy").performClick()
        compose.waitUntil(90_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 2 }
        val saved = runBlocking { repository.load() }.single { it.id == albumId }
        assertEquals(source.id, saved.coverMediaId)
        assertEquals(source, saved.media.first())
        assertArrayEquals(original, LocalMediaStorage(context).file(source).readBytes())
        compose.activityRule.scenario.recreate()
        assertEquals(saved, runBlocking { repository.load() }.single { it.id == albumId })
    }

    @Test fun editedPhotoSavesAsNewAlbumCopyAndKeepsSourceCover() {
        fixtures = MediaFixtures(context)
        val photo = fixtures!!.photo()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", photo)
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_OK,
            Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)))
        createAlbum()
        show("Import photos & videos")
        compose.onNodeWithText("Import photos & videos").performClick()
        compose.waitUntil(30_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 1 }
        val source = runBlocking { repository.load() }.single { it.id == albumId }.media.single()
        val bytes = LocalMediaStorage(context).file(source).readBytes()
        show(photo.name)
        compose.onNodeWithText(photo.name).performClick()
        compose.onNodeWithText("Show controls").performClick()
        compose.onNodeWithText("Use as cover").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Edit photo") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Edit photo").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Edited photo preview").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasText("Crop: Original"))
        compose.onNodeWithText("Crop: Original").performClick()
        compose.onNodeWithText("Square 1:1").performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-crop-x"))
        compose.onNodeWithTag("edit-crop-x").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(1f) }
        compose.onNodeWithText("Done positioning").performClick()
        compose.onNodeWithText("Decor tools").performClick()
        compose.onNodeWithText("Text tools").performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasText("Add text"))
        compose.onNodeWithText("Add text").performClick()
        compose.onNodeWithText("Caption").performTextInput("Our memories")
        compose.onNodeWithText("Apply text").performClick()
        compose.onNodeWithText("Decor tools").performClick()
        compose.onNodeWithText("Frame tools").performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasText("White frame"))
        compose.onNodeWithText("White frame").performClick()
        compose.onNodeWithTag("photo-edit-controls").performScrollToNode(hasTestTag("edit-frame-width"))
        compose.onNodeWithTag("edit-frame-width").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(0.1f) }
        compose.onNodeWithText("Save edited copy").performClick()
        compose.waitUntil(30_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 2 }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Photo studio").fetchSemanticsNodes().isEmpty() }
        compose.activityRule.scenario.recreate()
        val saved = runBlocking { repository.load() }.single { it.id == albumId }
        assertEquals(source.id, saved.coverMediaId)
        assertEquals(source, saved.media.first())
        assertArrayEquals(bytes, LocalMediaStorage(context).file(source).readBytes())
        assertTrue(photo.isFile)
        val copy = saved.media.last()
        val bitmap = requireNotNull(android.graphics.BitmapFactory.decodeFile(LocalMediaStorage(context).file(copy).path))
        try {
            assertEquals(bitmap.width, bitmap.height)
            val corner = bitmap.getPixel(0, 0)
            assertTrue(android.graphics.Color.red(corner) > 200 && android.graphics.Color.green(corner) > 200 && android.graphics.Color.blue(corner) > 200)
        } finally { bitmap.recycle() }
        show(copy.displayName)
        compose.onNodeWithText(copy.displayName).assertIsDisplayed()
    }

    @Test fun musicPickerImportSurvivesRecreationAndConfirmedRemovalKeepsOriginal() {
        fixtures = MediaFixtures(context)
        val audio = fixtures!!.audio()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", audio)
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_OK,
            Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)))
        createAlbum()
        show("Add album music")
        compose.onNodeWithText("Add album music").performClick()
        compose.waitUntil(30_000) { runBlocking { repository.load() }.single { it.id == albumId }.music != null }
        val track = runBlocking { repository.load() }.single { it.id == albumId }.music!!
        assertTrue(LocalAlbumMusicStorage(context).file(track).isFile)
        show("Music volume: 35%")
        compose.onNodeWithText("Music volume: 35%").performClick()
        compose.onNodeWithTag("music-volume").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(65f) }
        compose.onNodeWithText("Save volume").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.music?.volumePercent == 65 }
        compose.activityRule.scenario.recreate()
        show("Music volume: 65%")
        compose.onNodeWithText("Music volume: 65%").assertIsDisplayed()
        show("Music: ${audio.name}")
        compose.onNodeWithText("Music: ${audio.name}").assertIsDisplayed()
        show("Remove album music")
        compose.onNodeWithText("Remove album music").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertNotNull(runBlocking { repository.load() }.single { it.id == albumId }.music)
        compose.onNodeWithText("Remove album music").performClick()
        compose.onNodeWithText("Remove music copy").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.music == null }
        compose.waitUntil(15_000) { !LocalAlbumMusicStorage(context).file(track).exists() }
        assertTrue(audio.isFile)
    }

    @Test fun pickerImportPhotoVideoPlaybackCoverRenameRemoveAndDelete() {
        fixtures = MediaFixtures(context)
        val photo = fixtures!!.photo()
        val video = fixtures!!.video()
        if (InstrumentationRegistry.getArguments().getString("exportMediaFixtures") == "true") {
            val export = File(context.externalCacheDir, "media-validation").apply { mkdirs() }
            photo.copyTo(File(export, photo.name), overwrite = true)
            video.copyTo(File(export, video.name), overwrite = true)
        }
        val photoUri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", photo)
        val videoUri = FileProvider.getUriForFile(context, "${context.packageName}.testmedia", video)
        val result = Intent().apply {
            data = photoUri
            clipData = ClipData.newUri(context.contentResolver, "test media", photoUri).apply {
                addItem(ClipData.Item(videoUri))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Exercise the real Activity Result callback and importer with deterministic picker output.
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_OK, result))
        createAlbum()
        show("Import photos & videos")
        compose.onNodeWithText("Import photos & videos").performClick()
        compose.waitUntil(30_000) { runBlocking { repository.load() }.single { it.id == albumId }.media.size == 2 }
        val imported = runBlocking { repository.load() }.single { it.id == albumId }.media
        assertTrue(photo.exists() && video.exists())
        show(photo.name)
        compose.onNodeWithText(photo.name).performClick()
        compose.onNodeWithText("Show controls").performClick()
        compose.onNodeWithText("Use as cover").performScrollTo().performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.coverMediaId == imported.first().id }
        compose.onNodeWithText("Close viewer").performClick()
        show("Arrange media")
        compose.onNodeWithText("Arrange media").performClick()
        compose.onNodeWithTag("earlier-${imported.last().id}").performClick()
        compose.onNodeWithText("Save order").performClick()
        compose.waitUntil(15_000) {
            runBlocking { repository.load() }.single { it.id == albumId }.media.map { it.id } == imported.reversed().map { it.id }
        }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Save order").fetchSemanticsNodes().isEmpty() }
        show("Album order saved.")
        compose.onNodeWithText("Album order saved.").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        val restored = runBlocking { repository.load() }.single { it.id == albumId }
        assertEquals(imported.reversed().map { it.id }, restored.media.map { it.id })
        assertEquals(imported.first().id, restored.coverMediaId)
        show("Arrange media")
        compose.onNodeWithText("Arrange media").performClick()
        compose.onNodeWithTag("position-${imported.last().id}").assertTextEquals("Item 1 of 2")
        compose.onNodeWithText("Cancel arrangement").performClick()
        show("Play album")
        show("Album theme: Classic")
        compose.onNodeWithText("Album theme: Classic").performClick()
        compose.onNodeWithText("Midnight").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.theme == com.classicmoments.albums.AlbumTheme.MIDNIGHT }
        compose.activityRule.scenario.recreate()
        show("Album theme: Midnight")
        show("Page transition: Fade")
        compose.onNodeWithText("Page transition: Fade").performClick()
        compose.onNodeWithText("Slide").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.transition == com.classicmoments.albums.AlbumTransition.SLIDE }
        compose.activityRule.scenario.recreate()
        show("Page transition: Slide")
        compose.onNodeWithText("Page transition: Slide").assertIsDisplayed()
        show("Presentation presets")
        compose.onNodeWithText("Presentation presets").performClick()
        compose.onNodeWithText("Garden Memories").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(com.classicmoments.albums.AlbumTheme.MIDNIGHT,
            runBlocking { repository.load() }.single { it.id == albumId }.theme)
        show("Presentation presets")
        compose.onNodeWithText("Presentation presets").performClick()
        compose.onNodeWithText("Garden Memories").performClick()
        compose.onNodeWithText("Apply preset").performClick()
        compose.waitUntil(15_000) {
            val saved = runBlocking { repository.load() }.single { it.id == albumId }
            saved.theme == com.classicmoments.albums.AlbumTheme.GARDEN &&
                saved.transition == com.classicmoments.albums.AlbumTransition.FADE
        }
        compose.activityRule.scenario.recreate()
        show("Album theme: Garden")
        compose.onNodeWithText("Album theme: Garden").assertIsDisplayed()
        show("Page transition: Fade")
        compose.onNodeWithText("Page transition: Fade").performClick()
        compose.onNodeWithText("Slide").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.transition == com.classicmoments.albums.AlbumTransition.SLIDE }
        show("Personalize messages")
        show("Photo duration: 5 seconds")
        compose.onNodeWithText("Photo duration: 5 seconds").performClick()
        compose.onNodeWithText("8 seconds").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.photoDuration == com.classicmoments.albums.PhotoDuration.EIGHT }
        compose.activityRule.scenario.recreate()
        show("Photo duration: 8 seconds")
        compose.onNodeWithText("Photo duration: 8 seconds").assertIsDisplayed()
        show("Personalize messages")
        compose.onNodeWithText("Personalize messages").performClick()
        compose.onNodeWithText("Opening message").performTextInput("Welcome to our family story")
        compose.onNodeWithText("Closing message").performScrollTo().performTextInput("Thank you for these lovely memories")
        compose.onNodeWithText("Save messages").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.messages.opening == "Welcome to our family story" }
        compose.activityRule.scenario.recreate()
        show("Play album")
        compose.onNodeWithText("Play album").performClick()
        compose.onNodeWithText("Theme: Garden").assertIsDisplayed()
        compose.onNodeWithText("A story to remember").assertIsDisplayed()
        compose.onNodeWithText("Welcome to our family story").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Begin album").performClick()
        if (compose.onAllNodesWithText("Show controls").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Show controls").performClick()
            compose.onNodeWithText("Keep controls visible").performClick()
        }
        compose.onNodeWithText("Item 1 of 2").assertIsDisplayed()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Ready to play").fetchSemanticsNodes().isNotEmpty() }
        onView(withContentDescription("Play")).perform(click())
        compose.waitUntil(30_000) {
            compose.onAllNodesWithText("Playing video").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Playback complete").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Playing video").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Item 2 of 2").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Until the next memory").assertIsDisplayed()
        compose.onNodeWithText("Thank you for these lovely memories").performScrollTo().assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Until the next memory").assertIsDisplayed()
        compose.onNodeWithText("Close album player").performClick()
        show(video.name)
        compose.onNodeWithText(video.name).performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Ready to play").fetchSemanticsNodes().isNotEmpty() }
        onView(withContentDescription("Play")).perform(click())
        compose.waitUntil(30_000) {
            compose.onAllNodesWithText("Playing video").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Playback complete").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Remove item").performClick()
        compose.onNodeWithText("Remove copy").performClick()
        val privateVideo = LocalMediaStorage(context).file(imported.last())
        compose.waitUntil(15_000) { !privateVideo.exists() }
        assertTrue(video.exists())
        show("Arrange media")
        compose.onNodeWithText("Arrange media").assertIsNotEnabled()
        show("Rename album")
        compose.onNodeWithText("Rename album").performClick()
        compose.onNodeWithText("New album name").performTextReplacement("$title renamed")
        compose.onNodeWithText("Save name").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.single { it.id == albumId }.title.endsWith("renamed") }
        compose.activityRule.scenario.recreate()
        show("Delete album")
        compose.onNodeWithText("Delete album").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, runBlocking { repository.load() }.single { it.id == albumId }.media.size)
        compose.onNodeWithText("Delete album").performClick()
        compose.onNodeWithText("Delete permanently").performClick()
        compose.waitUntil(15_000) { runBlocking { repository.load() }.none { it.id == albumId } }
        val privatePhoto = LocalMediaStorage(context).file(imported.first())
        compose.waitUntil(15_000) { !privatePhoto.exists() }
        assertTrue(photo.exists() && video.exists())
    }

    @Test fun cancellingPickerLeavesAlbumUnchanged() {
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
        createAlbum()
        show("Import photos & videos")
        compose.onNodeWithText("Import photos & videos").performClick()
        show("This album is ready for memories.")
        compose.onNodeWithText("This album is ready for memories.").assertIsDisplayed()
        assertTrue(runBlocking { repository.load() }.single { it.id == albumId }.media.isEmpty())
    }
}
