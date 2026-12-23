package rs.skrivan.autoeq.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

internal val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Atomični upis: prvo privremeni fajl, pa preimenovanje — prekid upisa ne kvari postojeći fajl. */
internal fun File.writeAtomically(text: String) {
    parentFile?.mkdirs()
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) {
        delete()
        tmp.renameTo(this)
    }
}

/** Biblioteka: jedan JSON fajl po sačuvanom merenju. */
class ProfileStore(context: Context) {
    private val dir = File(context.filesDir, "profiles").apply { mkdirs() }
    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    init {
        reload()
    }

    @Synchronized
    fun reload() {
        _profiles.value = dir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { f -> runCatching { AppJson.decodeFromString<Profile>(f.readText()) }.getOrNull() }
            .sortedByDescending { it.createdAt }
    }

    fun get(id: String?): Profile? = id?.let { i -> _profiles.value.firstOrNull { it.id == i } }

    @Synchronized
    fun save(p: Profile) {
        File(dir, "${p.id}.json").writeAtomically(AppJson.encodeToString(p))
        reload()
    }

    @Synchronized
    fun delete(id: String) {
        File(dir, "$id.json").delete()
        reload()
    }
}

/** Korekcija koju primenjuje sistemski ekvilajzer. */
class ActiveEqStore(context: Context) {
    private val file = File(context.filesDir, "active_eq.json")

    @Synchronized
    fun load(): ActiveEq? = if (!file.exists()) null else
        runCatching { AppJson.decodeFromString<ActiveEq>(file.readText()) }.getOrNull()

    @Synchronized
    fun save(eq: ActiveEq) = file.writeAtomically(AppJson.encodeToString(eq))
}

/** Trenutno otvoreno merenje — čuva se da se ne izgubi ako Android ugasi aplikaciju u pozadini. */
class SessionStore(context: Context) {
    private val file = File(context.filesDir, "session.json")

    @Synchronized
    fun load(): String? = if (file.exists()) runCatching { file.readText() }.getOrNull() else null

    @Synchronized
    fun save(json: String?) {
        if (json == null) file.delete() else file.writeAtomically(json)
    }
}

/**
 * Koji sačuvani profil ide uz koji izlaz (Bluetooth zvučnik, zvučnik telefona, auto…).
 * Kad se izlaz promeni, servis sam prebaci ekvilajzer na dodeljeni profil.
 */
class OutputProfileStore(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("output_profiles", Context.MODE_PRIVATE)
    private val _map = MutableStateFlow(read())
    val assignments: StateFlow<Map<String, String>> = _map.asStateFlow()

    private fun read(): Map<String, String> = sp.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun profileFor(outputKey: String): String? = _map.value[outputKey]

    @Synchronized
    fun assign(outputKey: String, profileId: String) {
        if (_map.value[outputKey] == profileId) return
        sp.edit().putString(outputKey, profileId).apply()
        _map.value = read() + (outputKey to profileId)
    }

    @Synchronized
    fun forgetProfile(profileId: String) {
        val keys = _map.value.filterValues { it == profileId }.keys
        if (keys.isEmpty()) return
        sp.edit().apply { keys.forEach { remove(it) } }.apply()
        _map.value = _map.value - keys
    }
}

/** Mala podešavanja (izbor signala, trajanja…) i stanje ekvilajzera. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var signal: String
        get() = sp.getString("signal", "SWEEP") ?: "SWEEP"
        set(v) = sp.edit().putString("signal", v).apply()
    var lengthSec: Int
        get() = sp.getInt("length", 10)
        set(v) = sp.edit().putInt("length", v).apply()
    var repeats: Int
        get() = sp.getInt("repeats", 2)
        set(v) = sp.edit().putInt("repeats", v).apply()
    /** Nivo test-signala u dB (−30…0); 0 = pun nivo kao u desktop aplikaciji. */
    var levelDb: Int
        get() = sp.getInt("level_db", 0)
        set(v) = sp.edit().putInt("level_db", v).apply()
    /** kratak probni svip i podešavanje nivoa pre svakog merenja i provere */
    var autoLevelEach: Boolean
        get() = sp.getBoolean("auto_level_each", true)
        set(v) = sp.edit().putBoolean("auto_level_each", v).apply()
    /** uvod pri prvom pokretanju je prikazan */
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()
    /** levi i desni kanal zasebno */
    var stereo: Boolean
        get() = sp.getBoolean("stereo", false)
        set(v) = sp.edit().putBoolean("stereo", v).apply()
    /** broj pozicija merenja: 1 = tačka, više = zona slušanja */
    var zoneCount: Int
        get() = sp.getInt("zone_count", 1)
        set(v) = sp.edit().putInt("zone_count", v).apply()
    /** automatska promena profila kad se promeni izlaz */
    var autoSwitch: Boolean
        get() = sp.getBoolean("auto_switch", true)
        set(v) = sp.edit().putBoolean("auto_switch", v).apply()
    var eqEnabled: Boolean
        get() = sp.getBoolean("eq_enabled", false)
        set(v) = sp.edit().putBoolean("eq_enabled", v).commit().let { }

    /** Tema: prati sistem, svetla ili tamna. Tok — promena se odmah vidi. */
    private val _theme = MutableStateFlow(
        runCatching { ThemeMode.valueOf(sp.getString("theme", null) ?: "") }.getOrDefault(ThemeMode.SYSTEM)
    )
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()
    fun setTheme(m: ThemeMode) {
        sp.edit().putString("theme", m.name).apply()
        _theme.value = m
    }

    /** Jezik aplikacije kao BCP-47 oznaka („" = jezik telefona). Na Androidu 13+ izvor istine je sistem. */
    var language: String
        get() = sp.getString("language", "") ?: ""
        set(v) = sp.edit().putString("language", v).commit().let { }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }
