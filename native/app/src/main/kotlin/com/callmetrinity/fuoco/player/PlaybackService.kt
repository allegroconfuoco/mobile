package com.callmetrinity.fuoco.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.callmetrinity.fuoco.FuocoApp
import com.callmetrinity.fuoco.MainActivity

/** Lecture en arrière-plan : notification, écran verrouillé, casque et voiture. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val player = (application as FuocoApp).container.player.exo
        // Ajoutée d'office : c'est l'app elle-même qui lance la lecture, sans se connecter au service.
        session = MediaSession.Builder(this, player).setSessionActivity(openApp).build().also(::addSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        // Le lecteur, lui, appartient à l'app et survit au service.
        session?.release()
        session = null
        super.onDestroy()
    }
}
