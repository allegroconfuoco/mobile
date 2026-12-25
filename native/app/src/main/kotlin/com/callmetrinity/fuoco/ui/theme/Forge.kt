package com.callmetrinity.fuoco.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callmetrinity.fuoco.R
import kotlin.math.absoluteValue

/** Palette « braise » sur fond sombre (direction Forge). */
object ForgeColors {
    val background = Color(0xFF141110)
    val surface = Color(0xFF1C1714)
    val surfaceNav = Color(0xFF171310)

    val accent = Color(0xFFFF5A1F)
    val accentIcon = Color(0xFFFF6A2B)
    val accentLabel = Color(0xFFFF7A45)
    val onAccent = Color(0xFF1A0D07)
    val danger = Color(0xFFE5544B)

    val textPrimary = Color(0xFFFAF4EE)
    val textSecondary = Color(0xFF948578)
    val textMuted = Color(0xFF6F635A)

    val border = Color.White.copy(alpha = 0.08f)
    val borderFaint = Color.White.copy(alpha = 0.05f)
    val borderStrong = Color.White.copy(alpha = 0.14f)
}

object ForgeSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

object ForgeRadii {
    val sm = 4.dp
    val md = 6.dp
    val lg = 8.dp
    val pill = 100.dp
}

private val Schibsted = FontFamily(
    Font(R.font.schibsted_medium, FontWeight.Medium),
    Font(R.font.schibsted_semibold, FontWeight.SemiBold),
    Font(R.font.schibsted_bold, FontWeight.Bold),
    Font(R.font.schibsted_extrabold, FontWeight.ExtraBold),
)

/** Les libellés `label` et `tabLabel` s'affichent en majuscules : à la charge de l'appelant. */
object ForgeType {
    val display = style(FontWeight.ExtraBold, 30f, -0.6f, ForgeColors.textPrimary)
    val title = style(FontWeight.ExtraBold, 22f, -0.4f, ForgeColors.textPrimary)
    val heading = style(FontWeight.Bold, 15f, 0f, ForgeColors.textPrimary)
    val body = style(FontWeight.Medium, 13f, 0f, ForgeColors.textSecondary)
    val label = style(FontWeight.Bold, 11f, 1.4f, ForgeColors.textSecondary)
    val tabLabel = style(FontWeight.Bold, 9.5f, 0.8f, ForgeColors.textMuted)

    private fun style(weight: FontWeight, size: Float, tracking: Float, color: Color) = TextStyle(
        fontFamily = Schibsted,
        fontWeight = weight,
        fontSize = size.sp,
        letterSpacing = tracking.sp,
        color = color,
    )
}

private val coverGradients = listOf(
    Color(0xFFFF7A45) to Color(0xFFB3260D),
    Color(0xFFFF5A1F) to Color(0xFF7A1E0A),
    Color(0xFFF0921F) to Color(0xFFB3260D),
    Color(0xFFE0381A) to Color(0xFF4A0E06),
    Color(0xFFFF6A2B) to Color(0xFF8A1B0C),
)

/** Dégradé de repli stable pour une piste sans pochette, choisi d'après son titre et son artiste. */
fun coverGradient(seed: String): Pair<Color, Color> =
    // Même hachage (31, sur 32 bits) que l'app React Native : chaque piste garde sa couleur.
    coverGradients[(seed.hashCode().toLong().absoluteValue % coverGradients.size).toInt()]
