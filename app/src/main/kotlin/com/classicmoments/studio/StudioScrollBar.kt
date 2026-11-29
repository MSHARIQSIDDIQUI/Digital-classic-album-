package com.classicmoments.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.floor

/** Variable-height lazy items use an estimated thumb; rail endpoints reach the list ends. */
@Composable
internal fun StudioScrollBar(state: LazyListState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    var height by remember { mutableIntStateOf(1) }
    val info = state.layoutInfo
    val count = info.totalItemsCount
    val scrollable = state.canScrollBackward || state.canScrollForward
    val firstSize = info.visibleItemsInfo.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
    val fraction = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> 1f
        else -> ((state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset.toFloat() / firstSize) /
            (count - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    fun jump(value: Float) {
        if (count == 0) return
        val position = value.coerceIn(0f, 1f) * (count - 1)
        val index = floor(position).toInt()
        val size = info.visibleItemsInfo.find { it.index == index }?.size ?: firstSize
        pending?.cancel()
        pending = scope.launch { state.scrollToItem(index, ((position - index) * size).toInt()) }
    }
    val thumbColor = MaterialTheme.colorScheme.primary
    val jumpLatest by rememberUpdatedState<(Float) -> Unit> { jump(it) }
    val railColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    if (scrollable) Canvas(modifier.testTag("studio-scrollbar").onSizeChanged { height = it.height.coerceAtLeast(1) }
        .semantics {
            contentDescription = "Page scroll bar"
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
            setProgress { jump(it); true }
        }
        .pointerInput(count, height) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                jumpLatest(down.position.y / height)
                var pressed = true
                while (pressed) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    pressed = change.pressed
                    if (pressed) { change.consume(); jumpLatest(change.position.y / height) }
                }
            }
        }) {
        val width = 6.dp.toPx()
        val x = (size.width - width) / 2
        val thumb = (size.height * info.visibleItemsInfo.size.toFloat() / count.coerceAtLeast(1))
            .coerceIn(36.dp.toPx().coerceAtMost(size.height), size.height)
        drawRoundRect(railColor, Offset(x, 0f), Size(width, size.height), CornerRadius(width))
        drawRoundRect(thumbColor, Offset(x, (size.height - thumb) * fraction), Size(width, thumb), CornerRadius(width))
    }
}
