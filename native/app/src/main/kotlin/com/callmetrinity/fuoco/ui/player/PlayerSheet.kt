package com.callmetrinity.fuoco.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Le lecteur plein écran, qui monte et descend sous le doigt depuis le mini-lecteur. */
@Stable
class PlayerSheet(private val scope: CoroutineScope) {
    /** 0 : fermé, 1 : ouvert. */
    private val fraction = Animatable(0f)
    val progress: Float get() = fraction.value

    var isOpen by mutableStateOf(false)
        private set
    var isQueueOpen by mutableStateOf(false)
    var height by mutableIntStateOf(1)

    val isVisible by derivedStateOf { fraction.value > 0f }

    fun open() = settle(true, 0f)

    fun close() {
        isQueueOpen = false
        settle(false, 0f)
    }

    internal fun drag(delta: Float) {
        scope.launch { fraction.snapTo((fraction.value - delta / height).coerceIn(0f, 1f)) }
    }

    /** Le geste décide, sinon la moitié de la course la plus proche. */
    internal fun release(velocity: Float) = settle(
        when {
            velocity < -FLING -> true
            velocity > FLING -> false
            isOpen -> fraction.value > 0.8f
            else -> fraction.value > 0.2f
        },
        -velocity / height,
    )

    private fun settle(open: Boolean, velocity: Float) {
        isOpen = open
        scope.launch {
            fraction.animateTo(if (open) 1f else 0f, spring(Spring.DampingRatioNoBouncy, 380f, 0.001f), velocity)
        }
    }

    private companion object {
        const val FLING = 900f
    }
}

@Composable
fun rememberPlayerSheet(): PlayerSheet {
    val scope = rememberCoroutineScope()
    return remember { PlayerSheet(scope) }
}

@Composable
fun Modifier.dragsPlayer(sheet: PlayerSheet): Modifier = draggable(
    orientation = Orientation.Vertical,
    state = rememberDraggableState(sheet::drag),
    onDragStopped = { sheet.release(it) },
)
