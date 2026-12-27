package com.callmetrinity.fuoco.soundmap

import com.callmetrinity.fuoco.track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTest {
    private fun map(vararg places: Pair<Float, Float>, neighbors: (Int) -> List<Int> = { emptyList() }) =
        SoundMap(places.mapIndexed { i, (x, y) -> MapPoint(track("titre $i"), x, y, 0.5f, neighbors(i)) })

    /** Une grille de 20 sur 20. */
    private val grid = map(*Array(400) { it % 20 / 19f to it / 20 / 19f })

    @Test
    fun `un tracé en ligne droite suit ses braises dans l'ordre, dans les deux sens`() {
        val down = route(grid, listOf(0.5f, 0.5f), listOf(0f, 1f), 1.5f)
        assertEquals(ROUTE_TITLES, down.size)
        assertEquals(down.size, down.toSet().size)
        assertTrue(down.zipWithNext().all { (a, b) -> grid.points[b].y >= grid.points[a].y })
        assertTrue(down.all { grid.points[it].x in 0.4f..0.6f })

        val up = route(grid, listOf(0.5f, 0.5f), listOf(1f, 0f), 1.5f)
        assertTrue(grid.points[up.first()].y > 0.9f && grid.points[up.last()].y < 0.1f)
    }

    @Test
    fun `seules les braises proches du tracé sont prises`() {
        val map = map(0.1f to 0.5f, 0.3f to 0.52f, 0.5f to 0.5f, 0.5f to 0.9f, 0.9f to 0.1f)
        assertEquals(listOf(0, 1, 2), route(map, listOf(0.1f, 0.5f), listOf(0.5f, 0.5f), 1.5f))
    }

    @Test
    fun `entre deux braises voisines, celle qui ressemble a la precedente passe devant`() {
        val places = arrayOf(0f to 0.5f, 0.5f to 0.49f, 0.5f to 0.515f)
        fun second(liked: Int) = route(map(*places, neighbors = { if (it == 0) listOf(liked) else emptyList() }), listOf(0f, 0.5f), listOf(0.5f, 0.5f), 1f, count = 2)
        assertEquals(listOf(0, 1), second(1))
        assertEquals(listOf(0, 2), second(2))
    }

    @Test
    fun `un tracé trop court ou dans le vide ne donne rien`() {
        assertTrue(route(grid, emptyList(), emptyList(), 1.5f).isEmpty())
        assertTrue(route(grid, listOf(0.5f), listOf(0.5f), 1.5f).isEmpty())
        assertTrue(route(grid, listOf(0.5f, 0.51f), listOf(0.5f, 0.5f), 1.5f).isEmpty())
        assertTrue(route(map(0f to 0f), listOf(0.5f, 0.9f), listOf(0.5f, 0.9f), 1.5f).isEmpty())
    }
}
