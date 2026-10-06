package org.agnelli.podnotes.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Palette de la maquette, reprise telle quelle : fond presque noir, une seule couleur d'accent ambrée. */
object Couleurs {
    val Fond = Color(0xFF0E1012)
    val Surface = Color(0xFF16191C)
    val Surface2 = Color(0xFF1D2126)
    val Bord = Color(0xFF23282C)
    val Bord2 = Color(0xFF2E343A)
    val Texte = Color(0xFFE8EBED)
    val Clair = Color(0xFFC3C9CE)
    val Attenue = Color(0xFF939BA2)
    val Discret = Color(0xFF6E767D)
    val Accent = Color(0xFFE0A458)
    val AccentSombre = Color(0xFF3A2C1A)
    val Vert = Color(0xFF8FC49B)
    val Rouge = Color(0xFFE07A6E)
    val Pub = Color(0xFF3B4147)
    /** Ce que l'IA propose sans validation de l'auditeur (noms de voix) : à part de l'ambre et du vert. */
    val Violet = Color(0xFFB9A1E6)
    val VioletSombre = Color(0xFF2C2540)
    val Youtube = Color(0xFFE5483B)

    /** Une teinte par locuteur, même luminosité, teintes espacées. */
    val Locuteurs = listOf(
        Color(0xFF7FB2E5), Color(0xFFE0A458), Color(0xFF8FC49B),
        Color(0xFFD08AA8), Color(0xFFB5A0E0), Color(0xFF7FCFC4),
    )
}

/** Couleur Compose depuis un entier ARGB (Resultat.couleurs() rend des entiers). */
fun couleur(argb: Int) = Color(argb)

private val schema: ColorScheme = darkColorScheme(
    primary = Couleurs.Accent,
    onPrimary = Couleurs.Fond,
    primaryContainer = Couleurs.AccentSombre,
    onPrimaryContainer = Couleurs.Accent,
    secondary = Couleurs.Clair,
    onSecondary = Couleurs.Fond,
    background = Couleurs.Fond,
    onBackground = Couleurs.Texte,
    surface = Couleurs.Fond,
    onSurface = Couleurs.Texte,
    surfaceVariant = Couleurs.Surface2,
    onSurfaceVariant = Couleurs.Attenue,
    surfaceContainerLowest = Couleurs.Fond,
    surfaceContainerLow = Couleurs.Surface,
    surfaceContainer = Couleurs.Surface,
    surfaceContainerHigh = Couleurs.Surface2,
    surfaceContainerHighest = Couleurs.Surface2,
    outline = Couleurs.Bord2,
    outlineVariant = Couleurs.Bord,
    error = Couleurs.Rouge,
    onError = Couleurs.Fond,
)

val Mono = FontFamily.Monospace

private val typo = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
)

private val formes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun PodNotesTheme(contenu: @Composable () -> Unit) {
    MaterialTheme(colorScheme = schema, typography = typo, shapes = formes, content = contenu)
}
