package com.callmetrinity.fuoco.ui.player

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.callmetrinity.fuoco.player.SoundMeter.Companion.BANDS
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import kotlin.math.abs
import kotlin.math.exp

/** Place prise au-dessus de la zone, derrière l'en-tête et la barre d'état. */
private val Above = 96.dp

/** Débord des braises sous le pied du feu. */
private val Below = 28.dp

/** Le feu tel qu'il est dessiné : il suit le son avec un peu d'inertie, et s'éteint en braises. */
@Stable
private class FireState {
    /** Avancée des flammes. Cumulée, pour qu'un changement de vitesse ne les fasse pas sauter. */
    var phase = 0f
        private set

    /** 0 : braises, 1 : plein feu. */
    var heat = 0f
        private set

    /** Hauteur de chaque bande, des graves aux aigus. */
    val bands = FloatArray(BANDS)
    val treble get() = (bands[BANDS - 1] + bands[BANDS - 2] + bands[BANDS - 3]) / 3

    private val heard = FloatArray(BANDS)

    /** Seul état observé : le lire pendant le dessin suffit à redessiner chaque image. */
    var frame by mutableLongStateOf(0)
        private set

    fun advance(now: Long, readLevels: (FloatArray) -> Unit, isPlaying: Boolean) {
        // Les écrans à 120 Hz n'y gagnent rien, la batterie si. En braises, 30 images par seconde suffisent.
        val interval = if (isPlaying || heat > 0.05f) FAST_NS else SLOW_NS
        if (frame != 0L && now - frame < interval) return
        val seconds = if (frame == 0L) 0f else ((now - frame) / 1e9f).coerceAtMost(0.1f)
        if (isPlaying) readLevels(heard) else heard.fill(0f)
        heat = follow(heat, if (isPlaying) 1f else 0f, seconds, 0.45f, 0.7f)
        // Les graves retombent plus lentement que les aigus, comme de grosses et de petites flammes.
        for (i in bands.indices) bands[i] = follow(bands[i], heard[i], seconds, 0.04f, 0.3f - 0.012f * i)
        phase += seconds * (0.25f + heat * (0.6f + 0.6f * bands[0]))
        frame = now
    }

    /** Niveau à cette distance du centre (0 à 1), comme dans le shader : chaque bande s'étale sur ses voisines. */
    fun level(aside: Float): Float {
        var sum = 0f
        var weights = 0f
        for (i in bands.indices) {
            val d = aside * (BANDS - 1) - i
            val near = (1f - d * d / 4).coerceAtLeast(0f)
            sum += near * near * bands[i]
            weights += near * near
        }
        return sum / weights
    }

    private fun follow(from: Float, to: Float, seconds: Float, rise: Float, fall: Float) =
        from + (to - from) * (1f - exp(-seconds / if (to > from) rise else fall))

    private companion object {
        const val FAST_NS = 15_000_000L
        const val SLOW_NS = 31_000_000L
    }
}

/**
 * Visualiseur : un feu dont le pied est au bas de la zone, les graves au centre et les aigus sur les
 * bords. Il déborde en haut et en bas : à placer sous ce qu'il ne doit pas couvrir. Rien ne tourne
 * si [isVisible] est faux.
 */
@Composable
fun Fire(readLevels: (FloatArray) -> Unit, isPlaying: Boolean, isVisible: Boolean, modifier: Modifier = Modifier) {
    val fire = remember { FireState() }
    val playing by rememberUpdatedState(isPlaying)
    val isAnimated = remember { ValueAnimator.areAnimatorsEnabled() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (isVisible && isAnimated) {
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) withInfiniteAnimationFrameNanos { fire.advance(it, readLevels, playing) }
            }
        }
    }
    val flames = remember { if (Build.VERSION.SDK_INT >= 33) Flames() else null }
    val path = remember { Path() }
    // Sa propre couche : redessiner le feu ne redessine pas le reste du lecteur.
    Box(
        modifier.graphicsLayer {}.drawBehind {
            fire.frame
            if (Build.VERSION.SDK_INT >= 33 && flames != null) {
                with(flames) { draw(fire) }
            } else {
                drawSilhouette(fire, path)
            }
        },
    )
}

/** Avant Android 13, sans shader : la même forme, en deux nappes de couleur. */
private fun DrawScope.drawSilhouette(fire: FireState, path: Path) {
    fun layer(share: Float, color: Color) {
        val steps = 48
        val low = 14.dp.toPx()
        fun height(i: Int): Float {
            val aside = abs(i * 2f / steps - 1f)
            return (low + size.height * fire.heat * (0.12f + 0.75f * fire.level(aside)) * (1f - 0.6f * aside * aside)) * share
        }
        path.rewind()
        path.moveTo(0f, size.height)
        for (i in 0..steps) path.lineTo(size.width * i / steps, size.height - height(i))
        path.lineTo(size.width, size.height)
        path.close()
        drawPath(path, Brush.verticalGradient(listOf(color.copy(alpha = 0.1f), color), endY = size.height))
    }
    layer(1f, ForgeColors.accent.copy(alpha = 0.6f))
    layer(0.55f, Color(0xFFFFA43A).copy(alpha = 0.3f + 0.5f * fire.heat))
}

@RequiresApi(33)
private class Flames {
    private val shader = RuntimeShader(FLAMES)
    private val brush = ShaderBrush(shader)

    fun DrawScope.draw(fire: FireState) {
        shader.setFloatUniform("density", density)
        shader.setFloatUniform("foot", size.width / 2, size.height)
        shader.setFloatUniform("area", size.width / 2 / density, size.height / density)
        shader.setFloatUniform("phase", fire.phase)
        shader.setFloatUniform("heat", fire.heat)
        shader.setFloatUniform("treble", fire.treble)
        shader.setFloatUniform("bands", fire.bands)
        drawRect(brush, Offset(0f, -Above.toPx()), Size(size.width, size.height + (Above + Below).toPx()))
    }
}

/** Distances en dp, origine au milieu du pied du feu. */
private const val FLAMES = """
uniform float density;
uniform float2 foot;
uniform float2 area;
uniform float phase;
uniform float heat;
uniform float treble;
uniform float bands[$BANDS];

float hash(float2 p) {
    float3 q = fract(float3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),
        mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x),
        f.y);
}

float turbulence(float2 p) {
    float sum = 0.55 * noise(p);
    p = p * 2.03 + float2(17.0, 9.0);
    sum += 0.3 * noise(p);
    p = p * 2.01 + float2(5.0, 23.0);
    return sum + 0.15 * noise(p);
}

// Niveau à cette distance du centre (0 à 1). Chaque bande s'étale sur ses voisines.
float level(float aside) {
    float at = aside * ${BANDS - 1}.0;
    float sum = 0.0;
    float weights = 0.0;
    for (int i = 0; i < $BANDS; i++) {
        float d = at - float(i);
        float w = max(1.0 - d * d * 0.25, 0.0);
        w *= w;
        sum += w * bands[i];
        weights += w;
    }
    return sum / weights;
}

// Étincelles : une grille qui monte, une case allumée de temps en temps.
float sparks(float2 p, float cell, float speed, float seed) {
    float2 grid = float2(p.x / cell, p.y / (cell * 1.7) + phase * speed);
    float2 id = floor(grid);
    float chance = hash(id + seed);
    float2 at = float2(0.5 + 0.32 * sin(phase * 2.5 + chance * 50.0), 0.3 + 0.4 * hash(id + seed + 7.0));
    float2 away = (fract(grid) - at) * float2(cell, cell * 1.7);
    float dark = smoothstep(1.0, 0.9, chance + 0.42 * treble);
    return (1.0 - dark) * smoothstep(1.7, 0.4, length(away));
}

half4 main(float2 position) {
    float2 p = (position - foot) / density;
    float up = max(-p.y, 0.0);
    float below = max(p.y, 0.0);

    // Les flammes ondulent d'autant plus qu'elles sont hautes.
    float sway = (noise(float2(p.x * 0.006 + 40.0, p.y * 0.008 + phase * 0.9)) - 0.5) * up * 0.55;
    // Bornée : l'ondulation dépasse le bord de l'écran, où la hauteur deviendrait négative.
    float aside = min(abs(p.x + sway) / area.x, 1.0);
    float strength = level(aside);
    float tall = 15.0 + heat * area.y * (0.20 + 1.05 * strength) * (1.0 - 0.62 * aside * aside);

    float2 flow = float2((p.x + sway) * 0.021, p.y * 0.0095 + phase * 1.5);
    float bend = turbulence(flow * 0.8 + float2(phase * 0.13, 0.0));
    float n = turbulence(flow + float2(1.5 * bend, 0.9 * bend));

    float distance = up / tall + below / 12.0;
    float fuel = mix(1.0, 0.9, heat) - distance + (n - 0.5) * (mix(0.7, 1.5, heat) + 1.4 * min(distance, 1.0));
    float flame = smoothstep(0.0, 1.25, fuel) * smoothstep(2.0, 0.9, distance);

    float3 color = mix(float3(0.42, 0.05, 0.02), float3(1.0, 0.30, 0.07), smoothstep(0.02, 0.4, flame));
    color = mix(color, float3(1.0, 0.62, 0.16), smoothstep(0.4, 0.75, flame) * heat);
    color = mix(color, float3(1.0, 0.88, 0.55), smoothstep(0.75, 1.0, flame) * heat);

    // Braises : des plaques qui rougeoient lentement, chacune à son rythme.
    float glow = noise(p * 0.07 + float2(phase * 0.6, -phase * 0.4));
    color = mix(color * (0.45 + 0.95 * smoothstep(0.25, 0.8, glow)), color, heat);

    // Les pointes pâlissent sous l'en-tête, qui doit rester lisible.
    float alpha = smoothstep(0.0, 0.4, flame) * mix(1.0, 0.3, smoothstep(area.y - 50.0, area.y + 10.0, up));

    float rise = smoothstep(area.y + 90.0, area.y * 0.5, up) * smoothstep(6.0, 0.0, below);
    float spark = (sparks(p, 24.0, 2.6, 3.0) + sparks(p + 11.0, 37.0, 1.9, 31.0)) * rise * heat;

    // Lueur de la fosse, qui respire avec les graves.
    float halo = exp(-dot(p, p) / (area.x * area.x * (0.5 + 0.7 * bands[0]))) * (0.05 + heat * (0.08 + 0.14 * bands[0]))
        * (1.0 - smoothstep(0.0, 26.0, below));

    float3 light = color * alpha + float3(1.0, 0.72, 0.36) * spark + float3(1.0, 0.32, 0.10) * halo * (1.0 - alpha);
    return half4(half3(min(light, 1.0)), half(min(alpha + spark + halo * (1.0 - alpha), 1.0)));
}
"""
