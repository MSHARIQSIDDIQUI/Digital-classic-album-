package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CropPositionPreviewTest {
    @get:Rule val compose = createComposeRule()
    @Test fun draggingMovesFrameWithinBoundsAndFinishesOnce() {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        var edits by mutableStateOf(PhotoEdits(crop = PhotoCrop.SQUARE))
        var finishes = 0
        compose.setContent { CropPositionPreview(bitmap, edits, true, Modifier.size(300.dp, 200.dp),
            { x, y -> edits = edits.copy(cropX = x, cropY = y) }, { finishes++ }) }
        compose.onNodeWithTag("crop-position-preview").performTouchInput {
            swipe(center, Offset(width.toFloat() - 1f, center.y), durationMillis = 400)
        }
        compose.runOnIdle {
            assertTrue(edits.cropX > 0.5f && edits.cropX <= 1f)
            assertEquals(0.5f, edits.cropY, 0.001f)
            assertEquals(1, finishes)
        }
        compose.onNodeWithTag("crop-position-preview").performTouchInput {
            swipe(center, Offset(1f, center.y), durationMillis = 400)
        }
        compose.runOnIdle { assertTrue(edits.cropX < 0.5f && edits.cropX >= 0f); assertEquals(2, finishes) }
    }
}
