package com.classicmoments.studio

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import com.classicmoments.albums.*
import org.junit.*
import org.junit.Assert.*

class AlbumBackupScreenTest {
    @get:Rule val compose = createComposeRule()
    @Test fun pickersRouteSelectedDocumentsAndBusyStateAllowsOnlyCancelThenOpenRestoredAlbum() {
        val album = Album("source", "Family", EventType.FAMILY, 0)
        val state = mutableStateOf(AlbumState(listOf(album), busy = false))
        var written: Pair<String, String>? = null; var restored: String? = null; var canceled = false; var opened: String? = null
        Intents.init()
        try {
            Intents.intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.parse("content://test/output"))))
            Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.parse("content://test/input"))))
            compose.setContent { StudioTheme { AlbumBackupScreen(album, state.value,
                onWrite = { id, uri -> written = id to uri; true }, onRestore = { restored = it; true }, onCancel = { canceled = true }, onOpen = { opened = it }, onClose = {}) } }
            compose.onNodeWithText("Save album backup").performScrollTo().performClick()
            compose.waitUntil(5_000) { written != null }; assertEquals("source" to "content://test/output", written)
            compose.onNodeWithText("Choose backup to restore").performScrollTo().performClick()
            compose.waitUntil(5_000) { restored != null }; assertEquals("content://test/input", restored)
            compose.runOnIdle { state.value = state.value.copy(busy = true, backup = BackupStatus("Restore album", BackupProgress("Restoring files", 50, 100), true)) }
            compose.onNodeWithText("Save album backup").assertIsNotEnabled(); compose.onNodeWithText("Close backup").assertIsNotEnabled()
            compose.onNodeWithText("50%").assertIsDisplayed(); compose.onNodeWithText("Cancel operation").performClick(); assertTrue(canceled)
            compose.runOnIdle { state.value = state.value.copy(busy = false, backup = BackupStatus(message = "Restored", restoredAlbumId = "new")) }
            compose.onNodeWithText("Open restored album").performClick(); assertEquals("new", opened)
        } finally { Intents.release() }
    }
}
