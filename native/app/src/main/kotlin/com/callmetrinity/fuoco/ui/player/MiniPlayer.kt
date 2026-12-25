package com.callmetrinity.fuoco.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TrackCover
import com.callmetrinity.fuoco.ui.components.addTo
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType

@Composable
fun MiniPlayer() {
    val ui = LocalUi.current
    val state by ui.player.state.collectAsStateWithLifecycle()
    val track = state.current ?: return
    val position = rememberPosition(ui.player, state)
    Column(Modifier.fillMaxWidth().background(ForgeColors.surface).dragsPlayer(ui.playerSheet)) {
        Box(
            Modifier.fillMaxWidth().height(2.dp).drawBehind {
                drawRect(ForgeColors.border)
                val fraction = position.value.toFloat() / ui.player.durationMs.coerceAtLeast(1)
                drawRect(ForgeColors.accent, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height))
            },
        )
        Row(Modifier.height(64.dp).padding(end = ForgeSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            TrackPager(state, ui.player::skipTo, Modifier.weight(1f)) { shown ->
                Row(
                    Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = "Ouvrir le lecteur",
                            onLongClickLabel = "Ouvrir la file d’attente",
                            onLongClick = {
                                ui.playerSheet.open()
                                ui.playerSheet.isQueueOpen = true
                            },
                            onClick = ui.playerSheet::open,
                        )
                        .padding(start = ForgeSpacing.lg, end = ForgeSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TrackCover(shown, Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(shown.title, ForgeType.heading.copy(fontSize = 13.5.sp), maxLines = 1)
                        Text(shown.displayArtist, ForgeType.body.copy(fontSize = 11.5.sp), Modifier.padding(top = 1.dp), maxLines = 1)
                    }
                }
            }
            Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                HeartButton(track.id)
                IconButton("add", "Ajouter le titre en cours à une playlist", { ui.addTo(listOf(track)) }, size = 24.dp, box = 40.dp, color = ForgeColors.textSecondary)
                IconButton(
                    if (state.isPlaying) "pause" else "play_arrow",
                    if (state.isPlaying) "Mettre en pause" else "Lire",
                    ui.player::togglePlay,
                    size = 30.dp,
                    color = ForgeColors.accentIcon,
                )
            }
        }
    }
}
