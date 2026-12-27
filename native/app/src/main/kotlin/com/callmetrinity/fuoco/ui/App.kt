package com.callmetrinity.fuoco.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.AppContainer
import com.callmetrinity.fuoco.ui.components.LocalNowPlaying
import com.callmetrinity.fuoco.ui.components.NowPlaying
import com.callmetrinity.fuoco.ui.components.PressIndication
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.player.MiniPlayer
import com.callmetrinity.fuoco.ui.player.PlayerOverlay
import com.callmetrinity.fuoco.ui.player.rememberPlayerSheet
import com.callmetrinity.fuoco.ui.screens.AccountScreen
import com.callmetrinity.fuoco.ui.screens.AlbumScreen
import com.callmetrinity.fuoco.ui.screens.ArtistScreen
import com.callmetrinity.fuoco.ui.screens.ArtistsTab
import com.callmetrinity.fuoco.ui.screens.AssistantScreen
import com.callmetrinity.fuoco.ui.screens.FavoritesScreen
import com.callmetrinity.fuoco.ui.screens.HistoryScreen
import com.callmetrinity.fuoco.ui.screens.LibrarySettingsScreen
import com.callmetrinity.fuoco.ui.screens.PlaylistAddScreen
import com.callmetrinity.fuoco.ui.screens.PlaylistScreen
import com.callmetrinity.fuoco.ui.screens.PlaylistsTab
import com.callmetrinity.fuoco.ui.screens.PlaysTab
import com.callmetrinity.fuoco.ui.screens.RecentScreen
import com.callmetrinity.fuoco.ui.screens.SearchScreen
import com.callmetrinity.fuoco.ui.screens.SettingsScreen
import com.callmetrinity.fuoco.ui.screens.SoundMapScreen
import com.callmetrinity.fuoco.ui.screens.TracksTab
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun App(container: AppContainer) {
    val nav = rememberNavigator()
    val overlays = remember { Overlays() }
    val sheet = rememberPlayerSheet()
    val access = rememberAudioAccess()
    val deleter = rememberTrackDeleter()
    val ui = remember(container) { Ui(container, nav, overlays, sheet, access, deleter) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access.refresh() }
    LaunchedEffect(access.isGranted) { if (access.isGranted) container.library.scan() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (access.isGranted) container.library.scanIfStale()
        container.sync.request()
    }
    LaunchedEffect(Unit) {
        container.player.warmUp()
        container.player.errors.collect { overlays.toast("Lecture impossible, piste ignorée", "music_off") }
    }

    val nowPlaying by remember {
        container.player.state.map { NowPlaying(it.current?.id, it.isPlaying) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(NowPlaying(null, false))

    CompositionLocalProvider(LocalUi provides ui, LocalNowPlaying provides nowPlaying, LocalIndication provides PressIndication) {
        Box(Modifier.fillMaxSize().background(ForgeColors.background)) {
            BackHandler(enabled = nav.canGoBack, onBack = nav::back)
            Column(Modifier.fillMaxSize().imePadding()) {
                Box(Modifier.weight(1f)) { Destinations(nav) }
                BottomChrome(nav)
            }
            PlayerOverlay()
            // Au-dessus des onglets et du mini-lecteur, ou des commandes du lecteur ouvert.
            OverlayHost(overlays, toastOffset = if (sheet.isOpen && !sheet.isQueueOpen) 348.dp else 136.dp)
            UpdatePrompt()
        }
        NotificationPermission(container.player)
    }
}

/** Un onglet, ou l'écran empilé le plus haut. */
private data class Destination(val tab: Tab, val depth: Int, val screen: Screen?) {
    val key get() = if (screen == null) tab.name else "$depth:$screen"
}

@Composable
private fun Destinations(nav: Navigator) {
    val states = rememberSaveableStateHolder()
    val destination = Destination(nav.tab, nav.stack.size, nav.stack.lastOrNull())
    val open = nav.stack.mapIndexed { i, screen -> Destination(nav.tab, i + 1, screen).key }

    // Un écran quitté est oublié : rouvert, il repart du haut. Les onglets, eux, gardent leur place.
    val previous = remember { mutableSetOf<String>() }
    LaunchedEffect(open) {
        (previous - open.toSet()).forEach(states::removeState)
        previous.clear()
        previous += open
    }

    AnimatedContent(
        targetState = destination,
        contentKey = { it.key },
        transitionSpec = {
            val forward = targetState.depth - initialState.depth
            if (forward == 0) {
                fadeIn(tween(120)) togetherWith fadeOut(tween(80))
            } else {
                val from = if (forward > 0) 1 else -1
                (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { from * it / 8 }) togetherWith
                    (fadeOut(tween(120)) + slideOutHorizontally(tween(220)) { -from * it / 8 })
            }
        },
        label = "destination",
    ) { shown ->
        states.SaveableStateProvider(shown.key) {
            Box(Modifier.fillMaxSize().background(ForgeColors.background)) {
                if (shown.screen != null) ScreenContent(shown.screen) else TabContent(shown.tab)
            }
        }
    }
}

@Composable
private fun TabContent(tab: Tab) = when (tab) {
    Tab.Tracks -> TracksTab()
    Tab.Playlists -> PlaylistsTab()
    Tab.Artists -> ArtistsTab()
    Tab.Plays -> PlaysTab()
}

@Composable
private fun ScreenContent(screen: Screen) = when (screen) {
    Screen.Search -> SearchScreen()
    Screen.Favorites -> FavoritesScreen()
    Screen.Recent -> RecentScreen()
    Screen.History -> HistoryScreen()
    Screen.Settings -> SettingsScreen()
    Screen.LibrarySettings -> LibrarySettingsScreen()
    Screen.Account -> AccountScreen()
    Screen.Assistant -> AssistantScreen()
    Screen.SoundMap -> SoundMapScreen()
    is Screen.Album -> AlbumScreen(screen.artist, screen.title)
    is Screen.Artist -> ArtistScreen(screen.name)
    is Screen.Playlist -> PlaylistScreen(screen.id)
    is Screen.PlaylistAdd -> PlaylistAddScreen(screen.id)
}

/** Mini-lecteur et onglets, sur tous les écrans. Ils s'effacent devant le clavier. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BottomChrome(nav: Navigator) {
    if (WindowInsets.isImeVisible) return
    Column(Modifier.background(ForgeColors.surfaceNav)) {
        MiniPlayer()
        BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().height(56.dp)) {
            val width = maxWidth / Tab.entries.size
            val x by animateDpAsState(width * nav.tab.ordinal + (width - 28.dp) / 2, spring(stiffness = 320f), label = "tab")
            Box(Modifier.offset(x = x).size(28.dp, 2.dp).background(ForgeColors.accent))
            Row(Modifier.fillMaxSize()) {
                for (tab in Tab.entries) {
                    val selected = tab == nav.tab
                    val color = if (selected) ForgeColors.accentIcon else ForgeColors.textMuted
                    Column(
                        Modifier
                            .weight(1f)
                            .height(56.dp)
                            .selectable(selected, role = Role.Tab) { nav.select(tab) },
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(tab.icon, color = color)
                        Text(tab.label.uppercase(), ForgeType.tabLabel, color = color, maxLines = 1)
                    }
                }
            }
        }
    }
}
