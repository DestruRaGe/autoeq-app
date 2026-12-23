package rs.skrivan.autoeq.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import rs.skrivan.autoeq.ui.theme.Palette

/** Zaglavlje ekrana: mali natpis (korak), veliki naslov, kratak opis. */
@Composable
fun ScreenHeader(overline: String?, title: String, subtitle: String?, trailing: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (overline != null) {
                    Text(overline.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.Teal)
                    Spacer(Modifier.height(6.dp))
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
            }
            trailing?.invoke()
        }
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (highlight) Palette.TealDeep.copy(alpha = 0.55f) else Palette.Surface,
        border = BorderStroke(1.dp, if (highlight) Palette.Teal.copy(alpha = 0.35f) else Palette.OutlineSoft),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
fun CardTitle(text: String, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.Text, modifier = Modifier.weight(1f))
        trailing?.invoke(this)
    }
}

@Composable
fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.TextDim)
}

@Composable
fun Hint(text: String, color: Color = Palette.TextDim) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

/** Izbor jedne od nekoliko opcija (Material 3 segmentirana dugmad). */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, enabled: Boolean = true) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, label ->
            SegmentedButton(
                selected = i == selected,
                onClick = { onSelect(i) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = Palette.TealDeep,
                    activeContentColor = Palette.Text,
                    activeBorderColor = Palette.Teal.copy(alpha = 0.6f),
                    inactiveContainerColor = Color.Transparent,
                    inactiveContentColor = Palette.TextDim,
                    inactiveBorderColor = Palette.Outline,
                    // onemogućeno (tokom merenja): isti raspored, samo bleđe — ne sme da izgleda obrnuto
                    disabledActiveContainerColor = Palette.TealDeep.copy(alpha = 0.55f),
                    disabledActiveContentColor = Palette.TextDim,
                    disabledActiveBorderColor = Palette.Teal.copy(alpha = 0.3f),
                    disabledInactiveContainerColor = Color.Transparent,
                    disabledInactiveContentColor = Palette.TextFaint,
                    disabledInactiveBorderColor = Palette.OutlineSoft,
                ),
                icon = {},
            ) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Glavno dugme; tokom rada se puni kao traka napretka. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    progress: Float? = null,
) {
    val p by animateFloatAsState(progress ?: 0f, tween(180), label = "progress")
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(28.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Palette.Teal, contentColor = Palette.OnTeal,
            disabledContainerColor = if (progress != null) Palette.TealDeep else Palette.SurfaceHighest,
            disabledContentColor = if (progress != null) Palette.Text else Palette.TextFaint,
        ),
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.Center) {
            if (progress != null) {
                Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                    drawRoundRect(Palette.Teal.copy(alpha = 0.55f), Offset.Zero, Size(size.width * p, size.height),
                        CornerRadius(size.height / 2))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Palette.Outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Text),
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Mala oznaka (npr. „Preamp −3,5 dB", „Aktivno"). */
@Composable
fun Pill(text: String, color: Color = Palette.Teal, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = color,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
    )
}

/** Red sa ikonicom: npr. izlaz / mikrofon. */
@Composable
fun InfoRow(icon: ImageVector, label: String, value: String, detail: String? = null, detailColor: Color = Palette.TextDim) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Palette.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Palette.Teal, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.TextFaint)
            Text(value, style = MaterialTheme.typography.bodyLarge, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = detailColor)
        }
    }
}

/** Velika brojka sa opisom (npr. odstupanje od cilja). */
@Composable
fun Metric(value: String, label: String, color: Color = Palette.Text, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, actions: @Composable RowScope.() -> Unit = {}) {
    SectionCard {
        Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(Palette.TealDeep),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Palette.Teal, modifier = Modifier.size(30.dp)) }
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.Text, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = actions)
        }
    }
}

/** Obaveštenje u kartici (upozorenje / greška / info). */
@Composable
fun Banner(text: String, color: Color, icon: ImageVector) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.12f)).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.Text)
    }
}

/**
 * Merač nivoa mikrofona: −60 … 0 dBFS, zone „tiho" (ispod −24), „dobro" (−24 … −6), „glasno" (iznad −6).
 */
@Composable
fun LevelMeter(peakDb: Double?, quietLabel: String, goodLabel: String, loudLabel: String) {
    val target = ((peakDb ?: -60.0).coerceIn(-60.0, 0.0) + 60.0).toFloat() / 60f
    val v by animateFloatAsState(target, tween(90), label = "level")
    val zoneQuiet = 36f / 60f
    val zoneLoud = 54f / 60f
    val color = when {
        peakDb == null -> Palette.TextFaint
        peakDb < -24 -> Palette.Amber
        peakDb <= -6 -> Palette.Green
        else -> Palette.Red
    }
    Column {
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Palette.SurfaceHighest, cornerRadius = r)
            drawRect(Palette.Green.copy(alpha = 0.16f), Offset(size.width * zoneQuiet, 0f), Size(size.width * (zoneLoud - zoneQuiet), size.height))
            drawRect(Palette.Red.copy(alpha = 0.12f), Offset(size.width * zoneLoud, 0f), Size(size.width * (1 - zoneLoud) - size.height / 2, size.height))
            if (v > 0.002f) drawRoundRect(color, Offset.Zero, Size(size.width * v, size.height), r)
            listOf(zoneQuiet, zoneLoud).forEach { z ->
                drawLine(Palette.Bg.copy(alpha = 0.8f), Offset(size.width * z, 0f), Offset(size.width * z, size.height), 2f)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(quietLabel, Modifier.weight(zoneQuiet), style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint, textAlign = TextAlign.Center)
            Text(goodLabel, Modifier.weight(zoneLoud - zoneQuiet), style = MaterialTheme.typography.labelSmall, color = Palette.Green.copy(alpha = 0.8f), textAlign = TextAlign.Center)
            // uska zona — tekst ne sme da se prelomi („glas-no"), poravnat uz desnu ivicu
            Text(loudLabel, Modifier.weight(1 - zoneLoud), style = MaterialTheme.typography.labelSmall, color = Palette.TextFaint, textAlign = TextAlign.End, softWrap = false, overflow = TextOverflow.Visible)
        }
    }
}
