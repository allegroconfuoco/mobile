package com.callmetrinity.fuoco.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.callmetrinity.fuoco.player.Player
import kotlinx.coroutines.flow.first

private val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    Manifest.permission.READ_MEDIA_AUDIO
} else {
    Manifest.permission.READ_EXTERNAL_STORAGE
}

private fun Context.isGranted(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Autorisation de lire les fichiers audio. */
@Stable
class AudioAccess(private val activity: Activity) {
    internal lateinit var launcher: ActivityResultLauncher<String>

    var isGranted by mutableStateOf(activity.isGranted(audioPermission))
        private set

    /** Android n'affichera plus la demande : il faut passer par les réglages du téléphone. */
    var isBlocked by mutableStateOf(false)
        private set

    fun request() = launcher.launch(audioPermission)

    internal fun onAnswer(granted: Boolean) {
        isGranted = granted
        isBlocked = !granted && !ActivityCompat.shouldShowRequestPermissionRationale(activity, audioPermission)
    }

    /** L'autorisation a pu changer dans les réglages du téléphone. */
    fun refresh() {
        isGranted = activity.isGranted(audioPermission)
    }

    fun openSettings() = activity.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)),
    )
}

@Composable
fun rememberAudioAccess(): AudioAccess {
    val activity = checkNotNull(LocalActivity.current)
    val access = remember(activity) { AudioAccess(activity) }
    access.launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), access::onAnswer)
    return access
}

/** Demande les notifications à la première lecture : sans elles, pas de commandes hors de l'app. */
@Composable
fun NotificationPermission(player: Player) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val activity = checkNotNull(LocalActivity.current)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (activity.isGranted(Manifest.permission.POST_NOTIFICATIONS)) return@LaunchedEffect
        player.state.first { it.isPlaying }
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
