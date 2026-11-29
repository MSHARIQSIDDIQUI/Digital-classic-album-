package com.classicmoments.studio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.classicmoments.albums.EventStory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class StoryAudioFadeProcessor(private val durationMs: Long) : BaseAudioProcessor() {
    private var frames = 0L
    init { require(durationMs > 0) }
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        require(inputBuffer.remaining() % inputAudioFormat.bytesPerFrame == 0)
        val output = replaceOutputBuffer(inputBuffer.remaining()).order(ByteOrder.nativeOrder())
        inputBuffer.order(ByteOrder.nativeOrder())
        while (inputBuffer.hasRemaining()) {
            val gain = EventStory.musicGain(frames * 1000 / inputAudioFormat.sampleRate, durationMs)
            repeat(inputAudioFormat.channelCount) {
                if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT)
                    output.putShort((inputBuffer.short * gain).roundToInt().coerceIn(-32768, 32767).toShort())
                else output.putFloat((inputBuffer.float * gain).coerceIn(-1f, 1f))
            }
            frames++
        }
        output.flip()
    }
    override fun onFlush() { frames = 0L }
    override fun onReset() { frames = 0L }
}
