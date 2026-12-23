package rs.skrivan.autoeq.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rs.skrivan.autoeq.ui.theme.Palette
import rs.skrivan.autoeq.util.Fmt
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class SeriesStyle { Line, Dashed, Area }

@Immutable
class ChartSeries(
    val key: String,
    val label: String,
    val values: DoubleArray,
    val color: Color,
    val style: SeriesStyle = SeriesStyle.Line,
    val dots: Boolean = false,
    val width: Dp = 2.4.dp,
    /** sporedna kriva (npr. pojedinačna pozicija zone): tanka, bez očitavanja, u legendi samo jednom */
    val minor: Boolean = false,
)

private const val F_MIN = 20.0
private const val F_MAX = 20000.0
private val MAJOR = doubleArrayOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0)
private val MINOR = doubleArrayOf(30.0, 40.0, 60.0, 70.0, 80.0, 90.0, 300.0, 400.0, 600.0, 700.0, 800.0, 900.0,
    3000.0, 4000.0, 6000.0, 7000.0, 8000.0, 9000.0)

/** Glatka promena krive kad se promene podaci (npr. podešavanja korekcije). */
@Composable
private fun animatedValues(target: DoubleArray): DoubleArray {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target.contentHashCode(), target.size) {
        if (!target.contentEquals(to)) {
            val current = lerp(from, to, progress.value)
            from = if (current.size == target.size) current else target
            to = target
            progress.snapTo(0f)
            progress.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        }
    }
    return lerp(from, to, progress.value)
}

private fun lerp(a: DoubleArray, b: DoubleArray, t: Float): DoubleArray =
    if (a.size != b.size) b else DoubleArray(b.size) { a[it] + (b[it] - a[it]) * t }

/**
 * Frekvencijski odziv na logaritamskoj osi 20 Hz – 20 kHz. Prevlačenjem prsta preko grafika
 * prikazuju se vrednosti svih krivih na najbližem opsegu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResponseChart(
    bands: DoubleArray,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    lowLimitHz: Double? = null,
    highLimitHz: Double? = null,
    height: Dp = 230.dp,
    showLegend: Boolean = true,
    /** uspravne oznake (npr. sobni modovi): frekvencija → boja */
    markers: List<Pair<Double, Color>> = emptyList(),
) {
    val animated = series.map { s -> key(s.key) { animatedValues(s.values) } }

    // opseg y-ose: obuhvata sve krive i 0 dB, zaokružen na 5 (ili 10) dB
    var lo = 0.0
    var hi = 0.0
    series.forEach { s -> s.values.forEach { v -> if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) } } }
    val step = if (hi - lo > 40) 10.0 else 5.0
    val yMinT = floor((lo - 2) / step) * step
    val yMaxT = ceil((hi + 2) / step) * step
    val yMin by animateFloatAsState(yMinT.toFloat(), tween(450), label = "yMin")
    val yMax by animateFloatAsState(yMaxT.toFloat(), tween(450), label = "yMax")

    val measurer = rememberTextMeasurer()
    val axisStyle = TextStyle(color = Palette.TextFaint, fontSize = 10.sp)
    val tipTitle = TextStyle(color = Palette.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    val tipText = TextStyle(color = Palette.TextDim, fontSize = 11.sp)
    var selected by remember { mutableStateOf<Int?>(null) }

    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(height)) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .pointerInput(bands.size) {
                        detectTapGestures(onPress = { p ->
                            selected = nearest(p.x, size.width.toFloat(), bands, this@pointerInput.density)
                            tryAwaitRelease()
                            selected = null
                        })
                    }
                    .pointerInput(bands.size) {
                        detectHorizontalDragGestures(
                            onDragStart = { p -> selected = nearest(p.x, size.width.toFloat(), bands, density) },
                            onDragEnd = { selected = null },
                            onDragCancel = { selected = null },
                        ) { change, _ ->
                            selected = nearest(change.position.x, size.width.toFloat(), bands, density)
                        }
                    }
            ) {
                val padL = 34.dp.toPx()
                val padR = 10.dp.toPx()
                val padT = 10.dp.toPx()
                val padB = 22.dp.toPx()
                val w = size.width - padL - padR
                val h = size.height - padT - padB
                val span = max(1f, yMax - yMin)
                fun x(f: Double) = padL + ((log10(f) - log10(F_MIN)) / (log10(F_MAX) - log10(F_MIN))).toFloat() * w
                fun y(v: Double) = padT + ((yMax - v) / span).toFloat() * h

                // zona van upotrebljivog opsega zvučnika
                lowLimitHz?.takeIf { it > F_MIN * 1.01 }?.let { lim ->
                    val xl = x(min(lim, F_MAX))
                    drawRect(Palette.Coral.copy(alpha = 0.06f), Offset(padL, padT), Size(xl - padL, h))
                    drawLine(Palette.Coral.copy(alpha = 0.45f), Offset(xl, padT), Offset(xl, padT + h), 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 7f)))
                }
                highLimitHz?.takeIf { it < F_MAX * 0.99 }?.let { lim ->
                    val xh = x(lim)
                    drawRect(Palette.Coral.copy(alpha = 0.05f), Offset(xh, padT), Size(padL + w - xh, h))
                }

                // mreža
                MINOR.forEach { f -> drawLine(Palette.Outline.copy(alpha = 0.22f), Offset(x(f), padT), Offset(x(f), padT + h), 1f) }
                MAJOR.forEach { f ->
                    drawLine(Palette.Outline.copy(alpha = 0.55f), Offset(x(f), padT), Offset(x(f), padT + h), 1f)
                    val lbl = measurer.measure(Fmt.freq(f), axisStyle)
                    val tx = (x(f) - lbl.size.width / 2f).coerceIn(padL - 4f, size.width - lbl.size.width.toFloat())
                    drawText(lbl, topLeft = Offset(tx, padT + h + 5.dp.toPx()))
                }
                var v = ceil(yMin / step) * step
                while (v <= yMax + 1e-6) {
                    val yy = y(v)
                    val zero = abs(v) < 1e-6
                    drawLine(if (zero) Palette.TextFaint.copy(alpha = 0.7f) else Palette.Outline.copy(alpha = 0.45f),
                        Offset(padL, yy), Offset(padL + w, yy), if (zero) 1.4f else 1f)
                    val lbl = measurer.measure(Fmt.num(v, 0, plus = true), axisStyle)
                    drawText(lbl, topLeft = Offset(padL - lbl.size.width - 6.dp.toPx(), yy - lbl.size.height / 2f))
                    v += step
                }

                // oznake (sobni modovi): isprekidana linija i tačka na vrhu
                markers.forEach { (f, col) ->
                    val xm = x(f)
                    drawLine(col.copy(alpha = 0.55f), Offset(xm, padT), Offset(xm, padT + h), 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    drawCircle(col, 3.5.dp.toPx(), Offset(xm, padT + 3.dp.toPx()))
                }

                // krive
                val xs = FloatArray(bands.size) { x(bands[it]) }
                series.forEachIndexed { si, s ->
                    val vals = animated[si]
                    if (vals.size != bands.size) return@forEachIndexed
                    val ys = FloatArray(vals.size) { y(vals[it]) }
                    val path = smoothPath(xs, ys)
                    val stroke = s.width.toPx()
                    when (s.style) {
                        SeriesStyle.Area -> {
                            val fill = Path().apply {
                                addPath(path)
                                lineTo(xs.last(), y(0.0)); lineTo(xs.first(), y(0.0)); close()
                            }
                            drawPath(fill, s.color.copy(alpha = 0.13f))
                            drawPath(path, s.color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        SeriesStyle.Dashed -> drawPath(path, s.color, style = Stroke(stroke, cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
                        SeriesStyle.Line -> drawPath(path, s.color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    if (s.dots && xs.size <= 40) for (i in xs.indices) drawCircle(s.color, 2.6.dp.toPx(), Offset(xs[i], ys[i]))
                }

                // očitavanje vrednosti pod prstom
                selected?.let { idx ->
                    val sx = xs[idx]
                    drawLine(Palette.Text.copy(alpha = 0.5f), Offset(sx, padT), Offset(sx, padT + h), 1.dp.toPx())
                    series.forEachIndexed { si, s ->
                        val vals = animated[si]
                        if (vals.size == bands.size && !s.minor) {
                            drawCircle(Palette.Bg, 5.dp.toPx(), Offset(sx, y(vals[idx])))
                            drawCircle(s.color, 3.5.dp.toPx(), Offset(sx, y(vals[idx])))
                        }
                    }
                    drawTooltip(measurer, sx, padT, padL, padL + w, Fmt.freqWithUnit(bands[idx]),
                        series.mapIndexedNotNull { si, s ->
                            val vals = animated[si]
                            if (vals.size == bands.size && !s.minor) Triple(s.color, s.label, Fmt.db(vals[idx], plus = true) + " dB") else null
                        }, tipTitle, tipText)
                }
            }
        }
        if (showLegend && series.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // sporedne krive (pozicije) — jedna stavka za sve
                (series.filter { !it.minor } + listOfNotNull(series.firstOrNull { it.minor })).forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(width = 14.dp, height = 4.dp).background(s.color, CircleShape))
                        Spacer(Modifier.width(7.dp))
                        Text(s.label, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    }
                }
            }
        }
    }
}

private fun nearest(px: Float, width: Float, bands: DoubleArray, density: Float): Int? {
    if (bands.isEmpty()) return null
    val padL = 34f * density
    val padR = 10f * density
    val w = width - padL - padR
    var best = 0
    var bd = Float.MAX_VALUE
    for (i in bands.indices) {
        val bx = padL + ((log10(bands[i]) - log10(F_MIN)) / (log10(F_MAX) - log10(F_MIN))).toFloat() * w
        val d = abs(bx - px)
        if (d < bd) { bd = d; best = i }
    }
    return best
}

private fun DrawScope.drawTooltip(
    measurer: androidx.compose.ui.text.TextMeasurer,
    anchorX: Float, top: Float, minX: Float, maxX: Float,
    title: String, rows: List<Triple<Color, String, String>>,
    titleStyle: TextStyle, rowStyle: TextStyle,
) {
    val pad = 10.dp.toPx()
    val gap = 4.dp.toPx()
    val t = measurer.measure(title, titleStyle)
    val lines = rows.map { (c, l, v) -> c to measurer.measure("$l   $v", rowStyle) }
    val dot = 8.dp.toPx()
    val wBox = max(t.size.width.toFloat(), lines.maxOfOrNull { it.second.size.width + dot + 6.dp.toPx() } ?: 0f) + 2 * pad
    val hBox = t.size.height + lines.sumOf { it.second.size.height } + gap * (lines.size + 1) + 2 * pad - gap
    val left = if (anchorX + 12.dp.toPx() + wBox <= maxX) anchorX + 12.dp.toPx() else (anchorX - 12.dp.toPx() - wBox).coerceAtLeast(minX)
    drawRoundRect(Palette.SurfaceHighest.copy(alpha = 0.96f), Offset(left, top + 4.dp.toPx()), Size(wBox, hBox), CornerRadius(12.dp.toPx()))
    drawRoundRect(Palette.Outline, Offset(left, top + 4.dp.toPx()), Size(wBox, hBox), CornerRadius(12.dp.toPx()), style = Stroke(1f))
    var yy = top + 4.dp.toPx() + pad
    drawText(t, topLeft = Offset(left + pad, yy))
    yy += t.size.height + gap
    lines.forEach { (c, layout) ->
        drawCircle(c, dot / 2.6f, Offset(left + pad + dot / 2, yy + layout.size.height / 2f))
        drawText(layout, topLeft = Offset(left + pad + dot + 6.dp.toPx(), yy))
        yy += layout.size.height + gap
    }
}

/** Monotona kubna interpolacija (Fritsch–Carlson): glatka kriva bez lažnih vrhova između tačaka. */
private fun smoothPath(xs: FloatArray, ys: FloatArray): Path {
    val n = xs.size
    val p = Path()
    if (n == 0) return p
    p.moveTo(xs[0], ys[0])
    if (n == 1) return p
    val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / (xs[it + 1] - xs[it]) }
    val m = FloatArray(n)
    m[0] = d[0]
    m[n - 1] = d[n - 2]
    for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) / 2f
    for (i in 0 until n - 1) {
        if (d[i] == 0f) {
            m[i] = 0f; m[i + 1] = 0f
        } else {
            val a = m[i] / d[i]
            val b = m[i + 1] / d[i]
            val s = a * a + b * b
            if (s > 9f) {
                val t = 3f / sqrt(s)
                m[i] = t * a * d[i]
                m[i + 1] = t * b * d[i]
            }
        }
    }
    for (i in 0 until n - 1) {
        val dx = (xs[i + 1] - xs[i]) / 3f
        p.cubicTo(xs[i] + dx, ys[i] + m[i] * dx, xs[i + 1] - dx, ys[i + 1] - m[i + 1] * dx, xs[i + 1], ys[i + 1])
    }
    return p
}
