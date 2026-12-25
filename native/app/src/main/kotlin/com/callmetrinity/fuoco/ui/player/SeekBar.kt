package com.callmetrinity.fuoco.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callmetrinity.fuoco.player.Player
import com.callmetrinity.fuoco.player.PlayerState
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.formatClock
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeType

@Composable
fun SeekBar(player: Player, state: PlayerState) {
    val position = rememberPosition(player, state)
    val trackDuration = state.current?.durationMs ?: 0
    val duration = remember(state.current?.id, position.value > 0) { player.durationMs.takeIf { it > 0 } ?: trackDuration }

    /** Position choisie du doigt, qui prime jusqu'à ce que le lecteur l'ait rejointe. */
    var target by remember(state.current?.id) { mutableStateOf<Long?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    LaunchedEffect(position.value, isDragging) { if (!isDragging) target = null }

    val fraction = { if (duration > 0) ((target ?: position.value).toFloat() / duration).coerceIn(0f, 1f) else 0f }
    val seconds by remember(duration) { derivedStateOf { (target ?: position.value) / 1000 } }
    val knob by animateFloatAsState(if (isDragging) 1.6f else 1f, spring(0.5f, 380f), label = "knob")

    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .semantics {
                    contentDescription = "Position de lecture"
                    stateDescription = "${formatClock(seconds * 1000)} sur ${formatClock(duration)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction(), 0f..1f)
                    setProgress { value ->
                        player.seekTo((value * duration).toLong())
                        true
                    }
                }
                .pointerInput(duration) {
                    fun at(x: Float) = ((x / size.width).coerceIn(0f, 1f) * duration).toLong()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        isDragging = true
                        target = at(down.position.x)
                        horizontalDrag(down.id) {
                            target = at(it.position.x)
                            it.consume()
                        }
                        target?.let(player::seekTo)
                        isDragging = false
                    }
                }
                .drawBehind {
                    val y = size.height / 2
                    val bar = 3.dp.toPx()
                    val x = size.width * fraction()
                    drawRect(ForgeColors.borderStrong, Offset(0f, y - bar / 2), Size(size.width, bar))
                    drawRect(ForgeColors.accent, Offset(0f, y - bar / 2), Size(x, bar))
                    drawCircle(ForgeColors.accent, 6.dp.toPx() * knob, Offset(x, y))
                },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val style = ForgeType.body.copy(fontSize = 11.sp, fontFeatureSettings = "tnum")
            Text(formatClock(seconds * 1000), style, color = if (isDragging) ForgeColors.accentLabel else ForgeColors.textSecondary)
            Text("-${formatClock(duration - seconds * 1000)}", style)
        }
    }
}
