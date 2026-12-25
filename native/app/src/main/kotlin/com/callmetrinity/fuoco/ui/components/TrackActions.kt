package com.callmetrinity.fuoco.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Ui
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import kotlinx.coroutines.launch

/** Action propre à un écran, en tête de la barre de sélection (« Retirer » d'une playlist). */
class ExtraAction(val icon: String, val label: String, val onClick: (List<Track>) -> Unit)

/** Actions sur les morceaux d'une liste, seuls ou sélectionnés à plusieurs. */
@Stable
class TrackActions(private val ui: Ui, selection: MutableState<Set<String>?>) {
    private var selected by selection
    internal var tracks by mutableStateOf(emptyList<Track>())
    internal var extra: ExtraAction? = null

    val isActive: Boolean get() = selected != null
    val picked: List<Track> get() = selected?.let { ids -> tracks.filter { it.id in ids } }.orEmpty()
    val allSelected: Boolean get() = selected?.let { ids -> tracks.isNotEmpty() && tracks.all { it.id in ids } } ?: false

    fun isSelected(track: Track): Boolean = selected?.contains(track.id) == true

    fun start(track: Track) {
        selected = setOf(track.id)
    }

    fun toggle(track: Track) {
        selected = selected?.let { if (track.id in it) it - track.id else it + track.id }
    }

    fun toggleAll() {
        selected = if (allSelected) emptySet() else tracks.mapTo(HashSet()) { it.id }
    }

    fun stop() {
        selected = null
    }

    fun add(track: Track) = ui.addTo(listOf(track))

    fun playNext(track: Track) {
        ui.player.playNext(listOf(track))
        ui.toast("Lira ensuite", "playlist_play")
    }

    internal fun addPicked() = ui.addTo(picked, onDone = ::stop)

    internal fun playNextPicked() {
        val tracks = picked
        ui.player.playNext(tracks)
        ui.toast(if (tracks.size > 1) "${tracks.size} titres liront ensuite" else "Lira ensuite", "playlist_play")
        stop()
    }

    internal fun queuePicked() {
        val tracks = picked
        ui.player.addToQueue(tracks)
        ui.toast(if (tracks.size > 1) "${tracks.size} titres ajoutés à la file" else "Ajouté à la file", "queue_music")
        stop()
    }

    internal fun hidePicked() {
        val ids = picked.map { it.id }
        ui.scope.launch { ui.app.library.exclude(ids) }
        ui.toast(if (ids.size > 1) "${ids.size} titres masqués de la bibliothèque" else "Titre masqué", "block")
        stop()
    }

    internal fun deletePicked() = ui.deleteFromDevice(picked, onDeleted = ::stop)
}

private val selectionSaver = listSaver<MutableState<Set<String>?>, String>(
    save = { it.value?.let { ids -> listOf("") + ids } ?: emptyList() },
    restore = { saved -> mutableStateOf(saved.drop(1).toSet()) },
)

@Composable
fun rememberTrackActions(tracks: List<Track>, extra: ExtraAction? = null): TrackActions {
    val ui = LocalUi.current
    val selection = rememberSaveable(saver = selectionSaver) { mutableStateOf(null) }
    val actions = remember(ui, selection) { TrackActions(ui, selection) }
    actions.tracks = tracks
    actions.extra = extra
    BackHandler(enabled = actions.isActive, onBack = actions::stop)
    return actions
}

/**
 * « 3 sélectionnés · Tout · Annuler ». Prend la place de la barre de l'écran, à la même hauteur :
 * la liste ne bouge pas sous le doigt.
 */
@Composable
fun SelectionBar(actions: TrackActions, modifier: Modifier = Modifier.height(40.dp)) {
    val count = actions.picked.size
    Row(
        modifier.fillMaxWidth().padding(start = ForgeSpacing.xxl, end = ForgeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$count sélectionné${if (count > 1) "s" else ""}", ForgeType.heading.copy(fontSize = 14.sp), Modifier.weight(1f))
        TextButton(if (actions.allSelected) "Aucun" else "Tout", actions::toggleAll)
        TextButton("Annuler", actions::stop)
    }
}

/** À la place d'une [TopBar]. */
@Composable
fun SelectionTopBar(actions: TrackActions) = SelectionBar(actions, Modifier.statusBarsPadding().height(52.dp))

@Composable
fun TextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        label,
        ForgeType.heading.copy(fontSize = 13.sp),
        modifier.clickable(role = Role.Button, onClick = onClick).padding(ForgeSpacing.md),
        ForgeColors.accentLabel,
        maxLines = 1,
    )
}

/** Actions sur la sélection, en bas de l'écran. */
@Composable
fun SelectionFooter(actions: TrackActions) {
    AnimatedVisibility(actions.isActive, enter = expandVertically(), exit = shrinkVertically()) {
        val enabled = actions.picked.isNotEmpty()
        Row(Modifier.fillMaxWidth().background(ForgeColors.surface)) {
            val item = Modifier.weight(1f)
            actions.extra?.let { extra ->
                FooterAction(extra.icon, extra.label, enabled, item) {
                    extra.onClick(actions.picked)
                    actions.stop()
                }
            }
            FooterAction("add", "Ajouter à", enabled, item, onClick = actions::addPicked)
            FooterAction("playlist_play", "Ensuite", enabled, item, onClick = actions::playNextPicked)
            FooterAction("playlist_add", "File", enabled, item, onClick = actions::queuePicked)
            FooterAction("block", "Masquer", enabled, item, onClick = actions::hidePicked)
            FooterAction("delete", "Supprimer", enabled, item, destructive = true, onClick = actions::deletePicked)
        }
    }
}

@Composable
private fun FooterAction(
    icon: String,
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(vertical = ForgeSpacing.md),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, size = 22.dp, color = if (destructive) ForgeColors.danger else ForgeColors.accentIcon)
        Text(
            label,
            ForgeType.body.copy(fontSize = 10.5.sp),
            color = if (destructive) ForgeColors.danger else ForgeColors.textSecondary,
            maxLines = 1,
        )
    }
}

/** Ouvre la feuille « Ajouter à » : nouvelle playlist, favoris, playlists. */
fun Ui.addTo(tracks: List<Track>, onDone: () -> Unit = {}) {
    if (tracks.isEmpty()) return
    overlays.sheet(if (tracks.size == 1) tracks.first().title else "${tracks.size} titres") {
        AddToSheet(tracks) { message, icon ->
            overlays.closeSheet()
            toast(message, icon)
            onDone()
        }
    }
}

@Composable
private fun AddToSheet(tracks: List<Track>, onDone: (message: String, icon: String) -> Unit) {
    val ui = LocalUi.current
    val playlists by ui.app.playlists.playlists.collectAsStateWithLifecycle()
    val favorites by ui.app.favorites.ids.collectAsStateWithLifecycle()
    val ids = tracks.map { it.id }
    val count = ids.size
    val isFavorite = ids.all { it in favorites }
    var containing by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(Unit) {
        if (count == 1) containing = ui.app.playlists.idsContaining(ids.first())
    }

    fun added(name: String) =
        onDone(if (count > 1) "$count titres ajoutés à « $name »" else "Ajouté à « $name »", "playlist_add_check")

    MenuRow(
        "add",
        "Nouvelle playlist",
        onClick = {
            ui.overlays.closeSheet()
            ui.overlays.prompt("Nouvelle playlist", "Créer") { name ->
                ui.scope.launch { ui.app.playlists.create(name, ids) }
                added(name)
            }
        },
        labelColor = ForgeColors.accentLabel,
    )
    MenuRow(
        "favorite",
        "Favoris",
        onClick = {
            val missing = ids.filter { it !in favorites }
            ui.scope.launch {
                if (missing.isEmpty() && count == 1) ui.app.favorites.remove(ids) else ui.app.favorites.add(missing)
            }
            val message = when {
                missing.isEmpty() && count == 1 -> "Retiré des favoris"
                missing.isEmpty() -> "Déjà dans les favoris"
                missing.size > 1 -> "${missing.size} titres ajoutés aux favoris"
                else -> "Ajouté aux favoris"
            }
            onDone(message, "favorite")
        },
        hint = "Toucher pour retirer".takeIf { count == 1 && isFavorite },
        iconColor = ForgeColors.accent,
        iconFilled = isFavorite,
    ) {
        if (isFavorite) Icon("check", size = 20.dp, color = ForgeColors.accent)
    }
    LazyColumn(Modifier.heightIn(max = 340.dp)) {
        items(playlists.orEmpty(), key = { it.id }) { playlist ->
            val present = playlist.id in containing
            MenuRow(
                "queue_music",
                playlist.name,
                onClick = {
                    if (present) {
                        onDone("Déjà dans « ${playlist.name} »", "playlist_add_check")
                    } else {
                        ui.scope.launch { ui.app.playlists.add(playlist.id, ids) }
                        added(playlist.name)
                    }
                },
                hint = countLabel(playlist.trackCount, "titre"),
                iconColor = ForgeColors.textSecondary,
            ) {
                if (present) Icon("check", size = 20.dp, color = ForgeColors.accent)
            }
        }
    }
}
