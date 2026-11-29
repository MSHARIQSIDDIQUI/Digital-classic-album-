package com.classicmoments.studio

import android.content.Context
import android.util.AtomicFile
import androidx.exifinterface.media.ExifInterface
import com.classicmoments.albums.SphereCalibration
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class CalibrationFrame(val slot: Int,val fileName: String,val bytes: Long,val sha256: String,val metadata: String)
internal data class CalibrationSet(val id: String,val frames: List<CalibrationFrame> = emptyList())
internal interface CalibrationStore {
    suspend fun load(): CalibrationSet
    suspend fun save(set: CalibrationSet,slot: Int,packet: CalibrationJpeg): CalibrationSet
    suspend fun clear(): CalibrationSet
    suspend fun export(set: CalibrationSet,output: OutputStream)
}
internal class SphereCalibrationStore(context: Context,albumId: String): CalibrationStore {
    val directory=File(context.filesDir,"sphere-calibration/"+UUID.nameUUIDFromBytes(albumId.toByteArray(Charsets.UTF_8)))
    private val report get()=AtomicFile(File(directory,"report.json"))
    private val pattern=Regex("calib-[0-9a-f-]{36}\\.jpg")
    fun file(frame: CalibrationFrame): File {
        require(pattern.matches(frame.fileName));val file=File(directory,frame.fileName)
        require(file.canonicalFile.parentFile==directory.canonicalFile);return file
    }
    private fun hash(file: File): String {
        val digest=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream -> val buffer=ByteArray(65536);while(true) { val n=stream.read(buffer);if(n<0) break;digest.update(buffer,0,n) } }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    private fun json(set: CalibrationSet)=JSONObject().apply {
        put("version",1);put("sessionId",set.id);put("calibrationVerified",false);put("stitchedPanorama",false)
        put("purpose","Three-shot rear-camera/sensor calibration only; not a 360 photo.")
        put("frames",JSONArray().apply { set.frames.sortedBy { it.slot }.forEach { frame -> put(JSONObject().apply {
            put("slot",frame.slot);put("file",frame.fileName);put("bytes",frame.bytes);put("sha256",frame.sha256);put("capture",JSONObject(frame.metadata))
        }) } })
    }.toString(2)
    override suspend fun load(): CalibrationSet = withContext(Dispatchers.IO) {
        if(!File(directory,"report.json").exists() && !File(directory,"report.json.bak").exists()) {
            check(directory.listFiles()?.none { pattern.matches(it.name) && it.length()>0 }!=false) { "Unlinked shots need recovery export" }
            return@withContext CalibrationSet(UUID.randomUUID().toString())
        }
        val text=report.openRead().use { require(it.available()<=65536);it.readBytes().toString(Charsets.UTF_8) }
        require(text.length<=65536);val data=JSONObject(text);require(data.getInt("version")==1)
        val id=UUID.fromString(data.getString("sessionId")).toString();val frames=data.getJSONArray("frames");require(frames.length()<=3)
        val result=(0 until frames.length()).map { index -> val frame=frames.getJSONObject(index)
            CalibrationFrame(frame.getInt("slot"),frame.getString("file"),frame.getLong("bytes"),frame.getString("sha256"),frame.getJSONObject("capture").toString())
        }
        require(result.map { it.slot }.distinct().size==result.size)
        result.forEach { require(it.slot in 0..2 && it.bytes in 1..SphereCalibration.MAX_JPEG_BYTES.toLong()+65536)
            val input=file(it);require(input.isFile && input.length()==it.bytes && hash(input)==it.sha256) }
        CalibrationSet(id,result)
    }
    override suspend fun save(set: CalibrationSet,slot: Int,packet: CalibrationJpeg): CalibrationSet = withContext(NonCancellable+Dispatchers.IO) {
        require(slot in 0..2 && packet.bytes.size in 4..SphereCalibration.MAX_JPEG_BYTES && packet.rotation in listOf(0,90,180,270))
        require(packet.bytes[0]==0xff.toByte() && packet.bytes[1]==0xd8.toByte())
        require(packet.metadata.length<=32768)
        if(!directory.exists()) check(directory.mkdirs())
        check(directory.usableSpace>=256L*1024*1024)
        check((directory.listFiles()?.sumOf { if(it.isFile) it.length() else 0 } ?: 0)+packet.bytes.size+131072<=SphereCalibration.MAX_DIRECTORY_BYTES) { "Session storage limit reached; export/discard before retrying" }
        val input=File(directory,"calib-${UUID.randomUUID()}.jpg");var complete=false
        try {
            FileOutputStream(input).use { it.write(packet.bytes);it.fd.sync() }
            ExifInterface(input.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION,when(packet.rotation) { 90->"6";180->"3";270->"8";else->"1" });saveAttributes()
            }
            RandomAccessFile(input,"rw").use { it.fd.sync() }
            check(input.length()<=SphereCalibration.MAX_JPEG_BYTES.toLong()+65536)
            val frame=CalibrationFrame(slot,input.name,input.length(),hash(input),packet.metadata)
            val next=set.copy(frames=(set.frames.filterNot { it.slot==slot }+frame).sortedBy { it.slot })
            val encoded=json(next).toByteArray(Charsets.UTF_8);check(encoded.size<=65536)
            val stream=report.startWrite()
            try { stream.write(encoded);report.finishWrite(stream) } catch(error: Throwable) { report.failWrite(stream);throw error }
            check(report.openRead().use { it.readBytes().contentEquals(encoded) }) { "Session report could not be verified" }
            complete=true
            // A successful explicit retake replaces only this session's former slot.
            set.frames.filter { it.slot==slot }.forEach { file(it).delete() }
            next
        } finally { if(!complete) input.delete() }
    }
    override suspend fun clear(): CalibrationSet = withContext(NonCancellable+Dispatchers.IO) {
        directory.listFiles()?.forEach { candidate ->
            if(candidate.isFile && candidate.canonicalFile.parentFile==directory.canonicalFile &&
                (pattern.matches(candidate.name) || candidate.name in listOf("report.json","report.json.bak","report.json.new"))) check(candidate.delete())
        }
        CalibrationSet(UUID.randomUUID().toString())
    }
    override suspend fun export(set: CalibrationSet,output: OutputStream) = withContext(Dispatchers.IO) {
        val context=currentCoroutineContext()
        val linked=set.frames.map { it.fileName }.toSet()
        val unlinked=directory.listFiles()?.filter { it.isFile && pattern.matches(it.name) && it.name !in linked && it.length() in 1..SphereCalibration.MAX_JPEG_BYTES.toLong()+65536 }
            ?.sortedBy { it.name } ?: emptyList()
        check(set.frames.isNotEmpty() || unlinked.isNotEmpty()) { "No stored shots to export" }
        check(set.frames.sumOf { it.bytes }+unlinked.sumOf { it.length() }<=SphereCalibration.MAX_DIRECTORY_BYTES)
        val archiveReport=JSONObject(json(set)).put("unlinkedUnverifiedFiles",JSONArray(unlinked.map { it.name })).toString(2)
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            zip.setLevel(0)
            zip.putNextEntry(ZipEntry("calibration.json"));zip.write(archiveReport.toByteArray(Charsets.UTF_8));zip.closeEntry()
            for(frame in set.frames.sortedBy { it.slot }) {
                context.ensureActive();val input=file(frame);check(input.length()==frame.bytes && hash(input)==frame.sha256)
                zip.putNextEntry(ZipEntry("${frame.slot}-${com.classicmoments.albums.SphereCalibration.labels[frame.slot].substringBefore(' ')}.jpg"))
                input.inputStream().use { source -> val buffer=ByteArray(65536);while(true) { context.ensureActive();val count=source.read(buffer);if(count<0) break;zip.write(buffer,0,count) } }
                zip.closeEntry()
            }
            for(input in unlinked) {
                context.ensureActive();check(input.canonicalFile.parentFile==directory.canonicalFile)
                zip.putNextEntry(ZipEntry("recovered-unverified/${input.name}"))
                input.inputStream().use { source -> val buffer=ByteArray(65536);while(true) { context.ensureActive();val count=source.read(buffer);if(count<0) break;zip.write(buffer,0,count) } }
                zip.closeEntry()
            }
        }
    }
}
