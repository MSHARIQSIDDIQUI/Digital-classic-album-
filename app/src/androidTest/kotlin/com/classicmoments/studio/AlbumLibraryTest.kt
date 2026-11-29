package com.classicmoments.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.classicmoments.albums.EventType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AlbumLibraryTest {
    @get:Rule val compose = createComposeRule()
    @Test fun createsNamedWeddingAlbum() {
        var created: Pair<String, EventType>? = null
        compose.setContent {
            MaterialTheme { AlbumLibrary(AlbumState(busy = false), { name, type, _ -> created = name to type }, {}) }
        }
        compose.onNodeWithText("Create album").performClick()
        compose.onNodeWithText("Create").assertIsNotEnabled()
        compose.onNodeWithText("Album name").performTextInput("Our wedding")
        compose.onNodeWithText("Create").performClick()
        compose.runOnIdle { assertEquals("Our wedding" to EventType.WEDDING, created) }
    }
}
