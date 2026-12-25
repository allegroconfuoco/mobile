package com.callmetrinity.fuoco.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.library.TrackSort
import com.callmetrinity.fuoco.library.sortTracks
import com.callmetrinity.fuoco.playlists.ProposedPlaylist
import com.callmetrinity.fuoco.playlists.UnreadablePlaylistsException
import com.callmetrinity.fuoco.playlists.exportForAssistant
import com.callmetrinity.fuoco.playlists.readPlaylists
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.Ui
import com.callmetrinity.fuoco.ui.components.CheckMark
import com.callmetrinity.fuoco.ui.components.MenuRow
import com.callmetrinity.fuoco.ui.components.PrimaryButton
import com.callmetrinity.fuoco.ui.components.SectionLabel
import com.callmetrinity.fuoco.ui.components.Switch
import com.callmetrinity.fuoco.ui.components.Text
import com.callmetrinity.fuoco.ui.components.TopBar
import com.callmetrinity.fuoco.ui.components.hintStyle
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.jsonMimeTypes
import com.callmetrinity.fuoco.ui.readText
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import com.callmetrinity.fuoco.ui.theme.ForgeType
import com.callmetrinity.fuoco.ui.writeText
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LIST_FILE = "fuoco-bibliotheque.txt"

/** Playlists composées par une IA, hors de l'app : la liste des titres sort, la réponse revient. */
@Composable
fun AssistantScreen() {
    var proposals by remember { mutableStateOf<List<ProposedPlaylist>?>(null) }
    val current = proposals
    if (current == null) {
        Exchange { proposals = it }
    } else {
        BackHandler { proposals = null }
        Preview(current) { proposals = null }
    }
}

@Composable
private fun Exchange(onRead: (List<ProposedPlaylist>) -> Unit) {
    val ui = LocalUi.current
    val context = LocalContext.current
    val resolver = context.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    var withHabits by rememberSaveable { mutableStateOf(false) }
    val hasTracks = library.visible.isNotEmpty()

    fun read(text: String?) {
        scope.launch {
            try {
                val content = text ?: throw UnreadablePlaylistsException("Ce fichier n’a pas pu être lu.")
                // Android a pu relancer l'app pendant le choix du fichier : sans attendre, tout serait absent.
                val tracks = ui.app.library.library.first { it.isLoaded }.visible
                onRead(withContext(Dispatchers.Default) { readPlaylists(content, tracks) })
            } catch (e: UnreadablePlaylistsException) {
                ui.toast(e.message, "warning")
            }
        }
    }

    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) ui.scope.launch {
            val isSaved = resolver.writeText(uri, ui.trackList(withHabits))
            if (isSaved) ui.toast("Liste enregistrée", "check_circle") else ui.toast("Échec de l’enregistrement", "warning")
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { read(resolver.readText(uri)) }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Playlists avec une IA")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = ForgeSpacing.xxl)) {
            Text(
                "Donne la liste de tes titres à l’assistant de ton choix, demande-lui des playlists, puis rapporte sa réponse ici.",
                ForgeType.body,
                Modifier.padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.sm),
            )
            SectionLabel("1. Donner ta liste")
            MenuRow(
                "share", "Partager la liste",
                {
                    scope.launch {
                        if (!context.shareText(ui.trackList(withHabits))) ui.toast("Le partage a échoué", "warning")
                    }
                    Unit
                }.takeIf { hasTracks },
                padding = ForgeSpacing.xxl,
                hint = "${countLabel(library.visible.size, "titre")}, avec la consigne pour l’IA",
            )
            MenuRow(
                "save", "Enregistrer la liste", { creator.launch(LIST_FILE) }.takeIf { hasTracks },
                padding = ForgeSpacing.xxl, hint = "Dans un fichier texte, à joindre toi-même",
            )
            MenuRow("favorite", "Joindre favoris et écoutes", null, padding = ForgeSpacing.xxl, hint = "Pour des playlists plus proches de tes goûts") {
                Switch(withHabits, { withHabits = it }, "Joindre favoris et écoutes")
            }

            SectionLabel("2. Rapporter la réponse")
            MenuRow(
                "edit_note", "Coller la réponse",
                {
                    val text = context.clipboardText()
                    if (text == null) ui.toast("Copie d’abord la réponse de l’IA", "warning") else read(text)
                }.takeIf { hasTracks },
                padding = ForgeSpacing.xxl, hint = "Copie le message entier, Fuoco trouve les playlists dedans",
            )
            MenuRow(
                "folder", "Ouvrir un fichier", { opener.launch(jsonMimeTypes) }.takeIf { hasTracks },
                padding = ForgeSpacing.xxl, hint = "Si l’IA t’a rendu un fichier",
            )
        }
    }
}

/** Rien n'est créé avant la validation. */
@Composable
private fun Preview(proposals: List<ProposedPlaylist>, onClose: () -> Unit) {
    val ui = LocalUi.current
    val existing by ui.app.playlists.playlists.collectAsStateWithLifecycle()
    val names = remember(existing) { existing.orEmpty().mapTo(HashSet()) { it.name } }
    var picked by remember(proposals) { mutableStateOf(proposals.indices.filter { proposals[it].tracks.isNotEmpty() }.toSet()) }
    var isCreating by remember { mutableStateOf(false) }

    fun create() {
        isCreating = true
        ui.scope.launch {
            // La dernière modifiée s'affiche en tête : à l'envers, l'ordre de la réponse est gardé.
            val ids = picked.sortedDescending().map { i ->
                ui.app.playlists.create(proposals[i].name, proposals[i].tracks.map { it.id })
            }
            ui.nav.back()
            ids.singleOrNull()?.let { ui.nav.open(Screen.Playlist(it)) }
            ui.toast("${countLabel(ids.size, "playlist")} créée${if (ids.size > 1) "s" else ""}", "playlist_add_check")
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Aperçu", onBack = onClose)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = ForgeSpacing.lg)) {
            proposals.forEachIndexed { i, playlist ->
                item("playlist:$i") {
                    ProposalHeader(playlist, i in picked, playlist.name in names) { picked = if (it) picked + i else picked - i }
                }
                items(playlist.tracks, key = { "$i:${it.id}" }) { TrackLine(it.title, it.displayArtist) }
                items(playlist.missing, key = { "$i:missing:$it" }) { TrackLine(it, "Absent de ta bibliothèque, ignoré", isMissing = true) }
            }
        }
        PrimaryButton(
            if (picked.size > 1) "Créer ${picked.size} playlists" else "Créer la playlist",
            ::create,
            Modifier.fillMaxWidth().padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.md),
            "playlist_add",
            enabled = picked.isNotEmpty() && !isCreating,
        )
    }
}

@Composable
private fun ProposalHeader(playlist: ProposedPlaylist, isPicked: Boolean, isNameTaken: Boolean, onPick: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(isPicked, enabled = playlist.tracks.isNotEmpty(), role = Role.Checkbox, onValueChange = onPick)
            .heightIn(min = 64.dp)
            .padding(horizontal = ForgeSpacing.xxl, vertical = ForgeSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(ForgeSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckMark(isPicked)
        Column(Modifier.weight(1f)) {
            Text(playlist.name, ForgeType.heading, maxLines = 2)
            val missing = playlist.missing.size
            val hint = listOfNotNull(
                countLabel(playlist.tracks.size, "titre"),
                countLabel(missing, "absent").takeIf { missing > 0 },
                "tu as déjà une playlist de ce nom".takeIf { isNameTaken },
            )
            Text(hint.joinToString(" · "), hintStyle, Modifier.padding(top = 2.dp), maxLines = 2)
        }
    }
}

@Composable
private fun TrackLine(title: String, detail: String, isMissing: Boolean = false) {
    // Aligné sur le nom de la playlist, après la case à cocher.
    Column(Modifier.fillMaxWidth().padding(start = 64.dp, end = ForgeSpacing.xxl, top = 6.dp, bottom = 6.dp)) {
        Text(title, ForgeType.body, color = if (isMissing) ForgeColors.textMuted else ForgeColors.textPrimary, maxLines = 1)
        Text(detail, hintStyle, maxLines = 1)
    }
}

private suspend fun Ui.trackList(withHabits: Boolean): String {
    // Rangée par artiste, la liste se lit mieux, pour l'IA comme pour toi.
    val tracks = sortTracks(app.library.library.value.visible, TrackSort.Artist)
    val favorites = if (withHabits) app.favorites.ids.value else null
    val counts = if (withHabits) app.plays.counts() else null
    return withContext(Dispatchers.Default) { exportForAssistant(tracks, favorites, counts) }
}

/** En pièce jointe : des centaines de titres rempliraient le message. */
private suspend fun Context.shareText(content: String): Boolean {
    val file = File(cacheDir, "exports/$LIST_FILE")
    try {
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            file.writeText(content)
        }
    } catch (_: IOException) {
        return false
    }
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Le sélecteur du système n'accorde la lecture qu'aux fichiers du ClipData.
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null))
    return true
}

private fun Context.clipboardText(): String? {
    val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(this)?.toString()?.takeIf { it.isNotBlank() }
}
