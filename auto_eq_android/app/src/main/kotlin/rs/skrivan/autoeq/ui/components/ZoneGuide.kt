package rs.skrivan.autoeq.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.ui.theme.Palette

/**
 * Raspored pozicija u zoni (pogled odozgo, zvučnik gore). Jedinica = 40 cm.
 * 1 centar, 2/3 levo-desno, 4/5 napred-nazad, 6/7 dalje levo-desno (npr. širina kauča).
 */
val ZONE_LAYOUT = listOf(0f to 0f, -1f to 0f, 1f to 0f, 0f to -1f, 0f to 1f, -2f to 0f, 2f to 0f)

/** Opis pozicije (indeks 0 = pozicija 1) za uputstvo. */
val ZONE_POSITION_TEXT = listOf(
    R.string.pos_1, R.string.pos_2, R.string.pos_3, R.string.pos_4, R.string.pos_5, R.string.pos_6, R.string.pos_7,
)

/** Šema zone: izmerene pozicije popunjene, sledeća pulsira, ostale samo obrisom. */
@Composable
fun ZoneGuide(done: Int, total: Int, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val pulse by rememberInfiniteTransition(label = "zone").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse",
    )
    Canvas(modifier.fillMaxWidth().height(172.dp)) {
        val unit = minOf(size.width / 5.6f, 56.dp.toPx())
        val cx = size.width / 2f
        val cy = size.height * 0.6f + 4.dp.toPx()
        val r = 14.dp.toPx()

        // zvučnik
        val sw = 64.dp.toPx()
        val sh = 14.dp.toPx()
        val top = Offset(cx - sw / 2, 4.dp.toPx())
        drawRoundRect(Palette.SurfaceHighest, top, Size(sw, sh), CornerRadius(5.dp.toPx()))
        drawRoundRect(Palette.TextFaint, top, Size(sw, sh), CornerRadius(5.dp.toPx()), style = Stroke(1.dp.toPx()))
        // zona — blaga elipsa oko pozicija
        val spanX = if (total >= 6) 2.5f else 1.5f
        drawOval(Palette.Teal.copy(alpha = 0.07f), Offset(cx - unit * spanX, cy - unit * 1.4f), Size(unit * spanX * 2, unit * 2.8f))

        for (i in 0 until total.coerceAtMost(ZONE_LAYOUT.size)) {
            val (dx, dy) = ZONE_LAYOUT[i]
            val c = Offset(cx + dx * unit, cy + dy * unit)
            val isDone = i < done
            val isNext = i == done
            when {
                isDone -> drawCircle(Palette.Teal, r, c)
                isNext -> {
                    drawCircle(Palette.Teal.copy(alpha = 0.18f + 0.12f * pulse), r + 6.dp.toPx() * pulse, c)
                    drawCircle(Palette.Surface, r, c)
                    drawCircle(Palette.Teal, r, c, style = Stroke(2.2.dp.toPx()))
                }
                else -> {
                    drawCircle(Palette.Surface, r, c)
                    drawCircle(Palette.Outline, r, c, style = Stroke(1.4.dp.toPx()))
                }
            }
            val color = when {
                isDone -> Palette.OnTeal
                isNext -> Palette.Teal
                else -> Palette.TextFaint
            }
            val t = measurer.measure((i + 1).toString(), TextStyle(color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold))
            drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f))
        }
    }
}
