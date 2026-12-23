package app.budgetmensile.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private class AddOption(val label: String, val icon: ImageVector, val degrees: Double, val onPick: () -> Unit)

private val ImageIcon = icon("Image", "M21 3H3v18h18V3zM5 17l3.500-4.500 2.500 3 3.500-4.500L19 17z")

/** Le voci si aprono ad arco attorno al pulsante, che sta nell'angolo: una sopra, una a sinistra. */
@Composable
fun AddMenu(state: BudgetState, files: FileActions, button: Rect) {
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) }
    fun pick(action: () -> Unit) {
        state.adding = false
        action()
    }
    val options = listOf(
        AddOption(t.addExpense, Icons.Default.Edit, 90.0) { state.sheet = Sheet.NewExpense() },
        AddOption(t.importScreenshot, ImageIcon, 165.0, files.pickScreenshot),
    )
    val close = t.closeMenu
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * open.value.coerceIn(0f, 1f)))
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { state.adding = false }
            .semantics { contentDescription = close },
    )
    options.forEach { option ->
        val angle = option.degrees * PI / 180
        Column(
            Modifier.layout { measurable, limits ->
                val item = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                val reach = 128.dp.toPx() * open.value
                val x = button.center.x + reach * cos(angle)
                val y = button.center.y - reach * sin(angle)
                layout(limits.maxWidth, limits.maxHeight) {
                    // Il cerchio è in fondo alla colonna, sotto la scritta.
                    item.place((x - item.width / 2).roundToInt(), (y + 28.dp.toPx() - item.height).roundToInt())
                }
            }.alpha(open.value.coerceIn(0f, 1f)).clickable(role = Role.Button) { pick(option.onPick) },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                option.label,
                Modifier.widthIn(max = 148.dp).clip(MaterialTheme.shapes.small).background(colors.surface).padding(horizontal = 10.dp, vertical = 5.dp),
                color = colors.onSurface, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge,
            )
            Box(Modifier.size(56.dp).background(colors.surface, CircleShape), Alignment.Center) { Icon(option.icon, null, tint = colors.onSurface) }
        }
    }
    Box(
        Modifier.layout { measurable, limits ->
            val item = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
            layout(limits.maxWidth, limits.maxHeight) {
                item.place((button.center.x - item.width / 2).roundToInt(), (button.center.y - item.height / 2).roundToInt())
            }
        }.size(56.dp).clip(CircleShape).background(colors.primaryContainer).clickable(role = Role.Button) { state.adding = false },
        Alignment.Center,
    ) { Icon(Icons.Default.Add, null, Modifier.rotate(45f * open.value), tint = colors.onPrimaryContainer) }
}
