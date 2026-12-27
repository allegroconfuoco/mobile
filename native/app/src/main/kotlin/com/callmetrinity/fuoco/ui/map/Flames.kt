package com.callmetrinity.fuoco.ui.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.sin
import kotlin.random.Random

/** Les flammes et les étincelles qui montent d'un tracé. */
internal class Flames {
    // Tableaux réutilisés : rien n'est alloué pendant l'animation.
    private val origin = Array(CAPACITY) { Offset.Zero }
    private val rise = FloatArray(CAPACITY)
    private val drift = FloatArray(CAPACITY)
    private val speed = FloatArray(CAPACITY)
    private val sway = FloatArray(CAPACITY)
    private val age = FloatArray(CAPACITY)
    private val life = FloatArray(CAPACITY)
    private val girth = FloatArray(CAPACITY)
    private val spark = BooleanArray(CAPACITY)
    private val random = Random(5)
    private var next = 0
    private var along = 0f
    private var ahead = 0f

    /** Des flammes tout le long du trait, et une gerbe à sa pointe tant qu'il avance. */
    fun advance(seconds: Float, trace: Trace) {
        for (i in 0 until CAPACITY) {
            if (age[i] >= life[i]) continue
            age[i] += seconds
            rise[i] += speed[i] * seconds
            drift[i] += sway[i] * seconds
        }
        val (line, head, spread) = when (trace.phase) {
            Trace.Phase.Drawing -> Triple(trace.drawn, 1f, 80f)
            Trace.Phase.Burning -> Triple(trace.path, trace.progress, 90f)
            Trace.Phase.Done -> Triple(trace.path, 1f, 55f)
            else -> return
        }
        if (line.points.isEmpty()) return
        along += spread * seconds
        while (along >= 1) {
            along--
            emit(line.at(random.nextFloat() * head), 0.7f, false)
        }
        if (!trace.isBurning) return
        ahead += 130 * seconds
        while (ahead >= 1) {
            ahead--
            emit(line.at(head), 1.25f, random.nextFloat() < 0.35f)
        }
    }

    private fun emit(from: Offset, strength: Float, isSpark: Boolean) {
        val i = next
        next = (next + 1) % CAPACITY
        origin[i] = from
        rise[i] = 0f
        drift[i] = (random.nextFloat() - 0.5f) * 7
        age[i] = 0f
        spark[i] = isSpark
        if (isSpark) {
            speed[i] = 70 + 110 * random.nextFloat()
            sway[i] = (random.nextFloat() - 0.5f) * 130
            life[i] = 0.5f + 0.5f * random.nextFloat()
            girth[i] = 1.1f + random.nextFloat()
        } else {
            speed[i] = (22 + 34 * random.nextFloat()) * strength
            sway[i] = (random.nextFloat() - 0.5f) * 14
            life[i] = 0.35f + 0.45f * random.nextFloat()
            girth[i] = (6 + 6 * random.nextFloat()) * strength
        }
    }

    fun clear() = life.fill(0f)

    fun draw(scope: DrawScope, camera: MapCamera) = with(scope) {
        for (i in 0 until CAPACITY) {
            if (age[i] >= life[i]) continue
            val t = age[i] / life[i]
            val place = camera.toScreen(origin[i].x, origin[i].y) + Offset(drift[i].dp.toPx(), -rise[i].dp.toPx())
            if (spark[i]) {
                drawCircle(Color(0xFFFFD08A), girth[i].dp.toPx() * (1 - 0.6f * t), place, alpha = 1 - t * t)
            } else {
                // Du jaune au rouge en montant, et de plus en plus fine.
                val shade = ((1 - t) * 4.4f).toInt().coerceIn(0, 4)
                val radius = girth[i].dp.toPx() * (1.15f - 0.75f * t)
                withTransform({
                    translate(place.x, place.y)
                    scale(radius / GLOW, radius * 1.8f / GLOW, Offset.Zero)
                }) { drawCircle(Glows[shade], GLOW, Offset.Zero, alpha = (1 - t) * 0.9f, blendMode = BlendMode.Plus) }
            }
        }
    }

    private companion object {
        const val CAPACITY = 260
    }
}

private val shared = Path()

/** Le trait incandescent, jusqu'à la fraction [until] : un halo rouge, un corps orange, un cœur clair. */
internal fun DrawScope.drawFireLine(line: Line, camera: MapCamera, until: Float, alpha: Float, seconds: Float) {
    if (line.points.size < 2 || until <= 0f || alpha <= 0f) return
    shared.rewind()
    val last = until.coerceAtMost(1f) * line.points.lastIndex
    line.points.first().let { camera.toScreen(it.x, it.y) }.let { shared.moveTo(it.x, it.y) }
    for (i in 1..last.toInt()) line.points[i].let { camera.toScreen(it.x, it.y) }.let { shared.lineTo(it.x, it.y) }
    line.at(until).let { camera.toScreen(it.x, it.y) }.let { shared.lineTo(it.x, it.y) }

    val flicker = 0.9f + 0.06f * sin(seconds * 17) + 0.04f * sin(seconds * 29 + 1)
    fun stroke(color: Color, width: Float) =
        drawPath(shared, color, style = Stroke(width.dp.toPx() * flicker, cap = StrokeCap.Round, join = StrokeJoin.Round))
    stroke(Heat[0].copy(alpha = 0.22f * alpha), 20f)
    stroke(Heat[1].copy(alpha = 0.35f * alpha), 11f)
    stroke(Heat[2].copy(alpha = 0.75f * alpha), 5.5f)
    stroke(Color(0xFFFFD9A0).copy(alpha = 0.95f * alpha), 2f)
}
