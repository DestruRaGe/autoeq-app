package rs.skrivan.autoeq.ui.screens

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import rs.skrivan.autoeq.dsp.RoomModes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.data.TargetMode
import rs.skrivan.autoeq.dsp.Fine
import rs.skrivan.autoeq.dsp.IsoBands
import rs.skrivan.autoeq.dsp.SpeakerType
import rs.skrivan.autoeq.ui.MainViewModel
import rs.skrivan.autoeq.ui.components.CardTitle
import rs.skrivan.autoeq.ui.components.ChartSeries
import rs.skrivan.autoeq.ui.components.EmptyState
import rs.skrivan.autoeq.ui.components.FieldLabel
import rs.skrivan.autoeq.ui.components.Hint
import rs.skrivan.autoeq.ui.components.Metric
import rs.skrivan.autoeq.ui.components.Pill
import rs.skrivan.autoeq.ui.components.PrimaryButton
import rs.skrivan.autoeq.ui.components.ResponseChart
import rs.skrivan.autoeq.ui.components.ScreenHeader
import rs.skrivan.autoeq.ui.components.SecondaryButton
import rs.skrivan.autoeq.ui.components.SectionCard
import rs.skrivan.autoeq.ui.components.Segmented
import rs.skrivan.autoeq.ui.components.SeriesStyle
import rs.skrivan.autoeq.ui.theme.Palette
import rs.skrivan.autoeq.util.Fmt
import kotlin.math.abs

@Composable
fun CorrectScreen(vm: MainViewModel, padding: PaddingValues, goTo: (Int) -> Unit, listState: androidx.compose.foundation.lazy.LazyListState) {
    val session by vm.session.collectAsStateWithLifecycle()
    val result by vm.correction.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var showSave by remember { mutableStateOf(false) }
    var showPredicted by rememberSaveable { mutableStateOf(false) }
    val stereoPlan by vm.stereo.collectAsStateWithLifecycle()
    var chartChannel by rememberSaveable { mutableIntStateOf(0) }

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { ScreenHeader(stringResource(R.string.step_2), stringResource(R.string.correct_title), stringResource(R.string.correct_subtitle)) }

        val s = session
        val plan = stereoPlan
        // stereo: grafik prikazuje izabrani kanal (0 = prosek, 1 = L, 2 = D)
        val r = when {
            plan != null && s?.settings?.perChannel == true && chartChannel == 1 -> plan.left
            plan != null && s?.settings?.perChannel == true && chartChannel == 2 -> plan.right
            else -> result
        }
        if (s == null || r == null) {
            item {
                EmptyState(Icons.Rounded.GraphicEq, stringResource(R.string.correct_empty_title), stringResource(R.string.correct_empty)) {
                    SecondaryButton(stringResource(R.string.go_measure), { goTo(0) }, icon = Icons.Rounded.Mic)
                    SecondaryButton(stringResource(R.string.go_library), { goTo(3) }, icon = Icons.Rounded.LibraryMusic)
                }
            }
            return@LazyColumn
        }
        val set = s.settings

        // ---- grafik ----
        item {
            SectionCard {
                if (plan != null && set.perChannel) Segmented(
                    listOf(stringResource(R.string.legend_average), stringResource(R.string.channel_left), stringResource(R.string.channel_right)),
                    chartChannel, { chartChannel = it },
                )
                CardTitle(vm.displayName(s)) { Pill(stringResource(R.string.preamp_value, Fmt.db(r.preampDb)), Palette.Yellow) }
                val series = buildList {
                    add(ChartSeries("m", stringResource(R.string.legend_measured), r.system, Palette.Coral, dots = true))
                    add(ChartSeries("t", stringResource(R.string.legend_target), r.target, Palette.Teal, SeriesStyle.Dashed, width = 2.dp))
                    add(ChartSeries("c", stringResource(R.string.legend_correction), r.correction, Palette.Yellow, SeriesStyle.Area, width = 3.dp))
                    if (showPredicted) add(ChartSeries("p", stringResource(R.string.legend_predicted), r.predicted, Palette.Blue, width = 2.dp))
                }
                // samo gde zvučnik svira: ispod donje granice „rupa" je samo nedostatak basa, ne soba
                val modes = remember(r, set.lowHz, set.highHz) {
                    RoomModes.find(r.bands, r.system, r.target, maxHz = minOf(300.0, set.highHz)).filter { it.freq >= set.lowHz }
                }
                ResponseChart(r.bands, series, lowLimitHz = set.lowHz, highLimitHz = set.highHz, height = 250.dp,
                    markers = modes.map { it.freq to if (it.isPeak) Palette.Coral else Palette.Blue })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Metric(
                        stringResource(R.string.deviation_value, Fmt.db(r.deviationBefore), Fmt.db(r.deviationPredicted)),
                        stringResource(R.string.deviation_title), Palette.Text, Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = showPredicted, onClick = { showPredicted = !showPredicted },
                        label = { Text(stringResource(R.string.legend_predicted)) },
                        leadingIcon = if (showPredicted) { { Icon(Icons.Rounded.Check, null) } } else null,
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Blue.copy(alpha = 0.18f),
                            selectedLabelColor = Palette.Text, selectedLeadingIconColor = Palette.Blue),
                    )
                }
                Hint(stringResource(R.string.deviation_hint), Palette.TextFaint)
                // sobni modovi: šta EQ rešava, a šta samo pomeranje
                if (modes.isNotEmpty()) {
                    HorizontalDivider(color = Palette.OutlineSoft)
                    Text(stringResource(R.string.room_modes_title), style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                    modes.forEach { m ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(if (m.isPeak) Palette.Coral else Palette.Blue))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(if (m.isPeak) R.string.room_peak else R.string.room_dip,
                                    Fmt.freqWithUnit(kotlin.math.round(m.freq)), Fmt.num(kotlin.math.abs(m.prominenceDb), 0)),
                                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim,
                            )
                        }
                    }
                }
                if (set.refineRounds > 0) Hint(stringResource(R.string.refine_in_correction, set.refineRounds), Palette.Teal)
            }
        }

        // ---- stereo ----
        s.measurement.stereo?.let { st ->
            item {
                SectionCard {
                    CardTitle(stringResource(R.string.stereo_title))
                    Hint(stereoSummary(st), Palette.Text)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.stereo_per_channel), style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
                            Hint(stringResource(R.string.stereo_per_channel_hint))
                        }
                        Switch(set.perChannel, { v -> vm.updateSettings { it.copy(perChannel = v) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Palette.Bg))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.stereo_balance), style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
                            Hint(stringResource(R.string.stereo_balance_hint))
                        }
                        Switch(set.balance, { v -> vm.updateSettings { it.copy(balance = v) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal, checkedThumbColor = Palette.Bg))
                    }
                    if ((st.delayDiffMs ?: 0.0).let { kotlin.math.abs(it) >= 0.05 }) Hint(stringResource(R.string.stereo_delay_note), Palette.TextFaint)
                }
            }
        }

        // ---- ciljna kriva ----
        item {
            SectionCard {
                CardTitle(stringResource(R.string.target_label))
                val modes = listOf(TargetMode.FLAT, TargetMode.ROOM, TargetMode.MATCH)
                Segmented(
                    listOf(stringResource(R.string.target_flat), stringResource(R.string.target_room), stringResource(R.string.target_match)),
                    modes.indexOf(set.targetMode),
                    { i -> vm.updateSettings { it.copy(target = modes[i].name) } },
                )
                Hint(stringResource(when (set.targetMode) {
                    TargetMode.FLAT -> R.string.target_flat_hint
                    TargetMode.ROOM -> R.string.target_room_hint
                    TargetMode.MATCH -> R.string.target_match_hint
                }))
                if (set.targetMode == TargetMode.MATCH) {
                    val others = profiles.filter { it.id != s.profileId && it.imported == null }
                    if (others.isEmpty()) Hint(stringResource(R.string.target_match_none), Palette.Amber)
                    else {
                        var open by remember { mutableStateOf(false) }
                        val chosen = others.firstOrNull { it.id == set.referenceId }
                        Box {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.SurfaceHigh)
                                    .clickable { open = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Bookmark, null, tint = Palette.Teal)
                                Spacer(Modifier.width(10.dp))
                                Text(chosen?.name ?: stringResource(R.string.target_match_pick), Modifier.weight(1f),
                                    color = if (chosen != null) Palette.Text else Palette.TextDim)
                                Icon(Icons.Rounded.ExpandMore, null, tint = Palette.TextDim)
                            }
                            DropdownMenu(open, { open = false }) {
                                others.forEach { p ->
                                    DropdownMenuItem(text = { Text(p.name) }, onClick = {
                                        vm.updateSettings { it.copy(referenceId = p.id) }; open = false
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- tip zvučnika i opseg ----
        item {
            SectionCard {
                CardTitle(stringResource(R.string.speaker_label))
                val types = listOf(
                    SpeakerType.FULL to R.string.speaker_full,
                    SpeakerType.BOOKSHELF to R.string.speaker_bookshelf,
                    SpeakerType.SMALL to R.string.speaker_small,
                    SpeakerType.TINY to R.string.speaker_tiny,
                )
                Column {
                    types.forEach { (t, label) ->
                        val sel = set.speakerType == t
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { vm.setSpeaker(t) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(sel, { vm.setSpeaker(t) }, colors = RadioButtonDefaults.colors(selectedColor = Palette.Teal))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = if (sel) Palette.Text else Palette.TextDim)
                            }
                            Text("${Fmt.freq(t.lowHz)} – ${Fmt.freq(t.highHz)}", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FieldLabel(stringResource(R.string.limits_label))
                    Spacer(Modifier.weight(1f))
                    Text("${Fmt.freqWithUnit(set.lowHz)} – ${Fmt.freqWithUnit(set.highHz)}", style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                }
                // opseg po ISO trećinama oktave (lepe vrednosti, kao u desktop aplikaciji)
                val bands = IsoBands.BANDS_31
                fun idx(f: Double) = bands.indices.minByOrNull { abs(bands[it] - f) } ?: 0
                RangeSlider(
                    value = idx(set.lowHz).toFloat()..idx(set.highHz).toFloat(),
                    onValueChange = { rng ->
                        val lo = bands[rng.start.toInt().coerceIn(0, bands.size - 2)]
                        val hi = bands[rng.endInclusive.toInt().coerceIn(1, bands.size - 1)]
                        if (lo < hi) vm.updateSettings { it.copy(lowHz = lo, highHz = hi) }
                    },
                    valueRange = 0f..(bands.size - 1).toFloat(),
                    steps = bands.size - 2,
                    colors = SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal,
                        inactiveTrackColor = Palette.SurfaceHighest, activeTickColor = Palette.Teal.copy(alpha = 0f),
                        inactiveTickColor = Palette.Outline.copy(alpha = 0f)),
                )
                Hint(stringResource(R.string.limits_hint))
            }
        }

        // ---- pojačanje i opsezi ----
        item {
            SectionCard {
                CardTitle(stringResource(R.string.boost_label))
                val boosts = listOf(0.0, 3.0, 6.0)
                Segmented(
                    listOf(stringResource(R.string.boost_0), stringResource(R.string.boost_3), stringResource(R.string.boost_6)),
                    boosts.indexOf(set.maxBoostDb).coerceAtLeast(0),
                    { i -> vm.updateSettings { it.copy(maxBoostDb = boosts[i]) } },
                )
                Hint(stringResource(if (set.maxBoostDb == 0.0) R.string.boost_hint_zero else R.string.boost_hint))
                Spacer(Modifier.height(4.dp))
                FieldLabel(stringResource(R.string.bands_label))
                val counts = listOf(Fine.COUNT, 31, 10)
                Segmented(
                    listOf(stringResource(R.string.bands_fine), stringResource(R.string.bands_31), stringResource(R.string.bands_10)),
                    counts.indexOf(set.bandCount).coerceAtLeast(0),
                    { i -> vm.updateSettings { it.copy(bandCount = counts[i]) } },
                )
                Hint(stringResource(when (set.bandCount) {
                    Fine.COUNT -> if (s.measurement.responseFine.isEmpty()) R.string.bands_fine_old else R.string.bands_fine_hint
                    10 -> R.string.bands_10_hint
                    else -> R.string.bands_31_hint
                }))
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (s.dirty || s.profileId == null) {
                    PrimaryButton(stringResource(R.string.save_profile), { showSave = true }, icon = Icons.Rounded.Bookmark)
                }
                SecondaryButton(stringResource(R.string.nav_apply), { goTo(2) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.GraphicEq)
            }
        }
    }

    if (showSave) {
        var name by remember { mutableStateOf(vm.suggestedName()) }
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text(stringResource(R.string.save_dialog_title)) },
            text = {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.save_dialog_name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
            },
            confirmButton = { TextButton({ vm.save(name); showSave = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ showSave = false }) { Text(stringResource(R.string.cancel)) } },
            containerColor = Palette.SurfaceHigh,
        )
    }
}
