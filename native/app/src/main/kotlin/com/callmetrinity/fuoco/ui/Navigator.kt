package com.callmetrinity.fuoco.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Tab(val label: String, val icon: String) {
    Tracks("Morceaux", "music_note"),
    Playlists("Playlists", "queue_music"),
    Artists("Artistes", "person"),
    Plays("Écoutes", "graphic_eq"),
}

/** Les écrans empilés au-dessus d'un onglet. */
@Serializable
sealed interface Screen {
    @Serializable data object Search : Screen
    @Serializable data object Favorites : Screen
    @Serializable data object Recent : Screen
    @Serializable data object History : Screen
    @Serializable data object Settings : Screen
    @Serializable data object LibrarySettings : Screen
    @Serializable data object Account : Screen
    @Serializable data object Assistant : Screen
    @Serializable data object SoundMap : Screen
    @Serializable data class Album(val artist: String, val title: String) : Screen
    @Serializable data class Artist(val name: String) : Screen
    @Serializable data class Playlist(val id: String) : Screen
    @Serializable data class PlaylistAdd(val id: String) : Screen
}

@Stable
class Navigator(tab: Tab = Tab.Tracks, stack: List<Screen> = emptyList()) {
    var tab by mutableStateOf(tab)
        private set
    var stack by mutableStateOf(stack)
        private set

    private val _reselected = MutableSharedFlow<Tab>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Onglet déjà affiché et touché de nouveau : sa liste remonte en haut. */
    val reselected: SharedFlow<Tab> = _reselected.asSharedFlow()

    val canGoBack: Boolean get() = stack.isNotEmpty() || tab != Tab.Tracks

    /** Un double tap n'empile pas deux fois le même écran. */
    fun open(screen: Screen) {
        if (stack.lastOrNull() != screen) stack = stack + screen
    }

    fun back() {
        if (stack.isNotEmpty()) stack = stack.dropLast(1) else tab = Tab.Tracks
    }

    fun select(selected: Tab) {
        if (stack.isEmpty() && selected == tab) _reselected.tryEmit(selected)
        stack = emptyList()
        tab = selected
    }
}

private val navigatorSaver = listSaver<Navigator, String>(
    save = { listOf(it.tab.name, Json.encodeToString(it.stack)) },
    restore = { (tab, stack) -> Navigator(Tab.valueOf(tab), Json.decodeFromString(stack)) },
)

@Composable
fun rememberNavigator(): Navigator = rememberSaveable(saver = navigatorSaver) { Navigator() }
