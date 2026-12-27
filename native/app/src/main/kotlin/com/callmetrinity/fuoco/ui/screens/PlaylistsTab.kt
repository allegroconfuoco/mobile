package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.library.TrackSort
import com.callmetrinity.fuoco.library.sortTracks
import com.callmetrinity.fuoco.player.QueueSource
import com.callmetrinity.fuoco.playlists.Playlist
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.Tab
import com.callmetrinity.fuoco.ui.Ui
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.TabHeader
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.hintStyle
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeRadii
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val RECENT_LIMIT = 50

fun recentTracks(tracks: List<Track>): List<Track> = sortTracks(tracks, TrackSort.Recent).take(RECENT_LIMIT)

@Composable
fun PlaylistsTab() {
    val ui = LocalUi.current
    val playlists by ui.app.playlists.playlists.collectAsStateWithLifecycle()
    val favorites by ui.app.favorites.ids.collectAsStateWithLifecycle()
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val liked = remember(library, favorites) { library.resolve(favorites.toList()) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) {
        ui.nav.reselected.collect { if (it == Tab.Playlists) list.animateScrollToItem(0) }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader("Playlists", playlists?.let { countLabel(it.size, "playlist") })
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(bottom = ForgeSpacing.xxl)) {
            item("favorites") {
                CollectionRow(
                    "favorite", "Favoris", countLabel(liked.size, "titre"),
                    iconColor = ForgeColors.accent, iconFilled = true,
                    onOpen = { ui.nav.open(Screen.Favorites) },
                    onPlay = { ui.player.play(liked, 0, "favorites", QueueSource.Favorites) }.takeIf { liked.isNotEmpty() },
                )
            }
            item("recent") {
                CollectionRow(
                    "history", "Récemment ajoutés", "Les ${minOf(RECENT_LIMIT, library.visible.size)} derniers titres arrivés",
                    iconColor = ForgeColors.accentIcon,
                    onOpen = { ui.nav.open(Screen.Recent) },
                    onPlay = { ui.player.play(recentTracks(library.visible), 0, "recent", QueueSource.Recent) }
                        .takeIf { library.visible.isNotEmpty() },
                )
            }
            item("sound-map") {
                CollectionRow(
                    "travel_explore", "Carte sonore", "Ta musique, rangée par ressemblance",
                    iconColor = ForgeColors.accentIcon,
                    onOpen = { ui.nav.open(Screen.SoundMap) },
                )
            }
            item("create") {
                CollectionRow(
                    "add", "Nouvelle playlist", null,
                    iconColor = ForgeColors.accentIcon, labelColor = ForgeColors.accentLabel,
                    onOpen = {
                        ui.overlays.prompt("Nouvelle playlist", "Créer") { name ->
                            ui.scope.launch { ui.nav.open(Screen.Playlist(ui.app.playlists.create(name))) }
                        }
                    },
                )
            }
            item("assistant") {
                CollectionRow(
                    "auto_fix_high", "Créer avec une IA", "À partir des titres de ta bibliothèque",
                    iconColor = ForgeColors.accentIcon, labelColor = ForgeColors.accentLabel,
                    onOpen = { ui.nav.open(Screen.Assistant) },
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.sm)
                        .height(1.dp)
                        .background(ForgeColors.borderFaint),
                )
            }
            if (playlists?.isEmpty() == true) {
                item("empty") {
                    Text(
                        "Aucune playlist pour l’instant. Crée-en une ici, ou touche le « + » d’un titre.",
                        ForgeType.body,
                        Modifier.fillMaxWidth().padding(ForgeSpacing.xxl),
                        align = TextAlign.Center,
                    )
                }
            }
            items(playlists.orEmpty(), key = { it.id }) { playlist ->
                CollectionRow(
                    "queue_music", playlist.name, countLabel(playlist.trackCount, "titre"),
                    onOpen = { ui.nav.open(Screen.Playlist(playlist.id)) },
                    onPlay = { ui.playPlaylist(playlist) }.takeIf { playlist.trackCount > 0 },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

private fun Ui.playPlaylist(playlist: Playlist) {
    scope.launch {
        val tracks = app.library.library.value.resolve(app.playlists.entries(playlist.id).first().mapNotNull { it.localId })
        if (tracks.isEmpty()) {
            toast("Aucun titre disponible dans cette playlist", "music_off")
        } else {
            player.play(tracks, 0, "playlist:${playlist.id}", QueueSource.Playlist(playlist.id, playlist.name))
        }
    }
}

@Composable
private fun CollectionRow(
    icon: String,
    label: String,
    hint: String?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: (() -> Unit)? = null,
    iconColor: Color = ForgeColors.textSecondary,
    iconFilled: Boolean = false,
    labelColor: Color = ForgeColors.textPrimary,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 64.dp)
            .padding(start = ForgeSpacing.xxl, end = ForgeSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).background(ForgeColors.surface, RoundedCornerShape(ForgeRadii.sm)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, size = 22.dp, color = iconColor, filled = iconFilled)
        }
        Column(Modifier.weight(1f)) {
            Text(label, ForgeType.heading, color = labelColor, maxLines = 1)
            if (hint != null) Text(hint, hintStyle, Modifier.padding(top = 2.dp), maxLines = 1)
        }
        if (onPlay != null) IconButton("play_arrow", "Lire $label", onPlay, color = ForgeColors.accentIcon)
    }
}
