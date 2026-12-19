package com.kodetech.investimentos.ui.charts

import androidx.compose.foundation.border
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.clipRect
import com.kodetech.investimentos.ui.common.Motion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R
import com.kodetech.investimentos.domain.assets.AssetClass
import com.kodetech.investimentos.ui.theme.LocalTokens
import com.kodetech.investimentos.ui.theme.TabularNumbers
import java.math.BigDecimal

/** The point of a line chart under a tap at [x]: points spread from [gutter] (the axis labels) to [width]. */
internal fun lineTapIndex(x: Float, width: Float, gutter: Float, n: Int): Int =
    if (n <= 1) 0 else Math.round((x - gutter) / (width - gutter) * (n - 1)).coerceIn(0, n - 1)

/** §11.3: the color follows the class, never its rank. */
@Composable
fun AssetClass.chartColor(): Color = LocalTokens.current.let { t ->
    when (this) {
        AssetClass.ACOES -> t.chart1
        AssetClass.FII -> t.chart2
        AssetClass.CDB_LC, AssetClass.LCI_LCA, AssetClass.DEBENTURES_CRI_CRA -> t.chart3
        AssetClass.TESOURO -> t.chart4
        AssetClass.ETF, AssetClass.BDR -> t.chart5
        AssetClass.POUPANCA -> t.chart6
        AssetClass.FUNDO -> t.chart7
        AssetClass.CRIPTO -> t.chart8
        AssetClass.OUTRO -> t.chartOther
    }
}

/** Series slots for things that are not classes (assets in "Proventos por mês", lines). */
@Composable
fun slotColor(i: Int): Color = LocalTokens.current.let { t ->
    listOf(t.chart1, t.chart2, t.chart3, t.chart4, t.chart5, t.chart6, t.chart7).getOrElse(i) { t.chartOther }
}

/**
 * INV-T-P6-01: a heading, a chart whose accessible description is title + summary, and "Ver como tabela"
 * showing the same numbers. [table]: header row first.
 */
@Composable
fun ChartFrame(title: String, summary: String, table: List<List<String>>, modifier: Modifier = Modifier, chart: @Composable () -> Unit) {
    var asTable by rememberSaveable(title) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(top = 16.dp)) {
        val toggle = @Composable { m: Modifier -> TextButton(onClick = { asTable = !asTable }, modifier = m) { Text(stringResource(if (asTable) R.string.graf_ver_grafico else R.string.graf_ver_tabela)) } }
        // §12 font scale up to 200%: title and toggle on separate lines
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            // pull the button back by its inner padding so its text lines up with the title
            toggle(Modifier.offset(x = (-12).dp))
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            toggle(Modifier)
        }
        androidx.compose.animation.Crossfade(asTable, animationSpec = tween(Motion.TAP_MS), label = "table") { asTable ->
        if (asTable) Column {
            table.forEachIndexed { i, row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    row.forEachIndexed { j, cell ->
                        Text(
                            cell, Modifier.weight(if (j == 0) 1.4f else 1f),
                            style = (if (i == 0) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall).merge(TabularNumbers),
                            textAlign = if (j == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                }
                HorizontalDivider()
            }
        } else {
            Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$title. $summary" }) { chart() }
        }
        }
    }
}

data class LineSeries(val name: String, val color: Color, val values: List<BigDecimal?>, val dashed: Boolean = false)

/**
 * Lines over shared x positions. Tap shows [tooltip] for the nearest index. Legend with each series' last value
 * (§10.10), in text tokens. [axisLabel] labels the gridlines at the lowest, middle and highest value (null hides
 * them, e.g. discreet mode); [xLabels] are the first and last dates under the plot.
 */
@Composable
fun LineChart(
    series: List<LineSeries>, tooltip: (Int) -> String, endLabel: (BigDecimal) -> String, height: Int = 180,
    axisLabel: (BigDecimal) -> String? = { null }, xLabels: Pair<String, String>? = null,
) {
    val n = series.maxOfOrNull { it.values.size } ?: 0
    if (n == 0) return
    val all = series.flatMap { s -> s.values.filterNotNull() }
    if (all.isEmpty()) return
    val lo = all.min()
    val hi = all.max()
    val ticks = listOf(hi, lo.add(hi).divide(BigDecimal(2)), lo).distinct()
    val labels = ticks.map(axisLabel)
    // geometry only: money never leaves BigDecimal outside drawing
    val min = lo.toFloat()
    val max = hi.toFloat().let { if (it == min) min + 1f else it }
    var selected by remember(series) { mutableStateOf<Int?>(null) }
    // the lines draw themselves from left to right when the data or the period changes
    val reveal = remember(series) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(series) { reveal.animateTo(1f, tween(Motion.CHART_MS, easing = FastOutSlowInEasing)) }
    val dotRing = MaterialTheme.colorScheme.surface
    val tokens = LocalTokens.current
    val selColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.merge(TabularNumbers).copy(color = tokens.text2)
    val measured = labels.map { it?.let { t -> measurer.measure(t, axisStyle) } }
    // labels sit in a left gutter, centred on their gridline, so no line ever runs through them; dates align with the plot
    val gutterDp = with(androidx.compose.ui.platform.LocalDensity.current) {
        measured.maxOfOrNull { it?.size?.width ?: 0 }?.takeIf { it > 0 }?.toDp()?.plus(8.dp) ?: 0.dp
    }
    Canvas(Modifier.fillMaxWidth().height(height.dp).padding(vertical = 8.dp).pointerInput(n, gutterDp) {
        // the points sit right of the axis labels, so the tap is measured from there
        detectTapGestures { o ->
            val i = lineTapIndex(o.x, size.width.toFloat(), gutterDp.toPx(), n)
            selected = if (selected == i) null else i
        }
    }) {
        val gutter = gutterDp.toPx()
        val half = (measured.maxOfOrNull { it?.size?.height ?: 0 } ?: 0) / 2f
        val w = size.width - gutter
        val top = half
        val h = size.height - 2 * half
        fun x(i: Int) = gutter + if (n == 1) w / 2 else w * i / (n - 1)
        fun y(v: Float) = top + h - (v - min) / (max - min) * h
        ticks.forEachIndexed { k, t ->
            val ty = y(t.toFloat())
            drawLine(tokens.chartGrid, Offset(gutter, ty), Offset(size.width, ty), strokeWidth = 1f)
            measured[k]?.let { drawText(it, topLeft = Offset(0f, ty - it.size.height / 2f)) }
        }
        clipRect(right = gutter + w * reveal.value) { series.forEach { s ->
            val path = Path()
            var started = false
            s.values.forEachIndexed { i, v ->
                if (v == null) return@forEachIndexed
                if (!started) { path.moveTo(x(i), y(v.toFloat())); started = true } else path.lineTo(x(i), y(v.toFloat()))
            }
            drawPath(path, s.color, style = Stroke(width = 2.dp.toPx(), pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null))
        } }
        selected?.let { i ->
            drawLine(selColor, Offset(x(i), top), Offset(x(i), top + h), strokeWidth = 1f)
            // a dot on each line at the tapped date
            series.forEach { s -> s.values.getOrNull(i)?.let { v ->
                drawCircle(dotRing, 6.dp.toPx(), Offset(x(i), y(v.toFloat())))
                drawCircle(s.color, 4.dp.toPx(), Offset(x(i), y(v.toFloat())))
            } }
        }
    }
    xLabels?.let { (first, last) ->
        Row(Modifier.fillMaxWidth().padding(start = gutterDp)) {
            Text(first, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = tokens.text2)
            Text(last, style = MaterialTheme.typography.labelSmall, color = tokens.text2)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        series.forEach { s ->
            s.values.lastOrNull { it != null }?.let { v ->
                Text("● ", color = s.color, style = MaterialTheme.typography.bodySmall)
                Text(s.name + " " + endLabel(v) + "   ", style = MaterialTheme.typography.bodySmall.merge(TabularNumbers))
            }
        }
    }
    ChartTooltip(selected?.let(tooltip))
}

data class Bar(val label: String, val segments: List<Pair<Color, BigDecimal>>) {
    val total: BigDecimal get() = segments.fold(BigDecimal.ZERO) { a, s -> a + s.second }
}

/**
 * Bars around a zero line (§10.10). Signed bars use the up/down tokens; stacked bars keep their segment colors
 * with a 2 px surface gap. Tap shows [tooltip] for the bar.
 */
@Composable
fun BarChart(bars: List<Bar>, tooltip: (Int) -> String, signed: Boolean, height: Int = 160, valueLabel: ((BigDecimal) -> String)? = null) {
    if (bars.isEmpty()) return
    val tokens = LocalTokens.current
    val surface = MaterialTheme.colorScheme.surface
    val maxV = bars.maxOf { it.total }.toFloat().coerceAtLeast(0f)
    val minV = bars.minOf { it.total }.toFloat().coerceAtMost(0f)
    val span = (maxV - minV).let { if (it == 0f) 1f else it }
    var selected by remember(bars) { mutableStateOf<Int?>(null) }
    // bars grow from the zero line when the data changes; the tapped bar fades its neighbours back
    val grow = remember(bars) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(bars) { grow.animateTo(1f, tween(Motion.CHART_MS, easing = FastOutSlowInEasing)) }
    val dim by animateFloatAsState(if (selected == null) 1f else 0.45f, tween(Motion.TAP_MS), label = "dim")
    val highlight = tokens.border
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.merge(TabularNumbers).copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    // room for the value labels above and below the bars
    val pad = if (valueLabel != null) 18.dp else 0.dp
    Canvas(Modifier.fillMaxWidth().height(height.dp).padding(vertical = 8.dp).pointerInput(bars.size) {
        detectTapGestures { o -> (o.x / size.width * bars.size).toInt().coerceIn(0, bars.size - 1).let { selected = if (selected == it) null else it } }
    }) {
        val w = size.width
        val padPx = pad.toPx()
        val h = size.height - 2 * padPx
        val slot = w / bars.size
        val bw = minOf(slot * 0.6f, 48.dp.toPx())
        val zero = padPx + h * maxV / span
        drawLine(tokens.chartGrid, Offset(0f, zero), Offset(w, zero), strokeWidth = 1.dp.toPx())
        // labels wider than a slot would overlap: then only the highest and lowest bars keep theirs (tap and table show the rest)
        val labels = valueLabel?.let { f -> bars.map { measurer.measure(f(it.total), labelStyle) } }
        val crowded = labels?.any { it.size.width > slot } == true
        val keep = setOf(bars.indices.maxBy { bars[it].total }, bars.indices.minBy { bars[it].total })
        // the tapped bar sits on a rounded band behind it, the full height of the plot
        selected?.let { i -> drawRoundRect(highlight, Offset(i * slot + slot * 0.08f, 0f), Size(slot * 0.84f, size.height), CornerRadius(8.dp.toPx()), alpha = 0.7f) }
        bars.forEachIndexed { i, b ->
            val left = i * slot + (slot - bw) / 2
            val a = if (selected == null || selected == i) 1f else dim
            if (signed) {
                val v = b.total.toFloat() * grow.value
                val top = if (v >= 0) zero - v / span * h else zero
                val c = if (v >= 0) tokens.up else tokens.down
                drawRoundRect(c, Offset(left, top), Size(bw, kotlin.math.abs(v) / span * h), CornerRadius(4.dp.toPx()), alpha = a)
                labels?.get(i)?.takeIf { !crowded || i in keep }?.let { t ->
                    val ty = if (v >= 0) top - t.size.height else top + kotlin.math.abs(v) / span * h
                    drawText(t, topLeft = Offset((left + bw / 2 - t.size.width / 2).coerceIn(0f, w - t.size.width), ty), alpha = a * grow.value)
                }
            } else {
                var y = zero
                b.segments.filter { it.second.signum() > 0 }.forEach { (c, v) ->
                    val hh = v.toFloat() / span * h * grow.value
                    drawRect(c, Offset(left, y - hh), Size(bw, hh), alpha = a)
                    drawLine(surface, Offset(left, y - hh), Offset(left + bw, y - hh), strokeWidth = 2.dp.toPx())
                    y -= hh
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(bars.first().label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(bars.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ChartTooltip(selected?.let(tooltip))
}

/** §11.3: the color follows the kind of investment, like the class colors. */
@Composable
fun com.kodetech.investimentos.domain.assets.AssetGroup.chartColor(): Color = color(LocalTokens.current)

/** The same colors outside Compose (the widget). */
fun com.kodetech.investimentos.domain.assets.AssetGroup.color(t: com.kodetech.investimentos.ui.theme.TokenColors): Color =
    when (this) {
        com.kodetech.investimentos.domain.assets.AssetGroup.RENDA_FIXA -> t.chart3
        com.kodetech.investimentos.domain.assets.AssetGroup.RENDA_VARIAVEL -> t.chart1
        com.kodetech.investimentos.domain.assets.AssetGroup.INTERNACIONAL -> t.chart5
        com.kodetech.investimentos.domain.assets.AssetGroup.FUNDOS -> t.chart7
        com.kodetech.investimentos.domain.assets.AssetGroup.CRIPTO -> t.chart8
        com.kodetech.investimentos.domain.assets.AssetGroup.OUTROS -> t.chartOther
    }

/**
 * A ring split by [parts] (color, share 0..1), with [center] and [centerSub] in the hole. The legend with % and R$
 * is drawn by the caller (§11.3: never color only); [description] is read by TalkBack.
 */
@Composable
fun DonutChart(parts: List<Pair<Color, Float>>, description: String, center: String, centerSub: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(
        modifier.size(184.dp).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val gapColor = MaterialTheme.colorScheme.surface
        // the ring sweeps in clockwise from the top
        val sweepIn = remember(parts) { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(parts) { sweepIn.animateTo(1f, tween(Motion.CHART_MS, easing = FastOutSlowInEasing)) }
        Canvas(Modifier.matchParentSize()) {
            val stroke = 26.dp.toPx()
            val box = Size(size.width - stroke, size.height - stroke)
            var start = -90f
            parts.forEach { (c, share) ->
                val sweep = 360f * share * sweepIn.value
                drawArc(c, start, sweep, useCenter = false, topLeft = Offset(stroke / 2, stroke / 2), size = box, style = Stroke(stroke))
                start += sweep
            }
            // thin separators between slices, so neighbours of similar color stay apart
            if (parts.size > 1) {
                start = -90f
                parts.forEach { (_, share) ->
                    drawArc(gapColor, start - 0.8f, 1.6f, useCenter = false, topLeft = Offset(stroke / 2, stroke / 2), size = box, style = Stroke(stroke + 2f))
                    start += 360f * share * sweepIn.value
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, style = MaterialTheme.typography.headlineSmall.merge(TabularNumbers))
            Text(centerSub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * What the tapped point or bar holds, in a rounded box; before any tap, a hint. Its room is kept, so tapping
 * never pushes the screen down.
 */
@Composable
private fun ChartTooltip(text: String?) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 36.dp)) {
        androidx.compose.animation.AnimatedContent(
            text,
            transitionSpec = { androidx.compose.animation.fadeIn(tween(Motion.TAP_MS)) togetherWith androidx.compose.animation.fadeOut(tween(Motion.TAP_MS)) },
            label = "tooltip",
        ) { t ->
            if (t == null) Text(stringResource(R.string.graf_toque), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Text(
                t,
                Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .background(LocalTokens.current.surface2).border(1.dp, LocalTokens.current.border, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
