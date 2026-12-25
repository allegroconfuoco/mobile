package com.callmetrinity.fuoco.account

import com.callmetrinity.fuoco.memoryDatabase
import com.callmetrinity.fuoco.update.AppUpdate
import com.callmetrinity.fuoco.update.compareVersions
import com.callmetrinity.fuoco.update.updateFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AccountTest {
    private val server = FakeServer()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val database = memoryDatabase()
    private val store = MemorySessionStore()

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    private fun account(url: String = server.url) = Account(database, Api(url), store, scope)

    private suspend fun errorOf(block: suspend () -> Unit): ApiException {
        try {
            block()
        } catch (e: ApiException) {
            return e
        }
        fail("Une erreur était attendue")
        error("")
    }

    @Test
    fun `la connexion est gardee puis relue au lancement suivant`() = runBlocking {
        assertTrue(account().signIn("a@b.fr", "motdepasse"))
        assertEquals("a@b.fr", store.session?.email)
        assertEquals(store.session?.accessToken, account().accessToken())
        account().signOut()
        assertNull(store.session)
        assertNull(account().accessToken())
    }

    @Test
    fun `un jeton perime est renouvele une seule fois`() = runBlocking {
        store.session = Session("a", jwt("a", 0), "ancien")
        val account = account()
        val tokens = List(5) { async(Dispatchers.IO) { account.accessToken() } }.awaitAll()
        assertEquals(1, tokens.distinct().size)
        assertEquals(1, server.requests.count { it == "/api/token/refresh" })
    }

    @Test
    fun `une panne garde la session, un refus la ferme`() = runBlocking {
        val expired = Session("a", jwt("a", 0), "ancien")
        store.session = expired
        assertTrue(errorOf { account("http://127.0.0.1:1").accessToken() }.isOffline)
        for (status in listOf(500, 503, 429)) {
            server.failure = status to "<html>"
            assertEquals(status, errorOf { account().accessToken() }.status)
        }
        assertEquals(expired, store.session)

        server.failure = 401 to """{"message":"JWT Refresh Token Not Found"}"""
        assertNull(account().accessToken())
        assertNull(store.session)
    }

    @Test
    fun `changer de compte demande un accord avant d'effacer`() = runBlocking {
        val playlists = database.playlistsQueries
        val account = account()
        account.signIn("moi", "motdepasse")
        playlists.insertPlaylist("p", "Route", 1, 1)
        account.signOut()

        // Le même compte retrouve ses données.
        assertTrue(account.signIn("moi", "motdepasse"))
        assertEquals(1, playlists.livePlaylists().executeAsList().size)
        account.signOut()

        assertFalse(account.signIn("autre", "motdepasse"))
        assertNull(account.session.value)
        assertEquals(1, playlists.livePlaylists().executeAsList().size)

        assertTrue(account.signIn("autre", "motdepasse", replaceData = true))
        assertNotNull(account.session.value)
        assertTrue(playlists.livePlaylists().executeAsList().isEmpty())
    }

    @Test
    fun `les erreurs du serveur sont lisibles`() = runBlocking {
        val api = Api(server.url)
        server.failure = 401 to """{"code":401,"message":"Invalid credentials."}"""
        assertEquals("Email ou mot de passe incorrect.", errorOf { api.login("a", "b") }.message)
        server.failure = 422 to """{"detail":"email: déjà pris","violations":[{"message":"Cet email est déjà utilisé."}]}"""
        assertEquals("Cet email est déjà utilisé.", errorOf { api.register("a", "b", null) }.message)
        server.failure = 200 to "<html>"
        assertEquals("Réponse du serveur inattendue.", errorOf { api.login("a", "b") }.message)
    }

    @Test
    fun `propose ou impose la mise a jour`() = runBlocking {
        val published = Api(server.url).appVersion()
        val url = "https://exemple.fr/fuoco.apk"
        assertEquals(AppUpdate("4.1.0", url, isRequired = false), updateFor("4.0.0", published))
        assertEquals(AppUpdate("4.1.0", url, isRequired = true), updateFor("2.9.9", published))
        assertNull(updateFor("4.1.0", published))
        assertNull(updateFor("4.10.0", published))
        assertTrue(compareVersions("4.0.0-dev", "4.0.0") == 0)
        assertTrue(compareVersions("4", "3.9.9") > 0)
    }
}
