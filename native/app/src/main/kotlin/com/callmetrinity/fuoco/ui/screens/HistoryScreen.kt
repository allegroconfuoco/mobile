package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callmetrinity.fuoco.history.HistoryEntry
import com.callmetrinity.fuoco.library.UNKNOWN_ARTIST
import com.callmetrinity.fuoco.ui.DialogAction
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.components.Cover
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.SearchField
import com.callmetrinity.fuoco.ui.components.SectionLabel
import com.callmetrinity.fuoco.ui.components.SegmentedControl
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TopBar
import com.callmetrinity.fuoco.ui.components.hintStyle
import com.callmetrinity.fuoco.ui.dayLabel
import com.callmetrinity.fuoco.ui.formatDuration
import com.callmetrinity.fuoco.ui.formatTime
import com.callmetrinity.fuoco.ui.localDay
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.launch

private const val PAGE = 200

/** Nombre de jours affichés, `null` pour tout. */
private val periods = listOf<Pair<Int?, String>>(null to "Tout", 7 to "7 jours", 30 to "30 jours")

@Composable
fun HistoryScreen() {
    val ui = LocalUi.current
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var days by rememberSaveable { mutableStateOf<Int?>(null) }
    var limit by rememberSaveable(query.text, days) { mutableIntStateOf(PAGE) }
    val list = rememberLazyListState()

    // Garde les lignes affichées pendant que la page suivante se charge.
    var entries by remember { mutableStateOf<List<HistoryEntry>?>(null) }
    LaunchedEffect(query.text, days, limit) {
        val from = days?.let { System.currentTimeMillis() - it * 86_400_000L } ?: 0
        ui.app.plays.history(query.text, from, limit).collect { entries = it }
    }
    LaunchedEffect(list) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (last >= limit - 40 && (entries?.size ?: 0) >= limit) limit += PAGE
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Historique") {
            if (!entries.isNullOrEmpty()) {
                IconButton("delete_sweep", "Vider l’historique", {
                    ui.overlays.confirm(
                        "Vider l’historique",
                        "Toutes les écoutes enregistrées seront supprimées, ici et à la prochaine synchronisation. Les statistiques repartent de zéro.",
                        DialogAction("Tout supprimer", destructive = true) {
                            ui.scope.launch { ui.app.plays.clear() }
                            ui.toast("Historique vidé", "delete_sweep")
                        },
                    )
                }, size = 24.dp)
            }
        }
        SearchField(query, { query = it }, "Titre, artiste, album…", Modifier.padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.sm))
        SegmentedControl(periods, days, { days = it })
        val shown = entries ?: return@Column
        if (shown.isEmpty()) {
            StateMessage(
                "history",
                if (query.text.isNotBlank() || days != null) {
                    "Aucune écoute ne correspond à ces filtres."
                } else {
                    "Aucune écoute enregistrée pour l’instant. Lance un morceau, il apparaîtra ici."
                },
            )
            return@Column
        }
        val byDay = remember(shown) { shown.groupBy { localDay(it.startedAt) } }
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(bottom = ForgeSpacing.xxl)) {
            for ((day, plays) in byDay) {
                item("day:$day", "day") { SectionLabel(dayLabel(day)) }
                items(plays, key = { it.id }, contentType = { "play" }) { entry ->
                    HistoryRow(
                        entry,
                        onClick = {
                            val track = entry.trackId?.let(ui.app.library.library.value.byId::get)
                            if (track == null) {
                                ui.toast("Fichier introuvable sur cet appareil", "music_off")
                            } else {
                                ui.player.play(listOf(track), 0, "history")
                            }
                        },
                        onLongClick = {
                            ui.overlays.confirm(
                                "Retirer de l’historique",
                                "« ${entry.title ?: "Titre inconnu"} » (${formatTime(entry.startedAt)}) sera retiré de ton historique d’écoute.",
                                DialogAction("Retirer", destructive = true) {
                                    ui.scope.launch { ui.app.plays.delete(entry.id) }
                                    ui.toast("Écoute retirée de l’historique", "delete")
                                },
                            )
                        },
                        modifier = Modifier.animateItem(fadeInSpec = null),
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(entry: HistoryEntry, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier) {
    val available = entry.trackId != null
    Row(
        modifier
            .fillMaxWidth()
            .combinedClickable(onClickLabel = "Lire", onLongClickLabel = "Retirer de l’historique", onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(entry.artworkUri, entry.title.orEmpty() + entry.artist.orEmpty(), Modifier.size(44.dp), if (available) "music_note" else "music_off")
        Column(Modifier.weight(1f)) {
            Text(
                entry.title ?: "Titre inconnu",
                ForgeType.heading.copy(fontSize = 14.sp),
                color = if (available) ForgeColors.textPrimary else ForgeColors.textMuted,
                maxLines = 1,
            )
            Text(entry.artist ?: UNKNOWN_ARTIST, hintStyle, Modifier.padding(top = 2.dp), maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatTime(entry.startedAt), hintStyle)
            Text(if (entry.skipped) "passé" else formatDuration(entry.playedMs), hintStyle.copy(fontSize = 11.sp))
        }
    }
}
