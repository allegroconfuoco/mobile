package com.callmetrinity.fuoco.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.foundation.shape.RoundedCornerShape
import com.callmetrinity.fuoco.library.Track
import com.callmetrinity.fuoco.ui.Icon
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import com.callmetrinity.fuoco.ui.theme.ForgeRadii
import com.callmetrinity.fuoco.ui.theme.coverGradient

/** Pochette carrée, ou dégradé de repli choisi d'après [seed]. La taille vient du [modifier]. */
@Composable
fun Cover(
    uri: String?,
    seed: String,
    modifier: Modifier = Modifier,
    icon: String = "music_note",
    iconSize: Dp = 22.dp,
    iconFilled: Boolean = false,
    radius: Dp = ForgeRadii.sm,
) {
    var failed by remember(uri) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(radius)), contentAlignment = Alignment.Center) {
        if (uri == null || failed) {
            val brush = remember(seed) { coverGradient(seed).let { Brush.linearGradient(listOf(it.first, it.second)) } }
            Box(Modifier.fillMaxSize().background(brush), contentAlignment = Alignment.Center) {
                Icon(icon, size = iconSize, color = ForgeColors.onAccent, filled = iconFilled)
            }
        } else {
            AsyncImage(
                model = uri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().background(ForgeColors.surface),
                contentScale = ContentScale.Crop,
                onError = { failed = true },
            )
        }
    }
}

@Composable
fun TrackCover(track: Track, modifier: Modifier, iconSize: Dp = 22.dp, radius: Dp = ForgeRadii.sm) =
    Cover(track.artworkUri, track.title + track.artist.orEmpty(), modifier, iconSize = iconSize, radius = radius)
