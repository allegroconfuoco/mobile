package com.callmetrinity.fuoco.ui.map

import android.animation.ValueAnimator
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.callmetrinity.fuoco.player.SoundMeter
import com.callmetrinity.fuoco.soundmap.MapPoint
import com.callmetrinity.fuoco.soundmap.SoundMap
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Marge autour de la carte, pour ses quatre directions. */
private val Edge = 44.dp
private val TapReach = 32.dp

/** Voisins reliés au morceau en cours. */
private const val LINKED = 3

/** À partir de cet agrandissement, les titres remplacent les noms d'artistes. */
private const val TITLES_ZOOM = 2.4f

/** Du calme à l'intense, comme une braise qu'on attise. */
internal val Heat = listOf(
    Color(0xFF8E1F12), Color(0xFFC4321A), Color(0xFFF7521D), Color(0xFFFF7A2B), Color(0xFFFFA23C),
)

/** Ciel de braises : chaque morceau est une braise, d'autant plus claire qu'il est intense. */
@Composable
fun EmberSky(
    map: SoundMap,
    camera: MapCamera,
    trace: Trace,
    currentId: String?,
    isPlaying: Boolean,
    isVisible: Boolean,
    readLevels: (FloatArray) -> Unit,
    onTap: (MapPoint) -> Unit,
    /** Le tracé ne rencontre pas assez de morceaux. */
    onTraceMissed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val clock = remember { SkyClock() }
    val fire = remember(trace) { Flames() }
    val burning by rememberUpdatedState(trace)
    val flames by rememberUpdatedState(fire)
    val playing by rememberUpdatedState(isPlaying)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isAnimated = remember { ValueAnimator.areAnimatorsEnabled() }
    if (isVisible && isAnimated) {
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) withInfiniteAnimationFrameNanos { now ->
                    clock.advance(now, readLevels, playing, burning.isBurning)?.let { flames.advance(it, burning) }
                }
            }
        }
    }
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val labels = remember(map, measurer) { SkyLabels(map, measurer) }
    val current = remember(map, currentId) { map.points.indexOfFirst { it.track.id == currentId } }
    val shown by rememberUpdatedState(map)
    val tap by rememberUpdatedState(onTap)
    val missed by rememberUpdatedState(onTraceMissed)

    Box(
        modifier
            .clipToBounds()
            .semantics { contentDescription = "Carte de ${countLabel(map.points.size, "titre")}" }
            .pointerInput(camera, trace) {
                var fling: Job? = null
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Poser le doigt arrête l'élan, sans lancer le morceau qui passait dessous.
                    val wasMoving = fling?.isActive == true
                    fling?.cancel()
                    val tracker = VelocityTracker()
                    tracker.addPointerInputChange(down)
                    var travel = Offset.Zero
                    var isMoving = false
                    var fingers = 1
                    var isDrawing = trace.phase == Trace.Phase.Armed
                    if (isDrawing) {
                        fire.clear()
                        trace.start(camera.toMap(down.position))
                    }
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) break
                        if (isDrawing && pressed == 1) {
                            val change = event.changes.first { it.pressed }
                            if (change.positionChanged()) {
                                change.historical.forEach { trace.extend(camera.toMap(it.position)) }
                                trace.extend(camera.toMap(change.position))
                                change.consume()
                            }
                            continue
                        }
                        if (isDrawing) {
                            // Un second doigt : on voulait agrandir, pas dessiner.
                            isDrawing = false
                            trace.arm()
                        }
                        if (pressed != fingers) {
                            // Un doigt de plus ou de moins fausserait la vitesse.
                            fingers = pressed
                            isMoving = true
                            tracker.resetTracking()
                        }
                        val pan = event.calculatePan()
                        travel += pan
                        if (!isMoving && travel.getDistance() > viewConfiguration.touchSlop) isMoving = true
                        if (isMoving) {
                            camera.move(pan)
                            if (pressed > 1) camera.zoomBy(event.calculateZoom(), event.calculateCentroid())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        if (pressed == 1) event.changes.first { it.pressed }.let(tracker::addPointerInputChange)
                    }
                    when {
                        isDrawing -> if (trace.finish(camera.frame.height / camera.frame.width)) scope.launch { trace.burn() } else missed()
                        isMoving -> if (fingers == 1) fling = scope.launch { camera.fling(tracker.calculateVelocity()) }
                        !wasMoving && trace.phase != Trace.Phase.Armed -> nearest(shown, camera, down.position, TapReach.toPx())?.let(tap)
                    }
                }
            }
            .drawBehind {
                clock.frame
                val edge = Edge.toPx()
                camera.view = size
                camera.frame = Size(size.width - 2 * edge, size.height - 2 * edge)
                labels.prepare(this, camera)
                trace.version
                if (!trace.isActive) drawLinks(map, camera, current)
                drawEmbers(map, camera, clock, current, trace)
                if (trace.isActive) {
                    if (trace.phase == Trace.Phase.Drawing) drawFireLine(trace.drawn, camera, 1f, 1f, clock.seconds)
                    if (trace.route.isNotEmpty()) {
                        drawFireLine(trace.drawn, camera, 1f, trace.remains, clock.seconds)
                        drawFireLine(trace.path, camera, trace.progress, 1f, clock.seconds)
                    }
                    fire.draw(this, camera)
                }
                labels.draw(this, camera, current, trace)
                labels.drawDirections(this, camera)
            },
    )
}

private fun nearest(map: SoundMap, camera: MapCamera, position: Offset, reach: Float): MapPoint? =
    map.points.minByOrNull { (camera.toScreen(it.x, it.y) - position).getDistanceSquared() }
        ?.takeIf { (camera.toScreen(it.x, it.y) - position).getDistance() <= reach }

/** Temps du scintillement, et souffle du morceau en cours. */
private class SkyClock {
    var seconds = 0f
        private set
    var bass = 0f
        private set

    /** Seul état observé : le lire pendant le dessin suffit à redessiner chaque image. */
    var frame by mutableLongStateOf(0)
        private set

    private val heard = FloatArray(SoundMeter.BANDS)

    /** Secondes écoulées, ou `null` si cette image peut être sautée. */
    fun advance(now: Long, readLevels: (FloatArray) -> Unit, isPlaying: Boolean, isFast: Boolean): Float? {
        // Des braises qui respirent se contentent de 30 images par seconde, pas des flammes sous le doigt.
        if (frame != 0L && now - frame < if (isFast) 15_000_000L else 31_000_000L) return null
        val step = if (frame == 0L) 0f else ((now - frame) / 1e9f).coerceAtMost(0.1f)
        if (isPlaying) readLevels(heard) else heard.fill(0f)
        val level = maxOf(heard[0], heard[1])
        bass += (level - bass) * (1 - exp(-step / if (level > bass) 0.04f else 0.25f))
        seconds += step
        frame = now
        return step
    }
}

private fun DrawScope.drawLinks(map: SoundMap, camera: MapCamera, current: Int) {
    val point = map.points.getOrNull(current) ?: return
    val from = camera.toScreen(point.x, point.y)
    for (i in point.neighbors.take(LINKED)) {
        val to = map.points[i].let { camera.toScreen(it.x, it.y) }
        drawLine(
            Brush.linearGradient(listOf(ForgeColors.accentLabel.copy(alpha = 0.8f), ForgeColors.accentLabel.copy(alpha = 0.2f)), from, to),
            from, to, 1.2.dp.toPx(),
        )
    }
}

internal const val GLOW = 100f

/** Un halo par nuance, partagé par toutes les braises : elles ne font que le déplacer et l'agrandir. */
internal val Glows = Heat.map { color ->
    Brush.radialGradient(
        0f to color.copy(alpha = 0.75f), 0.25f to color.copy(alpha = 0.28f), 1f to Color.Transparent,
        center = Offset.Zero, radius = GLOW,
    )
}

private fun DrawScope.drawEmbers(map: SoundMap, camera: MapCamera, clock: SkyClock, current: Int, trace: Trace) {
    val order = trace.route.withIndex().associate { (at, i) -> i to at }
    // Grossir avec le zoom, mais moins vite que lui : on doit voir l'espace s'ouvrir.
    val growth = exp(0.45f * ln(camera.zoom))
    val linked = map.points.getOrNull(current)?.neighbors?.take(LINKED).orEmpty().takeIf { !trace.isActive }.orEmpty()
    map.points.forEachIndexed { i, point ->
        val place = camera.toScreen(point.x, point.y)
        val margin = 80.dp.toPx()
        if (place.x < -margin || place.y < -margin || place.x > size.width + margin || place.y > size.height + margin) return@forEachIndexed
        // Chaque braise respire à son rythme.
        val seed = point.track.id.hashCode() and 0xFFFF
        val breath = 0.88f + 0.12f * sin(clock.seconds * (0.7f + seed % 7 * 0.17f) + seed)
        val shade = (point.intensity * Heat.lastIndex + 0.5f).toInt()
        // Pendant un tracé, les autres braises s'effacent.
        val glow = order[i]?.let(trace::glow) ?: 0f
        val alpha = if (order.isEmpty() || glow > 0f) 1f else 0.35f + 0.65f * trace.remains
        val boost = if (glow > 0f) 1.3f * glow else when (i) {
            current -> 2.1f + 1.6f * clock.bass
            in linked -> 1.35f
            else -> 1f
        }
        val radius = (7.dp.toPx() + 5.dp.toPx() * point.intensity) * growth * breath * boost
        withTransform({
            translate(place.x, place.y)
            scale(radius / GLOW, radius / GLOW, Offset.Zero)
        }) { drawCircle(Glows[if (glow > 0f) Heat.lastIndex else shade], GLOW, Offset.Zero, alpha = alpha, blendMode = BlendMode.Plus) }
        val core = if (i == current || glow > 0f) Color(0xFFFFF1DC) else lerp(Heat[shade], Color(0xFFFFE3B8), 0.35f)
        drawCircle(core, (1.5.dp.toPx() + 0.5.dp.toPx() * point.intensity) * growth * if (i == current || glow > 0f) 1.7f else 1f, place, alpha = alpha)
    }
}

/** Titres, artistes et directions. Ils ne se recouvrent jamais. */
private class SkyLabels(private val map: SoundMap, private val measurer: TextMeasurer) {
    private val titleStyle = ForgeType.body.copy(fontSize = 12.sp, color = ForgeColors.textPrimary)
    private val landmarkStyle = ForgeType.label.copy(color = ForgeColors.textPrimary)
    private val titles = arrayOfNulls<TextLayoutResult>(map.points.size)
    private var landmarks = emptyList<TextLayoutResult>()
    private var directions = emptyList<TextLayoutResult>()
    /** Détache le texte des braises qui passent derrière. */
    private val halo = Shadow(ForgeColors.background, Offset.Zero, 14f)
    private var step = -1
    private var frame = Size.Zero
    private var density: Density? = null
    private var visible = IntArray(0)

    /**
     * Choisit les titres qui ont la place de s'afficher. Ce choix ne dépend que du zoom : il ne change
     * pas quand on se déplace, donc rien ne clignote sous le doigt.
     */
    fun prepare(scope: DrawScope, camera: MapCamera) {
        val current = Density(scope.density, scope.fontScale)
        if (density != current) {
            density = current
            titles.fill(null)
            step = -1
            landmarks = map.landmarks.map { measure(it.name.uppercase(), landmarkStyle, 200f) }
            directions = listOf("INTENSE", "CALME", "SOMBRE", "BRILLANT").map { measure(it, landmarkStyle.copy(color = ForgeColors.textMuted), 200f) }
        }
        val next = if (camera.zoom < TITLES_ZOOM) 0 else floor(ln(camera.zoom) * 8).toInt()
        if (next == step && frame == camera.frame) return
        step = next
        frame = camera.frame
        if (next == 0) {
            visible = IntArray(0)
            return
        }
        val zoom = exp(next / 8f)
        val taken = mutableListOf<Rect>()
        val chosen = mutableListOf<Int>()
        for (i in map.points.indices) {
            val point = map.points[i]
            val label = title(i).size
            val place = Offset(point.x * frame.width * zoom - label.width / 2f, point.y * frame.height * zoom)
            val area = Rect(place, Size(label.width.toFloat(), label.height.toFloat())).inflate(4 * scope.density)
            if (taken.none { it.overlaps(area) }) {
                taken += area
                chosen += i
            }
        }
        visible = chosen.toIntArray()
    }

    fun draw(scope: DrawScope, camera: MapCamera, current: Int, trace: Trace) = with(scope) {
        val point = map.points.getOrNull(current)
        // Le morceau en cours et ses voisins passent avant tout le reste.
        val first = when {
            trace.route.isNotEmpty() -> trace.route.take(trace.lit)
            trace.isActive || point == null -> emptyList()
            else -> listOf(current) + point.neighbors.take(LINKED)
        }
        // Un tracé en cours est le sujet : les autres noms se font discrets.
        val others = if (trace.route.isEmpty()) 1f else 0.3f
        val taken = mutableListOf<Rect>()
        for (i in first + visible.asList()) {
            val place = map.points[i].let { camera.toScreen(it.x, it.y) }
            if (place.x < -200f || place.y < -80f || place.x > size.width + 200f || place.y > size.height + 80f) continue
            val label = title(i)
            val area = label.area(place, this)
            if (taken.any { it.overlaps(area) }) continue
            taken += area
            val color = if (i == current) ForgeColors.accentLabel else ForgeColors.textPrimary.copy(alpha = if (i in first) 1f else 0.75f * others)
            drawText(label, color, area.topLeft, shadow = halo)
        }
        val fade = ((TITLES_ZOOM - camera.zoom) / 0.6f).coerceIn(0f, 1f)
        if (fade > 0f) {
            map.landmarks.forEachIndexed { i, landmark ->
                val label = landmarks[i]
                val place = camera.toScreen(landmark.x, landmark.y)
                val area = label.area(place, this, below = -label.size.height / 2f)
                if (taken.any { it.overlaps(area) }) return@forEachIndexed
                taken += area
                drawText(label, ForgeColors.textPrimary.copy(alpha = 0.95f * fade * others), area.topLeft, shadow = halo)
            }
        }
    }

    /** Elles valent pour la carte entière : de près, elles laissent la place aux titres. */
    fun drawDirections(scope: DrawScope, camera: MapCamera) {
        val alpha = (2f - camera.zoom).coerceIn(0f, 1f)
        if (alpha > 0f) scope.drawDirections(alpha)
    }

    private fun DrawScope.drawDirections(alpha: Float) {
        val inset = 14.dp.toPx()
        val (top, bottom, left, right) = directions
        drawText(top, alpha = alpha, topLeft = Offset((size.width - top.size.width) / 2, inset))
        drawText(bottom, alpha = alpha, topLeft = Offset((size.width - bottom.size.width) / 2, size.height - inset - bottom.size.height))
        fun side(label: TextLayoutResult, x: Float, degrees: Float) = rotate(degrees, Offset(x, size.height / 2)) {
            drawText(label, alpha = alpha, topLeft = Offset(x - label.size.width / 2f, (size.height - label.size.height) / 2))
        }
        side(left, inset + left.size.height / 2f, -90f)
        side(right, size.width - inset - right.size.height / 2f, 90f)
    }

    private fun title(i: Int) = titles[i] ?: measure(map.points[i].track.title, titleStyle, 150f).also { titles[i] = it }

    private fun measure(text: String, style: TextStyle, width: Float): TextLayoutResult {
        val density = checkNotNull(density)
        return measurer.measure(
            text, style, TextOverflow.Ellipsis, maxLines = 1,
            constraints = Constraints(maxWidth = (width * density.density).toInt()), density = density,
        )
    }

    /** Sous la braise, sans sortir de l'écran quand elle est au bord. */
    private fun TextLayoutResult.area(place: Offset, scope: DrawScope, below: Float = 9 * scope.density): Rect {
        val margin = 8 * scope.density
        val left = place.x - size.width / 2f
        val inside = left.coerceIn(margin, maxOf(margin, scope.size.width - margin - size.width))
        // Une braise hors de l'écran emporte son titre avec elle.
        val x = if (place.x in 0f..scope.size.width) inside else left
        return Rect(Offset(x, place.y + below), Size(size.width.toFloat(), size.height.toFloat()))
    }
}
