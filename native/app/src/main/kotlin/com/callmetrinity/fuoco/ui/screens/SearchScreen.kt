package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Album
import com.callmetrinity.fuoco.library.Artist
import com.callmetrinity.fuoco.library.Library
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.library.filterAlbums
import com.callmetrinity.fuoco.library.filterArtists
import com.callmetrinity.fuoco.library.filterTracks
import com.callmetrinity.fuoco.library.foldKey
import com.callmetrinity.fuoco.library.normalizeForSearch
import com.callmetrinity.fuoco.playlists.Playlist
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.SearchField
import com.callmetrinity.fuoco.ui.components.SectionLabel
import com.callmetrinity.fuoco.ui.components.SelectionBar
import com.callmetrinity.fuoco.ui.components.SelectionFooter
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.TextButton
import com.callmetrinity.fuoco.ui.components.TrackRow
import com.callmetrinity.fuoco.ui.components.rememberTrackActions
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PREVIEW = 4

@Immutable
private class Results(
    val query: String,
    val artists: List<Artist>,
    val albums: List<Album>,
    val playlists: List<Playlist>,
    val tracks: List<Track>,
) {
    val isEmpty get() = artists.isEmpty() && albums.isEmpty() && playlists.isEmpty() && tracks.isEmpty()
}

private fun search(query: String, library: Library, playlists: List<Playlist>): Results? {
    val needle = normalizeForSearch(query)
    if (needle.isEmpty()) return null
    return Results(
        query = query.trim(),
        artists = filterArtists(library.artists, query),
        albums = filterAlbums(library.albums, query),
        playlists = playlists.filter { needle in foldKey(it.name) },
        tracks = filterTracks(library.visible, query),
    )
}

@Composable
fun SearchScreen() {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val playlists by ui.app.playlists.playlists.collectAsStateWithLifecycle()
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val results by produceState<Results?>(null, query.text, library, playlists) {
        value = withContext(Dispatchers.Default) { search(query.text, library, playlists.orEmpty()) }
    }
    val found = results
    val tracks = found?.tracks.orEmpty()
    val actions = rememberTrackActions(tracks)
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (query.text.isEmpty()) focus.requestFocus() }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) focusManager.clearFocus() }
    val open = { screen: Screen ->
        focusManager.clearFocus()
        ui.nav.open(screen)
    }
    var showAllArtists by remember(query.text) { mutableStateOf(false) }
    var showAllAlbums by remember(query.text) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.padding(start = ForgeSpacing.md, end = ForgeSpacing.xxl, top = ForgeSpacing.xs, bottom = ForgeSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton("arrow_back", "Retour", ui.nav::back)
            SearchField(query, { query = it }, "Titres, artistes, albums, playlists", Modifier.weight(1f).focusRequester(focus))
        }
        if (actions.isActive) SelectionBar(actions)
        when {
            found == null -> StateMessage("search", "Cherche un titre, un artiste, un album ou une playlist.", Modifier.weight(1f).align(Alignment.CenterHorizontally))
            found.isEmpty -> StateMessage("music_off", "Aucun résultat pour « ${found.query} »", Modifier.weight(1f).align(Alignment.CenterHorizontally))
            else -> LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(bottom = ForgeSpacing.xxl)) {
                section("Artistes", found.artists, showAllArtists, { showAllArtists = true }, { it.name }) {
                    EntityRow("person", it.name, countLabel(it.trackCount, "titre"), it.artworkUri) { open(Screen.Artist(it.name)) }
                }
                section("Albums", found.albums, showAllAlbums, { showAllAlbums = true }, { it.key }) {
                    EntityRow("album", it.title, it.artist, it.artworkUri) { open(Screen.Album(it.artist, it.title)) }
                }
                section("Playlists", found.playlists, true, {}, { it.id }) {
                    EntityRow("queue_music", it.name, countLabel(it.trackCount, "titre"), null) { open(Screen.Playlist(it.id)) }
                }
                if (tracks.isNotEmpty()) item("title:tracks") { SectionLabel("Titres · ${tracks.size}") }
                itemsIndexed(tracks, key = { _, track -> track.id }, contentType = { _, _ -> "track" }) { index, track ->
                    TrackRow(track, actions, onPlay = {
                        focusManager.clearFocus()
                        ui.player.play(tracks, index, "search")
                    })
                }
            }
        }
        SelectionFooter(actions)
    }
}

private fun <T> LazyListScope.section(
    title: String,
    values: List<T>,
    showAll: Boolean,
    onShowAll: () -> Unit,
    keyOf: (T) -> String,
    row: @Composable (T) -> Unit,
) {
    if (values.isEmpty()) return
    item("title:$title") { SectionLabel(title) }
    val shown = if (showAll) values else values.take(PREVIEW)
    items(shown.size, key = { "$title:${keyOf(shown[it])}" }, contentType = { "entity" }) { row(shown[it]) }
    if (shown.size < values.size) {
        item("more:$title") { TextButton("Voir tout (${values.size})", onShowAll, Modifier.padding(horizontal = ForgeSpacing.md)) }
    }
}
