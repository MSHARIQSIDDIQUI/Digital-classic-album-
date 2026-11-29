package com.classicmoments.studio

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.*
import com.classicmoments.albums.VideoStudioEdit
import java.io.File

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object VideoStudioEngine {
    fun composition(video: File, audio: File?, edit: VideoStudioEdit, durationMs: Long, audioDurationMs: Long?): Composition {
        require(edit.hasChanges); edit.validateDuration(durationMs, audioDurationMs)
        val visuals = VideoCaptionOverlay.effects(edit.captions)
        if (edit.audio == null) {
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(video)))
                .setEffects(Effects(emptyList(), visuals)).build()
            return Composition.Builder(EditedMediaItemSequence.Builder(item).build()).build()
        }
        val settings = edit.audio!!
        val base = VideoAudioEngine.composition(video, requireNotNull(audio), settings, durationMs, requireNotNull(audioDurationMs))
        val audibleEnd = if (settings.loopShortAudio) durationMs else minOf(durationMs, audioDurationMs)
        return Composition.Builder(base.sequences).experimentalSetForceAudioTrack(true).setEffects(Effects(listOf(VideoAudioFadeProcessor(settings, audibleEnd)), visuals)).build()
    }
}
