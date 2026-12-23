package rs.skrivan.autoeq.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import rs.skrivan.autoeq.data.Prefs
import java.util.Locale

/**
 * Jezik aplikacije nezavisno od jezika telefona.
 * Android 13+: sistemski LocaleManager (isti izbor je i u Podešavanja → Aplikacije → Jezik).
 * Stariji: oznaka u Prefs + omotan Context aktivnosti.
 */
object AppLocale {
    /** Ponuđeni jezici; „" = jezik telefona. Nazivi se namerno ne prevode — svako prepozna svoj. */
    val options = listOf("", "en", "sr-Latn", "sr")

    fun current(ctx: Context, prefs: Prefs): String =
        if (Build.VERSION.SDK_INT >= 33) {
            val list = ctx.getSystemService(LocaleManager::class.java).applicationLocales
            if (list.isEmpty) "" else normalize(list[0])
        } else prefs.language

    /** Postavlja jezik; na starijim Androidima pozivalac posle toga radi recreate(). */
    fun set(ctx: Context, prefs: Prefs, tag: String) {
        prefs.language = tag
        if (Build.VERSION.SDK_INT >= 33) {
            ctx.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        }
    }

    /** Za Android < 13: Context sa izabranim jezikom (poziva se iz attachBaseContext). */
    fun wrap(base: Context, prefs: Prefs): Context {
        if (Build.VERSION.SDK_INT >= 33 || prefs.language.isEmpty()) return base
        val locale = Locale.forLanguageTag(prefs.language)
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration).apply { setLocales(LocaleList(locale)) }
        return base.createConfigurationContext(cfg)
    }

    /** sr-Latn-RS → sr-Latn, sr-Cyrl/sr → sr, en-US → en. */
    private fun normalize(l: Locale): String = when {
        l.language == "sr" && l.script == "Latn" -> "sr-Latn"
        l.language == "sr" -> "sr"
        else -> l.language
    }
}
