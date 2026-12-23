package rs.skrivan.autoeq.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.dsp.Correction
import rs.skrivan.autoeq.eq.DynamicsEq
import rs.skrivan.autoeq.eq.EqStatus
import rs.skrivan.autoeq.ui.ExportKind
import rs.skrivan.autoeq.ui.MainViewModel
import rs.skrivan.autoeq.ui.Phase
import rs.skrivan.autoeq.ui.components.Banner
import rs.skrivan.autoeq.ui.components.Pill
import rs.skrivan.autoeq.ui.components.Segmented
import rs.skrivan.autoeq.ui.components.ZONE_LAYOUT
import rs.skrivan.autoeq.ui.components.ZONE_POSITION_TEXT
import rs.skrivan.autoeq.ui.components.ZoneGuide
import rs.skrivan.autoeq.ui.components.CardTitle
import rs.skrivan.autoeq.ui.components.ChartSeries
import rs.skrivan.autoeq.ui.components.EmptyState
import rs.skrivan.autoeq.ui.components.Hint
import rs.skrivan.autoeq.ui.components.Metric
import rs.skrivan.autoeq.ui.components.PrimaryButton
import rs.skrivan.autoeq.ui.components.ResponseChart
import rs.skrivan.autoeq.ui.components.ScreenHeader
import rs.skrivan.autoeq.ui.components.SecondaryButton
import rs.skrivan.autoeq.ui.components.SectionCard
import rs.skrivan.autoeq.ui.components.SeriesStyle
import rs.skrivan.autoeq.ui.theme.Palette
import rs.skrivan.autoeq.util.Fmt

@Composable
fun ApplyScreen(vm: MainViewModel, padding: PaddingValues, goTo: (Int) -> Unit, listState: androidx.compose.foundation.lazy.LazyListState) {
    val session by vm.session.collectAsStateWithLifecycle()
    val result by vm.correction.collectAsStateWithLifecycle()
    val eq by vm.eqStatus.collectAsStateWithLifecycle()
    val onlyMatching by vm.onlyMatching.collectAsStateWithLifecycle()
    val ms by vm.measure.collectAsStateWithLifecycle()

    // obaveštenje (Android 13+) — da se vidi da je ekvilajzer uključen i da može da se ugasi
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.setEq(true) }
    var saveKind by remember { mutableStateOf<ExportKind?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val k = saveKind
        if (uri != null && k != null) vm.writeTo(uri, k)
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.verify() }

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { ScreenHeader(stringResource(R.string.step_3), stringResource(R.string.apply_title), stringResource(R.string.apply_subtitle)) }

        val s = session
        val r = result
        if (s == null || r == null) {
            item {
                EmptyState(Icons.Rounded.GraphicEq, stringResource(R.string.correct_empty_title), stringResource(R.string.apply_need_correction)) {
                    SecondaryButton(stringResource(R.string.go_measure), { goTo(0) }, icon = Icons.Rounded.Mic)
                }
            }
            return@LazyColumn
        }
        val forThis = vm.eqIsForSession(s)
        val on = eq is EqStatus.Active || eq is EqStatus.Paused

        // ---- na ovom telefonu ----
        item {
            SectionCard(highlight = on && forThis) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.apply_phone_title), style = MaterialTheme.typography.labelMedium, color = Palette.TextFaint)
                        Text(stringResource(R.string.apply_switch), style = MaterialTheme.typography.titleLarge, color = Palette.Text)
                    }
                    Switch(
                        checked = on && forThis,
                        onCheckedChange = { checked ->
                            if (checked && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.setEq(checked)
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Palette.Bg),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (color, text) = when (val st = eq) {
                        is EqStatus.Active -> Palette.Green to stringResource(R.string.apply_status_on, st.label) +
                            (if (st.apps > 0) " · " + stringResource(R.string.apply_status_apps, st.apps) else "")
                        is EqStatus.Paused -> Palette.Amber to stringResource(R.string.apply_status_paused, st.output)
                        else -> Palette.TextFaint to stringResource(R.string.apply_status_off)
                    }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(8.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Hint(stringResource(R.string.apply_desc))
                (eq as? EqStatus.Failed)?.let { f ->
                    Banner(
                        when (f.reason) {
                            DynamicsEq.Reason.UNSUPPORTED -> stringResource(R.string.apply_unsupported)
                            DynamicsEq.Reason.NO_CONTROL -> stringResource(R.string.apply_conflict)
                            DynamicsEq.Reason.ERROR -> stringResource(R.string.apply_error, f.detail)
                        }, Palette.Red, Icons.Rounded.ErrorOutline,
                    )
                }
                HorizontalDivider(color = Palette.OutlineSoft)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.apply_only_matching), style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
                        Hint(stringResource(R.string.apply_only_matching_hint))
                    }
                    Switch(onlyMatching, vm::setOnlyMatching,
                        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Palette.Bg))
                }
                if (onlyMatching) {
                    val autoSwitch by vm.autoSwitch.collectAsStateWithLifecycle()
                    HorizontalDivider(color = Palette.OutlineSoft)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.apply_auto_switch), style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
                            Hint(stringResource(R.string.apply_auto_switch_hint))
                        }
                        Switch(autoSwitch, vm::setAutoSwitch,
                            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Palette.Bg))
                    }
                }
            }
        }

        // ---- A/B poređenje izjednačene glasnoće ----
        if (eq is EqStatus.Active && forThis) item {
            val comparing by vm.comparing.collectAsStateWithLifecycle()
            var blind by rememberSaveable { mutableStateOf(false) }
            // slepi test: „1" i „2" nasumično raspoređeni na A i B
            var swap by rememberSaveable { mutableStateOf(false) }
            var revealed by rememberSaveable { mutableStateOf(false) }
            // A/B važi samo dok je ekran otvoren — posle se uvek vraća korekcija
            DisposableEffect(Unit) { onDispose { vm.setComparing(false) } }
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.setComparing(false) }
            SectionCard {
                CardTitle(stringResource(R.string.ab_title))
                Hint(stringResource(R.string.ab_desc, Fmt.db(vm.abLevelDb(r))))
                val labelA = stringResource(R.string.ab_a)
                val labelB = stringResource(R.string.ab_b)
                // indeks 0 = levo dugme; flatLeft = levo dugme pušta ravnu verziju
                val flatLeft = !blind || !swap
                val options = if (!blind) listOf(labelA, labelB) else listOf("1", "2")
                val selected = if (comparing == flatLeft) 0 else 1
                Segmented(options, selected, { i -> vm.setComparing((i == 0) == flatLeft) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ab_blind), style = MaterialTheme.typography.bodyLarge, color = Palette.Text, modifier = Modifier.weight(1f))
                    Switch(blind, { b ->
                        blind = b; revealed = false
                        if (b) swap = kotlin.random.Random.nextBoolean()
                    }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Palette.Bg))
                }
                if (blind) {
                    if (revealed) Banner(
                        stringResource(R.string.ab_reveal_result, if (flatLeft) "2" else "1"),
                        Palette.Teal, Icons.Rounded.Visibility,
                    ) else TextButton(onClick = { revealed = true }) { Text(stringResource(R.string.ab_reveal), color = Palette.Teal) }
                }
            }
        }

        // ---- provera ----
        item {
            SectionCard {
                val set = s.settings
                CardTitle(stringResource(R.string.verify_title)) {
                    if (set.refineRounds > 0) Pill(stringResource(R.string.refine_round, set.refineRounds), Palette.Teal)
                }
                Hint(stringResource(R.string.verify_desc))
                val verifying = ms.verifying && ms.phase != Phase.Idle
                // zona: provera na istim mestima kao osnovno merenje
                val zoneN = if (s.measurement.isZone) s.measurement.positions.size.coerceAtLeast(2) else 1
                val vPos = vm.nextVerifyPosition(s).coerceAtMost(minOf(zoneN, ZONE_LAYOUT.size))
                if (zoneN > 1) {
                    ZoneGuide(done = vPos - 1, total = zoneN)
                    Text(
                        stringResource(R.string.zone_position_label, vPos, zoneN, stringResource(ZONE_POSITION_TEXT[vPos - 1])),
                        style = MaterialTheme.typography.titleSmall, color = Palette.Teal,
                    )
                }
                PrimaryButton(
                    text = if (verifying) {
                        if (ms.leveling) stringResource(R.string.level_auto_running)
                        else if (ms.phase == Phase.Analyzing) stringResource(R.string.measure_analyzing)
                        else stringResource(R.string.measure_running, ms.pass, ms.total)
                    } else if (zoneN > 1) stringResource(R.string.verify_position_button, vPos, zoneN)
                    else stringResource(R.string.verify_button),
                    onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    icon = if (verifying) null else Icons.Rounded.Mic,
                    enabled = eq is EqStatus.Active && forThis && ms.phase == Phase.Idle,
                    progress = if (verifying) ms.progress else null,
                )
                if (!(eq is EqStatus.Active && forThis) && !verifying) Hint(stringResource(R.string.verify_need_eq), Palette.TextFaint)
                // dorađeno, a još nije ponovo izmereno
                if (set.refineRounds > 0 && s.verification == null) {
                    Banner(stringResource(R.string.refine_pending, set.refineRounds), Palette.Teal, Icons.Rounded.AutoFixHigh)
                }
                s.verification?.let { v ->
                    // isti nivo kao izmerena kriva na grafiku: poravnato sa ciljem u upotrebljivom opsegu
                    val after = Correction.alignToTarget(r.bands, v.response(s.settings.bandCount), r.target,
                        s.settings.lowHz, s.settings.highHz).toList()
                    if (v.zoneInProgress) Hint(stringResource(R.string.zone_progress, v.positions.size, v.zoneTarget) + " · " +
                        stringResource(R.string.verify_zone_partial), Palette.TextDim)
                    ResponseChart(
                        r.bands,
                        listOf(
                            ChartSeries("m", stringResource(R.string.legend_measured), r.system, Palette.Coral, width = 2.dp),
                            ChartSeries("t", stringResource(R.string.legend_target), r.target, Palette.Teal, SeriesStyle.Dashed, width = 2.dp),
                            ChartSeries("a", stringResource(R.string.legend_after), after.toDoubleArray(), Palette.Blue, dots = true, width = 2.6.dp),
                        ),
                        lowLimitHz = s.settings.lowHz, highLimitHz = s.settings.highHz,
                    )
                    val better = v.deviationAfter < v.deviationBefore - 0.2
                    Metric(stringResource(R.string.deviation_value, Fmt.db(v.deviationBefore), Fmt.db(v.deviationAfter)),
                        stringResource(R.string.verify_result), if (better) Palette.Green else Palette.Amber)
                    if (better) Banner(
                        stringResource(R.string.verify_better, Fmt.num((1 - v.deviationAfter / v.deviationBefore) * 100, 0) + " %"),
                        Palette.Green, Icons.Rounded.CheckCircle,
                    ) else Banner(stringResource(R.string.verify_worse), Palette.Amber, Icons.Rounded.WarningAmber)

                    // tok kroz krugove dorade: 7,5 → 4,1 → 2,6 dB
                    val history = set.refineHistory.ifEmpty { listOf(v.deviationBefore) } +
                        (if (!v.zoneInProgress && v.round == set.refineRounds) listOf(v.deviationAfter) else emptyList())
                    if (history.size >= 3) Hint(stringResource(R.string.refine_history, history.joinToString(" → ") { Fmt.db(it) }), Palette.TextDim)

                    // dorada: ono što je ostalo posle ove provere ide nazad u korekciju
                    if (vm.canRefine(s)) {
                        Spacer(Modifier.height(2.dp))
                        PrimaryButton(stringResource(R.string.refine_button), vm::refine, icon = Icons.Rounded.AutoFixHigh, enabled = !verifying)
                        Hint(stringResource(R.string.refine_hint), Palette.TextFaint)
                    }
                }
                if (set.refineRounds > 0) TextButton(onClick = vm::resetRefinement, enabled = !verifying) {
                    Text(stringResource(R.string.refine_reset), color = Palette.TextDim)
                }
            }
        }

        // ---- izvoz ----
        item {
            SectionCard {
                CardTitle(stringResource(R.string.export_title))
                ExportRow(vm, ExportKind.WAVELET, R.string.export_wavelet, R.string.export_wavelet_hint) { saveKind = it; saveLauncher.launch(vm.exportFileName(it)) }
                HorizontalDivider(color = Palette.OutlineSoft)
                ExportRow(vm, ExportKind.PEACE, R.string.export_peace, R.string.export_peace_hint) { saveKind = it; saveLauncher.launch(vm.exportFileName(it)) }
                HorizontalDivider(color = Palette.OutlineSoft)
                ExportRow(vm, ExportKind.EQMAC, R.string.export_eqmac, R.string.export_eqmac_hint) { saveKind = it; saveLauncher.launch(vm.exportFileName(it)) }
            }
        }
    }
}

@Composable
private fun ExportRow(vm: MainViewModel, kind: ExportKind, title: Int, hint: Int, onSave: (ExportKind) -> Unit) {
    var preview by rememberSaveable(kind) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
            IconButton({ preview = !preview }) {
                Icon(if (preview) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, stringResource(R.string.action_preview), tint = Palette.TextDim)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(stringResource(R.string.action_share), { vm.share(kind) }, Modifier.weight(1f), icon = Icons.Rounded.Share)
            SecondaryButton(stringResource(R.string.action_copy), { vm.copy(kind) }, Modifier.weight(1f), icon = Icons.Rounded.ContentCopy)
            SecondaryButton(stringResource(R.string.action_save_file), { onSave(kind) }, Modifier.weight(1f), icon = Icons.Rounded.Save)
        }
        AnimatedVisibility(preview) {
            val text = vm.exportText(kind).orEmpty()
            SelectionContainer {
                Text(
                    text = if (kind == ExportKind.WAVELET) text.replace("; ", ";\n") else text,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Bg)
                        .horizontalScroll(rememberScrollState()).padding(12.dp),
                    fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, color = Palette.TextDim,
                    maxLines = if (kind == ExportKind.WAVELET) 14 else 40,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
