package rs.skrivan.autoeq.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.audio.MicPath
import rs.skrivan.autoeq.audio.RouteKind
import rs.skrivan.autoeq.dsp.Fine
import rs.skrivan.autoeq.dsp.IsoBands
import rs.skrivan.autoeq.dsp.TestSignal
import rs.skrivan.autoeq.ui.LEVEL_MAX_DB
import rs.skrivan.autoeq.ui.LEVEL_MIN_DB
import rs.skrivan.autoeq.ui.MainViewModel
import rs.skrivan.autoeq.ui.ZONE_OPTIONS
import rs.skrivan.autoeq.ui.components.ZONE_LAYOUT
import rs.skrivan.autoeq.ui.components.ZONE_POSITION_TEXT
import rs.skrivan.autoeq.ui.components.ZoneGuide
import rs.skrivan.autoeq.ui.Phase
import rs.skrivan.autoeq.ui.components.Banner
import rs.skrivan.autoeq.ui.components.CardTitle
import rs.skrivan.autoeq.ui.components.ChartSeries
import rs.skrivan.autoeq.ui.components.FieldLabel
import rs.skrivan.autoeq.ui.components.Hint
import rs.skrivan.autoeq.ui.components.InfoRow
import rs.skrivan.autoeq.ui.components.LevelMeter
import rs.skrivan.autoeq.ui.components.PrimaryButton
import rs.skrivan.autoeq.ui.components.ResponseChart
import rs.skrivan.autoeq.ui.components.ScreenHeader
import rs.skrivan.autoeq.ui.components.SecondaryButton
import rs.skrivan.autoeq.ui.components.SectionCard
import rs.skrivan.autoeq.ui.components.Segmented
import rs.skrivan.autoeq.ui.theme.Palette
import rs.skrivan.autoeq.util.Fmt
import rs.skrivan.autoeq.util.inputLabel
import rs.skrivan.autoeq.util.micPathLabel
import rs.skrivan.autoeq.util.outputLabel
import kotlin.math.roundToInt

@Composable
fun MeasureScreen(vm: MainViewModel, padding: PaddingValues, onAbout: () -> Unit, goTo: (Int) -> Unit, listState: androidx.compose.foundation.lazy.LazyListState) {
    val ctx = LocalContext.current
    val output by vm.output.collectAsStateWithLifecycle()
    val inputs by vm.inputs.collectAsStateWithLifecycle()
    val input by vm.selectedInput.collectAsStateWithLifecycle()
    val ms by vm.measure.collectAsStateWithLifecycle()
    val level by vm.level.collectAsStateWithLifecycle()
    val levelOn by vm.levelOn.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val eq by vm.eqStatus.collectAsStateWithLifecycle()

    // dozvola za mikrofon: traži se tek kad je potrebna
    var denied by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) pending?.invoke()
        pending = null
    }
    fun withMic(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
        else {
            pending = action
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val busy = ms.phase != Phase.Idle
    val running = busy && !ms.verifying && !ms.leveling
    val nextPos = vm.nextPosition(session, output).coerceAtMost(ZONE_LAYOUT.size)
    // zona u toku nosi svoj plan; inače važi izbor iz podešavanja
    val zoneTotal = session?.measurement?.takeIf { it.zoneInProgress && nextPos > 1 }?.zoneTarget ?: ms.zoneCount

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = screenPadding(padding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(stringResource(R.string.step_1), stringResource(R.string.measure_title), stringResource(R.string.measure_subtitle)) {
                IconButton(onClick = onAbout) { Icon(Icons.Rounded.Settings, stringResource(R.string.settings_title), tint = Palette.TextDim) }
            }
        }

        if (denied) item {
            SectionCard {
                CardTitle(stringResource(R.string.permission_title))
                Banner(stringResource(R.string.permission_text), Palette.Amber, Icons.Rounded.MicOff)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(stringResource(R.string.permission_grant), { withMic {} }, icon = Icons.Rounded.Mic)
                    SecondaryButton(stringResource(R.string.permission_settings), {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                    })
                }
            }
        }

        // ---- izlaz i mikrofon ----
        item {
            SectionCard {
                val kind = runCatching { RouteKind.valueOf(output.kind) }.getOrDefault(RouteKind.OTHER)
                InfoRow(
                    icon = when (kind) {
                        RouteKind.BLUETOOTH -> Icons.Rounded.Bluetooth
                        RouteKind.WIRED -> Icons.Rounded.Headphones
                        RouteKind.USB -> Icons.Rounded.Usb
                        RouteKind.HDMI -> Icons.Rounded.SettingsInputHdmi
                        RouteKind.CAR -> Icons.Rounded.DirectionsCar
                        RouteKind.PHONE_SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
                        RouteKind.OTHER -> Icons.Rounded.Speaker
                    },
                    label = stringResource(R.string.route_output),
                    value = outputLabel(ctx, output),
                )
                HorizontalDivider(color = Palette.OutlineSoft)
                var menu by remember { mutableStateOf(false) }
                Box {
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = inputs.size > 1 && !busy) { menu = true },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            InfoRow(
                                icon = if (input?.kind == rs.skrivan.autoeq.audio.InputKind.USB) Icons.Rounded.Usb else Icons.Rounded.Mic,
                                label = stringResource(R.string.route_input),
                                value = inputLabel(ctx, input),
                                detail = micPathLabel(ctx, ms.lastMicPath ?: vm.expectedMicPath),
                                detailColor = when (ms.lastMicPath ?: vm.expectedMicPath) { MicPath.UNPROCESSED -> Palette.Green; MicPath.PROCESSED -> Palette.Amber; else -> Palette.TextDim },
                            )
                        }
                        if (inputs.size > 1) Icon(Icons.Rounded.ExpandMore, null, tint = Palette.TextDim)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        inputs.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(inputLabel(ctx, opt)) },
                                onClick = { vm.selectInput(opt.id); menu = false },
                                trailingIcon = { if (opt.id == input?.id) Icon(Icons.Rounded.Check, null, tint = Palette.Teal) },
                            )
                        }
                    }
                }
                Hint(stringResource(if (kind == RouteKind.BLUETOOTH) R.string.route_bt_hint else R.string.route_phone_hint))
                if (inputs.size > 1) Hint(stringResource(R.string.mic_pick_hint), Palette.TextFaint)
            }
        }

        // ---- provera nivoa ----
        item {
            SectionCard {
                val peak = level?.peakDb
                CardTitle(stringResource(R.string.level_title)) {
                    if (levelOn && peak != null) Text("${Fmt.num(peak, 0)} dBFS", style = MaterialTheme.typography.titleMedium,
                        color = when { peak < -24 -> Palette.Amber; peak <= -6 -> Palette.Green; else -> Palette.Red })
                }
                LevelMeter(
                    if (levelOn) peak else null,
                    stringResource(R.string.level_zone_quiet), stringResource(R.string.level_zone_good), stringResource(R.string.level_zone_loud),
                )
                val verdict = when {
                    !levelOn || peak == null -> stringResource(R.string.level_idle)
                    peak < -24 -> stringResource(R.string.level_too_quiet)
                    peak <= -6 -> stringResource(R.string.level_good)
                    else -> stringResource(R.string.level_too_loud)
                }
                Hint(verdict, if (levelOn && peak != null && peak in -24.0..-6.0) Palette.Green else Palette.TextDim)

                // nivo test-signala: uživo menja i proveru nivoa koja upravo traje
                var drag by remember { mutableStateOf<Float?>(null) }
                val shown = drag?.roundToInt() ?: ms.levelDb
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FieldLabel(stringResource(R.string.level_signal_label))
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.unit_db, Fmt.num(shown.toDouble(), 0)), style = MaterialTheme.typography.titleMedium,
                        color = if (shown != 0) Palette.Teal else Palette.Text)
                }
                Slider(
                    value = drag ?: ms.levelDb.toFloat(),
                    onValueChange = { v -> drag = v; vm.setLevel(v.roundToInt()) },
                    onValueChangeFinished = { drag = null },
                    valueRange = LEVEL_MIN_DB.toFloat()..LEVEL_MAX_DB.toFloat(),
                    steps = LEVEL_MAX_DB - LEVEL_MIN_DB - 1,
                    enabled = !busy,
                    colors = SliderDefaults.colors(
                        thumbColor = Palette.Teal, activeTrackColor = Palette.Teal, inactiveTrackColor = Palette.SurfaceHighest,
                        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
                        disabledThumbColor = Palette.TextFaint, disabledActiveTrackColor = Palette.TextFaint,
                        disabledInactiveTrackColor = Palette.SurfaceHighest,
                        disabledActiveTickColor = Color.Transparent, disabledInactiveTickColor = Color.Transparent,
                    ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(
                        stringResource(if (levelOn) R.string.level_stop else R.string.level_start),
                        { withMic { vm.toggleLevel() } },
                        icon = if (levelOn) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        enabled = !busy,
                    )
                    SecondaryButton(
                        stringResource(if (ms.leveling) R.string.level_auto_running else R.string.level_auto),
                        { withMic { vm.autoLevel() } },
                        icon = Icons.Rounded.AutoFixHigh,
                        enabled = !busy,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.level_auto_each), style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
                        Hint(stringResource(R.string.level_auto_each_hint))
                    }
                    Switch(ms.autoLevelEach, vm::setAutoLevelEach, enabled = !busy,
                        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Palette.Bg))
                }
            }
        }

        // ---- merenje ----
        item {
            SectionCard {
                CardTitle(stringResource(R.string.signal_title))
                FieldLabel(stringResource(R.string.signal_label))
                Segmented(
                    listOf(stringResource(R.string.signal_sweep), stringResource(R.string.signal_pink)),
                    if (ms.signal == TestSignal.SWEEP) 0 else 1,
                    { vm.setSignal(if (it == 0) TestSignal.SWEEP else TestSignal.PINK_NOISE) },
                    enabled = !busy,
                )
                Hint(stringResource(if (ms.signal == TestSignal.SWEEP) R.string.signal_sweep_hint else R.string.signal_pink_hint))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FieldLabel(stringResource(R.string.length_label))
                        val lengths = listOf(5, 10, 15)
                        Segmented(lengths.map { stringResource(R.string.unit_s, it) }, lengths.indexOf(ms.lengthSec).coerceAtLeast(0),
                            { vm.setLength(lengths[it]) }, enabled = !busy)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FieldLabel(stringResource(R.string.repeats_label))
                        Segmented(listOf("1", "2", "3"), ms.repeats - 1, { vm.setRepeats(it + 1) }, enabled = !busy)
                    }
                }

                // ---- kanali ----
                FieldLabel(stringResource(R.string.channels_label))
                Segmented(listOf(stringResource(R.string.channels_both), stringResource(R.string.channels_lr)),
                    if (ms.stereo) 1 else 0, { vm.setStereo(it == 1) }, enabled = !busy)
                Hint(stringResource(if (ms.stereo) R.string.channels_lr_hint else R.string.channels_both_hint))

                // ---- tačka ili zona slušanja ----
                FieldLabel(stringResource(R.string.zone_label))
                Segmented(ZONE_OPTIONS.map { it.toString() }, ZONE_OPTIONS.indexOf(ms.zoneCount).coerceAtLeast(0),
                    { vm.setZoneCount(ZONE_OPTIONS[it]) }, enabled = !busy)
                if (ms.zoneCount <= 1) Hint(stringResource(R.string.zone_hint_point))
                else {
                    Hint(stringResource(R.string.zone_hint_zone, zoneTotal))
                    // zona u toku je za drugi zvučnik — ne mešamo dva zvučnika u jedan prosek
                    session?.takeIf { it.profileId == null && it.measurement.zoneInProgress && nextPos == 1 }?.let { z ->
                        Banner(stringResource(R.string.zone_other_output, outputLabel(ctx, z.measurement.output)), Palette.Amber, Icons.Rounded.Info)
                    }
                    ZoneGuide(done = nextPos - 1, total = zoneTotal)
                    Text(
                        stringResource(R.string.zone_position_label, nextPos, zoneTotal, stringResource(ZONE_POSITION_TEXT[nextPos - 1])),
                        style = MaterialTheme.typography.titleSmall, color = Palette.Teal,
                    )
                }
                Spacer(Modifier.height(2.dp))
                PrimaryButton(
                    text = when {
                        ms.leveling && !ms.verifying -> stringResource(R.string.level_auto_running)
                        !running && ms.zoneCount > 1 -> stringResource(R.string.measure_position_button, nextPos, zoneTotal)
                        !running -> stringResource(R.string.measure_button)
                        ms.phase == Phase.Analyzing -> stringResource(R.string.measure_analyzing)
                        else -> stringResource(R.string.measure_running, ms.pass, ms.total)
                    },
                    onClick = { withMic { vm.measureNow() } },
                    icon = if (running) null else Icons.Rounded.Mic,
                    enabled = !busy,
                    progress = if (running) ms.progress else null,
                )
                AnimatedVisibility(running) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        if (eq is rs.skrivan.autoeq.eq.EqStatus.Active || eq is rs.skrivan.autoeq.eq.EqStatus.Paused) Hint(stringResource(R.string.measure_eq_paused))
                        TextButton(onClick = vm::cancel) { Text(stringResource(R.string.cancel), color = Palette.TextDim) }
                    }
                }
            }
        }

        // ---- rezultat ----
        session?.let { s ->
            item {
                SectionCard {
                    val zm = s.measurement
                    val zone = zm.positions.size > 1 || zm.zoneInProgress
                    CardTitle(stringResource(if (zone) R.string.zone_result_title else R.string.measure_result_title)) {
                        if (zone) Text(stringResource(R.string.zone_progress, zm.positions.size, zm.zoneTarget),
                            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                    }
                    val positionsLabel = stringResource(R.string.legend_positions)
                    // fina kriva (1/12 okt.) kad je merenje ima — vide se sobni modovi
                    val nb = if (zm.responseFine.size == Fine.COUNT) Fine.COUNT else 31
                    ResponseChart(
                        bands = IsoBands.forCount(nb),
                        // pozicije tanko i bledo u pozadini, prosek preko njih
                        series = (if (zone) zm.positions.mapIndexed { i, p ->
                            ChartSeries("p$i", positionsLabel, rs.skrivan.autoeq.data.pickResponse(nb, p.response31, p.response10, p.responseFine),
                                Palette.Coral.copy(alpha = 0.32f), width = 1.3.dp, minor = true)
                        } else emptyList()) + (zm.stereo?.let { st ->
                            listOf(
                                ChartSeries("l", stringResource(R.string.legend_left), st.left.response(nb), Palette.Blue, width = 1.6.dp),
                                ChartSeries("r", stringResource(R.string.legend_right), st.right.response(nb), Palette.Violet, width = 1.6.dp),
                            )
                        } ?: emptyList()) + ChartSeries("m", stringResource(if (zone || zm.stereo != null) R.string.legend_average else R.string.legend_measured),
                            zm.response(nb), Palette.Coral, dots = true),
                        showLegend = zone || zm.stereo != null,
                    )
                    zm.stereo?.let { st -> Hint(stereoSummary(st), Palette.TextDim) }
                    if (zone) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (zm.positions.size >= 2) TextButton(onClick = vm::removeLastPosition, enabled = !busy) {
                            Text(stringResource(R.string.zone_redo_last), color = Palette.TextDim)
                        }
                        if (zm.zoneInProgress && zm.positions.size >= 2) TextButton(onClick = vm::finishZone, enabled = !busy) {
                            Text(stringResource(R.string.zone_finish, zm.positions.size), color = Palette.Teal)
                        }
                    }
                    val signal = if (s.measurement.signal == TestSignal.SWEEP.name) stringResource(R.string.signal_sweep) else stringResource(R.string.signal_pink)
                    val stats = stringResource(R.string.measure_stats, signal, s.measurement.passes, s.measurement.durationSec, s.measurement.sampleRate) +
                        (s.measurement.latencyMs?.let { " · " + stringResource(R.string.measure_latency, it) } ?: "") +
                        (s.measurement.snrDb?.let { " · " + stringResource(R.string.measure_snr, Fmt.num(it, 0)) } ?: "")
                    Hint("${vm.displayName(s)} · $stats")
                    if (zm.zoneInProgress) Hint(stringResource(R.string.zone_continue_hint), Palette.Teal)
                    else PrimaryButton(stringResource(R.string.measure_next), { goTo(1) }, icon = Icons.AutoMirrored.Rounded.ArrowForward)
                }
            }
        }
        item { Spacer(Modifier.height(4.dp)) }
    }
}

fun screenPadding(p: PaddingValues) = PaddingValues(
    start = 18.dp, end = 18.dp,
    top = p.calculateTopPadding() + 4.dp,
    bottom = p.calculateBottomPadding() + 20.dp,
)


/** „L je glasniji 1,2 dB · desni stiže 0,8 ms kasnije" */
@Composable
fun stereoSummary(st: rs.skrivan.autoeq.data.StereoData): String {
    val d = st.levelDiffDb
    val level = when {
        kotlin.math.abs(d) < 0.3 -> stringResource(R.string.stereo_level_equal)
        d > 0 -> stringResource(R.string.stereo_level_left, Fmt.db(d))
        else -> stringResource(R.string.stereo_level_right, Fmt.db(-d))
    }
    val t = st.delayDiffMs ?: return level
    val delay = when {
        kotlin.math.abs(t) < 0.05 -> stringResource(R.string.stereo_delay_equal)
        t > 0 -> stringResource(R.string.stereo_delay_left, Fmt.num(t, 2))
        else -> stringResource(R.string.stereo_delay_right, Fmt.num(-t, 2))
    }
    return "$level · $delay"
}
