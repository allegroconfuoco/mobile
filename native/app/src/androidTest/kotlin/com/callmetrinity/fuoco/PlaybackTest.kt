package com.callmetrinity.fuoco

import android.content.ContentValues
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.callmetrinity.fuoco.data.DatabaseFactory
import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.library.MediaStoreReader
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.player.PlaybackService
import com.callmetrinity.fuoco.player.Player
import com.callmetrinity.fuoco.player.PlayerState
import com.callmetrinity.fuoco.player.SleepTimer
import com.callmetrinity.fuoco.player.SoundMeter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Vrais fichiers dans le MediaStore, vrai ExoPlayer, vrai service. */
@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val player: Player get() = (context.applicationContext as FuocoApp).container.player
    private val inserted = mutableListOf<Uri>()
    private lateinit var tracks: List<Track>

    @Before
    fun prepare() {
        val tone = instrumentation.context.assets.open("tone.mp3").use { it.readBytes() }
        repeat(3) { insert("fuoco-test-$it.mp3", tone) }
        tracks = inserted.mapIndexed { index, uri -> track(uri.toString(), "Titre $index") }
        // Le service ne peut être lancé que depuis une app visible.
        context.startActivity(
            android.content.Intent(context, MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        instrumentation.waitForIdleSync()
        SystemClock.sleep(500)
        onMain {
            player.setShuffle(false)
            player.cancelSleepTimer()
        }
    }

    @After
    fun cleanUp() {
        onMain { player.exo.stop(); player.exo.clearMediaItems() }
        inserted.forEach { context.contentResolver.delete(it, null, null) }
    }

    @Test
    fun leMediaStoreDonneLesFichiersEtLeursTags() {
        val reader = MediaStoreReader(context)
        val file = reader.list().first { it.id == inserted[0].toString() }
        assertEquals("fuoco-test-0.mp3", file.filename)
        assertEquals("fuoco-test-0", file.titleFromName)
        assertTrue(file.folder.endsWith("/Music"))
        val tags = reader.readTags(file.id)
        assertEquals("Jóga", tags.title)
        assertEquals("Björk", tags.artist)
        assertEquals("Homogenic", tags.album)
        assertEquals(2, tags.trackNo)
    }

    @Test
    fun uneFileSeJoueSeModifieEtTourneDansLeService() {
        onMain { player.play(tracks, 1, "library") }
        await("lecture") { it.isPlaying && it.current == tracks[1] }
        await("position") { onMain { player.positionMs } > 500 }
        assertTrue("service absent", serviceIsRunning())

        onMain { player.next() }
        await("suivant") { it.index == 2 }
        onMain { player.previous() }
        await("précédent") { it.index == 1 }
        onMain { player.move(1, 0) }
        await("déplacement") { it.index == 0 && it.current == tracks[1] && it.isPlaying }
        onMain { player.playNext(listOf(tracks[2])) }
        await("lire ensuite") { it.queue == listOf(tracks[1], tracks[2], tracks[0], tracks[2]) }
        onMain { player.remove(3) }
        onMain { player.togglePlay() }
        await("pause") { !it.isPlaying && it.queue.size == 3 }
        onMain { player.clearQueue() }
        await("file vidée") { it.queue == listOf(tracks[1]) }
    }

    @Test
    fun leMelangeNInterromptPasLeMorceauEtSeDefait() {
        val many = tracks + tracks.map { it.copy(title = it.title + " bis") }
        onMain { player.play(many, 2, "library") }
        await("lecture") { it.isPlaying }
        await("position") { onMain { player.positionMs } > 700 }
        onMain { player.setShuffle(true) }
        await("mélange") { it.shuffle && it.index == 2 && it.current == many[2] && it.isPlaying }
        assertTrue("le morceau a redémarré", onMain { player.positionMs } > 700)
        onMain { player.setShuffle(false) }
        await("ordre d'origine") { state -> state.queue.map { it.id } == many.map { it.id } && state.isPlaying }
        assertTrue("le morceau a redémarré", onMain { player.positionMs } > 700)
    }

    @Test
    fun unFichierIllisibleEstPasse() {
        insert("fuoco-test-casse.mp3", ByteArray(4_000) { 7 })
        val broken = track(inserted.last().toString(), "Cassé")
        onMain { player.play(listOf(broken, tracks[0]), 0, "library") }
        await("passage au suivant") { it.isPlaying && it.current == tracks[0] }
    }

    @Test
    fun lArretEnFinDeMorceauNePassePasAuSuivant() {
        onMain {
            player.play(tracks, 0, "library")
            player.sleepAtEndOfTrack()
        }
        await("lecture") { it.isPlaying && it.sleepTimer == SleepTimer.EndOfTrack }
        onMain { player.seekTo(7_000) }
        await("arrêt") { !it.isPlaying && it.sleepTimer == null }
        SystemClock.sleep(500)
        assertEquals(0, player.state.value.index)
    }

    /** Une seconde de basse, une seconde de silence : le niveau doit suivre ce qu'on entend, pas ce qui est décodé. */
    @Test
    fun leNiveauSonoreSuitLaPositionEntendue() {
        insert("fuoco-test-basse.wav", bassAndSilence(seconds = 10), "audio/x-wav")
        onMain { player.play(listOf(track(inserted.last().toString(), "Basse")), 0, "library") }
        await("lecture") { it.isPlaying }
        checkBassFollowsPosition()
        onMain { player.seekTo(4_600) }
        SystemClock.sleep(300)
        checkBassFollowsPosition()
    }

    /** ExoPlayer n'annonce une nouvelle position que tous les quarts de seconde : on compare à ce moment-là. */
    private fun checkBassFollowsPosition() {
        var loud = 0
        var silent = 0
        val levels = FloatArray(SoundMeter.BANDS)
        var last = onMain { player.positionMs }
        val end = SystemClock.elapsedRealtime() + 3_000
        while (SystemClock.elapsedRealtime() < end) {
            SystemClock.sleep(5)
            val position = onMain { player.readLevels(levels); player.positionMs }
            val bass = levels[0]
            if (position == last) continue
            last = position
            // Les bords de chaque seconde laissent au filtre le temps de basculer.
            when (position % 2_000) {
                in 100L..900L -> { assertTrue("basse à $position ms : $bass", bass > 0.7f); loud++ }
                in 1_100L..1_900L -> { assertTrue("silence à $position ms : $bass", bass < 0.1f); silent++ }
            }
        }
        assertTrue("mesures : $loud et $silent", loud >= 2 && silent >= 2)
    }

    /** Un morceau fort et un faible, au même format : chacun doit garder sa correction, où qu'on aille dans la file. */
    @Test
    fun chaqueMorceauEstJoueAvecSaCorrection() {
        insert("fuoco-test-fort.wav", wav(8) { sin(2 * PI * 440 * it) * 0.9 }, "audio/x-wav")
        insert("fuoco-test-faible.wav", wav(8) { sin(2 * PI * 440 * it) * 0.1 }, "audio/x-wav")
        val (loud, quiet) = inserted.takeLast(2).map { track(it.toString(), it.lastPathSegment!!) }
        val loudness = (context.applicationContext as FuocoApp).container.loudness
        onMain { player.play(listOf(loud, quiet, loud), 0, "library") }
        await("mesure") { loudness.gain(loud.id) < 0.3f && loudness.gain(quiet.id) > 1.5f }

        fun check(index: Int, expected: Track) {
            await("morceau $index") { it.isPlaying && it.index == index }
            SystemClock.sleep(1_200)
            assertEquals("morceau $index", loudness.gain(expected.id), player.leveler.gain, 0.01f)
        }
        // Mesuré pendant qu'il joue, il rejoint sa correction en douceur.
        SystemClock.sleep(3_000)
        onMain { player.seekTo(0) }
        check(0, loud)
        onMain { player.next() }
        check(1, quiet)
        onMain { player.seekTo(6_500) }
        check(2, loud)
        onMain { player.skipToPrevious() }
        check(1, quiet)
        onMain { player.seekTo(3_000) }
        check(1, quiet)
        onMain { player.skipToPrevious() }
        check(0, loud)
    }

    private fun bassAndSilence(seconds: Int) = wav(seconds) { if (it.toInt() % 2 == 0) sin(2 * PI * 60 * it) * 0.49 else 0.0 }

    /** [sound] rend la valeur, de -1 à 1, à cet instant en secondes. */
    private fun wav(seconds: Int, sound: (Double) -> Double): ByteArray {
        val rate = 44_100
        val size = seconds * rate * 2
        val wav = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        wav.put("data".toByteArray()).putInt(size)
        for (i in 0 until seconds * rate) {
            wav.putShort((sound(i.toDouble() / rate) * 32_767).toInt().toShort())
        }
        return wav.array()
    }

    @Test
    fun ecouteEtPointDeRepriseSontEnregistres() {
        onMain { player.play(tracks, 1, "album") }
        await("lecture") { it.isPlaying }
        await("cinq secondes d'écoute") { onMain { player.positionMs } > 5_800 }
        onMain { player.togglePlay() }
        await("pause") { !it.isPlaying }
        SystemClock.sleep(500)

        val driver = DatabaseFactory.driver(context)
        try {
            val database = FuocoDatabase(driver)
            val play = database.playsQueries.exportPlays().executeAsList().last()
            assertEquals("Titre 1", play.title)
            assertEquals("album", play.context)
            assertTrue("temps écouté : ${play.played_ms}", play.played_ms in 5_000..8_500)
            assertNotNull(database.libraryQueries.setting("playback.session").executeAsOneOrNull())
        } finally {
            driver.close()
        }
        val restored = com.callmetrinity.fuoco.player.PlaybackSession(
            com.callmetrinity.fuoco.data.Settings(FuocoDatabase(DatabaseFactory.driver(context))),
        ).restore(tracks.associateBy { it.id })!!
        assertEquals(1, restored.index)
        assertTrue("position : ${restored.positionMs}", restored.positionMs > 5_500)
    }

    private fun insert(name: String, content: ByteArray, type: String = "audio/mpeg") {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, type)
        }
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
        context.contentResolver.openOutputStream(uri)!!.use { it.write(content) }
        inserted += uri
    }

    private fun track(id: String, title: String) = Track(
        id, title, "$title.mp3", "/storage/emulated/0/Music", 8_000, "Artiste", null, null, null, null, null, null,
    )

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun await(what: String, condition: (PlayerState) -> Boolean) {
        val limit = SystemClock.elapsedRealtime() + 10_000
        while (!condition(player.state.value)) {
            check(SystemClock.elapsedRealtime() < limit) { "Attendu : $what. État : ${player.state.value}" }
            SystemClock.sleep(50)
        }
    }

    @Suppress("DEPRECATION") // Reste autorisé pour ses propres services.
    private fun serviceIsRunning(): Boolean =
        context.getSystemService(android.app.ActivityManager::class.java)
            .getRunningServices(50)
            .any { it.service.className == PlaybackService::class.java.name && it.foreground }
}
