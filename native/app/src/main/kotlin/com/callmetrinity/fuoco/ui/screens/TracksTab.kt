package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.TrackSort
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Tab
import com.callmetrinity.fuoco.ui.components.MenuRow
import com.callmetrinity.fuoco.ui.components.SelectionBar
import com.callmetrinity.fuoco.ui.components.SelectionFooter
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.TabHeader
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TrackRow
import com.callmetrinity.fuoco.ui.components.rememberTrackActions
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.launch

private val TrackSort.label
    get() = when (this) {
        TrackSort.Title -> "Titre"
        TrackSort.Artist -> "Artiste"
        TrackSort.Recent -> "Ajouts récents"
    }

private val TrackSort.icon
    get() = when (this) {
        TrackSort.Title -> "sort"
        TrackSort.Artist -> "person"
        TrackSort.Recent -> "history"
    }

@Composable
fun TracksTab() {
    val ui = LocalUi.current
    val library = ui.app.library
    val tracks by library.sortedTracks.collectAsStateWithLifecycle()
    val sort by library.sort.collectAsStateWithLifecycle()
    val isScanning by library.isScanning.collectAsStateWithLifecycle()
    val shown = tracks.orEmpty()
    val actions = rememberTrackActions(shown)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        ui.nav.reselected.collect { if (it == Tab.Tracks) list.animateScrollToItem(0) }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader(
            "Morceaux",
            when {
                isScanning -> "Mise à jour…"
                shown.isEmpty() -> "Musique locale"
                else -> "${countLabel(shown.size, "titre")} sur l’appareil"
            },
        )
        if (shown.isEmpty()) {
            LibraryGate()
            return@Column
        }
        if (actions.isActive) {
            SelectionBar(actions)
        } else {
            Row(
                Modifier.fillMaxWidth().height(40.dp).padding(start = ForgeSpacing.md, end = ForgeSpacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolbarButton(sort.label, "sort", ForgeColors.textSecondary) {
                    ui.overlays.sheet("Trier les morceaux") {
                        for (option in TrackSort.entries) {
                            MenuRow(option.icon, option.label, onClick = {
                                library.setSort(option)
                                ui.overlays.closeSheet()
                                scope.launch { list.scrollToItem(0) }
                            }) {
                                if (option == sort) Icon("check", size = 20.dp, color = ForgeColors.accent)
                            }
                        }
                    }
                }
                ToolbarButton("Aléatoire", "shuffle", ForgeColors.accentLabel) { ui.player.shuffle(shown, "library") }
            }
        }
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(bottom = ForgeSpacing.xxl)) {
            itemsIndexed(shown, key = { _, track -> track.id }, contentType = { _, _ -> "track" }) { index, track ->
                TrackRow(track, actions, onPlay = { ui.player.play(shown, index, "library") })
            }
        }
        SelectionFooter(actions)
    }
}

@Composable
private fun ToolbarButton(label: String, icon: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(
        Modifier.height(40.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = ForgeSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 18.dp, color = color)
        Text(label, ForgeType.heading.copy(fontSize = 13.sp), color = color, maxLines = 1)
    }
}

/** Pourquoi la bibliothèque est vide, et quoi faire. */
@Composable
fun LibraryGate() {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val isScanning by ui.app.library.isScanning.collectAsStateWithLifecycle()
    val failed by ui.app.library.scanFailed.collectAsStateWithLifecycle()
    val access = ui.audioAccess
    when {
        !access.isGranted && access.isBlocked -> StateMessage(
            "lock",
            "L’accès aux fichiers audio est refusé. Active-le dans les réglages du téléphone pour voir ta musique.",
            action = "Ouvrir les réglages",
            onAction = access::openSettings,
        )
        !access.isGranted -> StateMessage(
            "library_music",
            "Fuoco a besoin d’accéder à tes fichiers audio pour construire ta bibliothèque.",
            action = "Autoriser l’accès",
            onAction = access::request,
        )
        isScanning -> StateMessage("library_music", "Analyse de la bibliothèque…")
        !library.isLoaded -> {}
        failed -> StateMessage("refresh", "Le scan de la bibliothèque a échoué.", action = "Réessayer", onAction = { ui.app.library.scan() })
        library.all.isEmpty() ->
            StateMessage("library_music", "Aucun fichier audio trouvé sur l’appareil.", action = "Relancer le scan", onAction = { ui.app.library.scan() })
        else -> StateMessage("folder", "Tous les morceaux sont masqués. Vérifie les dossiers dans Réglages, Bibliothèque locale.")
    }
}
