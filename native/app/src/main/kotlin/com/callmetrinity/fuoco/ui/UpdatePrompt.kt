package com.callmetrinity.fuoco.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.callmetrinity.fuoco.BuildConfig
import com.callmetrinity.fuoco.account.ApiException
import com.callmetrinity.fuoco.ui.components.StateMessage
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.update.AppUpdate
import com.callmetrinity.fuoco.update.updateFor

/** Au lancement, propose la dernière version publiée. Sans réseau, il ne se passe rien. */
@Composable
fun UpdatePrompt() {
    // La version de développement est une autre application : l'APK publié ne la remplace pas.
    if (BuildConfig.DEBUG) return
    val ui = LocalUi.current
    val links = LocalUriHandler.current
    var required by remember { mutableStateOf<AppUpdate?>(null) }
    LaunchedEffect(Unit) {
        val update = try {
            updateFor(BuildConfig.VERSION_NAME, ui.app.api.appVersion())
        } catch (_: ApiException) {
            null
        }
        when {
            update == null -> Unit
            update.isRequired -> required = update
            else -> ui.overlays.confirm(
                "Fuoco ${update.version} est disponible",
                "Tu as la version ${BuildConfig.VERSION_NAME}. La mise à jour s’installe par-dessus et garde tes données.",
                DialogAction("Télécharger") { links.open(update) },
                dismissLabel = "Plus tard",
            )
        }
    }
    required?.let { RequiredUpdate(it) { links.open(it) } }
}

@Composable
private fun RequiredUpdate(update: AppUpdate, onDownload: () -> Unit) {
    // Retient les touches : l'app dessous ne doit plus répondre.
    Box(Modifier.fillMaxSize().background(ForgeColors.background).pointerInput(Unit) {}.systemBarsPadding()) {
        StateMessage(
            "download",
            "Cette version de Fuoco n’est plus prise en charge. Installe la ${update.version} par-dessus, tes données sont conservées.",
            action = "Télécharger",
            onAction = onDownload,
        )
    }
}

private fun UriHandler.open(update: AppUpdate) {
    try {
        openUri(update.url)
    } catch (_: IllegalArgumentException) {
        // Aucune app pour ouvrir le lien.
    }
}
