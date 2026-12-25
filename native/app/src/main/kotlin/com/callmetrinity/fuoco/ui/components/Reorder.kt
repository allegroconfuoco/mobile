package com.callmetrinity.fuoco.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Type de contenu des lignes déplaçables, pour ne pas les échanger avec un en-tête. */
const val REORDERABLE = "reorderable"

/**
 * Déplacement d'une ligne par sa poignée dans une `LazyColumn`.
 *
 * La liste est réordonnée au fil du geste par [onMove] ; [onDrop] enregistre le résultat.
 */
@Stable
class ReorderState(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val edge: Float,
    private val onMove: (from: Any, to: Any) -> Unit,
    private val onDrop: () -> Unit,
) {
    var draggedKey by mutableStateOf<Any?>(null)
        private set

    /** Haut de la ligne saisie, en coordonnées de la liste : il suit le doigt. */
    private var top by mutableFloatStateOf(0f)
    private var autoScroll: Job? = null

    fun translationOf(key: Any): Float =
        if (key == draggedKey) itemOf(key)?.let { top - it.offset } ?: 0f else 0f

    fun start(key: Any) {
        val item = itemOf(key) ?: return
        top = item.offset.toFloat()
        draggedKey = key
        autoScroll = scope.launch { scrollNearEdges(item.size) }
    }

    fun drag(delta: Float) {
        top += delta
        swapIfNeeded()
    }

    fun stop() {
        if (draggedKey == null) return
        autoScroll?.cancel()
        draggedKey = null
        onDrop()
    }

    private fun itemOf(key: Any): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.find { it.key == key }

    private fun swapIfNeeded() {
        val key = draggedKey ?: return
        val dragged = itemOf(key) ?: return
        val center = top + dragged.size / 2f
        val target = list.layoutInfo.visibleItemsInfo.find {
            it.contentType == REORDERABLE && it.key != key && center >= it.offset && center < it.offset + it.size
        } ?: return
        // Sans cela, la liste suivrait sa première ligne visible quand elle change de place.
        if (minOf(dragged.index, target.index) <= list.firstVisibleItemIndex) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        onMove(key, target.key)
    }

    private suspend fun scrollNearEdges(height: Int) {
        while (scope.isActive && draggedKey != null) {
            withFrameNanos { }
            val info = list.layoutInfo
            val above = info.viewportStartOffset + edge - top
            val below = top + height - (info.viewportEndOffset - edge)
            val step = when {
                above > 0 -> -above
                below > 0 -> below
                else -> continue
            }
            if (list.scrollBy((step * 0.15f).coerceIn(-28f, 28f)) != 0f) swapIfNeeded()
        }
    }
}

@Composable
fun rememberReorderState(list: LazyListState, onMove: (from: Any, to: Any) -> Unit, onDrop: () -> Unit): ReorderState {
    val scope = rememberCoroutineScope()
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    return remember(list) { ReorderState(list, scope, edge, { from, to -> move(from, to) }, { drop() }) }
}

/** À poser sur la ligne entière. */
@Composable
fun LazyItemScope.reorderable(state: ReorderState, key: Any): Modifier =
    if (state.draggedKey == key) {
        Modifier.zIndex(1f).graphicsLayer {
            translationY = state.translationOf(key)
            shadowElevation = 12.dp.toPx()
        }
    } else {
        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
    }

/** À poser sur la poignée. */
@Composable
fun Modifier.dragHandle(state: ReorderState, key: Any): Modifier {
    val haptics = LocalHapticFeedback.current
    return pointerInput(state, key) {
        detectDragGestures(
            onDragStart = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                state.start(key)
            },
            onDragEnd = state::stop,
            onDragCancel = state::stop,
        ) { change, delta ->
            change.consume()
            state.drag(delta.y)
        }
    }
}

fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
