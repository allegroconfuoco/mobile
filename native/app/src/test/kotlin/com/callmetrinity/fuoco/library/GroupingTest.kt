package com.callmetrinity.fuoco.library

import com.callmetrinity.fuoco.track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupingTest {
    @Test
    fun `un titre avec invite reste dans l'album de l'artiste`() {
        val tracks = listOf(
            track("A", artist = "Orelsan", album = "Civilisation"),
            track("B", artist = "Orelsan feat. Gringe", album = "Civilisation"),
            track("C", artist = "Orelsan (ft. Stromae)", album = "Civilisation"),
        )
        val album = buildAlbums(tracks).single()
        assertEquals("Orelsan", album.artist)
        assertEquals(3, album.trackCount)
    }

    @Test
    fun `une compilation se regroupe par artiste d'album`() {
        val tracks = listOf(
            track("A", artist = "X", album = "Compil", albumArtist = "Divers"),
            track("B", artist = "Y", album = "Compil", albumArtist = "Divers"),
        )
        assertEquals("Divers", buildAlbums(tracks).single().artist)
    }

    @Test
    fun `deux albums de meme nom restent separes`() {
        val tracks = listOf(track("A", "X", "Best of"), track("B", "Y", "Best of"))
        assertEquals(2, buildAlbums(tracks).size)
    }

    @Test
    fun `un album double suit disque puis piste, numeros manquants en fin`() {
        val tracks = listOf(
            track("Sans numéro", "X", "Double"),
            track("2-1", "X", "Double", trackNo = 1, discNo = 2),
            track("1-10", "X", "Double", trackNo = 10, discNo = 1),
            track("1-2", "X", "Double", trackNo = 2, discNo = 1),
        )
        val ordered = tracksForAlbum(tracks, albumKey("X", "Double"))
        assertEquals(listOf("1-2", "1-10", "2-1", "Sans numéro"), ordered.map { it.title })
        assertEquals(listOf(1, 2, null), groupByDisc(ordered).map { it.number })
    }

    @Test
    fun `tri et recherche ignorent accents et casse`() {
        val tracks = listOf(track("Zoo"), track("été"), track("Abeille"))
        assertEquals(listOf("Abeille", "été", "Zoo"), sortTracks(tracks, TrackSort.Title).map { it.title })
        assertEquals(listOf("été"), filterTracks(tracks, " ETE ").map { it.title })
        assertEquals(tracks, filterTracks(tracks, "  "))
    }

    @Test
    fun `ajouts recents, le plus recent en tete`() {
        val tracks = listOf(track("Vieux", addedAt = 1), track("Neuf", addedAt = 9), track("Inconnu"))
        assertEquals(listOf("Neuf", "Vieux", "Inconnu"), sortTracks(tracks, TrackSort.Recent).map { it.title })
    }

    @Test
    fun `une collaboration va chez chaque artiste connu en solo`() {
        val tracks = listOf(
            track("Solo", "Fred again.."),
            track("Duo", "Fred Again.. & Baby Keem"),
            track("Trio", "Fred again.., Skrillex x Flowdan"),
            track("Skrillex", "Skrillex"),
        )
        val index = ArtistIndex(tracks)
        val artists = buildArtists(tracks, index).associate { it.name to it.trackCount }
        assertEquals(mapOf("Fred again.." to 3, "Skrillex" to 2), artists)
        assertEquals(listOf("Solo", "Duo", "Trio"), tracksForArtist(tracks, index, "fred again..").map { it.title })
        assertEquals(listOf("Fred again..", "Skrillex"), index.pagesFor(tracks[2]))
    }

    @Test
    fun `un nom de groupe inconnu en solo reste entier`() {
        val tracks = listOf(track("September", "Earth, Wind & Fire"))
        assertEquals("Earth, Wind & Fire", buildArtists(tracks, ArtistIndex(tracks)).single().name)
        assertEquals(listOf("Malcolm X"), splitArtists("Malcolm X"))
    }

    @Test
    fun `sonneries et sons d'applications sont exclus par defaut`() {
        assertTrue(isAutoExcluded("/storage/emulated/0/Ringtones"))
        assertTrue(isAutoExcluded("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp Audio"))
        assertFalse(isAutoExcluded("/storage/emulated/0/Music/Build"))
        assertEquals("Music/Rock", displayFolder(folderOf("/storage/emulated/0/Music/Rock/a.mp3")))
        assertEquals("Racine", displayFolder(""))
    }

    @Test
    fun `cle de rapprochement identique a celle du serveur`() {
        assertEquals("bjork joga", matchKey("Björk", "Jóga"))
        assertEquals("joga", matchKey(null, "Jóga"))
    }
}
