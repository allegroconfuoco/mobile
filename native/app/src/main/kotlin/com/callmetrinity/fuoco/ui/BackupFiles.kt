package com.callmetrinity.fuoco.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.callmetrinity.fuoco.data.Restored
import com.callmetrinity.fuoco.data.UnreadableBackupException
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupFiles(val save: () -> Unit, val restore: () -> Unit)

/** Sauvegarde et restauration, dans un fichier choisi avec le sélecteur du système. */
@Composable
fun rememberBackupFiles(): BackupFiles {
    val ui = LocalUi.current
    val resolver = LocalContext.current.applicationContext.contentResolver

    suspend fun write(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val content = ui.app.backup.create()
            resolver.openOutputStream(uri, "wt")?.use { it.write(content.toByteArray()) } != null
        } catch (_: IOException) {
            false
        }
    }

    suspend fun read(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        } catch (_: IOException) {
            null
        }
    } ?: throw UnreadableBackupException("Ce fichier n’a pas pu être lu.")

    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) ui.scope.launch {
            if (write(uri)) ui.toast("Sauvegarde enregistrée", "check_circle") else ui.toast("Échec de la sauvegarde", "warning")
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ui.scope.launch {
            try {
                val content = read(uri)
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
        // Certains gestionnaires de fichiers ne reconnaissent pas le type d'un .json.
        restore = { opener.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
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
