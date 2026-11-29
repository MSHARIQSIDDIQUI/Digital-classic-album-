package com.classicmoments.studio

import android.Manifest
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.util.UUID

class LiveCameraFilterTest {
    @get:Rule(order = 0) val permission = GrantPermissionRule.grant(Manifest.permission.CAMERA)
    @get:Rule(order = 1) val compose = createEmptyComposeRule()
    @Test fun monoShotSavesOriginalAndFilteredPhotoInSelectedAlbum() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repo = RoomAlbumRepository(context); val storage = LocalMediaStorage(context)
        val id = UUID.randomUUID().toString()
        repo.save(repo.load() + Album(id, "Live filter test", EventType.FAMILY, System.currentTimeMillis()))
        var scenario: ActivityScenario<CaptureActivity>? = null
        try {
            scenario = ActivityScenario.launch(Intent(context, CaptureActivity::class.java).putExtra("albumId", id))
            compose.waitUntil(45_000) { compose.onAllNodesWithText("Photo camera ready").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            compose.onNodeWithTag("camera-look-MONO").performClick(); compose.onNodeWithText("Take photo").performClick()
            compose.waitUntil(60_000) { runBlocking { repo.load() }.single { it.id == id }.media.size == 2 }
            val items = repo.load().single { it.id == id }.media
            assertTrue(items.any { it.displayName.startsWith("Original ") })
            val filtered = items.single { it.displayName.startsWith("Filtered-") }
            val image = BitmapFactory.decodeFile(storage.file(filtered).path)
            try {
                assertTrue(maxOf(image.width, image.height) <= 2048)
                val pixel = image.getPixel(image.width / 2, image.height / 2)
                assertTrue(kotlin.math.abs(Color.red(pixel) - Color.green(pixel)) <= 3)
                assertTrue(kotlin.math.abs(Color.green(pixel) - Color.blue(pixel)) <= 3)
            } finally { image.recycle() }
        } finally {
            scenario?.close()
            val albums = repo.load(); val owned = albums.filter { it.id == id }
            repo.save(albums.filterNot { it.id == id }); storage.delete(owned.flatMap { it.media }); storage.clearCaptureStaging(setOf(id))
        }
    }
}
