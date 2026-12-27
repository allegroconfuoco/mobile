package com.callmetrinity.fuoco.ui.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

/** Ce que l'écran montre de la carte. */
@Stable
class MapCamera(zoom: Float = 1f, center: Offset = Offset(0.5f, 0.5f)) {
    /** 1 : toute la carte tient à l'écran. */
    var zoom by mutableFloatStateOf(zoom)
        private set

    /** Point de la carte (de 0 à 1 dans chaque sens) au milieu de l'écran. */
    var center by mutableStateOf(center)
        private set

    val isZoomed by derivedStateOf { this.zoom > 1.05f }

    /** Zone de l'écran qui contient la carte entière à l'échelle 1. */
    internal var frame = Size(1f, 1f)
    internal var view = Size(1f, 1f)

    /** Hauteur cachée en bas par un panneau : la carte recule pour rester entière au-dessus. */
    private var covered by mutableFloatStateOf(0f)
    private val shrink: Float get() = 1 - (covered / view.height).coerceIn(0f, 0.6f)

    fun toScreen(x: Float, y: Float) = Offset(
        view.width / 2 + (x - center.x) * frame.width * zoom * shrink,
        (view.height / 2 + (y - center.y) * frame.height * zoom) * shrink,
    )

    fun toMap(position: Offset) = Offset(
        center.x + (position.x - view.width / 2) / (frame.width * zoom * shrink),
        center.y + (position.y / shrink - view.height / 2) / (frame.height * zoom),
    )

    suspend fun cover(height: Float) {
        Animatable(covered).animateTo(height, tween(320)) { covered = value }
    }

    fun move(pan: Offset) =
        place(zoom, center - Offset(pan.x / (frame.width * zoom * shrink), pan.y / (frame.height * zoom * shrink)))

    /** Agrandit autour de [focus] : ce qui est sous les doigts y reste. */
    fun zoomBy(factor: Float, focus: Offset) {
        val next = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        val x = (focus.x - view.width / 2) / (frame.width * shrink)
        val y = (focus.y / shrink - view.height / 2) / frame.height
        place(next, center + Offset(x / zoom - x / next, y / zoom - y / next))
    }

    private fun place(zoom: Float, center: Offset) {
        this.zoom = zoom
        // On ne sort pas de la carte.
        val reach = 0.5f - 0.5f / zoom
        this.center = Offset(center.x.coerceIn(0.5f - reach, 0.5f + reach), center.y.coerceIn(0.5f - reach, 0.5f + reach))
    }

    suspend fun fling(velocity: Velocity) {
        val speed = maxOf(abs(velocity.x), abs(velocity.y))
        if (speed < 50f) return
        val direction = Offset(velocity.x / speed, velocity.y / speed)
        var last = 0f
        AnimationState(0f, speed).animateDecay(exponentialDecay(1.6f)) {
            move(direction * (value - last))
            last = value
        }
    }

    suspend fun showAll() {
        val zoom = zoom
        val center = center
        Animatable(0f).animateTo(1f, tween(350)) {
            place(zoom + (1 - zoom) * value, center + (Offset(0.5f, 0.5f) - center) * value)
        }
    }

    companion object {
        const val MAX_ZOOM = 9f
        val Saver = listSaver<MapCamera, Float>(
            save = { listOf(it.zoom, it.center.x, it.center.y) },
            restore = { (zoom, x, y) -> MapCamera(zoom, Offset(x, y)) },
        )
    }
}
