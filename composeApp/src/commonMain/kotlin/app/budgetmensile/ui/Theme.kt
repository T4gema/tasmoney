package app.budgetmensile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Inchiostro seppia e carta avorio: il contrasto resta alto per leggere, ma senza il nero e il bianco puri che stancano. */
val SepiaInk = Color(0xFF2E2A26)
val IvoryPaper = Color(0xFFFAF6EE)

/**
 * Inchiostro e carta, come una tavola manga stampata: un solo tono scuro e uno chiaro. Gli unici colori hanno un significato:
 * [ColorScheme.error] (rosso) per i valori negativi e [ColorScheme.tertiary] (verde) per i rimborsi.
 * Ogni ruolo è definito: quelli omessi prenderebbero i viola predefiniti di Material.
 */
private fun inkScheme(base: ColorScheme, ink: Color, paper: Color, red: Color, green: Color, soft: Color, line: Color) =
    base.copy(
        primary = ink, onPrimary = paper, primaryContainer = ink, onPrimaryContainer = paper, inversePrimary = paper,
        secondary = ink, onSecondary = paper, secondaryContainer = ink, onSecondaryContainer = paper,
        tertiary = green, onTertiary = paper, tertiaryContainer = green, onTertiaryContainer = paper,
        background = paper, onBackground = ink, surface = paper, onSurface = ink,
        surfaceVariant = paper, onSurfaceVariant = soft, surfaceTint = paper,
        inverseSurface = ink, inverseOnSurface = paper,
        error = red, onError = paper, errorContainer = red, onErrorContainer = paper,
        outline = ink, outlineVariant = line, scrim = SepiaInk,
        surfaceBright = paper, surfaceDim = paper, surfaceContainerLowest = paper, surfaceContainerLow = paper,
        surfaceContainer = paper, surfaceContainerHigh = paper, surfaceContainerHighest = paper,
    )

private val PaperLight = inkScheme(
    lightColorScheme(), ink = SepiaInk, paper = IvoryPaper, red = Color(0xFFB3322F), green = Color(0xFF2F7A4B),
    soft = Color(0xFF6B645B), line = Color(0xFF968B7C),
)
private val PaperDark = inkScheme(
    darkColorScheme(), ink = Color(0xFFE9E2D6), paper = Color(0xFF211E1B), red = Color(0xFFF0837D), green = Color(0xFF7CC79A),
    soft = Color(0xFFB3AA9D), line = Color(0xFF7D7468),
)

private val Aubergine = Color(0xFF2A2140)
private val Amber = Color(0xFFFFC04A)

/** Copertina a colori: indaco per ciò che si tocca, ambra per aggiungere. */
private fun ColorScheme.colored(indigo: Color, onIndigo: Color) = copy(
    primary = indigo, onPrimary = onIndigo, secondary = indigo, onSecondary = onIndigo,
    secondaryContainer = indigo, onSecondaryContainer = onIndigo,
    primaryContainer = Amber, onPrimaryContainer = Aubergine,
)
private val ColorLight = inkScheme(
    lightColorScheme(), ink = Aubergine, paper = Color(0xFFFFF9EF), red = Color(0xFFC02F3C), green = Color(0xFF0B7A5E),
    soft = Color(0xFF665D78), line = Color(0xFF958CA6),
).colored(Color(0xFF4B4FC4), Color.White)
private val ColorDark = inkScheme(
    darkColorScheme(), ink = Color(0xFFEFE8F7), paper = Color(0xFF1E1A2B), red = Color(0xFFFF8E93), green = Color(0xFF63D3B0),
    soft = Color(0xFFB4AAC6), line = Color(0xFF766C8C),
).colored(Color(0xFF9DA2FF), Aubergine)
private fun hero(indigo: Color) = inkScheme(
    darkColorScheme(), ink = Color(0xFFFFF9EF), paper = indigo, red = Color(0xFFFFC4C0), green = Color(0xFFA8F0CF),
    soft = Color(0xFFDFDDFB), line = Color(0xFFA9ABEA),
)

/** Stile dell'app: la tavola in seppia o la copertina a colori. */
enum class Look { Paper, Color }

enum class ThemeMode { System, Light, Dark }

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/** Colori delle tre parti dello stipendio. In seppia sono tutti inchiostro e le distingue il retino. */
class Accents(
    val needs: Color, val wants: Color, val savings: Color,
    /** Fondo della mascotte; null per la carta. */
    val disc: Color?,
    /** Colori del riquadro principale; null se è come gli altri. */
    val hero: ColorScheme?,
) {
    val colored get() = hero != null
}

val LocalAccents = staticCompositionLocalOf { Accents(SepiaInk, SepiaInk, SepiaInk, null, null) }

private val AccentsLight = Accents(Color(0xFF4B4FC4), Color(0xFFE08A00), Color(0xFF0E9384), Amber, hero(Color(0xFF4B4FC4)))
private val AccentsDark = Accents(Color(0xFF7F86F0), Color(0xFFD08A1E), Color(0xFF1FA492), Amber, hero(Color(0xFF3A3A94)))

/** Angoli morbidi. */
private val PanelShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun BudgetTheme(dark: Boolean = isSystemInDarkTheme(), look: Look = Look.Paper, content: @Composable () -> Unit) {
    val scheme = if (look == Look.Paper) (if (dark) PaperDark else PaperLight) else if (dark) ColorDark else ColorLight
    val accents = if (look == Look.Color) (if (dark) AccentsDark else AccentsLight)
    else scheme.onSurface.let { Accents(it, it, it, null, null) }
    CompositionLocalProvider(LocalAccents provides accents) {
        MaterialTheme(colorScheme = scheme, shapes = PanelShapes, content = content)
    }
}

/** Il riquadro principale: pieno di colore nello stile a colori, altrimenti uguale agli altri. */
@Composable
fun HeroPanel(content: @Composable ColumnScope.() -> Unit) {
    val scheme = LocalAccents.current.hero ?: MaterialTheme.colorScheme
    val frame = Modifier.fillMaxWidth().panel(scheme.surface).padding(20.dp)
    MaterialTheme(colorScheme = scheme, shapes = PanelShapes) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface) { Column(frame, content = content) }
    }
}

/** Vignetta: bordo d'inchiostro sottile e ombra piena ma leggera. */
@Composable
fun Modifier.panel(fill: Color = MaterialTheme.colorScheme.surface): Modifier {
    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.surface
    val shade = lerp(paper, ink, 0.18f)
    val shape = MaterialTheme.shapes.medium
    return padding(end = 4.dp, bottom = 4.dp)
        .drawBehind {
            translate(4.dp.toPx(), 4.dp.toPx()) { drawOutline(shape.createOutline(size, layoutDirection, this), shade) }
        }
        .clip(shape)
        .background(fill)
        .border(1.5.dp, ink, shape)
}

/** Fumetto con la punta in alto a destra, verso la mascotte. */
object SpeechBubble : Shape {
    val Tail = 10.dp

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val tail = with(density) { Tail.toPx() }
        val corner = CornerRadius((size.height - tail) * 0.45f)
        val bubble = Path().apply { addRoundRect(RoundRect(0f, tail, size.width, size.height, corner)) }
        val point = Path().apply {
            moveTo(size.width * 0.74f, tail * 1.1f)
            lineTo(size.width * 0.86f, 0f)
            lineTo(size.width * 0.82f, tail * 1.1f)
            close()
        }
        return Outline.Generic(Path.combine(PathOperation.Union, bubble, point))
    }
}
