package com.callmetrinity.fuoco.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.history.Dashboard
import com.callmetrinity.fuoco.history.ExportFormat
import com.callmetrinity.fuoco.history.Period
import com.callmetrinity.fuoco.history.TopEntry
import com.callmetrinity.fuoco.history.TrendBar
import com.callmetrinity.fuoco.ui.DialogAction
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.Tab
import com.callmetrinity.fuoco.ui.components.Cover
import com.callmetrinity.fuoco.ui.components.MenuRow
import com.callmetrinity.fuoco.ui.components.SectionLabel
import com.callmetrinity.fuoco.ui.components.SegmentedControl
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.TabHeader
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.hintStyle
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.formatDuration
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeRadii
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PlaysTab() {
    val ui = LocalUi.current
    var period by rememberSaveable { mutableStateOf(Period.FourWeeks) }
    val dashboard by remember(period) { ui.app.plays.dashboard(period) }.collectAsStateWithLifecycle(null)
    val scroll = rememberScrollState()
    val export = rememberExport()
    LaunchedEffect(Unit) {
        ui.nav.reselected.collect { if (it == Tab.Plays) scroll.animateScrollTo(0) }
    }

    Column(Modifier.fillMaxSize()) {
        TabHeader("Écoutes")
        SegmentedControl(Period.entries.map { it to it.label }, period, { period = it })
        val data = dashboard ?: return@Column
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = ForgeSpacing.xxl)) {
            if (data.plays == 0) {
                StateMessage(
                    "graphic_eq",
                    "Aucune écoute sur cette période. Lance un morceau, tes statistiques apparaîtront ici.",
                    Modifier.fillMaxWidth(),
                )
            } else {
                Statistics(data)
            }
            SectionLabel("Données")
            MenuRow("history", "Historique", { ui.nav.open(Screen.History) }, padding = ForgeSpacing.xxl, hint = "Toutes tes écoutes, jour par jour")
            MenuRow("download", "Exporter mes données", {
                ui.overlays.confirm(
                    "Exporter mes données",
                    "Toutes tes écoutes (y compris retirées, marquées comme telles) dans un fichier à garder où tu veux.",
                    *ExportFormat.entries.map { DialogAction(it.label) { export(it) } }.toTypedArray(),
                )
            }, padding = ForgeSpacing.xxl, hint = "Historique complet en JSON ou CSV")
        }
    }
}

/** Choix de l'emplacement par le système, puis écriture du fichier. */
@Composable
private fun rememberExport(): (ExportFormat) -> Unit {
    val ui = LocalUi.current
    val resolver = LocalContext.current.applicationContext.contentResolver
    val launchers = ExportFormat.entries.associateWith { format ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { uri ->
            if (uri != null) ui.scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    try {
                        val content = ui.app.plays.export(format)
                        resolver.openOutputStream(uri, "wt")?.use { it.write(content.toByteArray()) } != null
                    } catch (_: IOException) {
                        false
                    }
                }
                ui.toast(if (saved) "Historique exporté" else "Échec de l’export", "download")
            }
        }
    }
    return { format -> launchers.getValue(format).launch("fuoco-historique.${format.extension}") }
}

@Composable
private fun ColumnScope.Statistics(data: Dashboard) {
    val ui = LocalUi.current
    Row(Modifier.padding(horizontal = ForgeSpacing.xxl).padding(top = ForgeSpacing.md), horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md)) {
        Tile("Temps d’écoute", formatDuration(data.playedMs), Modifier.weight(1.4f))
        Tile("Écoutes", data.plays.toString(), Modifier.weight(1f))
        Tile("Titres", data.uniqueTracks.toString(), Modifier.weight(1f))
    }
    Row(Modifier.padding(horizontal = ForgeSpacing.xxl).padding(top = ForgeSpacing.md), horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md)) {
        Tile("Titres passés", "${data.skipped * 100 / data.plays} %", Modifier.weight(1f))
        if (data.discovered != null) {
            Tile("Découvertes", "${data.discovered * 100 / data.uniqueTracks.coerceAtLeast(1)} %", Modifier.weight(1f))
        }
    }
    SectionLabel("Tendance")
    TrendChart(data.trend)
    SectionLabel("Top titres")
    data.tracks.forEachIndexed { i, entry ->
        TopRow(i + 1, entry, cover = true, onClick = {
            val track = entry.trackId?.let(ui.app.library.library.value.byId::get)
            if (track == null) ui.toast("Fichier introuvable sur cet appareil", "music_off") else ui.player.play(listOf(track), 0, "stats")
        })
    }
    if (data.artists.isNotEmpty()) SectionLabel("Top artistes")
    data.artists.forEachIndexed { i, entry -> TopRow(i + 1, entry) }
    if (data.albums.isNotEmpty()) SectionLabel("Top albums")
    data.albums.forEachIndexed { i, entry -> TopRow(i + 1, entry) }
    SectionLabel("Habitudes")
    HabitsChart(data.habits)
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Column(modifier.background(ForgeColors.surface, RoundedCornerShape(ForgeRadii.md)).padding(ForgeSpacing.lg)) {
        Text(value, ForgeType.heading.copy(fontSize = 19.sp), maxLines = 1)
        Text(label, hintStyle.copy(fontSize = 11.sp), Modifier.padding(top = 2.dp), maxLines = 1)
    }
}

@Composable
private fun TrendChart(bars: List<TrendBar>) {
    if (bars.isEmpty()) return
    val max = bars.maxOf { it.playedMs }.coerceAtLeast(1)
    Column(Modifier.padding(horizontal = ForgeSpacing.xxl)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .semantics { contentDescription = "Temps d’écoute, maximum ${formatDuration(max)}" }
                .drawBehind {
                    val slot = size.width / bars.size
                    bars.forEachIndexed { i, bar ->
                        if (bar.playedMs > 0) {
                            val height = (size.height * bar.playedMs / max).coerceAtLeast(3.dp.toPx())
                            drawRect(ForgeColors.accent, Offset(i * slot, size.height - height), Size(slot * 0.8f, height))
                        }
                    }
                },
        )
        Row(Modifier.fillMaxWidth().padding(top = ForgeSpacing.xs), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(bars.first().label, hintStyle.copy(fontSize = 10.sp))
            Text(bars.last().label, hintStyle.copy(fontSize = 10.sp))
        }
    }
}

@Composable
private fun TopRow(rank: Int, entry: TopEntry, cover: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Lire", onClick = onClick) else Modifier)
            .padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rank.toString(), ForgeType.heading.copy(fontSize = 13.sp), Modifier.width(18.dp), ForgeColors.textMuted, align = TextAlign.Center)
        if (cover) {
            Cover(entry.artworkUri, entry.name + entry.artist.orEmpty(), Modifier.size(40.dp), if (entry.trackId == null) "music_off" else "music_note")
        }
        Column(Modifier.weight(1f)) {
            Text(entry.name, ForgeType.heading.copy(fontSize = 14.sp), maxLines = 1)
            Text(listOfNotNull(entry.artist, countLabel(entry.plays, "écoute")).joinToString(" · "), hintStyle, maxLines = 1)
        }
        Text(formatDuration(entry.playedMs), hintStyle)
    }
}

@Composable
private fun HabitsChart(grid: List<List<Long>>) {
    val max = grid.maxOf { it.max() }.coerceAtLeast(1)
    Column(Modifier.padding(horizontal = ForgeSpacing.xxl), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val small = hintStyle.copy(fontSize = 10.sp)
        grid.forEachIndexed { day, slots ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                Text("LMMJVSD"[day].toString(), small, Modifier.width(14.dp))
                for (value in slots) {
                    val alpha = if (value > 0) 0.15f + 0.85f * value / max else 0.06f
                    Box(Modifier.weight(1f).aspectRatio(1.6f).background(ForgeColors.accent.copy(alpha = alpha), RoundedCornerShape(3.dp)))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) {
            Box(Modifier.width(14.dp))
            repeat(8) { slot -> Text(if (slot % 2 == 0) "${slot * 3}h" else "", small, Modifier.weight(1f)) }
        }
    }
}
