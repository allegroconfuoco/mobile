package com.callmetrinity.fuoco.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.callmetrinity.fuoco.R
import com.callmetrinity.fuoco.ui.theme.ForgeColors

private val Symbols = FontFamily(Font(R.font.symbols))
private val SymbolsFilled = FontFamily(Font(R.font.symbols_filled))

/**
 * Icône Material Symbols, dessinée par la ligature de son nom.
 *
 * La police est réduite aux 68 icônes de l'app : un nom absent s'affiche en toutes lettres.
 * La variante pleine n'existe que pour `favorite`.
 */
@Composable
fun Icon(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = ForgeColors.textPrimary,
    filled: Boolean = false,
) {
    // Taille en dp : une icône ne suit pas l'agrandissement du texte.
    val fontSize = with(LocalDensity.current) { size.toSp() }
    BasicText(
        text = name,
        modifier = modifier.clearAndSetSemantics {},
        style = TextStyle(
            fontFamily = if (filled) SymbolsFilled else Symbols,
            fontSize = fontSize,
            lineHeight = fontSize,
            color = color,
        ),
        maxLines = 1,
        softWrap = false,
    )
}
