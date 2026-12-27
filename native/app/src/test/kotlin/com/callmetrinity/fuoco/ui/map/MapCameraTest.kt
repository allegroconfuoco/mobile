package com.callmetrinity.fuoco.ui.map

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapCameraTest {
    private val camera = MapCamera().apply {
        view = Size(1_000f, 2_000f)
        frame = Size(800f, 1_800f)
    }

    private fun assertAt(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.5f)
        assertEquals(expected.y, actual.y, 0.5f)
    }

    @Test
    fun `au depart, toute la carte tient a l'ecran`() {
        assertAt(Offset(100f, 100f), camera.toScreen(0f, 0f))
        assertAt(Offset(900f, 1_900f), camera.toScreen(1f, 1f))
    }

    @Test
    fun `ce qui est sous les doigts y reste pendant le zoom`() {
        val before = camera.toScreen(0.3f, 0.6f)
        camera.zoomBy(3f, before)
        assertAt(before, camera.toScreen(0.3f, 0.6f))
    }

    @Test
    fun `la carte suit le doigt sans jamais sortir de l'ecran`() {
        camera.move(Offset(300f, 0f))
        assertAt(Offset(500f, 1_000f), camera.toScreen(0.5f, 0.5f))
        camera.zoomBy(2f, Offset(500f, 1_000f))
        camera.move(Offset(100f, -200f))
        assertAt(Offset(600f, 800f), camera.toScreen(0.5f, 0.5f))
        camera.move(Offset(1e6f, 1e6f))
        assertAt(Offset(100f, 100f), camera.toScreen(0f, 0f))
        camera.zoomBy(0.01f, Offset(500f, 1_000f))
        assertAt(Offset(100f, 100f), camera.toScreen(0f, 0f))
    }

    @Test
    fun `l'ecran et la carte se convertissent dans les deux sens`() {
        camera.zoomBy(2.5f, Offset(200f, 700f))
        assertAt(Offset(321f, 654f), camera.toMap(Offset(321f, 654f)).let { camera.toScreen(it.x, it.y) })
    }

    @Test
    fun `la courbe du feu passe par toutes les braises`() {
        val stops = listOf(Offset(0f, 0f), Offset(0.4f, 0.2f), Offset(0.3f, 0.7f), Offset(1f, 1f))
        val curve = Trace.curve(stops).points
        for ((i, stop) in stops.withIndex()) assertEquals(0f, (curve[i * Trace.STEPS] - stop).getDistance(), 1e-5f)
    }

    @Test
    fun `un panneau en bas fait reculer la carte sans rien cacher`() = runBlocking {
        val hidden = camera.view.height * 0.3f
        withContext(StillClock) { camera.cover(hidden) }
        for (corner in listOf(Offset(0f, 0f), Offset(1f, 1f))) {
            val place = camera.toScreen(corner.x, corner.y)
            assertTrue(place.y in 0f..camera.view.height - hidden && place.x in 0f..camera.view.width)
            assertAt(corner, camera.toMap(place))
        }
    }

    /** Une horloge d'images qui avance d'une seconde à chaque image. */
    private object StillClock : MonotonicFrameClock {
        private var now = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            now += 1_000_000_000L
            return onFrame(now)
        }
    }
}
