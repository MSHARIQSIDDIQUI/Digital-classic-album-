package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.*
import java.util.concurrent.CancellationException
import java.util.zip.*

class AlbumArchiveTest {
    @get:Rule val temp = TemporaryFolder()
    private fun source(withMusic: Boolean = true): Pair<Album, List<ArchivePayload>> {
        val photo = temp.newFile().apply { writeBytes(ByteArray(120_000) { (it % 251).toByte() }) }
        val video = temp.newFile().apply { writeBytes(ByteArray(70_000) { (it % 127).toByte() }) }
        val media = listOf(AlbumMedia("photo", "Portrait.jpg", "image/jpeg", "photo.jpg", photo.length(), 10),
            AlbumMedia("video", "Clip.mp4", "video/mp4", "video.mp4", video.length(), 20))
        val track = if (withMusic) AlbumMusic("original.audio", "Our song", 37) else null
        val album = Album("source", "Family \u2764", EventType.CUSTOM, 1, "A special day", media, "video",
            AlbumTheme.MIDNIGHT, track, AlbumMessages("Welcome", "See you again"), AlbumTransition.SLIDE, PhotoDuration.EIGHT)
        val music = temp.newFile().apply { writeBytes(byteArrayOf(4, 5, 6, 7)) }
        return album to AlbumArchive.payloads(album, { if (it.id == "photo") photo else video }, { music })
    }
    private fun backup(album: Album, payloads: List<ArchivePayload>) = temp.newFile().also { file ->
        AlbumArchive.write(album, payloads, file.outputStream())
    }
    private fun rewrite(file: File, transform: (String, ByteArray) -> ByteArray = { _, b -> b }, extra: String? = null): File = temp.newFile().also { target ->
        ZipFile(file).use { input -> ZipOutputStream(target.outputStream()).use { output ->
            output.setLevel(0)
            input.entries().asSequence().forEach { entry ->
                output.putNextEntry(ZipEntry(entry.name)); output.write(transform(entry.name, input.getInputStream(entry).use { it.readBytes() })); output.closeEntry()
            }
            extra?.let { output.putNextEntry(ZipEntry(it)); output.write(1); output.closeEntry() }
        } }
    }
    private fun rejects(file: File) {
        val stage = temp.newFolder()
        assertThrows(Exception::class.java) { AlbumArchive.restore(file, stage) }
        assertTrue("No partial restored files", stage.listFiles()!!.isEmpty())
    }
    @Test fun roundTripPreservesBytesAndSettingsButAllocatesNewIdentity() {
        val (album, files) = source(); val archive = backup(album, files)
        val restored = AlbumArchive.restore(archive, temp.newFolder()); val copy = restored.album
        assertNotEquals(album.id, copy.id); assertEquals(album.title + " (restored)", copy.title)
        assertEquals(album.eventType, copy.eventType); assertEquals(album.customEventName, copy.customEventName)
        assertEquals(album.theme, copy.theme); assertEquals(album.messages, copy.messages)
        assertEquals(album.transition, copy.transition); assertEquals(album.photoDuration, copy.photoDuration)
        assertEquals(copy.media[1].id, copy.coverMediaId); assertEquals(37, copy.music!!.volumePercent)
        assertEquals(album.music!!.displayName, copy.music!!.displayName)
        assertNotEquals(album.music!!.fileName, copy.music!!.fileName)
        copy.media.zip(album.media).forEach { (new, old) ->
            assertNotEquals(new.id, old.id); assertNotEquals(new.fileName, old.fileName)
            assertEquals(old.copy(id = new.id, fileName = new.fileName), new)
        }
        files.zip(restored.files).forEach { (original, new) -> assertArrayEquals(original.file.readBytes(), new.readBytes()) }
        assertTrue(files.all { it.file.exists() }); assertTrue(archive.exists())
        val again = AlbumArchive.restore(archive, temp.newFolder()).album
        assertNotEquals(copy.id, again.id); assertNotEquals(copy.media[0].fileName, again.media[0].fileName)
    }
    @Test fun emptyAlbumCanBeBackedUpAndRestored() {
        val album = Album("empty", "Empty", EventType.FAMILY, 0)
        val copy = AlbumArchive.restore(backup(album, emptyList()), temp.newFolder()).album
        assertTrue(copy.media.isEmpty()); assertNull(copy.music); assertNull(copy.coverMediaId)
    }
    @Test fun alteredBytesFailChecksumAndLeaveNoPartialFiles() {
        val (album, files) = source()
        rejects(rewrite(backup(album, files), { name, bytes -> if (name == "media/1.mp4") bytes.apply { this[0] = (this[0] + 1).toByte() } else bytes }))
    }
    @Test fun missingPayloadIsRejected() {
        val (album, files) = source()
        val file = backup(album, files)
        val target = temp.newFile()
        ZipFile(file).use { zip -> ZipOutputStream(target.outputStream()).use { out ->
            zip.entries().asSequence().filter { it.name != "media/1.mp4" }.forEach { e ->
                out.putNextEntry(ZipEntry(e.name)); zip.getInputStream(e).use { it.copyTo(out) }; out.closeEntry()
            }
        } }
        rejects(target)
    }
    @Test fun traversalAndUnexpectedEntriesAreRejectedWithoutWritingOutsideStage() {
        val (album, files) = source(); val archive = backup(album, files)
        rejects(rewrite(archive, extra = "../outside.jpg")); rejects(rewrite(archive, extra = "extra.jpg"))
        assertFalse(File(temp.root, "outside.jpg").exists())
    }
    @Test fun futureVersionAndImpossibleSizeAndItemCountAreRejected() {
        val (album, files) = source(); val archive = backup(album, files)
        for ((old, new) in listOf("version=1" to "version=2", "media.count=2" to "media.count=10001",
            "payload.0.size=120000" to "payload.0.size=999999999")) {
            rejects(rewrite(archive, { name, bytes -> if (name == "manifest.properties") bytes.toString(Charsets.UTF_8).replace(old, new).toByteArray() else bytes }))
        }
    }
    @Test fun duplicateNamesAndForgedCentralCountAreRejected() {
        val (album, files) = source(); val archive = backup(album, files)
        val bytes = archive.readBytes(); val before = "media/1.mp4".toByteArray(); val after = "media/0.jpg".toByteArray()
        for (i in 0..bytes.size - before.size) if (before.indices.all { bytes[i + it] == before[it] }) after.copyInto(bytes, i)
        rejects(temp.newFile().apply { writeBytes(bytes) })
        val count = archive.readBytes(); val end = count.size - 22
        count[end + 8] = 1; count[end + 10] = 1
        rejects(temp.newFile().apply { writeBytes(count) })
    }
    @Test fun truncatedArchiveAndOversizedManifestAreRejected() {
        val (album, files) = source(); val file = backup(album, files)
        rejects(temp.newFile().apply { writeBytes(file.readBytes().dropLast(10).toByteArray()) })
        rejects(rewrite(file, { name, bytes -> if (name == "manifest.properties") ByteArray(8 * 1024 * 1024 + 1) else bytes }))
    }
    @Test fun cancellationDuringExtractionRemovesAlreadyWrittenFiles() {
        val (album, files) = source(); val file = backup(album, files); val stage = temp.newFolder(); var cancel = false
        assertThrows(CancellationException::class.java) {
            AlbumArchive.restore(file, stage, { if (cancel) throw CancellationException() }, { if (it.completed > 0) cancel = true })
        }
        assertTrue(stage.listFiles()!!.isEmpty()); assertTrue(files.all { it.file.exists() })
    }
    @Test fun missingOrChangedSourceFailsInsteadOfWritingSuccessfulBackup() {
        val (album, files) = source(); files[0].file.appendBytes(byteArrayOf(1))
        assertThrows(IllegalArgumentException::class.java) { backup(album, files) }
        files[0].file.delete(); assertThrows(IllegalArgumentException::class.java) { backup(album, files) }
    }
    @Test fun sourceMutationBetweenHashAndWriteFails() {
        val (album, files) = source(); var mutated = false
        assertThrows(IllegalArgumentException::class.java) {
            AlbumArchive.write(album, files, ByteArrayOutputStream(), progress = {
                if (!mutated && it.phase == "Checking files" && it.completed == it.total) {
                    mutated = true; val bytes = files[0].file.readBytes(); bytes[0] = 42; files[0].file.writeBytes(bytes)
                }
            })
        }
        assertTrue(mutated)
    }
    private fun zip64(file: File, entries: Long? = null, sentinel: Boolean = true): File {
        val bytes = file.readBytes(); val end = bytes.size - 22
        val tail = java.nio.ByteBuffer.wrap(bytes.copyOfRange(end, bytes.size)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val count = (tail.getShort(10).toInt() and 65535).toLong()
        val size = tail.getInt(12).toLong() and 0xffffffffL; val offset = tail.getInt(16).toLong() and 0xffffffffL
        val record = java.nio.ByteBuffer.allocate(76).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        record.putInt(0x06064b50).putLong(44).putShort(45).putShort(45).putInt(0).putInt(0)
            .putLong(entries ?: count).putLong(entries ?: count).putLong(size).putLong(offset)
        record.putInt(0x07064b50).putInt(0).putLong(end.toLong()).putInt(1)
        if (sentinel) { tail.putShort(8, (-1).toShort()); tail.putShort(10, (-1).toShort()); tail.putInt(12, -1); tail.putInt(16, -1) }
        return temp.newFile().apply { outputStream().use { out -> out.write(bytes, 0, end); out.write(record.array()); out.write(tail.array()) } }
    }
    @Test fun smallZip64DirectoryFixtureRestoresAndForgedExtendedCountsAreRejected() {
        val (album, files) = source(); val archive = backup(album, files)
        assertEquals(2, AlbumArchive.restore(zip64(archive), temp.newFolder()).album.media.size)
        assertEquals(2, AlbumArchive.restore(zip64(archive, sentinel = false), temp.newFolder()).album.media.size)
        rejects(zip64(archive, entries = 1_000_000)); rejects(zip64(archive, entries = 1_000_000, sentinel = false))
    }
    @Test fun encryptedCentralEntryIsRejectedBeforeExtraction() {
        val (album, files) = source(); val archive = backup(album, files); val bytes = archive.readBytes()
        val b = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val offset = b.getInt(bytes.size - 22 + 16); b.putShort(offset + 8, (b.getShort(offset + 8).toInt() or 1).toShort())
        rejects(temp.newFile().apply { writeBytes(bytes) })
    }

}
