package com.callmetrinity.fuoco.ui.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.callmetrinity.fuoco.soundmap.SoundMap
import com.callmetrinity.fuoco.soundmap.route
import kotlin.math.exp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Un trait sur la carte, en coordonnées de la carte. */
internal class Line {
    val points = ArrayList<Offset>()

    /** Point à cette fraction du trait, compté en points : ils sont assez réguliers pour cela. */
    fun at(share: Float): Offset {
        val position = share.coerceIn(0f, 1f) * points.lastIndex
        val i = position.toInt().coerceAtMost((points.lastIndex - 1).coerceAtLeast(0))
        return if (points.size < 2) points.first() else points[i] + (points[i + 1] - points[i]) * (position - i)
    }
}

/** Le tracé : dessiné du doigt, puis parcouru par le feu, de braise en braise. */
@Stable
class Trace(val map: SoundMap) {
    enum class Phase { Off, Armed, Drawing, Burning, Done }

    var phase by mutableStateOf(Phase.Off)
        private set

    /** Rang dans la carte des morceaux choisis, dans l'ordre du tracé. */
    var route by mutableStateOf(emptyList<Int>())
        private set

    /** Ce que le doigt a dessiné. [version] change à chaque point ajouté. */
    internal val drawn = Line()
    internal var version by mutableIntStateOf(0)
        private set

    /** Courbe qui passe par toutes les braises choisies. */
    internal var path = Line()
        private set

    /** Avancée du feu sur [path], de 0 à 1. */
    private val front = Animatable(0f)
    internal val progress: Float get() = front.value

    /** Ce qu'il reste du trait du doigt : il se consume pendant que le feu avance. */
    private val ash = Animatable(1f)
    internal val remains: Float get() = ash.value

    /** Éclat laissé par le passage du feu : il retombe une fois au bout. */
    private val flare = Animatable(1f)

    /** Morceaux déjà embrasés. */
    val lit by derivedStateOf {
        when {
            route.isEmpty() || phase == Phase.Off -> 0
            else -> (front.value * (route.size - 1) + 1e-3f).toInt() + 1
        }
    }

    val isActive: Boolean get() = phase != Phase.Off
    internal val isBurning: Boolean get() = phase == Phase.Drawing || phase == Phase.Burning

    fun arm() {
        erase()
        phase = Phase.Armed
    }

    fun clear() {
        erase()
        phase = Phase.Off
    }

    private fun erase() {
        drawn.points.clear()
        route = emptyList()
        path = Line()
        version++
    }

    internal fun start(point: Offset) {
        erase()
        drawn.points += point
        phase = Phase.Drawing
    }

    internal fun extend(point: Offset) {
        drawn.points += point
        version++
    }

    /** Faux si le trait ne rencontre pas assez de morceaux : on peut recommencer. */
    internal fun finish(aspect: Float): Boolean {
        val chosen = route(map, drawn.points.map { it.x }, drawn.points.map { it.y }, aspect)
        if (chosen.size < 3) {
            arm()
            return false
        }
        path = curve(chosen.map { Offset(map.points[it].x, map.points[it].y) })
        route = chosen
        phase = Phase.Burning
        return true
    }

    internal suspend fun burn() = coroutineScope {
        front.snapTo(0f)
        ash.snapTo(1f)
        flare.snapTo(1f)
        launch { ash.animateTo(0f, tween(700)) }
        front.animateTo(1f, tween(600 + 90 * route.size, easing = CubicBezierEasing(0.35f, 0f, 0.6f, 1f)))
        if (phase == Phase.Burning) phase = Phase.Done
        flare.animateTo(0f, tween(600))
    }

    /** Vivacité d'une braise du tracé : 0 avant le feu, un éclat à son passage, puis 1. */
    internal fun glow(order: Int): Float {
        val since = progress * (route.size - 1) - order
        return if (since < 0 && order > 0) 0f else 1f + 1.8f * exp(-since.coerceAtLeast(0f) * 0.9f) * flare.value
    }

    companion object {
        const val STEPS = 10

        /** Courbe douce (Catmull-Rom) par tous les points : [STEPS] pas entre deux braises. */
        internal fun curve(stops: List<Offset>) = Line().apply {
            for (i in 0 until stops.lastIndex) {
                val a = stops[maxOf(0, i - 1)]
                val b = stops[i]
                val c = stops[i + 1]
                val d = stops[minOf(stops.lastIndex, i + 2)]
                for (step in 0 until STEPS) {
                    val t = step / STEPS.toFloat()
                    points += (b * 2f + (c - a) * t + (a * 2f - b * 5f + c * 4f - d) * (t * t) + (b * 3f - a - c * 3f + d) * (t * t * t)) * 0.5f
                }
            }
            points += stops.last()
        }
    }
}
