package com.callmetrinity.fuoco.ui.player

import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.player.Player
import com.callmetrinity.fuoco.player.PlayerState
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Position de lecture, relue seulement quand l'app est à l'écran. À lire pendant le dessin. */
@Composable
fun rememberPosition(player: Player, state: PlayerState, intervalMs: Long = 200): State<Long> {
    val position = remember { mutableLongStateOf(player.positionMs) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.current, state.isPlaying, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // En pause, une déplacement de la position peut encore arriver (notification, casque).
            while (true) {
                position.longValue = player.positionMs
                delay(if (state.isPlaying) intervalMs else 500)
            }
        }
    }
    return position
}

/** Les morceaux de la file, que l'on fait défiler du doigt pour en changer. */
@Composable
fun TrackPager(state: PlayerState, onSkip: (Int) -> Unit, modifier: Modifier = Modifier, page: @Composable (Track) -> Unit) {
    val pager = rememberPagerState(state.index) { state.queue.size }
    val index by rememberUpdatedState(state.index)
    val skip by rememberUpdatedState(onSkip)

    // Le lecteur a changé de morceau : le carrousel suit.
    LaunchedEffect(state.index, state.queue.size, state.current?.id) {
        if (pager.currentPage == state.index) return@LaunchedEffect
        if (abs(pager.currentPage - state.index) == 1) {
            pager.animateScrollToPage(state.index)
        } else {
            pager.scrollToPage(state.index)
        }
    }

    // Le doigt a changé de page : le lecteur suit, une fois l'élan terminé. L'élan ne suit qu'un geste,
    // jamais les défilements ci-dessus. Ne pas guetter `isScrollInProgress` : il retombe un instant
    // entre le lever du doigt et l'élan, quand la page est encore l'ancienne.
    val snap = PagerDefaults.flingBehavior(pager)
    val fling = remember(pager, snap) {
        object : TargetedFlingBehavior {
            override suspend fun ScrollScope.performFling(
                initialVelocity: Float,
                onRemainingDistanceUpdated: (Float) -> Unit,
            ): Float {
                val remaining = with(snap) { performFling(initialVelocity, onRemainingDistanceUpdated) }
                if (pager.currentPage != index) skip(pager.currentPage)
                return remaining
            }
        }
    }

    HorizontalPager(pager, modifier.fillMaxSize(), beyondViewportPageCount = 1, flingBehavior = fling) { i ->
        state.queue.getOrNull(i)?.let { page(it) }
    }
}
