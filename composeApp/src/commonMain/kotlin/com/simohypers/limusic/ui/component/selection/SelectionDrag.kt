package com.simohypers.limusic.ui.component.selection

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.simohypers.limusic.domain.data.model.browse.album.Track
import com.simohypers.limusic.viewModel.groupDropPosition
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Both playlist layouts have one header. Keep the gesture on the list so recycling
 * the held row during edge scrolling cannot end the drag. */
@Composable
internal fun Modifier.selectionDrag(
    state: LazyListState,
    rows: List<Pair<String, Track>>,
    selection: TrackSelection,
    enabled: Boolean,
    bottom: Dp,
    drop: (List<Int>, Int) -> Unit,
): Modifier {
    if (!enabled || !selection.active || selection.count == 0 || selection.selectingAll) return this
    val submit by rememberUpdatedState(drop)
    val color = MaterialTheme.colorScheme.primary
    var line by remember { mutableStateOf<Float?>(null) }
    return drawWithContent {
        drawContent()
        line?.let { y -> drawLine(color, Offset(0f, y), Offset(size.width, y), 3.dp.toPx()) }
    }.pointerInput(state, rows, bottom, selection.count) {
        val edge = 64.dp.toPx()
        val inset = bottom.toPx() + 56.dp.toPx()
        coroutineScope {
            val scope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = state.layoutInfo.visibleItemsInfo.firstOrNull {
                    down.position.y >= it.offset && down.position.y < it.offset + it.size
                } ?: return@awaitEachGesture
                val row = rows.getOrNull(start.index - 1) ?: return@awaitEachGesture
                if (!selection.has(row.first)) return@awaitEachGesture
                val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                val picked = rows.indices.filter { selection.has(rows[it].first) }.toSet()
                if (picked.size != selection.count) return@awaitEachGesture
                var y = held.position.y
                var moved = false
                var boundary = start.index - 1
                val top = edge
                val end = (size.height - inset).coerceAtLeast(top + edge)
                fun aim() {
                    val point = y.coerceIn(top, end)
                    val target = state.layoutInfo.visibleItemsInfo
                        .filter { it.index in 1..rows.size }
                        .minByOrNull { abs(it.offset + it.size / 2f - point) } ?: return
                    val below = point >= target.offset + target.size / 2f
                    boundary = target.index - if (below) 0 else 1
                    line = target.offset.toFloat() + if (below) target.size.toFloat() else 0f
                }
                val scroll = scope.launch {
                    var previous = withFrameNanos { it }
                    while (true) {
                        val now = withFrameNanos { it }
                        val dt = (now - previous).coerceAtMost(50000000L) / 1e9f
                        previous = now
                        if (!moved) continue
                        val speed = when {
                            y < top + edge -> y - top - edge
                            y > end - edge -> y - end + edge
                            else -> 0f
                        }.coerceIn(-edge, edge)
                        if (speed != 0f) {
                            state.scrollBy(speed * 12f * dt)
                            aim()
                        }
                    }
                }
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != held.id || change.isConsumed) break
                        y = change.position.y
                        change.consume()
                        if (abs(y - held.position.y) > viewConfiguration.touchSlop) moved = true
                        if (moved) aim()
                        if (!change.pressed) {
                            if (moved && change.position.x in 0f..size.width.toFloat() && y in 0f..size.height.toFloat()) {
                                val position = groupDropPosition(rows.size, picked, boundary)
                                if (position != null) submit(picked.sorted(), position)
                            }
                            break
                        }
                    }
                } finally {
                    scroll.cancel()
                    line = null
                }
            }
        }
    }
}
