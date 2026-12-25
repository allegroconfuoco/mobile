package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.library.TrackSort
import com.callmetrinity.fuoco.library.UNKNOWN_ARTIST
import com.callmetrinity.fuoco.library.filterTracks
import com.callmetrinity.fuoco.library.sortTracks
import com.callmetrinity.fuoco.player.QueueSource
import com.callmetrinity.fuoco.playlists.PlaylistEntry
import com.callmetrinity.fuoco.ui.DialogAction
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.Ui
import com.callmetrinity.fuoco.ui.components.CheckMark
import com.callmetrinity.fuoco.ui.components.DetailHero
import com.callmetrinity.fuoco.ui.components.ExtraAction
import com.callmetrinity.fuoco.ui.components.HeroCover
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.LocalNowPlaying
import com.callmetrinity.fuoco.ui.components.MenuRow
import com.callmetrinity.fuoco.ui.components.PrimaryButton
import com.callmetrinity.fuoco.ui.components.REORDERABLE
import com.callmetrinity.fuoco.ui.components.SearchField
import com.callmetrinity.fuoco.ui.components.SelectionTopBar
import com.callmetrinity.fuoco.ui.components.SelectionFooter
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.TextButton
import com.callmetrinity.fuoco.ui.components.TopBar
import com.callmetrinity.fuoco.ui.components.TrackRow
import com.callmetrinity.fuoco.ui.components.TrackRowContent
import com.callmetrinity.fuoco.ui.components.moved
import com.callmetrinity.fuoco.ui.components.rememberReorderState
import com.callmetrinity.fuoco.ui.components.rememberTrackActions
import com.callmetrinity.fuoco.ui.components.reorderable
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.player.ReorderableRow
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import kotlinx.coroutines.launch

@Composable
fun PlaylistScreen(id: String) {
    val ui = LocalUi.current
    val playlists by ui.app.playlists.playlists.collectAsStateWithLifecycle()
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val entries by remember(id) { ui.app.playlists.entries(id) }.collectAsStateWithLifecycle(null)
    val name = playlists?.find { it.id == id }?.name.orEmpty()
    val saved = entries ?: return

    /** Ordre affiché, qui devance l'enregistrement pendant un déplacement. */
    var rows by remember(saved) { mutableStateOf(saved) }
    val trackOf = { entry: PlaylistEntry -> entry.localId?.let(library.byId::get) }
    val tracks = remember(rows, library) { rows.mapNotNull(trackOf) }
    val source = remember(id, name) { QueueSource.Playlist(id, name) }
    val context = "playlist:$id"
    val actions = rememberTrackActions(
        tracks,
        ExtraAction("close", "Retirer") { picked ->
            val ids = picked.mapTo(HashSet()) { it.id }
            ui.scope.launch { ui.app.playlists.remove(id, saved.filter { it.localId in ids }.map { it.sharedId }) }
            ui.toast(if (picked.size > 1) "${picked.size} titres retirés" else "Titre retiré", "playlist_add_check")
        },
    )
    val list = rememberLazyListState()
    val reorder = rememberReorderState(
        list,
        onMove = { from, to -> rows = rows.moved(rows.indexOfFirst { it.sharedId == from }, rows.indexOfFirst { it.sharedId == to }) },
        onDrop = { if (rows != saved) ui.scope.launch { ui.app.playlists.reorder(id, rows.map { it.sharedId }) } },
    )

    Column(Modifier.fillMaxSize()) {
        if (actions.isActive) {
            SelectionTopBar(actions)
        } else {
            TopBar {
                IconButton("add", "Ajouter des titres", { ui.nav.open(Screen.PlaylistAdd(id)) })
                IconButton("more_horiz", "Plus d’actions", { ui.playlistMenu(id, name) })
            }
        }
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(bottom = ForgeSpacing.xxl)) {
            item("hero") {
                val missing = rows.size - tracks.size
                val meta = countLabel(rows.size, "titre") + if (missing > 0) " · ${countLabel(missing, "indisponible")}" else ""
                val cover = HeroCover(tracks.firstNotNullOfOrNull { it.artworkUri }, name, "queue_music")
                DetailHero("Playlist", name, meta, cover, tracks, context, source)
            }
            if (rows.isEmpty()) {
                item("empty") {
                    StateMessage(
                        "queue_music", "Playlist vide.", Modifier.fillMaxWidth(),
                        "Ajouter des titres", { ui.nav.open(Screen.PlaylistAdd(id)) },
                    )
                }
            }
            if (actions.isActive) {
                itemsIndexed(tracks, key = { _, track -> track.id }) { _, track -> TrackRow(track, actions, onPlay = {}) }
            } else {
                items(rows, key = { it.sharedId }, contentType = { REORDERABLE }) { entry ->
                    val track = trackOf(entry)
                    ReorderableRow(
                        state = reorder,
                        key = entry.sharedId,
                        title = track?.title ?: entry.title ?: "Titre inconnu",
                        subtitle = if (track != null) track.displayArtist else "${entry.artist ?: UNKNOWN_ARTIST} · indisponible",
                        track = track,
                        isCurrent = track != null && track.id == LocalNowPlaying.current.trackId,
                        onClick = {},
                        onRemove = { ui.scope.launch { ui.app.playlists.remove(id, listOf(entry.sharedId)) } },
                        removeLabel = "Retirer ${track?.title ?: entry.title.orEmpty()} de la playlist",
                        modifier = reorderable(reorder, entry.sharedId),
                        body = if (track == null) {
                            Modifier
                        } else {
                            Modifier.combinedClickable(
                                onClickLabel = "Lire",
                                onLongClickLabel = "Sélectionner plusieurs titres",
                                onLongClick = { actions.start(track) },
                                onClick = { ui.player.play(tracks, tracks.indexOf(track), context, source) },
                            )
                        },
                    )
                }
            }
        }
        SelectionFooter(actions)
    }
}

private fun Ui.playlistMenu(id: String, name: String) = overlays.sheet(name) {
    MenuRow("add", "Ajouter des titres", {
        overlays.closeSheet()
        nav.open(Screen.PlaylistAdd(id))
    })
    MenuRow("edit", "Renommer", {
        overlays.closeSheet()
        overlays.prompt("Renommer la playlist", "Renommer", name) { scope.launch { app.playlists.rename(id, it) } }
    })
    MenuRow("delete", "Supprimer la playlist", {
        overlays.closeSheet()
        overlays.confirm(
            "Supprimer la playlist",
            "« $name » sera supprimée définitivement.",
            DialogAction("Supprimer", destructive = true) {
                nav.back()
                scope.launch { app.playlists.delete(id) }
                toast("Playlist supprimée", "delete")
            },
        )
    }, iconColor = ForgeColors.danger)
}

@Composable
fun PlaylistAddScreen(id: String) {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val playlists by ui.app.playlists.playlists.collectAsStateWithLifecycle()
    val entries by remember(id) { ui.app.playlists.entries(id) }.collectAsStateWithLifecycle(emptyList())
    val name = playlists?.find { it.id == id }?.name.orEmpty()
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val sorted = remember(library) { sortTracks(library.visible, TrackSort.Title) }
    val shown = remember(sorted, query.text) { filterTracks(sorted, query.text) }
    val present = remember(entries) { entries.mapNotNullTo(HashSet()) { it.localId } }
    val selectable = shown.filter { it.id !in present }.map(Track::id)
    val allSelected = selectable.isNotEmpty() && selected.containsAll(selectable)

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(name.ifEmpty { "Ajouter des titres" }) {
            if (selectable.isNotEmpty()) {
                TextButton(if (allSelected) "Aucun" else "Tout", {
                    selected = if (allSelected) selected - selectable.toSet() else (selected + selectable).distinct()
                })
            }
        }
        SearchField(query, { query = it }, "Rechercher un titre", Modifier.padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.sm))
        if (shown.isEmpty()) {
            StateMessage("music_off", if (query.text.isBlank()) "Aucun titre dans la bibliothèque." else "Aucun résultat pour « ${query.text} ».", Modifier.weight(1f).fillMaxWidth())
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.id }) { track ->
                    val already = track.id in present
                    val checked = already || track.id in selected
                    TrackRowContent(
                        track,
                        onClick = {
                            if (!already) selected = if (track.id in selected) selected - track.id else selected + track.id
                        },
                        onLongClick = null,
                        modifier = Modifier.alpha(if (already) 0.45f else 1f),
                        clickLabel = "Sélectionner",
                        subtitle = if (already) "Déjà dans la playlist" else null,
                        selected = checked,
                    ) { CheckMark(checked) }
                }
            }
        }
        PrimaryButton(
            "Ajouter ${countLabel(selected.size, "titre")}",
            onClick = {
                ui.scope.launch { ui.app.playlists.add(id, selected) }
                ui.toast(if (selected.size > 1) "${selected.size} titres ajoutés à « $name »" else "Ajouté à « $name »", "playlist_add_check")
                ui.nav.back()
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.md),
            icon = "playlist_add_check",
            enabled = selected.isNotEmpty(),
        )
    }
}
