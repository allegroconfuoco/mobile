package com.callmetrinity.fuoco.ui.player

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.library.UNKNOWN_ALBUM
import com.callmetrinity.fuoco.library.albumArtistOf
import com.callmetrinity.fuoco.player.PlayerState
import com.callmetrinity.fuoco.player.QueueSource
import com.callmetrinity.fuoco.player.Repeat
import com.callmetrinity.fuoco.player.SleepTimer
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.Ui
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.MenuRow
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.addTo
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.delay

/** Ligne de l'artiste, avec les boutons. */
private val ArtistHeight = 48.dp

/** Place gardée sous le feu : deux lignes de titre, l'artiste et un peu d'air. */
private val TitleHeight = 136.dp

/** Lecteur plein écran, par-dessus toute l'app. N'existe que s'il est ouvert ou en train de bouger. */
@Composable
fun PlayerOverlay() {
    val ui = LocalUi.current
    val sheet = ui.playerSheet
    BackHandler(enabled = sheet.isOpen, onBack = sheet::close)
    Box(Modifier.fillMaxSize().onSizeChanged { sheet.height = it.height.coerceAtLeast(1) }) {
        if (sheet.isVisible) {
            val state by ui.player.state.collectAsStateWithLifecycle()
            val track = state.current
            if (track != null) {
                Box(Modifier.graphicsLayer { translationY = (1f - sheet.progress) * size.height }) {
                    PlayerScreen(ui, state, track)
                }
            }
        }
        AnimatedVisibility(
            sheet.isQueueOpen,
            enter = slideInVertically(spring(Spring.DampingRatioNoBouncy, 380f)) { it },
            exit = slideOutVertically(spring(Spring.DampingRatioNoBouncy, 380f)) { it },
        ) {
            BackHandler { sheet.isQueueOpen = false }
            QueueScreen(onClose = { sheet.isQueueOpen = false })
        }
    }
}

@Composable
private fun PlayerScreen(ui: Ui, state: PlayerState, track: Track) {
    val player = ui.player
    val sheet = ui.playerSheet
    Column(
        Modifier
            .fillMaxSize()
            .background(ForgeColors.background)
            // Absorbe les taps qui passeraient à l'écran du dessous.
            .clickable(interactionSource = null, indication = null) {}
            .dragsPlayer(sheet)
            .systemBarsPadding(),
    ) {
        // Au-dessus des flammes, qui débordent de leur zone.
        Row(Modifier.zIndex(1f).padding(horizontal = ForgeSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            IconButton("expand_more", "Fermer le lecteur", sheet::close, size = 30.dp, box = 48.dp)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val from = sourceLabel(state.source)
                Text((if (from != null) "Lecture depuis" else "En lecture").uppercase(), ForgeType.label.copy(fontSize = 10.sp), color = ForgeColors.textPrimary)
                if (from != null) Text(from, ForgeType.heading.copy(fontSize = 13.sp), Modifier.padding(top = 2.dp), maxLines = 1)
            }
            IconButton("queue_music", "Ouvrir la file d’attente", { sheet.isQueueOpen = true }, box = 48.dp)
        }

        Box(Modifier.weight(1f)) {
            Fire(
                readLevels = player::readLevels,
                isPlaying = state.isPlaying,
                isVisible = !sheet.isQueueOpen,
                modifier = Modifier.fillMaxSize().padding(bottom = TitleHeight),
            )
            // Les titres défilent devant le feu : toute la zone répond au glissement.
            TrackPager(state, player::skipTo) { shown -> TrackTitle(shown, { ui.goTo(shown, state.source) }) }
            // Fond plein : l'artiste passe dessous pendant le glissement.
            Row(Modifier.align(Alignment.BottomEnd).background(ForgeColors.background).padding(end = ForgeSpacing.md)) {
                HeartButton(track.id, size = 26.dp, box = ArtistHeight)
                IconButton("add", "Ajouter à une playlist", { ui.addTo(listOf(track)) }, size = 28.dp, box = ArtistHeight)
            }
        }

        Box(Modifier.padding(horizontal = ForgeSpacing.xxl).padding(top = ForgeSpacing.md)) { SeekBar(player, state) }
        Controls(ui, state)
        Footer(ui, state)
    }
}

/** Titre et artiste au pied du feu. L'artiste laisse la place aux boutons, qui eux ne défilent pas. */
@Composable
private fun TrackTitle(track: Track, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "Aller à l’album ou à l’artiste", onClick = onClick)
                .padding(horizontal = ForgeSpacing.xxl),
        ) {
            Text(track.title, ForgeType.display.copy(fontSize = 34.sp, lineHeight = 38.sp), maxLines = 2)
            Box(Modifier.height(ArtistHeight).padding(end = ArtistHeight * 2), contentAlignment = Alignment.CenterStart) {
                Text(track.displayArtist, ForgeType.heading.copy(fontSize = 18.sp), color = ForgeColors.accentLabel, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Controls(ui: Ui, state: PlayerState) {
    val player = ui.player
    Row(
        Modifier.fillMaxWidth().padding(horizontal = ForgeSpacing.lg).padding(top = ForgeSpacing.lg),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            "shuffle",
            if (state.shuffle) "Désactiver la lecture aléatoire" else "Lecture aléatoire",
            { player.setShuffle(!state.shuffle) },
            size = 24.dp,
            box = 48.dp,
            color = if (state.shuffle) ForgeColors.accent else ForgeColors.textSecondary,
        )
        IconButton("skip_previous", "Piste précédente", player::previous, size = 38.dp, box = 48.dp)
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(ForgeColors.accent)
                .clickable(role = Role.Button, onClick = player::togglePlay)
                .semantics { contentDescription = if (state.isPlaying) "Mettre en pause" else "Lire" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (state.isPlaying) "pause" else "play_arrow", size = 38.dp, color = ForgeColors.onAccent)
        }
        IconButton("skip_next", "Piste suivante", player::next, size = 38.dp, box = 48.dp)
        IconButton(
            if (state.repeat == Repeat.Track) "repeat_one" else "repeat",
            repeatLabel(state.repeat),
            { player.setRepeat(state.repeat.next()) },
            size = 24.dp,
            box = 48.dp,
            color = if (state.repeat == Repeat.Off) ForgeColors.textSecondary else ForgeColors.accent,
        )
    }
}

fun repeatLabel(repeat: Repeat): String = when (repeat) {
    Repeat.Off -> "Répétition désactivée"
    Repeat.Queue -> "Répéter la file"
    Repeat.Track -> "Répéter la piste"
}

@Composable
private fun Footer(ui: Ui, state: PlayerState) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(horizontal = ForgeSpacing.md, vertical = ForgeSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val timer = timerLabel(state.sleepTimer)
        Row(
            Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Minuteur de sommeil") { ui.chooseSleepTimer(state.sleepTimer != null) }
                .semantics { if (timer == null) contentDescription = "Minuteur de sommeil" }
                .padding(ForgeSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon("timer", size = 22.dp, color = if (timer == null) ForgeColors.textSecondary else ForgeColors.accent)
            if (timer != null) Text(timer, ForgeType.body.copy(fontSize = 11.sp), color = ForgeColors.accent)
        }
        val next = state.neighbor(1)?.let(state.queue::get)
        if (next != null) {
            Column(
                Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClickLabel = "Ouvrir la file") { ui.playerSheet.isQueueOpen = true }
                    .padding(ForgeSpacing.sm),
                horizontalAlignment = Alignment.End,
            ) {
                Text("À SUIVRE", ForgeType.label.copy(fontSize = 9.5.sp), color = ForgeColors.textMuted)
                Text("${next.title} · ${next.displayArtist}", ForgeType.body.copy(fontSize = 12.sp), Modifier.padding(top = 2.dp), maxLines = 1)
            }
        }
    }
}

@Composable
private fun timerLabel(timer: SleepTimer?): String? = when (timer) {
    null -> null
    SleepTimer.EndOfTrack -> "fin de piste"
    is SleepTimer.At -> {
        val minutes by produceState(minutesLeft(timer), timer) {
            while (true) {
                value = minutesLeft(timer)
                delay(1_000)
            }
        }
        "$minutes min"
    }
}

private fun minutesLeft(timer: SleepTimer.At): Long =
    ((timer.endsAt - SystemClock.elapsedRealtime() + 59_999) / 60_000).coerceAtLeast(1)

private fun sourceLabel(source: QueueSource?): String? = when (source) {
    null -> null
    is QueueSource.Playlist -> source.name
    is QueueSource.Album -> source.title
    is QueueSource.Artist -> source.name
    QueueSource.Favorites -> "Favoris"
    QueueSource.Recent -> "Récemment ajoutés"
    QueueSource.SoundMap -> "Carte sonore"
}

private fun Ui.chooseSleepTimer(isActive: Boolean) = overlays.sheet("Minuteur de sommeil") {
    fun choose(message: String, action: () -> Unit) {
        action()
        overlays.closeSheet()
        toast(message, "timer")
    }
    for (minutes in listOf(15, 30, 45, 60)) {
        MenuRow("timer", "Dans $minutes minutes", { choose("Lecture coupée dans $minutes min") { player.startSleepTimer(minutes) } })
    }
    MenuRow("music_off", "À la fin de la piste", { choose("Lecture coupée à la fin de la piste", player::sleepAtEndOfTrack) })
    if (isActive) {
        MenuRow("close", "Désactiver", { choose("Minuteur désactivé", player::cancelSleepTimer) }, labelColor = ForgeColors.accentLabel)
    }
}

/** « Aller à » : d'où vient la file, puis l'album et les artistes du morceau. */
private fun Ui.goTo(track: Track, source: QueueSource?) {
    val library = app.library.library.value
    val targets = buildList {
        when (source) {
            is QueueSource.Playlist ->
                if (app.playlists.playlists.value.orEmpty().any { it.id == source.id }) {
                    add(Triple("queue_music", "Playlist « ${source.name} »", Screen.Playlist(source.id)))
                }
            QueueSource.Favorites -> add(Triple("favorite", "Favoris", Screen.Favorites))
            QueueSource.Recent -> add(Triple("history", "Récemment ajoutés", Screen.Recent))
            QueueSource.SoundMap -> add(Triple("travel_explore", "Carte sonore", Screen.SoundMap))
            else -> {}
        }
        if (track.displayAlbum != UNKNOWN_ALBUM) {
            add(Triple("album", "Album « ${track.displayAlbum} »", Screen.Album(albumArtistOf(track), track.displayAlbum)))
        }
        library.artistIndex.pagesFor(track).forEach { add(Triple("person", it, Screen.Artist(it))) }
    }
    overlays.sheet("Aller à") {
        for ((icon, label, screen) in targets) {
            MenuRow(icon, label, onClick = {
                overlays.closeSheet()
                playerSheet.close()
                nav.open(screen)
            })
        }
    }
}
