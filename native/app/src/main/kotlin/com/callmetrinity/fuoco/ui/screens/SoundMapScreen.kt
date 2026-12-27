package com.callmetrinity.fuoco.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.player.QueueSource
import com.callmetrinity.fuoco.soundmap.MapPoint
import com.callmetrinity.fuoco.soundmap.SoundMap
import com.callmetrinity.fuoco.soundmap.SoundMapState
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.components.PrimaryButton
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TopBar
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.map.EmberSky
import com.callmetrinity.fuoco.ui.map.MapCamera
import com.callmetrinity.fuoco.ui.map.Trace
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeRadii
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.launch

/** En dessous, un tracé n'aurait rien à choisir. */
private const val MIN_TITLES = 3

@Composable
fun SoundMapScreen() {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val state by ui.app.soundMap.state.collectAsStateWithLifecycle()
    LaunchedEffect(library.visible) { ui.app.soundMap.refresh() }

    val screen = if (state.isListening) Modifier.keepScreenOn() else Modifier
    Column(screen.fillMaxSize()) {
        // Une carte refaite avec de nouveaux titres attend la fin du tracé pour s'afficher.
        val held = remember { arrayOfNulls<Trace>(1) }
        if (held[0]?.isActive != true && held[0]?.map !== state.map) held[0] = state.map?.let(::Trace)
        val trace = held[0]
        val map = trace?.map
        val isWaiting = state.isListening && (map == null || state.total > map.points.size)
        BackHandler(enabled = trace?.isActive == true) { trace?.clear() }
        TopBar(
            title = when (trace?.phase) {
                Trace.Phase.Armed, Trace.Phase.Drawing -> "Trace au doigt"
                Trace.Phase.Burning, Trace.Phase.Done -> countLabel(trace.lit, "titre")
                else -> "Carte sonore"
            },
            onBack = if (trace?.isActive == true) trace::clear else null,
        ) {
            if (trace != null && !isWaiting && trace.map.points.size >= MIN_TITLES) {
                when (trace.phase) {
                    Trace.Phase.Off -> TextAction("Tracer", trace::arm)
                    Trace.Phase.Done -> TextAction("Refaire", trace::arm)
                    else -> TextAction("Annuler", trace::clear)
                }
            }
        }
        when {
            library.isLoaded && library.visible.isEmpty() -> StateMessage("library_music", "Aucun titre sur l’appareil.")
            // La première fois, on attend tout : une carte faite sur trois morceaux ne voudrait rien dire.
            isWaiting -> Listening(state)
            map != null && trace != null -> Sky(map, trace, state)
            state.isSettled -> StateMessage("music_off", "Aucun titre n’a pu être écouté.")
        }
    }
}

@Composable
private fun Listening(state: SoundMapState) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.spacedBy(ForgeSpacing.lg, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Fuoco écoute ta musique", ForgeType.title, align = TextAlign.Center)
        Progress(state, Modifier.fillMaxWidth())
        Text("${state.done} sur ${state.total}", ForgeType.heading, color = ForgeColors.accentLabel)
        Text(
            "Quelques minutes, une seule fois. Tout se passe sur le téléphone. Tu peux quitter cet écran : l’écoute continue tant que l’app reste ouverte, et reprend sinon.",
            ForgeType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
            align = TextAlign.Center,
        )
    }
}

@Composable
private fun Progress(state: SoundMapState, modifier: Modifier) {
    val share = state.done / state.total.coerceAtLeast(1).toFloat()
    Box(
        modifier.height(3.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f) }.drawBehind {
            drawRect(ForgeColors.borderStrong)
            drawRect(ForgeColors.accent, size = Size(size.width * share, size.height))
        },
    )
}

@Composable
private fun Sky(map: SoundMap, trace: Trace, state: SoundMapState) {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val camera = rememberSaveable(saver = MapCamera.Saver) { MapCamera() }
    val player by ui.player.state.collectAsStateWithLifecycle()
    val source = remember { QueueSource.SoundMap }

    fun play(point: MapPoint) {
        // La file continue avec ses voisins, du plus proche au plus lointain.
        val tracks = listOf(point.track) + point.neighbors.map { map.points[it].track }
        ui.player.play(tracks, 0, "sound-map", source)
    }

    Box(Modifier.fillMaxSize()) {
        EmberSky(
            map = map,
            camera = camera,
            trace = trace,
            currentId = player.current?.id,
            isPlaying = player.isPlaying,
            isVisible = !ui.playerSheet.isOpen,
            readLevels = ui.player::readLevels,
            onTap = ::play,
            onTraceMissed = { ui.toast("Trace un chemin plus long, à travers les braises", "warning") },
            modifier = Modifier.fillMaxSize(),
        )
        if (state.isListening) {
            val news = if (state.total > 1) "${state.total} nouveaux titres" else "un nouveau titre"
            Text("Écoute de $news", ForgeType.body, Modifier.align(Alignment.TopCenter).padding(top = 40.dp))
        }
        var panelHeight by remember { mutableIntStateOf(0) }
        val isDone = trace.phase == Trace.Phase.Done
        LaunchedEffect(isDone, panelHeight) { camera.cover(if (isDone) panelHeight.toFloat() else 0f) }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.End) {
            if (camera.isZoomed) {
                Box(
                    Modifier
                        .padding(ForgeSpacing.lg)
                        .height(44.dp)
                        .clip(RoundedCornerShape(ForgeRadii.pill))
                        .background(ForgeColors.surface)
                        .clickable(role = Role.Button) { scope.launch { camera.showAll() } }
                        .padding(horizontal = ForgeSpacing.xl),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Tout voir", ForgeType.heading, color = ForgeColors.accentLabel)
                }
            }
            AnimatedVisibility(
                isDone,
                Modifier.onSizeChanged { panelHeight = it.height },
                enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 2 },
                exit = fadeOut(tween(120)),
            ) {
                RoutePanel(trace.route.map { map.points[it].track }, onDone = trace::clear)
            }
        }
    }

    // Un petit cran sous le doigt pour chaque morceau qui s'embrase.
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(trace) {
        snapshotFlow { trace.lit }.collect { if (it > 0) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
    }
}

/** Ce qu'on fait d'un tracé. */
@Composable
private fun RoutePanel(route: List<Track>, onDone: () -> Unit) {
    val ui = LocalUi.current
    // Garde son contenu pendant qu'il disparaît, une fois le tracé effacé.
    val tracks = remember { route }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(ForgeSpacing.lg)
            .clip(RoundedCornerShape(ForgeRadii.lg))
            .background(ForgeColors.surface)
            .clickable(interactionSource = null, indication = null) {}
            .padding(ForgeSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(ForgeSpacing.lg),
    ) {
        Text("De « ${tracks.first().title} » à « ${tracks.last().title} »", ForgeType.heading, maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md)) {
            PrimaryButton("Écouter", { ui.player.play(tracks, 0, "sound-map", QueueSource.SoundMap) }, Modifier.weight(1f), outlined = true)
            PrimaryButton("Créer la playlist", {
                ui.overlays.prompt("Nouvelle playlist", "Créer") { name ->
                    ui.scope.launch {
                        val id = ui.app.playlists.create(name, tracks.map { it.id })
                        onDone()
                        ui.nav.open(Screen.Playlist(id))
                    }
                }
            }, Modifier.weight(1.6f))
        }
    }
}

@Composable
private fun TextAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(ForgeRadii.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = ForgeSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, ForgeType.heading, color = ForgeColors.accentLabel)
    }
}
