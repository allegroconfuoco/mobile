package com.callmetrinity.fuoco

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PLAYLIST = "Parcours de test"

/** L'app entière, touchée comme le ferait un doigt, sur trois vrais fichiers. */
@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule
    val ui = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val container get() = (context.applicationContext as FuocoApp).container
    private val inserted = mutableListOf<Uri>()
    private lateinit var activity: ActivityScenario<MainActivity>

    @Before
    fun prepare() {
        val audio = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, audio)
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val tone = instrumentation.context.assets.open("tone.mp3").use { it.readBytes() }
        // Sans ses tags, chaque fichier porte son nom comme titre : ils sont uniques.
        val size = (6..9).fold(0) { total, i -> (total shl 7) or tone[i].toInt() } + 10
        repeat(3) { insert("parcours$it.mp3", tone.copyOfRange(size, tone.size)) }
        activity = ActivityScenario.launch(MainActivity::class.java)
        runBlocking { container.library.scan().join() }
    }

    @After
    fun cleanUp() {
        instrumentation.runOnMainSync {
            container.player.exo.stop()
            container.player.exo.clearMediaItems()
        }
        runBlocking {
            for (playlist in container.playlists.playlists.first { it != null }.orEmpty()) {
                if (playlist.name.startsWith(PLAYLIST)) container.playlists.delete(playlist.id)
            }
        }
        inserted.forEach { context.contentResolver.delete(it, null, null) }
        activity.close()
    }

    private fun insert(name: String, bytes: ByteArray) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/")
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values))
        resolver.openOutputStream(uri)!!.use { it.write(bytes) }
        inserted += uri
    }

    private fun waitForText(text: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun tap(text: String) {
        waitForText(text)
        ui.onAllNodesWithText(text).onFirst().performClick()
    }

    private fun pressBack() {
        activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
    }

    private fun search(query: String) {
        ui.onNodeWithContentDescription("Rechercher").performClick()
        ui.onNode(hasSetTextAction()).performTextInput(query)
        waitForText("parcours0")
    }

    @Test
    fun chercherPuisRangerDansUnePlaylist() {
        search("PARCÔURS")
        ui.onNodeWithText("parcours0").performTouchInput { longClick() }
        ui.onNodeWithText("1 sélectionné").assertIsDisplayed()
        ui.onNodeWithText("parcours2").performClick()
        ui.onNodeWithText("2 sélectionnés").assertIsDisplayed()
        tap("Ajouter à")
        tap("Nouvelle playlist")
        ui.onNode(hasSetTextAction() and !hasText("PARCÔURS")).performTextInput(PLAYLIST)
        tap("Créer")
        ui.waitUntil(5_000) { container.playlists.playlists.value.orEmpty().any { it.name == PLAYLIST && it.trackCount == 2 } }
        ui.onAllNodesWithText("2 sélectionnés").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }

        pressBack()
        tap("PLAYLISTS")
        tap(PLAYLIST)
        waitForText("parcours2")
        ui.onNodeWithContentDescription("Retirer parcours0 de la playlist").performClick()
        ui.waitUntil(5_000) { container.playlists.playlists.value.orEmpty().any { it.name == PLAYLIST && it.trackCount == 1 } }

        ui.onNodeWithContentDescription("Plus d’actions").performClick()
        tap("Supprimer la playlist")
        tap("Supprimer")
        ui.waitUntil(5_000) { container.playlists.playlists.value.orEmpty().none { it.name == PLAYLIST } }
        ui.onNodeWithText("Nouvelle playlist").assertIsDisplayed()
    }

    @Test
    fun collerLaReponseDUneIaCreeLaPlaylist() {
        tap("PLAYLISTS")
        tap("Créer avec une IA")
        val reply = """
            Voici ta playlist :
            ```json
            {"playlists":[{"name":"$PLAYLIST","tracks":[
              {"id":"zzzzz","title":"Artiste inconnu - parcours2"},
              {"id":"zzzzz","title":"Artiste inconnu - parcours0"},
              {"id":"zzzzz","title":"Personne - Titre inventé"}]}]}
            ```
        """.trimIndent()
        activity.onActivity {
            it.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, reply))
        }
        tap("Coller la réponse")
        waitForText("2 titres · 1 absent")
        ui.onNodeWithText("Personne - Titre inventé").assertIsDisplayed()
        // Rien n'est créé avant la validation.
        assertTrue(container.playlists.playlists.value.orEmpty().none { it.name == PLAYLIST })

        tap("Créer la playlist")
        ui.waitUntil(5_000) { container.playlists.playlists.value.orEmpty().any { it.name == PLAYLIST && it.trackCount == 2 } }
        waitForText("parcours2")
        pressBack()
        ui.onNodeWithText("Créer avec une IA").assertIsDisplayed()
    }

    @Test
    fun lireOuvrirLeLecteurEtLeFermer() {
        search("parcours")
        tap("parcours1")
        ui.waitUntil(10_000) { container.player.state.value.isPlaying }
        assertEquals(listOf("parcours0", "parcours1", "parcours2"), container.player.state.value.queue.map { it.title })
        // Le clavier se referme et laisse la place au mini-lecteur.
        ui.waitUntil(5_000) { ui.onAllNodes(hasContentDescription("Mettre en pause")).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("parcours1").fetchSemanticsNodes().let { assertEquals(2, it.size) }
        ui.onAllNodesWithText("parcours1")[1].performClick()
        ui.onNodeWithText("EN LECTURE").assertIsDisplayed()

        ui.onNodeWithContentDescription("Piste suivante").performClick()
        ui.waitUntil(5_000) { container.player.state.value.current?.title == "parcours2" }
        ui.onNodeWithText("EN LECTURE").performTouchInput { swipeDown(startY = centerY, endY = centerY + 1_200f) }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("EN LECTURE").fetchSemanticsNodes().isEmpty() }
    }

    /** Un geste court et vif : le doigt se lève bien avant la moitié de la page. */
    private fun flick(title: String, direction: Int) {
        ui.onAllNodesWithText(title).onLast().performTouchInput {
            swipe(center, center + Offset(direction * 70.dp.toPx(), 0f), durationMillis = 80)
        }
    }

    private fun waitForPlaying(title: String) = ui.waitUntil(5_000) {
        var playing: String? = null
        instrumentation.runOnMainSync { playing = container.player.exo.currentMediaItem?.mediaMetadata?.title?.toString() }
        playing == title && container.player.state.value.current?.title == title
    }

    @Test
    fun chaqueGesteChangeLaMusiqueDesLePremier() {
        search("parcours")
        tap("parcours0")
        ui.waitUntil(10_000) { container.player.state.value.isPlaying }
        ui.waitUntil(5_000) { ui.onAllNodes(hasContentDescription("Mettre en pause")).fetchSemanticsNodes().isNotEmpty() }
        flick("parcours0", -1)
        waitForPlaying("parcours1")
        flick("parcours1", -1)
        waitForPlaying("parcours2")
        flick("parcours2", 1)
        waitForPlaying("parcours1")
    }

    /** Le lecteur n'a plus de pochette : c'est devant le feu, bien au-dessus du titre, que l'on glisse. */
    @Test
    fun glisserDevantLeFeuChangeDeMorceau() {
        search("parcours")
        tap("parcours0")
        ui.waitUntil(10_000) { container.player.state.value.isPlaying }
        ui.waitUntil(5_000) { ui.onAllNodes(hasContentDescription("Mettre en pause")).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("parcours0")[1].performClick()
        ui.onNodeWithText("EN LECTURE").assertIsDisplayed()
        fun flickFire(direction: Int) = ui.onNodeWithText("EN LECTURE").performTouchInput {
            // Ce nœud est l'écran entier, dont l'en-tête fait partie.
            val fire = Offset(centerX, height * 0.35f)
            swipe(fire, fire + Offset(direction * 70.dp.toPx(), 0f), durationMillis = 80)
        }
        flickFire(-1)
        waitForPlaying("parcours1")
        flickFire(1)
        waitForPlaying("parcours0")
        ui.onNodeWithText("EN LECTURE").assertIsDisplayed()
    }

    @Test
    fun lEcranOuvertSurvitALaRecreationDeLActivite() {
        search("parcours")
        activity.recreate()
        waitForText("parcours0")
        ui.onNode(hasSetTextAction() and hasText("parcours")).assertIsDisplayed()
        pressBack()
        waitForText("Morceaux")
        assertFalse(ui.onAllNodesWithText("Morceaux").fetchSemanticsNodes().isEmpty())
    }
}
