package com.callmetrinity.fuoco.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callmetrinity.fuoco.ui.LocalUi
import com.callmetrinity.fuoco.ui.components.IconButton
import com.callmetrinity.fuoco.ui.theme.ForgeColors
import kotlinx.coroutines.launch

@Composable
fun HeartButton(trackId: String, size: Dp = 22.dp, box: Dp = 40.dp) {
    val ui = LocalUi.current
    val favorites by ui.app.favorites.ids.collectAsStateWithLifecycle()
    val liked = trackId in favorites
    IconButton(
        "favorite",
        if (liked) "Retirer des favoris" else "Ajouter aux favoris",
        onClick = {
            ui.scope.launch {
                if (liked) ui.app.favorites.remove(listOf(trackId)) else ui.app.favorites.add(listOf(trackId))
            }
            ui.toast(if (liked) "Retiré des favoris" else "Ajouté aux favoris", "favorite")
        },
        size = size,
        box = box,
        color = if (liked) ForgeColors.accent else ForgeColors.textSecondary,
        filled = liked,
    )
}
