package com.callmetrinity.fuoco.ui

import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {
    @Test
    fun `empile, ignore le double tap et revient jusqu'aux morceaux`() {
        val nav = Navigator()
        assertFalse(nav.canGoBack)
        nav.select(Tab.Artists)
        nav.open(Screen.Artist("Björk"))
        nav.open(Screen.Artist("Björk"))
        nav.open(Screen.Album("Björk", "Homogenic"))
        assertEquals(2, nav.stack.size)
        nav.back()
        assertEquals(listOf(Screen.Artist("Björk")), nav.stack)
        nav.back()
        assertEquals(Tab.Artists, nav.tab)
        assertTrue(nav.canGoBack)
        nav.back()
        assertEquals(Tab.Tracks, nav.tab)
        assertFalse(nav.canGoBack)
    }

    @Test
    fun `changer d'onglet vide la pile`() {
        val nav = Navigator()
        nav.open(Screen.Settings)
        nav.select(Tab.Tracks)
        assertTrue(nav.stack.isEmpty())
    }

    @Test
    fun `la pile survit à une sauvegarde`() {
        val stack = listOf(Screen.Search, Screen.Album("AC/DC", "Back \"in\" Black"), Screen.Playlist("1"), Screen.PlaylistAdd("1"))
        assertEquals(stack, Json.decodeFromString<List<Screen>>(Json.encodeToString<List<Screen>>(stack)))
    }
}

class FormatTest {
    @Test
    fun durees() {
        assertEquals("0:00", formatClock(-5))
        assertEquals("3:05", formatClock(185_900))
        assertEquals("75:00", formatClock(4_500_000))
        assertEquals("1 s", formatDuration(0))
        assertEquals("45 s", formatDuration(45_000))
        assertEquals("12 min", formatDuration(720_000))
        assertEquals("1 h", formatDuration(3_599_000))
        assertEquals("3 h 05 min", formatDuration(11_100_000))
    }

    @Test
    fun libelles() {
        assertEquals("0 titre", countLabel(0, "titre"))
        assertEquals("2 titres", countLabel(2, "titre"))
        assertEquals("512 o", formatBytes(512))
        assertEquals("189 Ko", formatBytes(193_536))
        assertEquals("1,5 Mo", formatBytes(1_572_864))
        val today = LocalDate.of(2026, 12, 25)
        assertEquals("Aujourd’hui", dayLabel(today, today))
        assertEquals("Hier", dayLabel(today.minusDays(1), today))
        assertEquals("Lundi 21 décembre", dayLabel(LocalDate.of(2026, 12, 21), today))
    }
}
