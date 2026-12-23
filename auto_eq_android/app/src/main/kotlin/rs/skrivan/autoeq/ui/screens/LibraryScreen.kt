package rs.skrivan.autoeq.ui.screens

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.data.Profile
import rs.skrivan.autoeq.data.correctionFor
import rs.skrivan.autoeq.data.TargetMode
import rs.skrivan.autoeq.dsp.Correction
import rs.skrivan.autoeq.eq.EqStatus
import rs.skrivan.autoeq.ui.MainViewModel
import rs.skrivan.autoeq.ui.components.EmptyState
import rs.skrivan.autoeq.ui.components.Pill
import rs.skrivan.autoeq.ui.components.ScreenHeader
import rs.skrivan.autoeq.ui.components.SecondaryButton
import rs.skrivan.autoeq.ui.theme.Palette
import rs.skrivan.autoeq.util.Fmt
import rs.skrivan.autoeq.util.outputLabel
import kotlin.math.max

@Composable
fun LibraryScreen(vm: MainViewModel, padding: PaddingValues, goTo: (Int) -> Unit, listState: androidx.compose.foundation.lazy.LazyListState) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val eq by vm.eqStatus.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val assignments by vm.assignments.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var importing by rememberSaveable { mutableStateOf(false) }
    val activeId = if (eq is EqStatus.Active || eq is EqStatus.Paused) vm.activeEq?.profileId else null

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ScreenHeader(null, stringResource(R.string.library_title), stringResource(R.string.library_subtitle)) {
                IconButton({ importing = true }) { Icon(Icons.Rounded.FileDownload, stringResource(R.string.import_title), tint = Palette.TextDim) }
            }
        }
        if (profiles.isEmpty()) {
            item {
                EmptyState(Icons.Rounded.Bookmarks, stringResource(R.string.library_empty_title), stringResource(R.string.library_empty)) {
                    SecondaryButton(stringResource(R.string.go_measure), { goTo(0) }, icon = Icons.Rounded.Mic)
                    SecondaryButton(stringResource(R.string.import_button), { importing = true }, icon = Icons.Rounded.FileDownload)
                }
            }
        }
        items(profiles, key = { it.id }) { p ->
            ProfileCard(
                p, active = p.id == activeId, open = p.id == session?.profileId,
                assigned = assignments[p.measurement.output.assignKey] == p.id,
                onAssign = { vm.assignProfile(p) },
                onOpen = { if (p.imported != null) vm.applyProfile(p) else vm.open(p) },
                onApply = { vm.applyProfile(p) },
                onRename = { renaming = p },
                onDelete = { deleting = p },
            )
        }
    }

    renaming?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.library_rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ vm.rename(p, name); renaming = null }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ renaming = null }) { Text(stringResource(R.string.cancel)) } },
            containerColor = Palette.SurfaceHigh,
        )
    }
    if (importing) {
        var text by rememberSaveable { mutableStateOf("") }
        var name by rememberSaveable { mutableStateOf("") }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) vm.readText(uri) { text = it }
        }
        AlertDialog(
            onDismissRequest = { importing = false },
            title = { Text(stringResource(R.string.import_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.import_hint), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.import_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.import_text)) },
                        minLines = 4, maxLines = 8, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth())
                    TextButton({ picker.launch(arrayOf("text/*", "application/octet-stream")) }) {
                        Icon(Icons.Rounded.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.import_file))
                    }
                    Text(stringResource(R.string.import_target, vm.importTargetLabel()), style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
                }
            },
            confirmButton = {
                TextButton({ vm.importEq(text, name); importing = false }, enabled = text.isNotBlank()) { Text(stringResource(R.string.import_button)) }
            },
            dismissButton = { TextButton({ importing = false }) { Text(stringResource(R.string.cancel)) } },
            containerColor = Palette.SurfaceHigh,
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.library_delete_title)) },
            text = { Text(stringResource(R.string.library_delete_text, p.name)) },
            confirmButton = { TextButton({ vm.delete(p); deleting = null }) { Text(stringResource(R.string.library_delete), color = Palette.Red) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
            containerColor = Palette.SurfaceHigh,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(
    p: Profile, active: Boolean, open: Boolean, assigned: Boolean, onAssign: () -> Unit,
    onOpen: () -> Unit, onApply: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    val correction = remember(p) {
        runCatching {
            p.imported?.gains?.toDoubleArray() ?: correctionFor(p.measurement, p.settings).correction
        }.getOrNull()
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Palette.Surface,
        border = BorderStroke(1.dp, if (active) Palette.Teal.copy(alpha = 0.5f) else if (open) Palette.Outline else Palette.OutlineSoft),
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClick = onOpen),
    ) {
        Column(Modifier.padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${outputLabel(ctx, p.measurement.output)} · ${Fmt.date(p.createdAt)}", style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, null, tint = Palette.TextDim) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.library_apply)) }, { menu = false; onApply() },
                            leadingIcon = { Icon(Icons.Rounded.GraphicEq, null) })
                        if (!assigned) DropdownMenuItem({ Text(stringResource(R.string.library_assign)) }, { menu = false; onAssign() },
                            leadingIcon = { Icon(Icons.Rounded.Autorenew, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.library_rename)) }, { menu = false; onRename() },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.library_delete), color = Palette.Red) }, { menu = false; onDelete() },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = Palette.Red) })
                    }
                }
            }
            if (correction != null) Sparkline(correction, Modifier.fillMaxWidth().padding(end = 12.dp).height(44.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(end = 12.dp)) {
                if (active) Pill(stringResource(R.string.library_active), Palette.Green)
                if (assigned) Pill(stringResource(R.string.library_auto), Palette.Violet)
                if (p.imported != null) {
                    Pill(stringResource(R.string.library_imported), Palette.Blue)
                    Pill(if (p.imported.kind == "GRAPHIC_EQ") "GraphicEQ" else stringResource(R.string.import_kind_parametric), Palette.TextDim)
                    return@FlowRow
                }
                val target = when (p.settings.targetMode) {
                    TargetMode.FLAT -> stringResource(R.string.target_flat)
                    TargetMode.ROOM -> stringResource(R.string.target_room)
                    TargetMode.MATCH -> stringResource(R.string.target_match)
                }
                Pill(target, Palette.Teal)
                Pill("+${Fmt.num(p.settings.maxBoostDb, 0)} dB", Palette.Yellow)
                Pill("${Fmt.freq(p.settings.lowHz)}–${Fmt.freq(p.settings.highHz)}", Palette.TextDim)
                p.verification?.let { v ->
                    Pill(stringResource(R.string.library_verified, Fmt.db(v.deviationBefore), Fmt.db(v.deviationAfter)), Palette.Blue)
                }
            }
        }
    }
}

/** Mala kriva korekcije u kartici (oblik bez osa). */
@Composable
private fun Sparkline(values: DoubleArray, modifier: Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val maxAbs = max(3.0, values.maxOf { kotlin.math.abs(it) })
        val mid = size.height / 2
        drawLine(Palette.Outline, Offset(0f, mid), Offset(size.width, mid), 1f)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i / (values.size - 1f) * size.width
            val y = mid - (v / maxAbs).toFloat() * (size.height / 2 - 3f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Palette.Yellow, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
    }
}

