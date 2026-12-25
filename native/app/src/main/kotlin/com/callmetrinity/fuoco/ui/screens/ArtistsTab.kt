package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Album
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.Tab
import com.callmetrinity.fuoco.ui.components.Cover
import com.callmetrinity.fuoco.ui.components.SegmentedControl
import com.callmetrinity.fuoco.ui.components.TabHeader
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.hintStyle
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType

@Composable
fun ArtistsTab() {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    var showAlbums by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val grid = rememberLazyGridState()
    LaunchedEffect(Unit) {
        ui.nav.reselected.collect {
            if (it == Tab.Artists) if (showAlbums) grid.animateScrollToItem(0) else list.animateScrollToItem(0)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            if (showAlbums) "Albums" else "Artistes",
            if (showAlbums) countLabel(library.albums.size, "album") else countLabel(library.artists.size, "artiste"),
        )
        if (library.visible.isEmpty()) {
            LibraryGate()
            return@Column
        }
        SegmentedControl(listOf(false to "Artistes", true to "Albums"), showAlbums, { showAlbums = it })
        if (showAlbums) {
            LazyVerticalGrid(
                GridCells.Fixed(2),
                Modifier.weight(1f),
                grid,
                contentPadding = PaddingValues(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(ForgeSpacing.xl),
            ) {
                items(library.albums, key = { it.key }) { album ->
                    AlbumTile(album) { ui.nav.open(Screen.Album(album.artist, album.title)) }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(bottom = ForgeSpacing.xxl)) {
                items(library.artists, key = { it.name }) { artist ->
                    EntityRow(
                        "person", artist.name,
                        "${countLabel(artist.trackCount, "titre")} · ${countLabel(artist.albumCount, "album")}",
                        artist.artworkUri,
                    ) { ui.nav.open(Screen.Artist(artist.name)) }
                }
            }
        }
    }
}

@Composable
private fun AlbumTile(album: Album, onClick: () -> Unit) {
    Column(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Cover(album.artworkUri, album.title + album.artist, Modifier.fillMaxWidth().aspectRatio(1f), "album", 44.dp)
        Text(album.title, ForgeType.heading.copy(fontSize = 14.sp), Modifier.padding(top = ForgeSpacing.sm), maxLines = 1)
        Text("${album.artist} · ${countLabel(album.trackCount, "titre")}", hintStyle, Modifier.padding(top = 2.dp), maxLines = 1)
    }
}

/** Ligne menant à un artiste, un album ou une playlist. */
@Composable
fun EntityRow(icon: String, title: String, hint: String, artworkUri: String?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = ForgeSpacing.xxl, end = ForgeSpacing.lg, top = ForgeSpacing.md, bottom = ForgeSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(artworkUri, title, Modifier.size(44.dp), icon)
        Column(Modifier.weight(1f)) {
            Text(title, ForgeType.heading, maxLines = 1)
            Text(hint, hintStyle, Modifier.padding(top = 2.dp), maxLines = 1)
        }
        Icon("chevron_right", size = 22.dp, color = ForgeColors.textMuted)
    }
}
