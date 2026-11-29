package com.classicmoments.studio

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.transformer.*
import com.classicmoments.albums.VideoAudioEdit
import java.io.File

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object VideoAudioEngine {
    fun composition(video: File, audio: File, edit: VideoAudioEdit, videoDurationMs: Long, audioDurationMs: Long): Composition {
        require(videoDurationMs > 0 && audioDurationMs > 0)
        val volume = ChannelMixingAudioProcessor().apply {
            for (channels in 1..8) putChannelMixingMatrix(ChannelMixingMatrix.create(channels, channels).scaleBy(edit.volumePercent / 100f))
        }
        val videoItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(video))).setRemoveAudio(true).build()
        val audioItem = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(audio))
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                .setEndPositionMs(minOf(videoDurationMs, audioDurationMs)).build()).build())
            .setRemoveVideo(true).setEffects(Effects(listOf(volume), emptyList())).build()
        return Composition.Builder(EditedMediaItemSequence.Builder(videoItem).build(),
            EditedMediaItemSequence.Builder(audioItem).setIsLooping(edit.loopShortAudio).build())
            .experimentalSetForceAudioTrack(true).build()
    }
}
