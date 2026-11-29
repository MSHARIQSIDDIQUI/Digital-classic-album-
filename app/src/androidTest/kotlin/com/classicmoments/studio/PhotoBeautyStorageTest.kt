package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.saveable.SaverScope
import androidx.test.platform.app.InstrumentationRegistry
import com.classicmoments.albums.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class PhotoBeautyStorageTest {
    private val stroke=BeautyStroke(BeautyTool.UNDER_EYE,listOf(BeautyPoint.at(.5f,.5f)),.08f,1f)
    @Test fun retouchedJpegIsIndependentAndLeavesSourceBytesUntouched() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext; val storage=LocalMediaStorage(context)
        val directory=File(context.filesDir,"media").apply { mkdirs() }
        val file=File(directory,"beauty-test-${UUID.randomUUID()}.png")
        val bitmap=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(100,100,100)) }
        try { file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } } finally { bitmap.recycle() }
        val old=file.readBytes(); var copy: AlbumMedia?=null
        try {
            val source=AlbumMedia("test","face.png","image/png",file.name,file.length(),0)
            copy=storage.editPhoto(source,PhotoEdits(beauty=BeautyEdits(listOf(stroke))))
            assertNotEquals(file.name,copy.fileName); assertEquals("image/jpeg",copy.mimeType)
            val result=PhotoEditorEngine.decode(storage.file(copy),2048)
            try { assertTrue(Color.red(result.getPixel(128,128)) > 120);assertTrue(Color.red(result.getPixel(0,0)) in 97..103) }
            finally { result.recycle() }
            assertArrayEquals(old,file.readBytes())
        } finally { copy?.let { storage.file(it).delete() };file.delete() }
    }
    @Test fun retouchCoordinatesFollowSourceThroughRotationAndCrop() {
        val source=Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(100,100,100)) }
        val beauty=BeautyEdits(listOf(stroke.copy(points=listOf(BeautyPoint.at(.2f,.5f)))))
        val edits=PhotoEdits(quarterTurns=1,crop=PhotoCrop.SQUARE,cropY=0f,beauty=beauty)
        val top=PhotoEditorEngine.render(source,edits);val bottom=PhotoEditorEngine.render(source,edits.copy(cropY=1f))
        try {
            assertTrue(Color.red(top.getPixel(49,40)) > 120)
            assertEquals(Color.rgb(100,100,100),bottom.getPixel(49,40))
            assertEquals(Color.rgb(100,100,100),source.getPixel(40,49))
        } finally { top.recycle();bottom.recycle();source.recycle() }
    }
    @Test fun richHistoryRestoresWithinSavedStateBudgetAndOldDraftsStillRestore() {
        val scope=object: SaverScope { override fun canBeSaved(value: Any)=true }
        var history=PhotoEditHistory()
        repeat(40) { i -> history=history.record(PhotoEdits(beauty=BeautyEdits(List(i+1) {
            stroke.copy(points=List(32) { n -> BeautyPoint(100+n*200,200+n*200) })
        }))) }
        val saved=with(PhotoHistorySaver) { scope.save(history) }!!
        assertTrue((saved as List<*>).filterIsInstance<String>().sumOf { it.length } <= 64010)
        assertEquals(history.current,PhotoHistorySaver.restore(saved)!!.current)
        val old="0|ORIGINAL|0.0|1.0|1.0|ORIGINAL|0.5|0.5"
        assertEquals(PhotoEdits(),PhotoEditsSaver.restore(old))
    }
}
