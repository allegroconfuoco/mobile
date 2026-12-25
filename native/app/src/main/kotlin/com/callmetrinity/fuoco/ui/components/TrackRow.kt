package com.callmetrinity.fuoco.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.formatClock
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.launch

/** Le morceau en cours, pour le signaler dans toutes les listes. */
@Immutable
data class NowPlaying(val trackId: String?, val isPlaying: Boolean)

val LocalNowPlaying = compositionLocalOf { NowPlaying(null, false) }

private val rowPadding = Modifier.padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.md)

/**
 * Ligne d'un morceau, avec les gestes communs à toutes les listes : toucher pour lire, « + » pour
 * ajouter, glisser à droite pour lire ensuite, appui long pour sélectionner.
 *
 * [number] remplace la pochette (album, artiste). [subtitle] remplace « artiste · album ».
 */
@Composable
fun TrackRow(
    track: Track,
    actions: TrackActions,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    number: Int? = null,
    subtitle: String? = null,
) {
    val selecting = actions.isActive
    SwipeToPlayNext(enabled = !selecting, onSwipe = { actions.playNext(track) }, modifier = modifier) {
        TrackRowContent(
            track = track,
            onClick = { if (selecting) actions.toggle(track) else onPlay() },
            onLongClick = { actions.start(track) },
            clickLabel = if (selecting) "Sélectionner" else "Lire",
            number = number,
            subtitle = subtitle,
            selected = selecting && actions.isSelected(track),
        ) {
            if (selecting) {
                CheckMark(actions.isSelected(track), Modifier.padding(horizontal = 10.dp))
            } else {
                IconButton("add", "Ajouter ${track.title} à une playlist", { actions.add(track) }, size = 24.dp, color = ForgeColors.textSecondary)
            }
        }
    }
}

@Composable
fun TrackRowContent(
    track: Track,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    clickLabel: String = "Lire",
    number: Int? = null,
    subtitle: String? = null,
    selected: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    val nowPlaying = LocalNowPlaying.current
    val isCurrent = track.id == nowPlaying.trackId
    val meta = remember(track, subtitle) {
        listOf(
            subtitle ?: listOfNotNull(track.displayArtist, track.album?.ifBlank { null }).joinToString(" · "),
            track.durationMs?.let(::formatClock).orEmpty(),
        ).filter(String::isNotEmpty).joinToString(" · ")
    }
    Row(
        modifier
            .fillMaxWidth()
            .combinedClickable(
                role = Role.Button,
                onClickLabel = clickLabel,
                onLongClickLabel = "Sélectionner plusieurs titres".takeIf { onLongClick != null },
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { this.selected = selected || isCurrent }
            .then(rowPadding),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            when {
                number == null -> {
                    TrackCover(track, Modifier.fillMaxSize())
                    if (isCurrent) {
                        Box(Modifier.fillMaxSize().background(ForgeColors.background.copy(alpha = 0.62f)), contentAlignment = Alignment.Center) {
                            Equalizer(nowPlaying.isPlaying, ForgeColors.textPrimary)
                        }
                    }
                }
                isCurrent -> Equalizer(nowPlaying.isPlaying)
                else -> Text(number.toString(), ForgeType.body, color = ForgeColors.textMuted, align = TextAlign.Center)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                ForgeType.heading,
                color = if (isCurrent) ForgeColors.accentIcon else ForgeColors.textPrimary,
                maxLines = 1,
            )
            if (meta.isNotEmpty()) Text(meta, hintStyle, Modifier.padding(top = 2.dp), maxLines = 1)
        }
        trailing()
    }
}

@Composable
private fun SwipeToPlayNext(enabled: Boolean, onSwipe: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val offset = remember { Animatable(0f) }
    val isMoving by remember { derivedStateOf { offset.value > 0f } }
    Box(
        modifier.draggable(
            orientation = Orientation.Horizontal,
            enabled = enabled,
            state = rememberDraggableState { delta ->
                // Au-delà du seuil, la ligne résiste : inutile d'aller plus loin.
                val step = if (offset.value > threshold) delta * 0.25f else delta
                scope.launch { offset.snapTo((offset.value + step).coerceAtLeast(0f)) }
            },
            onDragStopped = {
                if (offset.value >= threshold) {
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    onSwipe()
                }
                offset.animateTo(0f)
            },
        ),
    ) {
        if (isMoving) {
            Row(
                Modifier.matchParentSize().background(ForgeColors.accent).padding(horizontal = ForgeSpacing.xxl),
                horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon("playlist_play", color = ForgeColors.onAccent)
                Text("Lire ensuite", ForgeType.heading.copy(fontSize = 13.sp), color = ForgeColors.onAccent, maxLines = 1)
            }
        }
        Box(Modifier.offset { IntOffset(offset.value.toInt(), 0) }.background(ForgeColors.background)) { content() }
    }
}

/** Trois barres qui bougent pendant la lecture, figées en pause. */
@Composable
fun Equalizer(isPlaying: Boolean, color: Color = ForgeColors.accentIcon) {
    if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "equalizer")
        val bars = listOf(420, 560, 340).map { duration ->
            transition.animateFloat(
                0.25f, 1f,
                infiniteRepeatable(tween(duration, easing = LinearEasing), RepeatMode.Reverse),
                label = "bar",
            )
        }
        // Lu pendant le dessin : aucune recomposition à chaque image.
        EqualizerBars(color) { bars[it].value }
    } else {
        EqualizerBars(color) { 0.3f }
    }
}

@Composable
private fun EqualizerBars(color: Color, level: (Int) -> Float) {
    Canvas(Modifier.size(18.dp).height(16.dp)) {
        val width = size.width / 5
        repeat(3) { i ->
            val height = size.height * level(i)
            drawRect(color, Offset(i * 2 * width, size.height - height), Size(width, height))
        }
    }
}
