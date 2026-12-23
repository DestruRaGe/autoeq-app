package rs.skrivan.autoeq.ui

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import rs.skrivan.autoeq.AutoEqApp
import rs.skrivan.autoeq.applySystemNightMode
import rs.skrivan.autoeq.data.ThemeMode
import rs.skrivan.autoeq.ui.components.FieldLabel
import rs.skrivan.autoeq.ui.components.Segmented
import rs.skrivan.autoeq.util.AppLocale
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import rs.skrivan.autoeq.BuildConfig
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.ui.screens.ApplyScreen
import rs.skrivan.autoeq.ui.screens.CorrectScreen
import rs.skrivan.autoeq.ui.screens.LibraryScreen
import rs.skrivan.autoeq.ui.screens.MeasureScreen
import rs.skrivan.autoeq.ui.theme.Palette

private data class Tab(val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(R.string.nav_measure, Icons.Rounded.Mic),
    Tab(R.string.nav_correct, Icons.Rounded.Tune),
    Tab(R.string.nav_apply, Icons.Rounded.GraphicEq),
    Tab(R.string.nav_library, Icons.Rounded.LibraryMusic),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    val ctx = LocalContext.current
    val appPrefs = remember { (ctx.applicationContext as AutoEqApp).container.prefs }
    var onboarded by rememberSaveable { mutableStateOf(appPrefs.onboarded) }
    if (!onboarded) {
        Onboarding { appPrefs.onboarded = true; onboarded = true }
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // saveable: promena teme/jezika ponovo pravi aktivnost, a podešavanja treba da ostanu otvorena
    var about by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val lists = List(tabs.size) { rememberLazyListState() }
    // „nazad" vodi na prvi korak pre izlaska iz aplikacije
    BackHandler(enabled = tab != 0) { tab = 0 }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.GoTo -> tab = e.tab
                is UiEvent.Message -> snackbar.showSnackbar(ctx.getString(e.res, *e.args))
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshRoutes() }

    Scaffold(
        containerColor = Palette.Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Palette.Surface, tonalElevation = 0.dp) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.Teal, selectedTextColor = Palette.Text,
                            indicatorColor = Palette.TealDeep, unselectedIconColor = Palette.TextFaint,
                            unselectedTextColor = Palette.TextFaint,
                        ),
                    )
                }
            }
        },
    ) { inner ->
        AnimatedContent(
            targetState = tab,
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(140)) },
            label = "tabs",
        ) { t ->
            // tablet / široko: sadržaj centriran, najviše 720 dp — kartice i grafici ne razvlače se preko celog ekrana
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 720.dp)) {
                    when (t) {
                        0 -> MeasureScreen(vm, inner, onAbout = { about = true }, goTo = { tab = it }, listState = lists[0])
                        1 -> CorrectScreen(vm, inner, goTo = { tab = it }, listState = lists[1])
                        2 -> ApplyScreen(vm, inner, goTo = { tab = it }, listState = lists[2])
                        else -> LibraryScreen(vm, inner, goTo = { tab = it }, listState = lists[3])
                    }
                }
            }
        }
    }

    if (about) {
        ModalBottomSheet(
            onDismissRequest = { about = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.SurfaceHigh,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsContent()
                TextButton({ about = false; appPrefs.onboarded = false; onboarded = false }) {
                    Text(stringResource(R.string.intro_show), color = Palette.Teal)
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Palette.Outline)
                AboutContent()
            }
        }
    }
}

@Composable
private fun SettingsContent() {
    val ctx = LocalContext.current
    val prefs = remember { (ctx.applicationContext as AutoEqApp).container.prefs }
    val theme by prefs.theme.collectAsStateWithLifecycle()
    var lang by remember { mutableStateOf(AppLocale.current(ctx, prefs)) }

    Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge, color = Palette.Text)

    FieldLabel(stringResource(R.string.settings_theme))
    Segmented(
        listOf(stringResource(R.string.theme_system), stringResource(R.string.theme_light), stringResource(R.string.theme_dark)),
        selected = theme.ordinal,
        onSelect = { i ->
            val m = ThemeMode.entries[i]
            prefs.setTheme(m)
            applySystemNightMode(ctx, m)
        },
    )

    FieldLabel(stringResource(R.string.settings_language))
    Column(Modifier.selectableGroup()) {
        val names = listOf(
            stringResource(R.string.language_system), "English", "Srpski (latinica)", "Српски (ћирилица)",
        )
        AppLocale.options.forEachIndexed { i, tag ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .selectable(selected = lang == tag, role = Role.RadioButton) {
                        if (lang == tag) return@selectable
                        lang = tag
                        AppLocale.set(ctx, prefs, tag)
                        // Android 13+ sam ponovo otvara ekran na novom jeziku
                        if (Build.VERSION.SDK_INT < 33) (ctx as? Activity)?.recreate()
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = lang == tag, onClick = null,
                    colors = RadioButtonDefaults.colors(selectedColor = Palette.Teal, unselectedColor = Palette.TextFaint),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                )
                Text(names[i], style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
            }
        }
    }
}

@Composable
private fun AboutContent() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(16.dp))
                    .then(Modifier.background(Palette.Bg)),
                contentAlignment = Alignment.Center,
            ) { Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(84.dp)) }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Palette.Text)
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
        }
        Text(stringResource(R.string.about_how_title), style = MaterialTheme.typography.titleMedium, color = Palette.Teal)
        Text(stringResource(R.string.about_how), style = MaterialTheme.typography.bodyMedium, color = Palette.Text)
        Text(stringResource(R.string.about_tips_title), style = MaterialTheme.typography.titleMedium, color = Palette.Teal)
        Text(stringResource(R.string.about_tips), style = MaterialTheme.typography.bodyMedium, color = Palette.Text)
        Text(stringResource(R.string.about_credit), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        Spacer(Modifier.height(20.dp))
    }
}
