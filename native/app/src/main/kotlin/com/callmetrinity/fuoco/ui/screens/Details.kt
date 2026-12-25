package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Album
import com.callmetrinity.fuoco.library.albumArtistOf
import com.callmetrinity.fuoco.library.albumKey
import com.callmetrinity.fuoco.library.buildAlbums
import com.callmetrinity.fuoco.library.groupByDisc
import com.callmetrinity.fuoco.library.tracksForAlbum
import com.callmetrinity.fuoco.library.tracksForArtist
import com.callmetrinity.fuoco.player.QueueSource
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.components.Cover
import com.callmetrinity.fuoco.ui.components.DetailHero
import com.callmetrinity.fuoco.ui.components.ExtraAction
import com.callmetrinity.fuoco.ui.components.HeroCover
import com.callmetrinity.fuoco.ui.components.SectionLabel
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TrackListScreen
import com.callmetrinity.fuoco.ui.components.TrackSection
import com.callmetrinity.fuoco.ui.components.hintStyle
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.launch

@Composable
fun AlbumScreen(artist: String, title: String) {
    val library by LocalUi.current.app.library.library.collectAsStateWithLifecycle()
    val sections = remember(library, artist, title) {
        val discs = groupByDisc(tracksForAlbum(library.visible, albumKey(artist, title)))
        discs.mapIndexed { i, disc ->
            val header: @Composable () -> Unit = { SectionLabel("Disque ${disc.number ?: "?"}") }
            TrackSection("disc-$i", disc.tracks, header.takeIf { discs.size > 1 })
        }
    }
    val source = remember(artist, title) { QueueSource.Album(artist, title) }
    TrackListScreen(
        sections, "album", source, "Album introuvable.",
        hero = { tracks ->
            val cover = HeroCover(tracks.firstNotNullOfOrNull { it.artworkUri }, title + artist, "album")
            DetailHero("Album", title, countLabel(tracks.size, "titre"), cover, tracks, "album", source, artist)
        },
        numberOf = { track, index -> track.trackNo ?: (index + 1) },
        subtitleOf = { track -> track.displayArtist.takeIf { it != albumArtistOf(track) }.orEmpty() },
    )
}

@Composable
fun ArtistScreen(name: String) {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val sections = remember(library, name) {
        val tracks = tracksForArtist(library.visible, library.artistIndex, name)
        buildAlbums(tracks).map { album ->
            TrackSection(album.key, tracksForAlbum(tracks, album.key)) {
                AlbumHeader(album) { ui.nav.open(Screen.Album(album.artist, album.title)) }
            }
        }
    }
    val source = remember(name) { QueueSource.Artist(name) }
    TrackListScreen(
        sections, "artist", source, "Artiste introuvable.",
        hero = { tracks ->
            val cover = HeroCover(tracks.firstNotNullOfOrNull { it.artworkUri }, name, "person")
            val meta = "${countLabel(tracks.size, "titre")} · ${countLabel(sections.size, "album")}"
            DetailHero("Artiste", name, meta, cover, tracks, "artist", source)
        },
        numberOf = { track, index -> track.trackNo ?: (index + 1) },
        subtitleOf = { track -> track.displayArtist.takeIf { it != name }.orEmpty() },
    )
}

@Composable
private fun AlbumHeader(album: Album, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = ForgeSpacing.xxl, end = ForgeSpacing.xxl, top = ForgeSpacing.lg, bottom = ForgeSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(album.artworkUri, album.title, Modifier.size(36.dp), "album", 18.dp)
        Column(Modifier.weight(1f)) {
            Text(album.title, ForgeType.heading.copy(fontSize = 14.sp), color = ForgeColors.accentLabel, maxLines = 1)
            Text(countLabel(album.trackCount, "titre"), hintStyle)
        }
        Icon("chevron_right", size = 20.dp, color = ForgeColors.textMuted)
    }
}

@Composable
fun FavoritesScreen() {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val favorites by ui.app.favorites.ids.collectAsStateWithLifecycle()
    val sections = remember(library, favorites) {
        listOf(TrackSection("favorites", library.resolve(favorites.toList())))
    }
    TrackListScreen(
        sections, "favorites", QueueSource.Favorites,
        "Aucun favori pour l’instant. Touche le « + » d’un titre, puis « Favoris ».",
        hero = { tracks ->
            val cover = HeroCover(null, "favoris", "favorite", iconFilled = true)
            DetailHero("Playlist", "Favoris", countLabel(tracks.size, "titre"), cover, tracks, "favorites", QueueSource.Favorites)
        },
        extra = ExtraAction("favorite_border", "Retirer") { picked ->
            ui.scope.launch { ui.app.favorites.remove(picked.map { it.id }) }
        },
    )
}

@Composable
fun RecentScreen() {
    val library by LocalUi.current.app.library.library.collectAsStateWithLifecycle()
    val sections = remember(library) { listOf(TrackSection("recent", recentTracks(library.visible))) }
    TrackListScreen(
        sections, "recent", QueueSource.Recent, "Aucun titre sur l’appareil.",
        hero = { tracks ->
            val cover = HeroCover(null, "recents", "history")
            DetailHero("Playlist automatique", "Récemment ajoutés", countLabel(tracks.size, "titre"), cover, tracks, "recent", QueueSource.Recent)
        },
    )
}
