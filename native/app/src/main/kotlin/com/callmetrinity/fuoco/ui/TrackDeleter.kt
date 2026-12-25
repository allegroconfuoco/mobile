package com.callmetrinity.fuoco.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Supprime des fichiers audio. À partir d'Android 11, c'est le système qui demande confirmation. */
class TrackDeleter(private val context: Context) {
    internal lateinit var consent: ActivityResultLauncher<IntentSenderRequest>
    internal lateinit var permission: ActivityResultLauncher<String>
    private var answer: CompletableDeferred<Boolean>? = null

    internal fun onAnswer(accepted: Boolean) {
        answer?.complete(accepted)
        answer = null
    }

    /** Renvoie les identifiants réellement supprimés. */
    suspend fun delete(ids: List<String>): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = MediaStore.createDeleteRequest(context.contentResolver, ids.map(String::toUri))
            val accepted = ask { consent.launch(IntentSenderRequest.Builder(request).build()) }
            return if (accepted) ids else emptyList()
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && !ask { permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }) return emptyList()
        return withContext(Dispatchers.IO) {
            ids.filter { id ->
                try {
                    context.contentResolver.delete(id.toUri(), null, null) > 0
                } catch (_: SecurityException) {
                    false
                }
            }
        }
    }

    private suspend fun ask(launch: () -> Unit): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        answer?.complete(false)
        answer = deferred
        launch()
        return deferred.await()
    }
}

@Composable
fun rememberTrackDeleter(): TrackDeleter {
    val context = LocalContext.current
    val deleter = remember { TrackDeleter(context.applicationContext) }
    deleter.consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        deleter.onAnswer(it.resultCode == Activity.RESULT_OK)
    }
    deleter.permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), deleter::onAnswer)
    return deleter
}
