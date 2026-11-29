package com.classicmoments.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.util.UUID

internal class MediaFixtures(context: Context) {
    val directory = File(context.cacheDir, "import-fixtures/${UUID.randomUUID()}").apply { mkdirs() }
    fun photo(name: String = "test-photo.jpg"): File = File(directory, name).also { file ->
        val bitmap = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(176, 126, 65))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
    }
    private data class VideoEncoder(val codec: MediaCodec, val width: Int, val height: Int)
    private fun videoEncoder(): VideoEncoder {
        val failures = mutableListOf<String>()
        val candidates = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter {
            it.isEncoder && it.supportedTypes.any { type -> type.equals("video/avc", ignoreCase = true) }
        }.sortedBy { if (it.name.startsWith("c2.android.") || it.name.startsWith("OMX.google.")) 0 else 1 }
        for (info in candidates) for ((width, height) in listOf(320 to 240, 640 to 480, 128 to 128)) {
            var codec: MediaCodec? = null
            try {
                val caps = info.getCapabilitiesForType("video/avc")
                if (MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible !in caps.colorFormats ||
                    !caps.videoCapabilities.areSizeAndRateSupported(width, height, 30.0)) continue
                val format = MediaFormat.createVideoFormat("video/avc", width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                    setInteger(MediaFormat.KEY_BIT_RATE, 256_000.coerceIn(caps.videoCapabilities.bitrateRange.lower, caps.videoCapabilities.bitrateRange.upper))
                    setInteger(MediaFormat.KEY_FRAME_RATE, 30); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                if (!caps.isFormatSupported(format)) continue
                codec = MediaCodec.createByCodecName(info.name)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
                android.util.Log.i("Phase5Fixture", "Fixture encoder=${info.name} ${width}x${height} @30fps")
                return VideoEncoder(codec, width, height)
            } catch (failure: Exception) {
                failures += "${info.name} ${width}x${height}: ${failure.javaClass.simpleName} ${failure.message.orEmpty().take(100)}"
                codec?.let { runCatching { it.release() } }
            }
        }
        error("No supported AVC/YUV420 fixture encoder. " + failures.joinToString("; ").take(1200))
    }
    fun video(): File {
        val file = File(directory, "test-video.mp4")
        val selected = videoEncoder(); val codec = selected.codec
        var muxer: MediaMuxer? = null; var muxerStarted = false; var complete = false
        try {
            val activeMuxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val info = MediaCodec.BufferInfo()
            var inputFrame = 0; var inputEnded = false; var outputEnded = false; var track = -1
            val deadline = System.nanoTime() + 30_000_000_000L
            while (!outputEnded && System.nanoTime() < deadline) {
                if (!inputEnded) {
                    val input = codec.dequeueInputBuffer(10_000)
                    if (input >= 0) {
                        if (inputFrame < 60) {
                            // Flexible YUV is not necessarily tightly packed. Respect each mapped plane's strides.
                            val image = checkNotNull(codec.getInputImage(input)) { "Fixture encoder has no writable YUV input image" }
                            image.planes.forEachIndexed { planeIndex, plane ->
                                val width = selected.width / if (planeIndex == 0) 1 else 2
                                val height = selected.height / if (planeIndex == 0) 1 else 2
                                val bytes = plane.buffer; val base = bytes.position()
                                val value = if (planeIndex == 0) 110.toByte() else 128.toByte()
                                for (row in 0 until height) for (column in 0 until width)
                                    bytes.put(base + row * plane.rowStride + column * plane.pixelStride, value)
                            }
                            codec.queueInputBuffer(input, 0, selected.width * selected.height * 3 / 2, inputFrame * 1_000_000L / 30, 0)
                            inputFrame++
                        } else {
                            codec.queueInputBuffer(input, 0, 0, 2_000_000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputEnded = true
                        }
                    }
                }
                val output = codec.dequeueOutputBuffer(info, 10_000)
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = activeMuxer.addTrack(codec.outputFormat); activeMuxer.start(); muxerStarted = true
                } else if (output >= 0) {
                    if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        check(muxerStarted)
                        val buffer = codec.getOutputBuffer(output)!!
                        buffer.position(info.offset); buffer.limit(info.offset + info.size)
                        activeMuxer.writeSampleData(track, buffer, info)
                    }
                    outputEnded = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(output, false)
                }
            }
            check(outputEnded) { "Test video encoder timed out" }
            if (muxerStarted) { activeMuxer.stop(); muxerStarted = false }
            check(file.length() > 0); complete = true; return file
        } finally {
            runCatching { codec.stop() }; runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            if (!complete) file.delete()
        }
    }
    fun close() { directory.deleteRecursively() }
    fun audio(durationMs: Int = 2000): File = File(directory, "test-audio.wav").also { file ->
        val rate = 8000
        val samples = rate * durationMs / 1000
        val buffer = java.nio.ByteBuffer.allocate(44 + samples * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
        buffer.putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(rate).putInt(rate * 2)
        buffer.putShort(2.toShort()).putShort(16.toShort()).put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { sample -> buffer.putShort((kotlin.math.sin(sample * 2 * Math.PI * 440 / rate) * 2000).toInt().toShort()) }
        file.writeBytes(buffer.array())
    }
}
