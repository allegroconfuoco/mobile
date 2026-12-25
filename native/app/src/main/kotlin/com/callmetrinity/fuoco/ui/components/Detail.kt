package com.callmetrinity.fuoco.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.player.QueueSource
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeRadii
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType

class HeroCover(val uri: String?, val seed: String, val icon: String, val iconFilled: Boolean = false)

/** Tête d'un écran de détail : pochette, titre, Lire et Aléatoire. */
@Composable
fun DetailHero(
    kind: String,
    title: String,
    meta: String,
    cover: HeroCover,
    tracks: List<Track>,
    context: String,
    source: QueueSource,
    subtitle: String? = null,
) {
    val player = LocalUi.current.player
    Column(Modifier.fillMaxWidth().padding(horizontal = ForgeSpacing.xxl).padding(bottom = ForgeSpacing.lg)) {
        Row(horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Cover(cover.uri, cover.seed, Modifier.size(112.dp), cover.icon, 44.dp, cover.iconFilled, ForgeRadii.lg)
            Column(Modifier.weight(1f)) {
                Text(kind.uppercase(), ForgeType.label, color = ForgeColors.accentLabel)
                Text(title, ForgeType.title.copy(fontSize = 24.sp, lineHeight = 28.sp), Modifier.padding(top = ForgeSpacing.xs).semantics { heading() }, maxLines = 3)
                if (subtitle != null) Text(subtitle, ForgeType.body.copy(fontSize = 14.sp), Modifier.padding(top = ForgeSpacing.xs), maxLines = 1)
                Text(meta, hintStyle, Modifier.padding(top = ForgeSpacing.xs), maxLines = 1)
            }
        }
        if (tracks.isNotEmpty()) {
            Row(Modifier.padding(top = ForgeSpacing.lg), horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md)) {
                PrimaryButton("Lire", { player.play(tracks, 0, context, source) }, Modifier.weight(1f), "play_arrow")
                PrimaryButton("Aléatoire", { player.shuffle(tracks, context, source) }, Modifier.weight(1f), "shuffle", outlined = true)
            }
        }
    }
}

class TrackSection(val key: String, val tracks: List<Track>, val header: (@Composable () -> Unit)? = null)

/** Écran de détail complet : tête, sections de morceaux, sélection. */
@Composable
fun TrackListScreen(
    sections: List<TrackSection>,
    context: String,
    source: QueueSource,
    emptyText: String,
    hero: @Composable (tracks: List<Track>) -> Unit,
    extra: ExtraAction? = null,
    numberOf: ((Track, Int) -> Int)? = null,
    subtitleOf: ((Track) -> String)? = null,
) {
    val player = LocalUi.current.player
    val tracks = remember(sections) { sections.flatMap { it.tracks } }
    val actions = rememberTrackActions(tracks, extra)
    Column(Modifier.fillMaxSize()) {
        if (actions.isActive) SelectionTopBar(actions) else TopBar()
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = ForgeSpacing.xxl)) {
            item(key = "hero") { hero(tracks) }
            if (tracks.isEmpty()) {
                item(key = "empty") {
                    Text(emptyText, ForgeType.body, Modifier.fillMaxWidth().padding(ForgeSpacing.xxl), align = TextAlign.Center)
                }
            }
            var start = 0
            for (section in sections) {
                val first = start
                section.header?.let { header -> item(key = "header:${section.key}", contentType = "header") { header() } }
                itemsIndexed(section.tracks, key = { _, track -> track.id }, contentType = { _, _ -> "track" }) { index, track ->
                    TrackRow(
                        track,
                        actions,
                        onPlay = { player.play(tracks, first + index, context, source) },
                        number = numberOf?.invoke(track, index),
                        subtitle = subtitleOf?.invoke(track),
                    )
                }
                start += section.tracks.size
            }
        }
        SelectionFooter(actions)
    }
}
