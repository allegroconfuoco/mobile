package com.callmetrinity.fuoco.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.account.SyncResult
import com.callmetrinity.fuoco.account.SyncStatus
import com.callmetrinity.fuoco.player.Repeat
import com.callmetrinity.fuoco.ui.DialogAction
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.Screen
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.components.MenuRow
import com.callmetrinity.fuoco.ui.components.PrimaryButton
import com.callmetrinity.fuoco.ui.components.SectionLabel
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.components.Switch
import com.callmetrinity.fuoco.ui.components.TopBar
import com.callmetrinity.fuoco.ui.countLabel
import com.callmetrinity.fuoco.ui.formatBytes
import com.callmetrinity.fuoco.ui.formatTime
import com.callmetrinity.fuoco.ui.player.repeatLabel
import com.callmetrinity.fuoco.ui.rememberBackupFiles
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeSpacing
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val ui = LocalUi.current
    val library by ui.app.library.library.collectAsStateWithLifecycle()
    val playback by ui.player.state.collectAsStateWithLifecycle()
    val isScanning by ui.app.library.isScanning.collectAsStateWithLifecycle()
    var cacheSize by remember { mutableLongStateOf(0) }
    var isClearing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(isScanning) { cacheSize = ui.app.library.coverCacheSize() }

    Column(Modifier.fillMaxSize()) {
        TopBar("Réglages")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = ForgeSpacing.xxl)) {
            SectionLabel("Bibliothèque")
            val hidden = library.excluded.size
            val included = library.folders.count { it.included }
            MenuRow(
                "library_music", "Bibliothèque locale", { ui.nav.open(Screen.LibrarySettings) },
                padding = ForgeSpacing.xxl,
                hint = "$included/${library.folders.size} dossiers" + if (hidden > 0) " · ${countLabel(hidden, "titre")} masqué${if (hidden > 1) "s" else ""}" else "",
            ) { Icon("chevron_right", size = 22.dp, color = ForgeColors.textMuted) }
            MenuRow(
                "delete_sweep", "Vider le cache",
                onClick = {
                    ui.overlays.confirm(
                        "Vider le cache",
                        "Supprime les pochettes et les tags mis en cache, puis relit tous les fichiers. Tes playlists, favoris et écoutes sont conservés.",
                        DialogAction("Vider", destructive = true) {
                            isClearing = true
                            scope.launch {
                                ui.app.library.rebuildCache()
                                isClearing = false
                                ui.toast("Cache vidé, bibliothèque relue", "delete_sweep")
                            }
                        },
                    )
                }.takeIf { !isClearing },
                padding = ForgeSpacing.xxl,
                hint = if (isClearing) "Nettoyage en cours…" else "${formatBytes(cacheSize)} de pochettes",
            )

            SectionLabel("Lecture")
            MenuRow(
                if (playback.repeat == Repeat.Track) "repeat_one" else "repeat", "Répétition",
                { ui.player.setRepeat(playback.repeat.next()) },
                padding = ForgeSpacing.xxl, hint = repeatLabel(playback.repeat),
            )
            MenuRow("shuffle", "Lecture aléatoire", null, padding = ForgeSpacing.xxl, hint = "Mélange la file à chaque lecture") {
                Switch(playback.shuffle, ui.player::setShuffle, "Lecture aléatoire")
            }

            SectionLabel("Sauvegarde")
            val backup = rememberBackupFiles()
            MenuRow(
                "save", "Sauvegarder dans un fichier", backup.save,
                padding = ForgeSpacing.xxl, hint = "Favoris, playlists, écoutes et dossiers",
            )
            MenuRow(
                "settings_backup_restore", "Restaurer une sauvegarde", backup.restore,
                padding = ForgeSpacing.xxl, hint = "Ajoute ce qui manque, n’efface rien",
            )

            AccountSection()
        }
    }
}

/** Facultatif : sans compte, une seule ligne propose d'en utiliser un. */
@Composable
private fun AccountSection() {
    val ui = LocalUi.current
    val session by ui.app.account.session.collectAsStateWithLifecycle()
    val sync by ui.app.sync.status.collectAsStateWithLifecycle()
    SectionLabel("Compte")
    val current = session
    if (current == null) {
        MenuRow(
            "person", "Se connecter", { ui.nav.open(Screen.Account) },
            padding = ForgeSpacing.xxl, hint = "Facultatif, synchronise playlists et écoutes",
        ) { Icon("chevron_right", size = 22.dp, color = ForgeColors.textMuted) }
        return
    }
    MenuRow(
        if (sync.last == SyncResult.Offline || sync.last == SyncResult.Failed) "cloud_off" else "sync", "Synchroniser",
        onClick = {
            ui.scope.launch {
                when (ui.app.sync.sync()) {
                    SyncResult.Done -> ui.toast("Tout est à jour", "cloud_done")
                    SyncResult.Offline -> ui.toast("Serveur injoignable, nouvel essai plus tard", "cloud_off")
                    SyncResult.Failed -> ui.toast("La synchronisation a échoué", "warning")
                    SyncResult.SignedOut -> ui.toast("Session expirée, reconnecte-toi", "person")
                }
            }
            Unit
        }.takeIf { !sync.isRunning },
        padding = ForgeSpacing.xxl,
        hint = syncHint(sync),
    )
    MenuRow(
        "logout", "Se déconnecter",
        {
            ui.overlays.confirm(
                "Se déconnecter",
                "Tes playlists et tes écoutes restent sur ce téléphone. Elles ne seront plus synchronisées.",
                DialogAction("Se déconnecter") { ui.scope.launch { ui.app.account.signOut() } },
            )
        },
        padding = ForgeSpacing.xxl, hint = current.email,
    )
}

private fun syncHint(status: SyncStatus): String {
    if (status.isRunning) return "Synchronisation en cours…"
    val last = status.syncedAt?.let { "Dernière réussie à ${formatTime(it)}" }
    return when (status.last) {
        null, SyncResult.SignedOut -> "Pas encore synchronisé"
        SyncResult.Done -> last.orEmpty()
        SyncResult.Offline -> listOfNotNull("Serveur injoignable", last).joinToString(" · ")
        SyncResult.Failed -> listOfNotNull("Échec", last).joinToString(" · ")
    }
}

@Composable
fun LibrarySettingsScreen() {
    val ui = LocalUi.current
    val repository = ui.app.library
    val library by repository.library.collectAsStateWithLifecycle()
    val isScanning by repository.isScanning.collectAsStateWithLifecycle()
    val hidden = library.excluded

    Column(Modifier.fillMaxSize()) {
        TopBar("Bibliothèque locale")
        LazyColumn(Modifier.weight(1f)) {
            item { SectionLabel("Dossiers") }
            if (library.folders.isEmpty()) {
                item { StateMessage("folder", "Aucun dossier détecté pour l’instant.", Modifier.fillMaxWidth()) }
            }
            items(library.folders, key = { "folder:${it.path}" }) { folder ->
                MenuRow(
                    "folder", folder.name, null,
                    padding = ForgeSpacing.xxl,
                    hint = countLabel(folder.count, "titre") + if (folder.included) "" else " · exclu",
                ) {
                    Switch(folder.included, { ui.scope.launch { repository.setFolderIncluded(folder.path, it) } }, folder.name)
                }
            }
            item {
                PrimaryButton(
                    if (isScanning) "Scan en cours…" else "Relancer le scan",
                    { repository.scan() },
                    Modifier.fillMaxWidth().padding(ForgeSpacing.xxl),
                    "refresh",
                    enabled = !isScanning,
                    outlined = true,
                )
            }
            if (hidden.isNotEmpty()) {
                item { SectionLabel("Titres masqués") }
                items(hidden, key = { it.id }) { track ->
                    MenuRow("block", track.title, null, padding = ForgeSpacing.xxl, hint = track.filename, iconColor = ForgeColors.textMuted) {
                        IconButton("visibility", "Réafficher ${track.title}", { ui.scope.launch { repository.include(listOf(track.id)) } }, color = ForgeColors.accentIcon)
                    }
                }
                item {
                    MenuRow(
                        "delete", if (hidden.size > 1) "Supprimer ces titres du téléphone" else "Supprimer ce titre du téléphone",
                        { ui.deleteFromDevice(hidden) {} },
                        padding = ForgeSpacing.xxl,
                        hint = "Supprime définitivement les fichiers. Sans effet sur les dossiers exclus.",
                        iconColor = ForgeColors.danger,
                        labelColor = ForgeColors.danger,
                    )
                }
            }
        }
    }
}
