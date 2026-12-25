package com.callmetrinity.fuoco.data

import com.callmetrinity.fuoco.db.FuocoDatabase
import com.callmetrinity.fuoco.library.matchKey
import kotlinx.serialization.Serializable

/**
 * Correspondance entre un fichier de ce téléphone et l'identifiant partagé du morceau.
 *
 * Playlists et écoutes visent l'identifiant partagé : elles survivent à un fichier remplacé, à une
 * réinstallation et au passage d'un appareil à l'autre.
 */
class TrackRegistry(private val database: FuocoDatabase) {
    private val queries = database.playlistsQueries

    /** À appeler dans une transaction. */
    fun sharedIdFor(localId: String): String {
        queries.sharedIdForLocal(localId).executeAsOneOrNull()?.let { return it }

        val label = queries.trackLabel(localId).executeAsOneOrNull()
        val key = matchKey(label?.artist, label?.title)
        if (key.isNotEmpty()) {
            queries.unlinkedSharedId(key).executeAsOneOrNull()?.let { sharedId ->
                queries.linkRegistry(localId, sharedId)
                return sharedId
            }
        }
        return uuid7().also { queries.insertRegistry(it, localId, label?.title, label?.artist, key) }
    }

    /**
     * Rattache les morceaux connus mais sans fichier à un fichier de même artiste et même titre.
     * Après une réinstallation, c'est ce qui rend les playlists à nouveau jouables.
     */
    fun relink() = database.transaction {
        val broken = queries.brokenRegistry().executeAsList()
        if (broken.isNotEmpty()) {
            val available = HashMap<String, String>()
            for (track in queries.unregisteredTracks().executeAsList()) {
                available.putIfAbsent(matchKey(track.artist, track.title), track.id)
            }
            for (entry in broken) {
                val localId = available.remove(entry.match_key) ?: continue
                queries.linkRegistry(localId, entry.shared_id)
            }
        }
        queries.resolveFavorites()
    }

    /**
     * Reçoit les morceaux connus du serveur et les rattache aux fichiers du téléphone.
     *
     * [merge] ne vaut que tant que rien n'a été envoyé : un morceau que ce téléphone avait déjà
     * numéroté de son côté prend alors l'identifiant du serveur. Sans cela, écouter un titre avant
     * de se connecter le rendrait introuvable dans les playlists du compte.
     */
    fun receive(tracks: List<RemoteTrack>, merge: Boolean) = database.transaction {
        if (tracks.isEmpty()) return@transaction
        for (track in tracks) {
            val key = matchKey(track.artist, track.title)
            queries.labelRegistry(track.title, track.artist, track.mbid, key, track.id)
            queries.insertRemoteRegistry(track.id, track.title, track.artist, track.mbid, key)
        }
        relink()
        if (!merge) return@transaction

        val remoteIds = tracks.mapTo(HashSet()) { it.id }
        for (track in tracks) {
            val key = matchKey(track.artist, track.title)
            if (key.isEmpty() || queries.registryEntry(track.id).executeAsOne().local_id != null) continue
            val own = queries.linkedRegistry(key).executeAsList().firstOrNull { it.shared_id !in remoteIds } ?: continue
            queries.repointPlaylistTracks(to = track.id, from = own.shared_id)
            queries.repointPlays(to = track.id, from = own.shared_id)
            queries.deleteRegistry(own.shared_id)
            queries.linkRegistry(own.local_id, track.id)
        }
    }
}

/** Un morceau décrit par le serveur ou une sauvegarde : de quoi le reconnaître, jamais le fichier. */
@Serializable
data class RemoteTrack(
    val id: String,
    val title: String? = null,
    val artist: String? = null,
    val mbid: String? = null,
)
