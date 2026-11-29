package com.classicmoments.studio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.classicmoments.albums.VideoAudioEdit
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class VideoAudioFadeProcessor(private val edit: VideoAudioEdit, private val durationMs: Long) : BaseAudioProcessor() {
    private var frames = 0L
    init { require(durationMs > 0) }
    override fun onConfigure(format: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT)
            throw AudioProcessor.UnhandledAudioFormatException(format)
        return format
    }
    override fun queueInput(input: ByteBuffer) {
        require(input.remaining() % inputAudioFormat.bytesPerFrame == 0)
        val output = replaceOutputBuffer(input.remaining()).order(ByteOrder.nativeOrder()); input.order(ByteOrder.nativeOrder())
        while (input.hasRemaining()) {
            val gain = edit.fadeGain(frames * 1000 / inputAudioFormat.sampleRate, durationMs)
            repeat(inputAudioFormat.channelCount) {
                if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) output.putShort((input.short * gain).roundToInt().coerceIn(-32768, 32767).toShort())
                else output.putFloat((input.float * gain).coerceIn(-1f, 1f))
            }; frames++
        }; output.flip()
    }
    override fun onFlush() { frames = 0 }
    override fun onReset() { frames = 0 }
}
