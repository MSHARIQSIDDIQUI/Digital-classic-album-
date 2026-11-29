package com.classicmoments.studio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.classicmoments.albums.AlbumMedia
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** One full viewport per memory. Identity-based synchronization also supports timed playback. */
@Composable
internal fun SwipeMediaPager(items: List<AlbumMedia>, selectedId: String, modifier: Modifier,
    enabled: Boolean = true, fadeProgrammatic: Boolean = false,
    onSelected: (AlbumMedia) -> Unit, onDrag: () -> Unit = {},
    content: @Composable (AlbumMedia, Boolean, Modifier) -> Unit) {
    if (items.isEmpty()) return
    val desired = items.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = desired, pageCount = { items.size })
    val selectedCallback by rememberUpdatedState(onSelected)
    val dragCallback by rememberUpdatedState(onDrag)
    val currentItems by rememberUpdatedState(items)
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(dragged) { if (dragged) dragCallback() }
    LaunchedEffect(selectedId, items.map { it.id }) {
        if (pager.currentPage != desired) {
            try {
                if (fadeProgrammatic) {
                    alpha.animateTo(0f, tween(150)); pager.scrollToPage(desired); alpha.animateTo(1f, tween(150))
                } else pager.animateScrollToPage(desired)
            } finally { withContext(NonCancellable) { alpha.snapTo(1f) } }
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { index ->
            currentItems.getOrNull(index)?.let(selectedCallback)
        }
    }
    HorizontalPager(state = pager, modifier = modifier.graphicsLayer { this.alpha = alpha.value },
        key = { items[it].id }, userScrollEnabled = enabled && items.size > 1) { index ->
        content(items[index], index == pager.currentPage && !pager.isScrollInProgress, Modifier.fillMaxSize())
    }
}
