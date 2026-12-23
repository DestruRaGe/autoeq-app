package rs.skrivan.autoeq

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import rs.skrivan.autoeq.data.ThemeMode
import rs.skrivan.autoeq.util.AppLocale
import rs.skrivan.autoeq.audio.AudioIo
import rs.skrivan.autoeq.audio.LevelMonitor
import rs.skrivan.autoeq.audio.Measurer
import rs.skrivan.autoeq.data.ActiveEqStore
import rs.skrivan.autoeq.data.OutputProfileStore
import rs.skrivan.autoeq.data.Prefs
import rs.skrivan.autoeq.data.ProfileStore
import rs.skrivan.autoeq.data.SessionStore
import rs.skrivan.autoeq.eq.EqController
import rs.skrivan.autoeq.ui.AppRoot
import rs.skrivan.autoeq.ui.theme.AutoEqTheme

/** Zajednički objekti aplikacije (jedan primerak po procesu). */
class AppContainer(app: Application) {
    val prefs = Prefs(app)
    val profiles = ProfileStore(app)
    val outputProfiles = OutputProfileStore(app)
    val activeStore = ActiveEqStore(app)
    val sessions = SessionStore(app)
    val audio = AudioIo(app)
    val measurer = Measurer(audio)
    val level = LevelMonitor(audio)
    val eq = EqController(app, activeStore, prefs)

    init {
        audio.trackSessionListener = { sid, open -> eq.ownSession(sid, open) }
    }
}

class AutoEqApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val prefs = (newBase.applicationContext as AutoEqApp).container.prefs
        super.attachBaseContext(AppLocale.wrap(newBase, prefs))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as AutoEqApp).container
        container.eq.restoreIfNeeded()
        setContent {
            val mode by container.prefs.theme.collectAsStateWithLifecycle()
            val dark = when (mode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            // ikonice statusne i navigacione trake: svetle na tamnoj temi, tamne na svetloj
            DisposableEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            AutoEqTheme(dark) {
                AppRoot()
            }
        }
    }
}

/**
 * Tema i za sistemske delove (splash ekran pri sledećem pokretanju): Android 12+ pamti noćni režim
 * po aplikaciji. Compose deo se menja odmah, nezavisno od ovoga.
 */
fun applySystemNightMode(ctx: Context, mode: ThemeMode) {
    if (Build.VERSION.SDK_INT < 31) return
    val ui = ctx.getSystemService(UiModeManager::class.java) ?: return
    ui.setApplicationNightMode(
        when (mode) {
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        }
    )
}
