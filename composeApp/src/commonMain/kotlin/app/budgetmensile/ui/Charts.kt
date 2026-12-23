package app.budgetmensile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.budgetmensile.MonthFlow
import kotlin.math.absoluteValue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/** Retini da manga: distinguono le serie senza bisogno di colori. Nello stile a colori diventano tinte piene. */
enum class Tone { Full, Dots, Stripes }

private fun DrawScope.ink(fill: Tone, accents: Accents, topLeft: Offset, size: Size) {
    if (size.width <= 0f || size.height <= 0f) return
    val color = when (fill) {
        Tone.Full -> accents.needs
        Tone.Dots -> accents.wants
        Tone.Stripes -> accents.savings
    }
    if (fill == Tone.Full || accents.colored) return drawRect(color, topLeft, size)
    val step = 5.dp.toPx()
    clipRect(topLeft.x, topLeft.y, topLeft.x + size.width, topLeft.y + size.height) {
        if (fill == Tone.Dots) {
            var row = 0
            var y = topLeft.y + step / 2
            while (y < topLeft.y + size.height + step) {
                var x = topLeft.x + if (row % 2 == 0) step / 2 else step
                while (x < topLeft.x + size.width + step) {
                    drawCircle(color, 1.4.dp.toPx(), Offset(x, y))
                    x += step
                }
                y += step * 0.7f
                row++
            }
        } else {
            var x = topLeft.x - size.height
            while (x < topLeft.x + size.width) {
                drawLine(color, Offset(x, topLeft.y + size.height), Offset(x + size.height, topLeft.y), 1.8.dp.toPx())
                x += step * 1.2f
            }
        }
    }
    drawRect(color, topLeft, size, style = Stroke(1.5.dp.toPx()))
}

@Composable
fun Swatch(fill: Tone) {
    val accents = LocalAccents.current
    Canvas(Modifier.size(16.dp)) { ink(fill, accents, Offset.Zero, size) }
}

/** Una barra divisa in parti, con uno spazio sottile tra l'una e l'altra. */
@Composable
fun SplitBar(parts: List<Pair<Int, Tone>>) {
    val accents = LocalAccents.current
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val shown = parts.filter { it.first > 0 }
        val gap = 3.dp.toPx()
        val usable = size.width - gap * (shown.size - 1)
        var x = 0f
        shown.forEach { (share, fill) ->
            val width = usable * share / shown.sumOf { it.first }
            ink(fill, accents, Offset(x, 0f), Size(width, size.height))
            x += width + gap
        }
    }
}

/** Quanto è piena una quota. */
@Composable
fun FillBar(part: Float, fill: Tone = Tone.Full, height: Int = 12) {
    val accents = LocalAccents.current
    val colors = MaterialTheme.colorScheme
    val track = if (accents.colored) Modifier.background(lerp(colors.surface, colors.onSurface, 0.1f)) else Modifier.border(1.5.dp, colors.onSurface)
    Canvas(Modifier.fillMaxWidth().height(height.dp).then(track)) {
        ink(fill, accents, Offset.Zero, Size(size.width * part.coerceIn(0f, 1f), size.height))
    }
}

/** Confronto tra voci: la barra più lunga è la spesa maggiore. Valori scritti accanto. */
@Composable
fun BarList(items: List<Pair<String, Long>>) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val accents = LocalAccents.current
    val max = items.maxOfOrNull { it.second } ?: return@Column
    val total = items.sumOf { it.second }
    items.forEach { (name, cents) ->
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f))
                Text(
                    LocalMoney.current.percent(cents * 10_000 / total),
                    Modifier.padding(end = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(money(cents), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                ink(Tone.Full, accents, Offset.Zero, Size((size.width * cents / max).coerceAtLeast(2f), size.height))
            }
        }
    }
}

/** Entrate e spese affiancate, mese per mese. Le cifre esatte sono nell'elenco sotto. */
@Composable
fun MonthColumns(months: List<MonthFlow>) {
    val color = MaterialTheme.colorScheme.onSurface
    val accents = LocalAccents.current
    val shown = months.take(6).reversed()
    val max = shown.maxOf { maxOf(it.incomeCents, it.spentCents) }.coerceAtLeast(1)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(Tone.Stripes to t.monthIncome, Tone.Full to t.monthSpent).forEach { (fill, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Swatch(fill)
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Canvas(Modifier.fillMaxWidth().height(140.dp).clearAndSetSemantics { }) {
        val slot = size.width / shown.size
        val bar = (slot * 0.3f).coerceAtMost(28.dp.toPx())
        val gap = 2.dp.toPx()
        shown.forEachIndexed { i, m ->
            val center = slot * (i + 0.5f)
            fun column(cents: Long, left: Float, fill: Tone) {
                val h = size.height * cents.coerceAtLeast(0) / max
                ink(fill, accents, Offset(left, size.height - h), Size(bar, h))
            }
            column(m.incomeCents, center - bar - gap / 2, Tone.Stripes)
            column(m.spentCents, center + gap / 2, Tone.Full)
        }
        drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx())
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { }) {
        shown.forEach {
            Text(
                t.monthShort(it.month), Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/**
 * Valori nel tempo, con le date alla giusta distanza. Non parte da zero: conta la forma, e quanto è cambiato è scritto sopra.
 * Toccando o trascinando si legge un giorno.
 */
@Composable
fun DateLine(points: List<Pair<LocalDate, Long>>, format: @Composable (Long) -> String) {
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val color = LocalAccents.current.needs
    val paper = MaterialTheme.colorScheme.surface
    val soft = MaterialTheme.colorScheme.outlineVariant
    val start = points.first().first
    val span = start.daysUntil(points.last().first).coerceAtLeast(1)
    fun part(i: Int) = start.daysUntil(points[i].first).toFloat() / span
    fun pick(x: Float, width: Int) {
        picked = points.indices.minByOrNull { (part(it) - x / width).absoluteValue }
    }
    Text(
        picked?.let { t.full(points[it].first) + ": " + format(points[it].second) } ?: t.touchChart,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (picked != null) FontWeight.Bold else null,
        color = if (picked != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(4.dp))
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).clearAndSetSemantics { }
            .pointerInput(points) { detectTapGestures { pick(it.x, size.width) } }
            .pointerInput(points) { detectHorizontalDragGestures { change, _ -> pick(change.position.x, size.width) } },
    ) {
        val inset = 7.dp.toPx()
        val low = points.minOf { it.second }
        val range = (points.maxOf { it.second } - low).coerceAtLeast(1)
        fun at(i: Int) = Offset(
            inset + (size.width - inset * 2) * part(i),
            inset + (size.height - inset * 2) * (1 - (points[i].second - low).toFloat() / range),
        )
        val line = Path().apply { points.indices.forEach { i -> at(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        val area = Path().apply {
            addPath(line)
            lineTo(at(points.lastIndex).x, size.height)
            lineTo(at(0).x, size.height)
            close()
        }
        drawPath(area, color.copy(alpha = 0.1f))
        drawLine(soft, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        drawPath(line, color, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
        picked?.let { drawLine(color, Offset(at(it).x, 0f), Offset(at(it).x, size.height), 1.dp.toPx()) }
        listOf(picked ?: points.lastIndex).forEach {
            drawCircle(paper, 7.dp.toPx(), at(it))
            drawCircle(color, 5.dp.toPx(), at(it))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(points.first(), points.last()).forEachIndexed { i, (day, value) ->
            Column(horizontalAlignment = if (i == 0) Alignment.Start else Alignment.End) {
                Text(t.full(day), style = MaterialTheme.typography.labelMedium)
                Text(format(value), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Risparmio di ogni mese: sopra la linea si è messo da parte, sotto si è speso più del ricevuto. Toccando si sceglie il mese. */
@Composable
fun SavingColumns(months: List<MonthFlow>) {
    val shown = months.filter { it.savingPercent != null }.take(12).reversed()
    var picked by remember(shown) { mutableStateOf(shown.lastIndex) }
    val m = shown[picked]
    val plus = MaterialTheme.colorScheme.tertiary
    val minus = MaterialTheme.colorScheme.error
    Row(verticalAlignment = Alignment.Bottom) {
        Text(t.month(m.year, m.month), Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                money(m.savedCents), color = if (m.savedCents < 0) minus else plus,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
            )
            Text(t.partOfIncome(m.savingPercent!!), style = MaterialTheme.typography.bodySmall)
        }
    }
    Spacer(Modifier.height(12.dp))
    SignedColumns(shown.map { MonthValue(it.year, it.month, it.savedCents) }, picked) { picked = it }
    if (shown.size > 1) Text(
        t.averageSaving(money(shown.sumOf { it.savedCents } / shown.size)), Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

data class MonthValue(val year: Int, val month: Int, val value: Long)

/** Una colonna per mese, dal più vecchio: sopra la linea i valori positivi, sotto i negativi. Toccando si sceglie il mese. */
@Composable
fun SignedColumns(months: List<MonthValue>, picked: Int, onPick: (Int) -> Unit) {
    val plus = MaterialTheme.colorScheme.tertiary
    val minus = MaterialTheme.colorScheme.error
    val line = MaterialTheme.colorScheme.onSurface
    Canvas(
        Modifier.fillMaxWidth().height(130.dp).clearAndSetSemantics { }.pointerInput(months) {
            detectTapGestures { onPick((it.x / size.width * months.size).toInt().coerceIn(months.indices)) }
        },
    ) {
        val top = months.maxOf { it.value }.coerceAtLeast(0)
        val bottom = months.minOf { it.value }.coerceAtMost(0)
        val unit = size.height / (top - bottom).coerceAtLeast(1)
        val zero = top * unit
        val slot = size.width / months.size
        val bar = (slot * 0.6f).coerceAtMost(40.dp.toPx())
        months.forEachIndexed { i, m ->
            val h = m.value.absoluteValue * unit
            drawRect(
                (if (m.value < 0) minus else plus).copy(alpha = if (i == picked) 1f else 0.45f),
                Offset(slot * (i + 0.5f) - bar / 2, if (m.value < 0) zero else zero - h), Size(bar, h),
            )
        }
        drawLine(line, Offset(0f, zero), Offset(size.width, zero), 2.dp.toPx())
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { }) {
        months.forEachIndexed { i, m ->
            Text(
                t.monthShort(m.month).let { if (months.size > 8) it.take(1).uppercase() else it }, Modifier.weight(1f),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                fontWeight = if (i == picked) FontWeight.Black else null,
            )
        }
    }
}
