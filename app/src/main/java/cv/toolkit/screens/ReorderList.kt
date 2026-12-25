package cv.toolkit.screens

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** Reordering by drag handle in a LazyColumn. Items are found by key, so headers can share the list. */
@Stable
internal class ReorderState(private val list: LazyListState, private val move: (from: Any, to: Any) -> Boolean) {
    var dragged by mutableStateOf<Any?>(null)
        private set
    private var travelled by mutableFloatStateOf(0f)
    private var startOffset = 0

    // After a move the list needs one layout pass before positions are valid again.
    private var staleOffset: Int? = null

    private fun info(key: Any?): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    fun offsetOf(key: Any): Float {
        if (key != dragged) return 0f
        val item = info(key) ?: return 0f
        return startOffset + travelled - item.offset
    }

    fun start(key: Any) {
        val item = info(key) ?: return
        startOffset = item.offset
        travelled = 0f
        staleOffset = null
        dragged = key
    }

    fun drag(distance: Float) {
        val key = dragged ?: return
        travelled += distance
        val item = info(key) ?: return
        if (staleOffset == item.offset) return
        staleOffset = null

        val top = startOffset + travelled
        val middle = top + item.size / 2f
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != key && middle >= it.offset && middle < it.offset + it.size
        }
        if (target != null && move(key, target.key)) staleOffset = item.offset

        // Dragging past an edge scrolls the list along.
        val view = list.layoutInfo
        if (distance < 0 && top < view.viewportStartOffset || distance > 0 && top + item.size > view.viewportEndOffset) {
            list.dispatchRawDelta(distance)
        }
    }

    fun end() {
        dragged = null
        travelled = 0f
    }
}

/** [move] swaps places in the caller's list and returns false for keys that aren't part of it. */
@Composable
internal fun rememberReorderState(list: LazyListState, move: (from: Any, to: Any) -> Boolean): ReorderState {
    val latest by rememberUpdatedState(move)
    return remember(list) { ReorderState(list) { from, to -> latest(from, to) } }
}

/** Lifts the row that is being dragged above the others and moves it with the finger. */
internal fun Modifier.reorderable(state: ReorderState, key: Any): Modifier = this
    .zIndex(if (state.dragged == key) 1f else 0f)
    .graphicsLayer { translationY = state.offsetOf(key) }

@Composable
internal fun ReorderHandle(state: ReorderState, key: Any, onMoveUp: () -> Unit, onMoveDown: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .semantics(mergeDescendants = true) {
                customActions = listOf(
                    CustomAccessibilityAction("Move up") { onMoveUp(); true },
                    CustomAccessibilityAction("Move down") { onMoveDown(); true },
                )
            }
            .pointerInput(state, key) {
                detectDragGestures(
                    onDragStart = { state.start(key) },
                    onDragEnd = { state.end() },
                    onDragCancel = { state.end() },
                    onDrag = { change, amount ->
                        change.consume()
                        state.drag(amount.y)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.DragHandle, "Drag to reorder", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Copy of the list with the item at [from] placed at [to]. */
internal fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
