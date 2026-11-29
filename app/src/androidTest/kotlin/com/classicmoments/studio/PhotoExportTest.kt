package com.classicmoments.studio

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.FileProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.AlbumMedia
import org.junit.*
import org.junit.Assert.*
import java.io.File

class PhotoExportTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var fixtures: MediaFixtures
    private val cleanup = mutableListOf<File>()
    private fun media(file: File) = AlbumMedia("export-test", "Photo.jpg", "image/jpeg", "photo.jpg", file.length(), 0)
    @Before fun before() { fixtures = MediaFixtures(context) }
    @After fun after() { cleanup.forEach { it.delete() }; fixtures.close() }

    @Test fun documentWriteKeepsExactBytesAndSourceAndReportsMissingSource() {
        val source = fixtures.photo()
        val original = source.readBytes()
        val folder = File(context.cacheDir, "photo-shares").apply { mkdirs() }
        val target = File.createTempFile("export-test", ".jpg", folder).also { cleanup.add(it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.photoexports", target)
        PhotoExport.write(context, source, uri)
        assertArrayEquals(original, target.readBytes())
        assertArrayEquals(original, source.readBytes())
        try { PhotoExport.write(context, File(folder, "missing-${System.nanoTime()}.jpg"), uri); fail("Missing source accepted") }
        catch (_: IllegalArgumentException) { }
        assertArrayEquals(original, target.readBytes())
    }

    @Test fun sharingUsesIndependentNarrowCacheCopyAndReadGrant() {
        val exportProvider = context.packageManager.resolveContentProvider("${context.packageName}.photoexports", 0)
        val captureProvider = context.packageManager.resolveContentProvider("${context.packageName}.captures", 0)
        assertNotNull(exportProvider)
        assertNotNull(captureProvider)
        assertEquals(PhotoExportFileProvider::class.java.name, exportProvider!!.name)
        assertNotEquals(captureProvider!!.name, exportProvider.name)
        val source = fixtures.photo()
        val original = source.readBytes()
        val intent = PhotoExport.share(context, source, media(source))
        val uri = intent.clipData!!.getItemAt(0).uri
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("image/jpeg", intent.type)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.photoexports", uri.authority)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertArrayEquals(original, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        assertArrayEquals(original, source.readBytes())
        context.contentResolver.delete(uri, null, null)
        assertTrue(source.exists())
        val outside = File(context.filesDir, "not-shareable.jpg")
        try { FileProvider.getUriForFile(context, "${context.packageName}.photoexports", outside); fail("Private files exposed") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun shareButtonOpensChooserAndMissingPhotoDisablesActions() {
        val source = fixtures.photo()
        val current = mutableStateOf<File?>(source)
        Intents.init()
        try {
            Intents.intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
            compose.setContent { StudioTheme { PhotoExportActions(media(source), current.value, true) } }
            compose.onNodeWithText("Share photo").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Share sheet opened.").fetchSemanticsNodes().isNotEmpty() }
            Intents.intended(hasAction(Intent.ACTION_CHOOSER))
            if (Build.VERSION.SDK_INT < 29) {
                val folder = File(context.cacheDir, "photo-shares").apply { mkdirs() }
                val target = File.createTempFile("picker-export-test", ".jpg", folder).also { cleanup.add(it) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.photoexports", target)
                Intents.intending(hasAction(Intent.ACTION_CREATE_DOCUMENT))
                    .respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
                compose.onNodeWithText("Save photo").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithText("Photo saved to the selected folder.").fetchSemanticsNodes().isNotEmpty() }
                assertArrayEquals(source.readBytes(), target.readBytes())
                Intents.intended(hasAction(Intent.ACTION_CREATE_DOCUMENT))
            }
            compose.runOnIdle { current.value = null }
            compose.onNodeWithText("Share photo").assertIsNotEnabled()
            compose.onNodeWithText(if (Build.VERSION.SDK_INT >= 29) "Save to gallery" else "Save photo").assertIsNotEnabled()
        } finally { Intents.release() }
    }
}
