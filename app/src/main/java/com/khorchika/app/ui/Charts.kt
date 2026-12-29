package com.khorchika.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.khorchika.app.MonthTotals
import com.khorchika.app.format
import com.khorchika.app.formatCompact
import com.khorchika.app.niceCeiling
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val shortMonth = DateTimeFormatter.ofPattern("MMM")
private val AxisWidth = 46.dp

/** Runs from 0 to 1 once, when a chart with this [key] first appears. */
@Composable
private fun rememberReveal(key: Any?, millis: Int = 1100): Animatable<Float, *> {
    val reveal = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        awaitDrawn()
        reveal.animateTo(1f, tween(millis, delayMillis = 150, easing = Glide))
    }
    return reveal
}

@Composable
fun LegendItem(label: String, color: Color, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (dashed) {
            Canvas(Modifier.size(16.dp, 10.dp)) {
                drawLine(
                    color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                )
            }
        } else {
            Box(Modifier.size(10.dp).background(color, CircleShape))
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** Horizontal guides labelled with amounts, and the plot drawn over them. */
@Composable
private fun Plot(high: Long, low: Long, height: Dp, content: @Composable () -> Unit) {
    val currency = LocalCurrency.current
    Row {
        Column(Modifier.width(AxisWidth).height(height), verticalArrangement = Arrangement.SpaceBetween) {
            (if (low < 0) listOf(high, 0L, low) else listOf(high, high / 2, 0L)).forEach {
                Text(
                    (if (it < 0) "−" else "") + currency.formatCompact(abs(it)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(Modifier.weight(1f).height(height).padding(vertical = 8.dp)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                repeat(3) { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
            }
            content()
        }
    }
}

/**
 * A line with a soft fill below it. Touch or drag to read any point; [label] names it. [slots] is how
 * many points the full width stands for, so an unfinished month stops partway. [compare] is a second,
 * dashed line on the same scale.
 */
@Composable
fun AreaChart(
    values: List<Long>,
    slots: Int,
    color: Color,
    label: (Int) -> String,
    axis: List<String>,
    height: Dp = 170.dp,
    compare: List<Long> = emptyList(),
    names: Pair<String, String>? = null,
) {
    if (values.isEmpty()) return
    val currency = LocalCurrency.current
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    var picked by remember(values) { mutableIntStateOf(values.lastIndex) }
    val reveal = rememberReveal(values)
    // With the guide in the middle at zero when money goes below it, both halves share one scale.
    val lowest = (values + compare).min()
    val high = niceCeiling(maxOf((values + compare).max(), if (lowest < 0) -lowest else 0))
    val low = if (lowest < 0) -high else 0L

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label(picked), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            Text(currency.format(values[picked]), style = MaterialTheme.typography.headlineSmall)
        }
        if (names != null && compare.isNotEmpty()) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LegendItem(names.first, color)
                LegendItem("${names.second}: ${currency.formatCompact(compare[picked.coerceAtMost(compare.lastIndex)])}", scheme.outline, dashed = true)
            }
        }
    }
    Column {
        Plot(high, low, height) {
            Canvas(
                Modifier.fillMaxSize()
                    .semantics { contentDescription = "${label(values.lastIndex)}: ${currency.format(values.last())}" }
                    .pointerInput(values, slots) {
                        fun pick(x: Float) {
                            val index = (x / size.width * (slots - 1)).roundToInt().coerceIn(0, values.lastIndex)
                            if (index != picked) {
                                picked = index
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                        }
                        detectHorizontalDragGestures(onDragStart = { pick(it.x) }) { change, _ ->
                            change.consume()
                            pick(change.position.x)
                        }
                    }
                    .pointerInput(values, slots) {
                        detectTapGestures { picked = (it.x / size.width * (slots - 1)).roundToInt().coerceIn(0, values.lastIndex) }
                    },
            ) {
                fun point(index: Int, value: Long) = Offset(
                    if (slots < 2) size.width / 2 else size.width * index / (slots - 1),
                    size.height * (high - value).toFloat() / (high - low),
                )
                val line = smooth(values.mapIndexed(::point))
                val zero = size.height * high.toFloat() / (high - low)
                val end = point(values.lastIndex, values.last())
                if (compare.isNotEmpty()) {
                    drawPath(
                        smooth(compare.take(slots).mapIndexed(::point)), scheme.outline.copy(alpha = 0.8f),
                        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                    )
                }
                clipRect(right = (end.x + 1.dp.toPx()) * reveal.value) {
                    val fill = Path().apply {
                        addPath(line)
                        lineTo(end.x, zero)
                        lineTo(point(0, 0).x, zero)
                        close()
                    }
                    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.42f), color.copy(alpha = 0.03f))))
                    drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                val dot = point(picked, values[picked])
                if (reveal.value > 0.95f || picked != values.lastIndex) {
                    drawLine(color.copy(alpha = 0.5f), Offset(dot.x, 0f), Offset(dot.x, size.height), 1.dp.toPx())
                    drawCircle(scheme.surfaceContainerLowest, 7.dp.toPx(), dot)
                    drawCircle(color, 5.dp.toPx(), dot)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = AxisWidth), horizontalArrangement = Arrangement.SpaceBetween) {
            axis.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant) }
        }
    }
}

/** A curve through [points] that never rises or dips beyond them, so it invents no highs or lows. */
private fun smooth(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points[0].x, points[0].y)
    val slopes = points.zipWithNext { a, b -> if (b.x == a.x) 0f else (b.y - a.y) / (b.x - a.x) }
    val tangents = points.indices.map { i ->
        val before = slopes.getOrNull(i - 1)
        val after = slopes.getOrNull(i)
        when {
            before == null -> after ?: 0f
            after == null -> before
            before * after <= 0f -> 0f
            else -> 2 * before * after / (before + after)
        }
    }
    points.zipWithNext().forEachIndexed { i, (a, b) ->
        val third = (b.x - a.x) / 3
        cubicTo(a.x + third, a.y + tangents[i] * third, b.x - third, b.y - tangents[i + 1] * third, b.x, b.y)
    }
}

/** The shape of a value over time and nothing else, for places where the figure itself is written out. */
@Composable
fun Sparkline(values: List<Long>, color: Color, modifier: Modifier = Modifier) {
    val reveal = rememberReveal(values, 1500)
    val low = values.min()
    val spread = (values.max() - low).coerceAtLeast(1)
    Canvas(modifier.fillMaxWidth().height(56.dp).clearAndSetSemantics {}) {
        val inset = 5.dp.toPx()
        val points = values.mapIndexed { i, value ->
            Offset(
                (size.width - inset) * i / (values.size - 1).coerceAtLeast(1),
                inset + (size.height - 2 * inset) * (1f - (value - low).toFloat() / spread),
            )
        }
        val line = smooth(points)
        clipRect(right = size.width * reveal.value) {
            val fill = Path().apply {
                addPath(line)
                lineTo(points.last().x, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
            drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (reveal.value > 0.95f) drawCircle(color, 4.5.dp.toPx(), points.last())
    }
}

/** Six months in the space of an icon; only the last one, the month in question, is in [color]. */
@Composable
fun MiniBars(values: List<Long>, color: Color) {
    val reveal = rememberReveal(values)
    val quiet = MaterialTheme.colorScheme.outlineVariant
    val top = values.max().coerceAtLeast(1)
    Canvas(Modifier.size(64.dp, 36.dp).clearAndSetSemantics {}) {
        val slot = size.width / values.size
        val width = 7.dp.toPx()
        values.forEachIndexed { i, value ->
            val height = (size.height * value / top * reveal.value).coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                if (i == values.lastIndex) color else quiet,
                Offset(slot * i + (slot - width) / 2, size.height - height), Size(width, height), CornerRadius(2.5.dp.toPx()),
            )
        }
    }
}

/** A round gauge that fills when it appears. */
@Composable
fun Ring(fraction: Float, color: Color, size: Dp, content: @Composable () -> Unit) {
    val target = fraction.coerceIn(0f, 1f)
    val shown = remember { Animatable(0f) }
    LaunchedEffect(target) {
        awaitDrawn()
        shown.animateTo(target, tween(1300, delayMillis = 200, easing = Glide))
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 9.dp.toPx()
            val stroke = Stroke(width, cap = StrokeCap.Round)
            val corner = Offset(width / 2, width / 2)
            val area = Size(this.size.width - width, this.size.height - width)
            drawArc(color.copy(alpha = 0.18f), 0f, 360f, false, corner, area, style = stroke)
            if (shown.value > 0f) drawArc(color, -90f, 360f * shown.value, false, corner, area, style = stroke)
        }
        content()
    }
}

data class Slice(val key: Long, val label: String, val amount: Long, val color: Color)

private const val TILT = 0.62f
private const val HOLE = 0.56f

/**
 * A donut seen at an angle, with real depth; the chosen slice lifts out. The angle makes near slices
 * look larger, so the share is always written out as well.
 */
@Composable
fun Donut(slices: List<Slice>, selected: Long?, onSelect: (Long?) -> Unit) {
    val total = slices.sumOf { it.amount }
    if (total <= 0) return
    val reveal = rememberReveal(slices.map { it.key to it.amount }, 1300)
    val shade = if (LocalDark.current) Color.Black else Color(0xFF101A15)
    val lifts = slices.map {
        val lift by animateFloatAsState(
            if (it.key == selected) 1f else 0f, spring(0.55f, Spring.StiffnessMediumLow), label = "lift",
        )
        lift
    }
    val chosen = slices.find { it.key == selected } ?: slices.maxBy { it.amount }
    val percent = chosen.amount * 100 / total
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1.5f)
                .semantics { contentDescription = slices.joinToString { "${it.label} ${it.amount * 100 / total}%" } }
                .pointerInput(slices) {
                    detectTapGestures { tap ->
                        val radius = size.width * 0.44f
                        val x = (tap.x - size.width / 2) / radius
                        val y = (tap.y - size.height * 0.46f) / (radius * TILT)
                        if (hypot(x, y) !in HOLE * 0.8f..1.25f) return@detectTapGestures onSelect(null)
                        val angle = (atan2(y, x) * 180 / PI + 90 + 360) % 360
                        var sum = 0.0
                        val hit = slices.first { sum += it.amount * 360.0 / total; angle <= sum || it === slices.last() }
                        onSelect(if (hit.key == selected) null else hit.key)
                    }
                },
        ) {
            val radius = size.width * 0.44f
            val centre = Offset(size.width / 2, size.height * 0.46f)
            val depth = 24.dp.toPx() * reveal.value
            val outer = Rect(centre.x - radius, centre.y - radius * TILT, centre.x + radius, centre.y + radius * TILT)
            val inner = Rect(
                centre.x - radius * HOLE, centre.y - radius * HOLE * TILT, centre.x + radius * HOLE, centre.y + radius * HOLE * TILT,
            )
            // A soft shadow on the card under the ring.
            translate(top = depth + 10.dp.toPx()) {
                drawOval(
                    Brush.radialGradient(
                        0.5f to Color.Transparent, 0.62f to shade.copy(alpha = 0.22f), 1f to Color.Transparent, center = centre, radius = radius * 1.06f,
                    ),
                    Offset(outer.left - 10.dp.toPx(), outer.top), Size(outer.width + 20.dp.toPx(), outer.height),
                )
            }
            var start = -90f
            val gap = if (slices.size > 1) 1.6f else 0f
            val rings = slices.map { slice ->
                val sweep = slice.amount * 360f / total * reveal.value
                val shown = (sweep - gap).coerceIn(0.4f, 359.9f)
                val from = start + gap / 2
                start += sweep
                Path().apply {
                    arcTo(outer, from, shown, forceMoveTo = true)
                    arcTo(inner, from + shown, -shown, forceMoveTo = false)
                    close()
                }
            }
            val layers = (depth / 1.5f).toInt().coerceAtLeast(1)
            for (layer in 0..layers) {
                val height = layer.toFloat() / layers
                slices.forEachIndexed { i, slice ->
                    translate(top = depth - height * (depth + lifts[i] * 10.dp.toPx())) {
                        if (layer < layers) {
                            drawPath(rings[i], lerp(slice.color, shade, 0.48f - 0.16f * height))
                        } else {
                            drawPath(rings[i], slice.color)
                            drawPath(
                                rings[i],
                                Brush.linearGradient(
                                    listOf(Color.White.copy(alpha = 0.26f), Color.Transparent), outer.topLeft, outer.center,
                                ),
                            )
                        }
                    }
                }
            }
        }
        Column(Modifier.offset(y = (-2).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (percent == 0L) "<1%" else "$percent%", style = MaterialTheme.typography.headlineMedium)
            Text(
                chosen.label,
                Modifier.widthIn(max = 116.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Income and expense side by side per month; tapping a month shows its figures and a way into it. */
@Composable
fun MonthBars(months: List<MonthTotals>, shown: YearMonth?, onOpen: ((YearMonth) -> Unit)?) {
    val currency = LocalCurrency.current
    val colors = LocalChartColors.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var selected by remember(months) {
        mutableStateOf(months.find { it.month == shown } ?: months.findLast { it.totals.income + it.totals.expense > 0 } ?: months.last())
    }
    val high = niceCeiling(months.maxOf { maxOf(it.totals.income, it.totals.expense) })
    val many = months.size > 6

    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        LegendItem("Income", colors.income)
        LegendItem("Expense", colors.expense)
    }
    Column {
        Plot(high, 0, 170.dp) {
            Row(Modifier.fillMaxSize()) {
                months.forEachIndexed { index, item ->
                    MonthSlot(item, item == selected, { selected = item }) {
                        val width = if (many) 7.dp else 14.dp
                        Bar(item.totals.income, high, colors.income, index, width)
                        Bar(item.totals.expense, high, colors.expense, index, width)
                    }
                }
            }
        }
        Row(Modifier.padding(start = AxisWidth)) {
            months.forEach {
                val name = it.month.format(shortMonth)
                Text(
                    if (many) name.take(1) else name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (it == selected) MaterialTheme.colorScheme.onSurface else muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(selected.month.format(monthFormat), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (onOpen != null && selected.month != shown) {
                TextButton(onClick = { onOpen(selected.month) }) { Text("Open month") }
            }
        }
        FigureRow("Income", currency.format(selected.totals.income))
        FigureRow("Expense", currency.format(selected.totals.expense))
        FigureRow(if (selected.totals.balance < 0) "Beyond income" else "Kept", currency.format(selected.totals.balance))
    }
}

@Composable
private fun RowScope.MonthSlot(item: MonthTotals, selected: Boolean, onSelect: () -> Unit, bars: @Composable RowScope.() -> Unit) {
    val currency = LocalCurrency.current
    Row(
        Modifier.weight(1f).fillMaxHeight()
            .background(
                if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f) else Color.Transparent,
                RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
            )
            .selectable(selected, onClick = onSelect)
            .semantics {
                contentDescription = "${item.month.format(monthFormat)}: income " +
                    "${currency.format(item.totals.income)}, expense ${currency.format(item.totals.expense)}"
            },
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
        content = bars,
    )
}

/** Grows from the baseline, each month a moment after the one before it. */
@Composable
private fun Bar(value: Long, top: Long, color: Color, index: Int, width: Dp) {
    val target = value.toFloat() / top
    val shown = remember { Animatable(0f) }
    LaunchedEffect(target) {
        awaitDrawn()
        shown.animateTo(target, tween(900, delayMillis = 150 + index * 45, easing = Glide))
    }
    Box(
        Modifier.width(width).fillMaxHeight().drawBehind {
            val height = size.height * shown.value
            if (height <= 0f) return@drawBehind
            val radius = CornerRadius(4.dp.toPx().coerceAtMost(height))
            val rect = Rect(0f, size.height - height, size.width, size.height)
            drawPath(Path().apply { addRoundRect(RoundRect(rect, topLeft = radius, topRight = radius)) }, color)
        },
    )
}

@Composable
private fun FigureRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

/** The month as a calendar, where a stronger colour means more was spent that day. */
@Composable
fun SpendingCalendar(month: YearMonth, daily: List<Long>, today: LocalDate) {
    val currency = LocalCurrency.current
    val scheme = MaterialTheme.colorScheme
    val color = LocalChartColors.current.expense
    val top = daily.max().coerceAtLeast(1)
    var picked by remember(month) { mutableIntStateOf(daily.indexOf(daily.max())) }
    val weekStart = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val lead = Math.floorMod(month.atDay(1).dayOfWeek.value - weekStart.value, 7)
    val reveal = rememberReveal(month)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(7) {
                Text(
                    weekStart.plus(it.toLong()).getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        (0 until lead + daily.size).chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { column ->
                    val index = (week.getOrNull(column) ?: -1) - lead
                    if (index < 0) return@repeat Box(Modifier.weight(1f))
                    val date = month.atDay(index + 1)
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier.weight(1f).height(38.dp).clip(shape)
                            // The square root keeps ordinary days visible next to a day with rent.
                            .drawBehind {
                                drawRect(scheme.surfaceContainerHigh.copy(alpha = if (date > today) 0.4f else 1f))
                                if (daily[index] > 0) {
                                    val strength = 0.14f + 0.66f * sqrt(daily[index].toFloat() / top)
                                    drawRect(color.copy(alpha = strength * reveal.value))
                                }
                            }
                            .then(if (index == picked) Modifier.border(2.dp, scheme.onSurface, shape) else Modifier)
                            .selectable(index == picked) { picked = index }
                            .semantics { contentDescription = "${date.format(dayFormat)}: ${currency.format(daily[index])} spent" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (date > today) scheme.onSurfaceVariant else scheme.onSurface,
                        )
                    }
                }
            }
        }
    }
    FigureRow(month.atDay(picked + 1).format(dayFormat), "${currency.format(daily[picked])} spent")
}

/** One bar split by share, with its parts listed below. */
@Composable
fun SplitBar(parts: List<Slice>) {
    val currency = LocalCurrency.current
    val total = parts.sumOf { it.amount.coerceAtLeast(0) }
    val reveal = rememberReveal(parts.map { it.amount })
    if (total > 0) {
        Canvas(Modifier.fillMaxWidth().height(18.dp).clip(CircleShape)) {
            var x = 0f
            parts.filter { it.amount > 0 }.forEach {
                val width = size.width * reveal.value * it.amount / total
                drawRect(it.color, Offset(x, 0f), Size((width - 2.dp.toPx()).coerceAtLeast(1f), size.height))
                x += width
            }
        }
    }
    parts.forEach {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(12.dp).background(it.color, CircleShape))
            Text(it.label, Modifier.weight(1f))
            if (total > 0 && it.amount > 0) {
                Text(
                    "${it.amount * 100 / total}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                currency.format(it.amount),
                Modifier.widthIn(min = 92.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.End,
                color = if (it.amount < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
