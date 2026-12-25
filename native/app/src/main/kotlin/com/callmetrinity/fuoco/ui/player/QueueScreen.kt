package com.callmetrinity.fuoco.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.ui.DialogAction
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.REORDERABLE
import com.callmetrinity.fuoco.ui.components.ReorderState
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TrackCover
import com.callmetrinity.fuoco.ui.components.dragHandle
import com.callmetrinity.fuoco.ui.components.hintStyle
import com.callmetrinity.fuoco.ui.components.moved
import com.callmetrinity.fuoco.ui.components.rememberReorderState
import com.callmetrinity.fuoco.ui.components.reorderable
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType

/** Une place dans la file. Le même morceau peut y être plusieurs fois : [key] les distingue. */
private class QueueRow(val key: String, val track: Track)

private fun rowsOf(queue: List<Track>): List<QueueRow> {
    val seen = HashMap<String, Int>()
    return queue.map { track ->
        val occurrence = seen.merge(track.id, 1, Int::plus)
        QueueRow("${track.id}#$occurrence", track)
    }
}

@Composable
fun QueueScreen(onClose: () -> Unit) {
    val ui = LocalUi.current
    val player = ui.player
    val state by player.state.collectAsStateWithLifecycle()
    val original = remember(state.queue) { rowsOf(state.queue) }
    var rows by remember(original) { mutableStateOf(original) }
    val currentKey = original.getOrNull(state.index)?.key
    // Ouvre sur le morceau en cours, avec le précédent visible au-dessus.
    val list = rememberLazyListState((state.index - 1).coerceAtLeast(0))
    var draggedKey by remember { mutableStateOf<Any?>(null) }
    val reorder = rememberReorderState(
        list,
        onMove = { from, to ->
            draggedKey = from
            rows = rows.moved(rows.indexOfFirst { it.key == from }, rows.indexOfFirst { it.key == to })
        },
        onDrop = {
            val from = original.indexOfFirst { it.key == draggedKey }
            val to = rows.indexOfFirst { it.key == draggedKey }
            draggedKey = null
            if (from >= 0 && from != to) player.move(from, to)
        },
    )

    Column(
        Modifier
            .fillMaxSize()
            .background(ForgeColors.background)
            .clickable(interactionSource = null, indication = null) {}
            .statusBarsPadding(),
    ) {
        Row(Modifier.padding(horizontal = ForgeSpacing.md, vertical = ForgeSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton("expand_more", "Fermer la file d’attente", onClose, size = 28.dp)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("File d’attente", ForgeType.title.copy(fontSize = 18.sp))
                Text("${countLabel(rows.size, "titre")} en file".uppercase(), ForgeType.label.copy(fontSize = 10.sp), Modifier.padding(top = 2.dp))
            }
            if (rows.size > 1) {
                IconButton("delete_sweep", "Vider la file d’attente", {
                    ui.overlays.confirm(
                        "Vider la file",
                        "La piste en cours de lecture est conservée.",
                        DialogAction("Vider", destructive = true) {
                            player.clearQueue()
                            ui.toast("File vidée", "delete_sweep")
                        },
                    )
                }, size = 24.dp, color = ForgeColors.textSecondary)
            } else {
                Box(Modifier.size(44.dp))
            }
        }
        if (rows.isEmpty()) {
            StateMessage("queue_music", "Aucune piste dans la file.")
        } else {
            LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(bottom = 64.dp)) {
                itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, _ -> REORDERABLE }) { index, row ->
                    ReorderableRow(
                        state = reorder,
                        key = row.key,
                        title = row.track.title,
                        subtitle = row.track.displayArtist,
                        track = row.track,
                        isCurrent = row.key == currentKey,
                        onClick = { player.skipTo(index) },
                        onRemove = { player.remove(index) },
                        removeLabel = "Retirer ${row.track.title} de la file",
                        modifier = reorderable(reorder, row.key),
                    )
                }
            }
        }
    }
}

/** Ligne d'une liste réordonnable : poignée à droite, croix pour retirer. */
@Composable
fun ReorderableRow(
    state: ReorderState,
    key: Any,
    title: String,
    subtitle: String,
    track: Track?,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    removeLabel: String,
    modifier: Modifier = Modifier,
    body: Modifier = Modifier.clickable(onClickLabel = "Lire", onClick = onClick),
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(if (state.draggedKey == key) ForgeColors.surface else ForgeColors.background)
            .padding(end = ForgeSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).then(body).padding(start = ForgeSpacing.xxl, top = ForgeSpacing.sm, bottom = ForgeSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (track != null) {
                TrackCover(track, Modifier.size(44.dp))
            } else {
                Box(Modifier.size(44.dp).background(ForgeColors.surface), contentAlignment = Alignment.Center) {
                    Icon("music_off", size = 22.dp, color = ForgeColors.textMuted)
                }
            }
            Column(Modifier.weight(1f).padding(start = ForgeSpacing.md)) {
                Text(
                    title,
                    ForgeType.heading,
                    color = when {
                        track == null -> ForgeColors.textMuted
                        isCurrent -> ForgeColors.accentIcon
                        else -> ForgeColors.textPrimary
                    },
                    maxLines = 1,
                )
                Text(subtitle, hintStyle, Modifier.padding(top = 2.dp), maxLines = 1)
            }
        }
        IconButton("close", removeLabel, onRemove, size = 20.dp, color = ForgeColors.textMuted)
        Box(
            Modifier.size(44.dp).dragHandle(state, key).semantics { contentDescription = "Déplacer $title" },
            contentAlignment = Alignment.Center,
        ) {
            Icon("drag_indicator", size = 24.dp, color = ForgeColors.textMuted)
        }
    }
}
