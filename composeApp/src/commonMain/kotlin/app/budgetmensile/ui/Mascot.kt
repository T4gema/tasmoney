package app.budgetmensile.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.budgetmensile.Mood
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Un diavolo della Tasmania in stile manga. Il disegno è in tools/mascot.py. */
@Composable
fun Mascot(mood: Mood, modifier: Modifier = Modifier, onPoke: () -> Unit = {}) {
    var blinking by remember { mutableStateOf(false) }
    val jump = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val open = remember(mood) { Drawing(mood, blinking = false) }
    val closed = remember(mood) { Drawing(mood, blinking = true) }
    LaunchedEffect(mood) {
        blinking = false
        while (mood != Mood.Asleep) {
            delay(4_000)
            blinking = true
            delay(130)
            blinking = false
        }
    }
    val description = t.mascotDescription(mood)
    // Al buio i due toni si scambiano solo di luminosità: il diavolo resta scuro su fondo chiaro.
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val ink = if (LocalAccents.current.colored) Color(0xFF2A2140) else if (dark) colors.surface else colors.onSurface
    val paper = if (dark) colors.onSurface else colors.surface
    val disc = LocalAccents.current.disc ?: paper
    Canvas(
        modifier
            .aspectRatio(1f)
            .graphicsLayer { translationY = jump.value * size.height }
            .clip(CircleShape)
            .clickable(onClickLabel = t.pokeMascot) {
                onPoke()
                scope.launch {
                    jump.animateTo(-0.12f, tween(110))
                    jump.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                }
            }
            .semantics { contentDescription = description },
    ) { with(if (blinking) closed else open) { draw(ink, paper, disc) } }
}

/** Lo stesso disegno come immagine, per il widget. */
fun mascotBitmap(mood: Mood, pixels: Int): ImageBitmap {
    val image = ImageBitmap(pixels, pixels)
    val size = Size(pixels.toFloat(), pixels.toFloat())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), size) {
        with(Drawing(mood, blinking = false)) { draw(SepiaInk, IvoryPaper, IvoryPaper) }
    }
    return image
}

/** Tracciati già pronti, per non rileggerli a ogni fotogramma. */
private class Drawing(mood: Mood, blinking: Boolean) {
    private class Shape(val path: Path, val white: Boolean, val stroke: Float)

    private val disc = Path().apply { addOval(Rect(Offset(100f, 100f), 98f)) }
    private val shapes = pose(mood).let { it.background + it.figure + (if (blinking) closedEyes else it.eyes) + it.front }
        .map { Shape(PathParser().parsePathString(it.path).toPath(), it.white, it.stroke) }

    fun DrawScope.draw(ink: Color, paper: Color, background: Color) = scale(size.width / 200f, size.height / 200f, pivot = Offset.Zero) {
        clipPath(disc) {
            drawRect(background, size = Size(200f, 200f))
            shapes.forEach {
                val style = if (it.stroke == 0f) Fill else Stroke(it.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(it.path, if (it.white) paper else ink, style = style)
            }
        }
        drawCircle(ink, 97f, Offset(100f, 100f), style = Stroke(5f))
    }
}
