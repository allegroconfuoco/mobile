package com.callmetrinity.fuoco.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.callmetrinity.fuoco.data.Restored
import com.callmetrinity.fuoco.data.UnreadableBackupException
import java.time.LocalDate
import kotlinx.coroutines.launch

class BackupFiles(val save: () -> Unit, val restore: () -> Unit)

/** Sauvegarde et restauration, dans un fichier choisi avec le sélecteur du système. */
@Composable
fun rememberBackupFiles(): BackupFiles {
    val ui = LocalUi.current
    val resolver = LocalContext.current.applicationContext.contentResolver

    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) ui.scope.launch {
            if (resolver.writeText(uri, ui.app.backup.create())) ui.toast("Sauvegarde enregistrée", "check_circle") else ui.toast("Échec de la sauvegarde", "warning")
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ui.scope.launch {
            try {
                val content = resolver.readText(uri) ?: throw UnreadableBackupException("Ce fichier n’a pas pu être lu.")
                // Les morceaux se retrouvent dans la bibliothèque : elle doit être à jour.
                if (ui.audioAccess.isGranted) ui.app.library.scan().join()
                val restored = ui.app.backup.restore(content)
                ui.toast(summary(restored), "check_circle")
            } catch (e: UnreadableBackupException) {
                ui.toast(e.message, "warning")
            }
        }
    }
    return BackupFiles(
        save = { creator.launch("fuoco-sauvegarde-${LocalDate.now()}.json") },
        restore = { opener.launch(jsonMimeTypes) },
    )
}

internal fun summary(restored: Restored): String {
    val parts = listOfNotNull(
        countLabel(restored.playlists, "playlist").takeIf { restored.playlists > 0 },
        countLabel(restored.favorites, "favori").takeIf { restored.favorites > 0 },
        countLabel(restored.plays, "écoute").takeIf { restored.plays > 0 },
    )
    val added = if (parts.isEmpty()) "Rien à ajouter, tout est déjà là" else "Restauré : ${parts.joinToString(", ")}"
    return if (restored.missing > 0) "$added. ${countLabel(restored.missing, "fichier")} absent${if (restored.missing > 1) "s" else ""}" else added
}
