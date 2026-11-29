package com.classicmoments.studio

import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

class SphereCalibrationStoreTest {
    private fun entries(bytes: ByteArray): Map<String,ByteArray> {
        val result=linkedMapOf<String,ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip -> while(true) { val entry=zip.nextEntry ?: break;result[entry.name]=zip.readBytes();zip.closeEntry() } }
        return result
    }
    private fun cleanup(store: SphereCalibrationStore) { store.directory.listFiles()?.forEach { it.delete() };store.directory.delete() }
    @Test fun threeJpegsReloadWithOrientationIntegrityAndExportIndependentOfSource() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext;val fixtures=MediaFixtures(context)
        val store=SphereCalibrationStore(context,"test-${UUID.randomUUID()}")
        try {
            val source=fixtures.photo();val original=source.readBytes();val packet=CalibrationJpeg(original,90,"{\"calibrationVerified\":false}")
            var set=store.load();repeat(3) { set=store.save(set,it,packet) }
            val loaded=store.load();assertEquals(3,loaded.frames.size)
            val frame=loaded.frames.first();assertEquals(ExifInterface.ORIENTATION_ROTATE_90,ExifInterface(store.file(frame).path).getAttributeInt(ExifInterface.TAG_ORIENTATION,0))
            val output=ByteArrayOutputStream();store.export(loaded,output);val archive=entries(output.toByteArray())
            assertTrue(archive.containsKey("calibration.json"));assertEquals(4,archive.size)
            assertArrayEquals(store.file(frame).readBytes(),archive["0-Front.jpg"])
            assertArrayEquals(original,source.readBytes());assertArrayEquals(original,packet.bytes)
            assertEquals(loaded.frames.map { it.fileName },store.load().frames.map { it.fileName })
        } finally { cleanup(store);fixtures.close() }
    }
    @Test fun retakeReplacesOnlyOneSlotAndFailedCommitLeavesPreviousFrames() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext;val fixtures=MediaFixtures(context)
        val store=SphereCalibrationStore(context,"test-${UUID.randomUUID()}")
        try {
            val source=fixtures.photo();val packet=CalibrationJpeg(source.readBytes(),0,"{}")
            var set=store.save(store.load(),0,packet);set=store.save(set,1,packet)
            val former=store.file(set.frames.first { it.slot==0 });val other=store.file(set.frames.first { it.slot==1 }).readBytes()
            val retaken=store.save(set,0,packet);assertFalse(former.exists());assertEquals(2,retaken.frames.size)
            val names=retaken.frames.map { it.fileName }
            try { store.save(retaken,0,packet.copy(metadata="invalid JSON"));fail("Invalid report metadata must not commit") } catch(_: org.json.JSONException) { }
            assertEquals(names,store.load().frames.map { it.fileName })
            assertArrayEquals(other,store.file(retaken.frames.first { it.slot==1 }).readBytes())
        } finally { cleanup(store);fixtures.close() }
    }
    @Test fun interruptedUnlinkedShotCanBeRecoveredWithoutDeletingItsBytes() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext;val fixtures=MediaFixtures(context)
        val store=SphereCalibrationStore(context,"test-${UUID.randomUUID()}")
        try {
            val packet=CalibrationJpeg(fixtures.photo().readBytes(),0,"{}")
            val set=store.save(store.load(),0,packet);val frame=set.frames.single();val bytes=store.file(frame).readBytes()
            check(File(store.directory,"report.json").delete())
            try { store.load();fail("Unlinked shot must be reported, not silently hidden") } catch(_: IllegalStateException) { }
            val output=ByteArrayOutputStream();store.export(CalibrationSet(UUID.randomUUID().toString()),output)
            assertArrayEquals(bytes,entries(output.toByteArray())["recovered-unverified/${frame.fileName}"])
            assertArrayEquals(bytes,store.file(frame).readBytes())
            assertTrue(store.clear().frames.isEmpty());assertFalse(store.file(frame).exists())
        } finally { cleanup(store);fixtures.close() }
    }
}
