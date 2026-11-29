package com.classicmoments.albums

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID
import java.util.zip.*

data class ArchivePayload(val entry: String, val file: File)
data class RestoredArchive(val album: Album, val files: List<File>)

/** Versioned ZIP format. Extraction never uses an archive entry name as a destination path. */
object AlbumArchive {
    const val MAX_ITEMS = 10_000
    const val MAX_FILE = 500L * 1024 * 1024
    const val MAX_MUSIC = 50L * 1024 * 1024
    const val MAX_TOTAL = 32L * 1024 * 1024 * 1024
    const val MAX_ARCHIVE = MAX_TOTAL + 64L * 1024 * 1024
    private const val MAX_MANIFEST = 8 * 1024 * 1024
    private const val MANIFEST = "manifest.properties"
    fun mediaEntry(index: Int, media: AlbumMedia) = "media/$index.${media.fileName.substringAfterLast('.')}"
    fun payloads(album: Album, mediaFile: (AlbumMedia) -> File, musicFile: (AlbumMusic) -> File): List<ArchivePayload> =
        album.media.mapIndexed { index, item -> ArchivePayload(mediaEntry(index, item), mediaFile(item)) } +
            listOfNotNull(album.music?.let { ArchivePayload("music/track.audio", musicFile(it)) })

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    private fun transfer(input: InputStream, output: OutputStream?, limit: Long, check: () -> Unit, update: (Int) -> Unit): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256"); val buffer = ByteArray(64 * 1024); var count = 0L
        while (true) {
            check(); val read = input.read(buffer); if (read < 0) break
            count = Math.addExact(count, read.toLong()); require(count <= limit) { "A backup file exceeds its allowed size." }
            digest.update(buffer, 0, read); output?.write(buffer, 0, read); update(read)
        }
        return count to hex(digest.digest())
    }
    fun write(album: Album, payloads: List<ArchivePayload>, output: OutputStream, check: () -> Unit = {}, progress: (BackupProgress) -> Unit = {}) {
        require(album.media.size <= MAX_ITEMS) { "This backup format supports up to 10,000 media items." }
        val expected = album.media.mapIndexed { i, item -> mediaEntry(i, item) } + listOfNotNull(album.music?.let { "music/track.audio" })
        require(payloads.map { it.entry } == expected)
        val properties = metadata(album); var total = 0L; val measuredSizes = mutableListOf<Long>()
        payloads.forEachIndexed { index, item ->
            require(item.file.isFile) { "An album file is missing. Reimport it before backing up." }
            val size = item.file.length(); val music = index == album.media.size
            require(size in 1..(if (music) MAX_MUSIC else MAX_FILE)) { "An album file exceeds backup limits." }
            if (!music) require(size == album.media[index].sizeBytes) { "An album file changed. Reload before backing up." }
            measuredSizes += size
            total = Math.addExact(total, size); require(total <= MAX_TOTAL) { "An album backup must be 32 GB or smaller." }
        }
        var done = 0L
        payloads.forEachIndexed { index, item ->
            val (size, digest) = item.file.inputStream().buffered().use { transfer(it, null, MAX_FILE, check) { amount -> done += amount; progress(BackupProgress("Checking files", done, total)) } }
            require(size == measuredSizes[index]) { "An album file changed while being checked." }
            properties.setProperty("payload.$index.size", size.toString()); properties.setProperty("payload.$index.sha256", digest)
        }
        val metadata = StringWriter().also { properties.store(it, "Classic Moments Studio album backup") }.toString().toByteArray(Charsets.UTF_8)
        require(metadata.size <= MAX_MANIFEST) { "Album metadata is too large for this backup format." }
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            check(); zip.putNextEntry(ZipEntry(MANIFEST).apply { time = 0 }); zip.write(metadata); zip.closeEntry(); zip.setLevel(0)
            done = 0L
            payloads.forEachIndexed { index, item ->
                check(); zip.putNextEntry(ZipEntry(item.entry).apply { time = 0 })
                val (size, digest) = item.file.inputStream().buffered().use { transfer(it, zip, MAX_FILE, check) { amount -> done += amount; progress(BackupProgress("Writing backup", done, total)) } }
                require(size.toString() == properties.getProperty("payload.$index.size") && digest == properties.getProperty("payload.$index.sha256")) { "An album file changed while the backup was being written." }
                zip.closeEntry()
            }
        }
        check()
    }
    private fun metadata(album: Album) = Properties().apply {
        setProperty("format", "ClassicMomentsAlbum"); setProperty("version", "1")
        setProperty("album.id", album.id); setProperty("album.title", album.title); setProperty("album.event", album.eventType.name)
        setProperty("album.created", album.createdAt.toString()); album.customEventName?.let { setProperty("album.custom", it) }
        album.coverMediaId?.let { setProperty("album.cover", it) }; setProperty("album.theme", album.theme.storageId)
        setProperty("album.transition", album.transition.storageId); setProperty("album.duration", album.photoDuration.seconds.toString())
        album.messages.opening?.let { setProperty("album.opening", it) }; album.messages.closing?.let { setProperty("album.closing", it) }
        setProperty("media.count", album.media.size.toString())
        album.media.forEachIndexed { i, item ->
            setProperty("media.$i.id", item.id); setProperty("media.$i.name", item.displayName); setProperty("media.$i.mime", item.mimeType)
            setProperty("media.$i.file", item.fileName); setProperty("media.$i.size", item.sizeBytes.toString()); setProperty("media.$i.added", item.addedAt.toString())
        }
        setProperty("music.present", (album.music != null).toString())
        album.music?.let { setProperty("music.file", it.fileName); setProperty("music.name", it.displayName); setProperty("music.volume", it.volumePercent.toString()) }
    }
    private fun parse(p: Properties): Album {
        fun required(key: String, max: Int = 240): String = requireNotNull(p.getProperty(key)) { "Backup metadata is incomplete." }.also { require(it.length <= max) }
        fun number(key: String) = required(key).toLongOrNull()?.also { require(it >= 0) } ?: error("Invalid backup number.")
        require(required("format") == "ClassicMomentsAlbum" && required("version") == "1") { "Unsupported backup format/version." }
        val count = required("media.count").toIntOrNull() ?: error("Invalid item count.")
        require(count in 0..MAX_ITEMS)
        val media = List(count) { i -> AlbumMedia(required("media.$i.id", 128), required("media.$i.name", 200), required("media.$i.mime", 100),
            required("media.$i.file"), number("media.$i.size").also { require(it in 1..MAX_FILE) }, number("media.$i.added")) }
        val music = when (required("music.present")) {
            "false" -> null
            "true" -> AlbumMusic(required("music.file"), required("music.name", 200), required("music.volume").toInt())
            else -> error("Invalid soundtrack metadata.")
        }
        val theme = AlbumTheme.entries.firstOrNull { it.storageId == required("album.theme") } ?: error("Unsupported theme.")
        val transition = AlbumTransition.entries.firstOrNull { it.storageId == required("album.transition") } ?: error("Unsupported transition.")
        val duration = PhotoDuration.entries.firstOrNull { it.seconds.toString() == required("album.duration") } ?: error("Unsupported photo duration.")
        return Album(required("album.id", 128), required("album.title", 80), EventType.valueOf(required("album.event")), number("album.created"),
            p.getProperty("album.custom"), media, p.getProperty("album.cover"), theme, music,
            AlbumMessages(p.getProperty("album.opening"), p.getProperty("album.closing")), transition, duration)
    }
    /** Validate EOCD/ZIP64 bounds before ZipFile allocates its central-directory index. */
    private fun checkDirectory(file: File) {
        require(file.length() in 22..MAX_ARCHIVE) { "Invalid or oversized backup." }
        RandomAccessFile(file, "r").use { input ->
            val start = (input.length() - 65_557).coerceAtLeast(0); val bytes = ByteArray((input.length() - start).toInt())
            input.seek(start); input.readFully(bytes); val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var found = -1
            for (i in bytes.size - 22 downTo 0) if (b.getInt(i) == 0x06054b50 && i + 22 + (b.getShort(i + 20).toInt() and 65535) == bytes.size) { found = i; break }
            require(found >= 0) { "Backup is incomplete or not a ZIP archive." }
            val end = start + found
            require(b.getShort(found + 4).toInt() == 0 && b.getShort(found + 6).toInt() == 0) { "Split ZIP backups are unsupported." }
            var count = (b.getShort(found + 10).toInt() and 65535).toLong()
            var size = b.getInt(found + 12).toLong() and 0xffffffffL; var offset = b.getInt(found + 16).toLong() and 0xffffffffL
            require((b.getShort(found + 8).toInt() and 65535).toLong() == count) { "Split ZIP entry counts are unsupported." }
            val locator = ByteArray(20)
            if (end >= 20) { input.seek(end - 20); input.readFully(locator) }
            val l = ByteBuffer.wrap(locator).order(ByteOrder.LITTLE_ENDIAN)
            val hasZip64 = l.getInt(0) == 0x07064b50
            val needsZip64 = count == 65535L || size == 0xffffffffL || offset == 0xffffffffL
            require(!needsZip64 || hasZip64) { "ZIP64 directory is missing." }
            if (hasZip64) {
                require(l.getInt(4) == 0 && l.getInt(16) == 1)
                val record = l.getLong(8); require(record >= 0 && record <= end - 76)
                input.seek(record); val data = ByteArray(56); input.readFully(data); val z = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
                val recordSize = z.getLong(4)
                require(z.getInt(0) == 0x06064b50 && recordSize >= 44 && recordSize <= end - 20 - record - 12 && z.getInt(16) == 0 && z.getInt(20) == 0)
                val extendedCount = z.getLong(32); val extendedSize = z.getLong(40); val extendedOffset = z.getLong(48)
                require(z.getLong(24) == extendedCount)
                require((count == 65535L || count == extendedCount) && (size == 0xffffffffL || size == extendedSize) &&
                    (offset == 0xffffffffL || offset == extendedOffset)) { "ZIP64 directory values disagree." }
                count = extendedCount; size = extendedSize; offset = extendedOffset
            }
            require(count in 1L..(MAX_ITEMS + 2).toLong() && size in 1..16L * 1024 * 1024 && offset >= 0 && offset <= end && size <= end - offset) { "Backup directory exceeds supported bounds." }
            var position = offset; val header = ByteArray(46)
            repeat(count.toInt()) {
                require(position + 46 <= offset + size); input.seek(position); input.readFully(header)
                val c = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                require(c.int == 0x02014b50 && (c.getShort(8).toInt() and 1) == 0 && c.getShort(10).toInt() in listOf(0, 8)) { "Unsupported backup entry encoding." }
                val name = c.getShort(28).toInt() and 65535
                require(name in 1..512 && c.getShort(34).toInt() == 0)
                position += 46L + name + (c.getShort(30).toInt() and 65535) + (c.getShort(32).toInt() and 65535)
                require(position <= offset + size)
            }
            require(position == offset + size) { "Invalid backup entry count/directory." }

        }
    }
    fun restore(file: File, stage: File, check: () -> Unit = {}, progress: (BackupProgress) -> Unit = {}): RestoredArchive {
        checkDirectory(file); require(stage.isDirectory && stage.listFiles()?.isEmpty() == true)
        val created = mutableListOf<File>()
        try {
            return ZipFile(file).use { zip ->
                val entries = mutableMapOf<String, ZipEntry>(); val iterator = zip.entries()
                while (iterator.hasMoreElements()) {
                    check(); val entry = iterator.nextElement()
                    require(!entry.isDirectory && entries.size < MAX_ITEMS + 2 && entries.put(entry.name, entry) == null) { "Duplicate or invalid backup entry." }
                }
                val manifest = requireNotNull(entries[MANIFEST]) { "Album manifest is missing." }
                require(manifest.size in 1..MAX_MANIFEST.toLong())
                val raw = ByteArrayOutputStream()
                zip.getInputStream(manifest).use { transfer(it, raw, MAX_MANIFEST.toLong(), check) {} }
                val p = Properties().apply { load(StringReader(raw.toString("UTF-8"))) }; val original = parse(p)
                val names = original.media.mapIndexed { i, item -> mediaEntry(i, item) } + listOfNotNull(original.music?.let { "music/track.audio" })
                require(entries.keys == (names + MANIFEST).toSet()) { "Backup has missing or unexpected files." }
                var total = 0L
                names.forEachIndexed { i, name ->
                    val size = requireNotNull(p.getProperty("payload.$i.size")).toLong(); val entry = entries.getValue(name)
                    require(size in 1..(if (i == original.media.size) MAX_MUSIC else MAX_FILE) && entry.size == size)
                    if (i < original.media.size) require(size == original.media[i].sizeBytes)
                    require(entry.compressedSize >= 0 && size <= maxOf(1024L * 1024, entry.compressedSize * 100)) { "Unsupported backup compression ratio." }
                    require(p.getProperty("payload.$i.sha256")?.matches(Regex("[a-f0-9]{64}")) == true)
                    total = Math.addExact(total, size); require(total <= MAX_TOTAL)
                }
                require(stage.usableSpace > total + 32L * 1024 * 1024) { "Not enough free storage to restore this album." }
                val ids = original.media.associate { it.id to UUID.randomUUID().toString() }
                val media = original.media.map { item -> item.copy(id = ids.getValue(item.id), fileName = "${UUID.randomUUID()}.${item.fileName.substringAfterLast('.')}") }
                val music = original.music?.copy(fileName = "${UUID.randomUUID()}.audio")
                var done = 0L
                names.forEachIndexed { i, name ->
                    check(); val target = File(stage, if (i < media.size) media[i].fileName else music!!.fileName)
                    require(target.canonicalFile.parentFile == stage.canonicalFile && target.createNewFile())
                    created += target
                    val actual = zip.getInputStream(entries.getValue(name)).use { input -> target.outputStream().use { output ->
                        transfer(input, output, p.getProperty("payload.$i.size").toLong(), check) { amount -> done += amount; progress(BackupProgress("Restoring files", done, total)) }
                            .also { output.fd.sync() }
                    } }
                    require(actual.first.toString() == p.getProperty("payload.$i.size") && actual.second == p.getProperty("payload.$i.sha256")) { "Backup data is damaged or incomplete." }
                }
                check()
                RestoredArchive(original.copy(id = UUID.randomUUID().toString(), title = original.title.take(69) + " (restored)",
                    createdAt = System.currentTimeMillis(), media = media, coverMediaId = original.coverMediaId?.let(ids::getValue), music = music), created.toList())
            }
        } catch (failure: Throwable) { created.forEach { it.delete() }; throw failure }
    }
}
