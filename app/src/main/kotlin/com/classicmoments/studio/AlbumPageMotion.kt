package com.classicmoments.studio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.AlbumTransition
import kotlin.math.roundToInt

/** Entrance only: the caller disposes the old media page before creating this one. */
@Composable
internal fun AlbumPageMotion(transition: AlbumTransition, direction: Int, modifier: Modifier,
    content: @Composable (Modifier) -> Unit) {
    val progress = remember(transition, direction) { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(if (transition == AlbumTransition.SLIDE) 300 else 220)) }
    Box(modifier.clipToBounds()) {
        content(Modifier.fillMaxSize().offset {
            IntOffset(if (transition == AlbumTransition.SLIDE)
                (32.dp.toPx() * (1f - progress.value) * (if (direction < 0) -1f else 1f)).roundToInt() else 0, 0)
        }.alpha(progress.value))
    }
}
