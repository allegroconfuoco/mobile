package com.callmetrinity.fuoco.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.callmetrinity.fuoco.AppContainer
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.player.Player
import com.callmetrinity.fuoco.ui.player.PlayerSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Ce dont tous les écrans ont besoin. */
@Stable
class Ui(
    val app: AppContainer,
    val nav: Navigator,
    val overlays: Overlays,
    val playerSheet: PlayerSheet,
    val audioAccess: AudioAccess,
    private val deleter: TrackDeleter,
) {
    val player: Player get() = app.player

    /** Survit à l'écran : une écriture lancée juste avant de le quitter va au bout. */
    val scope: CoroutineScope get() = app.scope

    fun toast(message: String, icon: String) = overlays.toast(message, icon)

    /** Supprime les fichiers du téléphone, avec l'accord de l'utilisateur. */
    fun deleteFromDevice(tracks: List<Track>, onDeleted: () -> Unit) {
        val count = tracks.size
        overlays.confirm(
            if (count > 1) "Supprimer $count titres du téléphone ?" else "Supprimer du téléphone ?",
            if (count > 1) {
                "$count fichiers seront définitivement supprimés de l’appareil."
            } else {
                "« ${tracks.first().title} » (${tracks.first().filename}) sera définitivement supprimé de l’appareil."
            },
            DialogAction("Supprimer", destructive = true) {
                scope.launch {
                    val deleted = deleter.delete(tracks.map { it.id })
                    if (deleted.isNotEmpty()) {
                        player.forget(deleted.toSet())
                        app.library.forget(deleted)
                        onDeleted()
                    }
                    when (deleted.size) {
                        count -> toast(
                            if (count > 1) "$count fichiers supprimés du téléphone" else "Fichier supprimé du téléphone",
                            "delete",
                        )
                        0 -> toast("Suppression annulée ou refusée", "block")
                        else -> toast("${deleted.size} fichiers supprimés sur $count", "warning")
                    }
                }
            },
        )
    }
}

val LocalUi = staticCompositionLocalOf<Ui> { error("Ui absent") }
