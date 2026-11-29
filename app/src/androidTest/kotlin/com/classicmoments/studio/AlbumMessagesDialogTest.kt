package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AlbumMessagesDialogTest {
    @get:Rule val compose = createComposeRule()
    @Test fun draftRestoresDefaultsRequireSaveAndCancelDoesNotSave() {
        val album = Album("messages", "Family", EventType.FAMILY, 0,
            messages = AlbumMessages("Saved opening", "Saved closing"))
        var saved: AlbumMessages? = null
        var saves = 0
        var dismissed = false
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme {
            AlbumMessagesDialog(album, true, { dismissed = true }) { opening, closing ->
                saved = AlbumMessages(opening, closing); saves++
            }
        } }
        compose.onNodeWithText("Opening message").performTextReplacement("Draft opening")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Draft opening").assertExists()
        compose.onNodeWithText("Save messages").performClick()
        compose.runOnIdle { assertEquals(AlbumMessages("Draft opening", "Saved closing"), saved) }
        compose.onNodeWithText("Use default messages").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, saves) }
        compose.onNodeWithText("Save messages").performClick()
        compose.runOnIdle { assertEquals(AlbumMessages(), saved) }
        compose.onNodeWithText("Closing message").performScrollTo().performTextReplacement("Unsaved closing")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(dismissed); assertEquals(2, saves) }
    }
}
