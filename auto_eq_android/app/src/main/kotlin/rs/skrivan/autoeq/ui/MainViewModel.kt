package rs.skrivan.autoeq.ui

import android.app.Application
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rs.skrivan.autoeq.AutoEqApp
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.audio.InputOption
import rs.skrivan.autoeq.audio.Level
import rs.skrivan.autoeq.audio.MeasureException
import rs.skrivan.autoeq.audio.MeasureResult
import rs.skrivan.autoeq.audio.Measurer
import rs.skrivan.autoeq.audio.dbToGain
import rs.skrivan.autoeq.audio.MicPath
import rs.skrivan.autoeq.audio.RouteKind
import rs.skrivan.autoeq.audio.Routes
import rs.skrivan.autoeq.data.ActiveEq
import rs.skrivan.autoeq.data.MeasurementData
import rs.skrivan.autoeq.data.OutputInfo
import rs.skrivan.autoeq.data.PositionData
import rs.skrivan.autoeq.data.Profile
import rs.skrivan.autoeq.data.SettingsData
import rs.skrivan.autoeq.data.TargetMode
import rs.skrivan.autoeq.data.VerificationData
import rs.skrivan.autoeq.data.correctionFor
import rs.skrivan.autoeq.data.correctionForResponse
import rs.skrivan.autoeq.data.ImportedEq
import rs.skrivan.autoeq.data.activeEqFor
import rs.skrivan.autoeq.data.ChannelData
import rs.skrivan.autoeq.data.StereoData
import rs.skrivan.autoeq.data.StereoPlan
import rs.skrivan.autoeq.data.activeEqOf
import rs.skrivan.autoeq.data.stereoPlan
import rs.skrivan.autoeq.dsp.Correction
import rs.skrivan.autoeq.dsp.CorrectionResult
import rs.skrivan.autoeq.dsp.Export
import rs.skrivan.autoeq.dsp.Import
import rs.skrivan.autoeq.dsp.Fine
import rs.skrivan.autoeq.dsp.Response
import rs.skrivan.autoeq.dsp.SpeakerType
import rs.skrivan.autoeq.dsp.TestSignal
import rs.skrivan.autoeq.eq.EqStatus
import rs.skrivan.autoeq.util.Fmt
import rs.skrivan.autoeq.util.Share
import rs.skrivan.autoeq.util.inputLabel
import rs.skrivan.autoeq.util.outputLabel
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

enum class Phase { Idle, Playing, Analyzing }

data class MeasureState(
    val signal: TestSignal,
    val lengthSec: Int,
    val repeats: Int,
    val phase: Phase = Phase.Idle,
    val pass: Int = 0,
    val total: Int = 0,
    val progress: Float = 0f,
    val verifying: Boolean = false,
    val lastMicPath: MicPath? = null,
    /** nivo test-signala, dB (−30…0) */
    val levelDb: Int = 0,
    /** traje automatsko podešavanje nivoa (probni svip) */
    val leveling: Boolean = false,
    /** broj pozicija (1 = tačka slušanja, 3/5/7 = zona) */
    val zoneCount: Int = 1,
    /** automatski nivo pre svakog merenja/provere */
    val autoLevelEach: Boolean = true,
    /** levi i desni kanal zasebno */
    val stereo: Boolean = false,
)

val ZONE_OPTIONS = listOf(1, 3, 5, 7)

const val LEVEL_MIN_DB = -30
/** ispod ovog odnosa signal/šum upozori da je soba bučna */
private const val NOISY_SNR_DB = 25.0
/** iznad 0 dB: rezerva za proveru — uključen EQ spušta signal za Preamp (npr. −6,5 dB) */
const val LEVEL_MAX_DB = 6
/** cilj za vrh svipa na mikrofonu: dovoljno glasno, a sa rezervom do zasićenja */
private const val AUTO_TARGET_DBFS = -8.0

/** Merenje koje se trenutno uređuje (iz merenja ili otvoreno iz biblioteke). */
@Serializable
data class Session(
    val profileId: String?,
    val name: String?,
    val measurement: MeasurementData,
    val settings: SettingsData,
    val verification: VerificationData?,
    val dirty: Boolean,
)

enum class ExportKind(val prefix: String) { WAVELET("AutoEQ_Wavelet"), PEACE("AutoEQ_Peace"), EQMAC("AutoEQ_eqMac") }

sealed interface UiEvent {
    class Message(@StringRes val res: Int, vararg val args: Any) : UiEvent
    data class GoTo(val tab: Int) : UiEvent
}

@OptIn(FlowPreview::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as AutoEqApp).container
    private val ctx: Application get() = getApplication()
    private val am = app.getSystemService(AudioManager::class.java)

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()
    private fun emit(e: UiEvent) { _events.tryEmit(e) }

    // ---------------- rute (izlaz / mikrofon) ----------------
    private val _output = MutableStateFlow(Routes.currentOutput(am))
    val output: StateFlow<OutputInfo> = _output.asStateFlow()
    private val _inputs = MutableStateFlow(Routes.inputs(am))
    val inputs: StateFlow<List<InputOption>> = _inputs.asStateFlow()
    private val _inputId = MutableStateFlow<Int?>(null)
    val selectedInput: StateFlow<InputOption?> = combine(_inputs, _inputId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, _inputs.value.firstOrNull())

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refreshRoutes()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refreshRoutes()
    }

    fun refreshRoutes() {
        _output.value = Routes.currentOutput(am)
        _inputs.value = Routes.inputs(am)
    }

    fun selectInput(id: Int) { _inputId.value = id }

    // ---------------- merenje ----------------
    private val _measure = MutableStateFlow(
        MeasureState(
            signal = runCatching { TestSignal.valueOf(c.prefs.signal) }.getOrDefault(TestSignal.SWEEP),
            lengthSec = c.prefs.lengthSec,
            repeats = c.prefs.repeats,
            levelDb = c.prefs.levelDb.coerceIn(LEVEL_MIN_DB, LEVEL_MAX_DB),
            zoneCount = c.prefs.zoneCount.takeIf { it in ZONE_OPTIONS } ?: 1,
            autoLevelEach = c.prefs.autoLevelEach,
            stereo = c.prefs.stereo,
        )
    ).also { c.level.gain = dbToGain(it.value.levelDb.toDouble()) }
    val measure: StateFlow<MeasureState> = _measure.asStateFlow()
    val level: StateFlow<Level?> = c.level.level
    private val _levelOn = MutableStateFlow(false)
    val levelOn: StateFlow<Boolean> = _levelOn.asStateFlow()
    private var job: Job? = null

    fun setSignal(s: TestSignal) { c.prefs.signal = s.name; _measure.update { it.copy(signal = s) } }
    fun setLength(sec: Int) { c.prefs.lengthSec = sec; _measure.update { it.copy(lengthSec = sec) } }
    fun setRepeats(n: Int) { c.prefs.repeats = n; _measure.update { it.copy(repeats = n) } }

    /** Broj pozicija. Ako je zona u toku, menja joj se plan (a ne briše izmereno). */
    fun setZoneCount(n: Int) {
        c.prefs.zoneCount = n
        _measure.update { it.copy(zoneCount = n) }
        val s = _session.value ?: return
        if (s.profileId == null && s.measurement.zoneInProgress) {
            val target = if (n <= s.measurement.positions.size) s.measurement.positions.size else n
            _session.value = s.copy(measurement = s.measurement.copy(zoneTarget = target))
        }
    }

    /** Koja pozicija se meri sledeća (1-based) — nastavlja zonu u toku za isti izlaz. */
    fun nextPosition(s: Session?, out: OutputInfo): Int =
        if (s != null && continuesZone(s, out)) s.measurement.positions.size + 1 else 1

    private fun continuesZone(s: Session, out: OutputInfo) =
        s.profileId == null && s.measurement.zoneInProgress && s.measurement.output.key == out.key &&
            _measure.value.zoneCount > 1

    /** Izbaci poslednju poziciju (loše merenje) — prosek se preračuna. */
    fun removeLastPosition() {
        val s = _session.value ?: return
        val ps = s.measurement.positions
        if (ps.size < 2) return
        _session.value = s.copy(measurement = zoneMeasurement(s.measurement, ps.dropLast(1)), verification = null, dirty = true)
    }

    /** Završi zonu sa onoliko pozicija koliko je izmereno. */
    fun finishZone() {
        val s = _session.value ?: return
        val n = s.measurement.positions.size
        if (n < 2) return
        _session.value = s.copy(measurement = s.measurement.copy(zoneTarget = n), dirty = true)
        emit(UiEvent.Message(R.string.zone_done, n))
    }

    /** Merenje zone: odziv = prosek pozicija (u dB, kao prosek prolaza u radu). */
    private fun zoneMeasurement(base: MeasurementData, ps: List<PositionData>) = base.copy(
        positions = ps,
        response31 = Response.average(ps.map { it.response31.toDoubleArray() }).toList(),
        response10 = Response.average(ps.map { it.response10.toDoubleArray() }).toList(),
        responseFine = averageFine(ps.map { it.responseFine }),
        stereo = averageStereo(ps.map { it.stereo }),
        latencyMs = ps.firstNotNullOfOrNull { it.latencyMs },
    )

    private fun channelOf(r: rs.skrivan.autoeq.audio.ChannelResult) = ChannelData(
        r.response31.toList(), r.response10.toList(), r.responseFine.toList(), r.latencyMs, r.levelDb,
    )

    private fun stereoOf(res: MeasureResult): StereoData? {
        val l = res.left ?: return null
        val r = res.right ?: return null
        return StereoData(channelOf(l), channelOf(r))
    }

    /** Stereo zone: prosek po kanalu — samo ako su sve pozicije merene stereo. */
    private fun averageStereo(list: List<StereoData?>): StereoData? {
        if (list.isEmpty() || list.any { it == null }) return null
        fun avg(ch: List<ChannelData>) = ChannelData(
            Response.average(ch.map { it.response31.toDoubleArray() }).toList(),
            Response.average(ch.map { it.response10.toDoubleArray() }).toList(),
            averageFine(ch.map { it.responseFine }),
            ch.mapNotNull { it.latencyMs }.takeIf { it.isNotEmpty() }?.average(),
            ch.map { it.levelDb }.average(),
        )
        return StereoData(avg(list.map { it!!.left }), avg(list.map { it!!.right }))
    }

    /** Prosek finih krivih — samo ako je imaju sve pozicije. */
    private fun averageFine(list: List<List<Double>>): List<Double> =
        if (list.isNotEmpty() && list.all { it.size == Fine.COUNT }) Response.average(list.map { it.toDoubleArray() }).toList()
        else emptyList()

    /** Klizač nivoa — važi odmah i za proveru nivoa koja upravo traje. */
    fun setLevel(db: Int) {
        val v = db.coerceIn(LEVEL_MIN_DB, LEVEL_MAX_DB)
        c.prefs.levelDb = v
        c.level.gain = dbToGain(v.toDouble())
        _measure.update { it.copy(levelDb = v) }
    }

    /**
     * Automatski nivo: kratak svip, izmeri vrh, pomeri klizač tako da vrh bude ≈ −8 dBFS.
     * Ako snimak preseče, spusti 12 dB i probaj ponovo (najviše 4 pokušaja).
     */
    fun autoLevel() {
        if (job?.isActive == true) return
        stopLevel()
        job = viewModelScope.launch {
            val out = Routes.currentOutput(am).also { _output.value = it }
            val bt = (out.kind == RouteKind.BLUETOOTH.name || out.kind == RouteKind.CAR.name)
            val input = selectedInput.value?.device
            _measure.update { it.copy(phase = Phase.Playing, leveling = true) }
            c.eq.pauseForMeasurement(true)
            try {
                when (val r = findLevel(input, bt)) {
                    LevelOutcome.Silent -> emit(UiEvent.Message(R.string.error_silent, ""))
                    LevelOutcome.ClipsAtMin -> emit(UiEvent.Message(R.string.level_auto_min))
                    is LevelOutcome.Set -> emit(
                        if (r.tooQuiet) UiEvent.Message(R.string.level_auto_max)
                        else UiEvent.Message(R.string.level_auto_done, Fmt.num(r.db.toDouble(), 0))
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MeasureException) {
                emit(UiEvent.Message(if (e.reason == MeasureException.Reason.BUSY) R.string.error_busy else R.string.error_audio, e.message ?: ""))
            } catch (e: Exception) {
                emit(UiEvent.Message(R.string.error_audio, e.message ?: e.javaClass.simpleName))
            } finally {
                c.eq.pauseForMeasurement(false)
                _measure.update { it.copy(phase = Phase.Idle, leveling = false) }
            }
        }
    }

    private sealed interface LevelOutcome {
        data class Set(val db: Int, val tooQuiet: Boolean) : LevelOutcome
        data object Silent : LevelOutcome
        data object ClipsAtMin : LevelOutcome
    }

    /**
     * Probni svip(ovi) u trenutnom stanju (sa ili bez EQ) → klizač tako da vrh bude ≈ −8 dBFS.
     * Ako preseče, spusti 12 dB i probaj ponovo (najviše 4 pokušaja).
     */
    private suspend fun findLevel(input: AudioDeviceInfo?, bt: Boolean): LevelOutcome {
        var level = _measure.value.levelDb.toDouble()
        repeat(4) {
            val p = c.measurer.probe(input, bt, level)
            when {
                p.peakDb < -90 -> return LevelOutcome.Silent
                p.clipped || p.peakDb > -1.0 -> {
                    if (level <= LEVEL_MIN_DB) return LevelOutcome.ClipsAtMin
                    level = maxOf(LEVEL_MIN_DB.toDouble(), level - 12)
                }
                else -> {
                    val wanted = level + (AUTO_TARGET_DBFS - p.peakDb)
                    val v = Math.round(wanted).toInt().coerceIn(LEVEL_MIN_DB, LEVEL_MAX_DB)
                    setLevel(v)
                    // i na najvišem nivou vrh ostaje ispod −20 dBFS → treba pojačati telefon
                    return LevelOutcome.Set(v, p.peakDb + (LEVEL_MAX_DB - level) < -20)
                }
            }
        }
        setLevel(level.toInt())
        return LevelOutcome.ClipsAtMin
    }

    fun setStereo(on: Boolean) {
        c.prefs.stereo = on
        _measure.update { it.copy(stereo = on) }
    }

    fun setAutoLevelEach(on: Boolean) {
        c.prefs.autoLevelEach = on
        _measure.update { it.copy(autoLevelEach = on) }
    }

    fun toggleLevel() {
        if (c.level.isRunning) {
            stopLevel()
            return
        }
        try {
            c.eq.pauseForMeasurement(true) // nivo se podešava za merenje, a ono ide bez korekcije
            c.level.start(selectedInput.value?.device)
            _levelOn.value = true
        } catch (e: Exception) {
            c.eq.pauseForMeasurement(false)
            emit(UiEvent.Message(R.string.error_busy))
        }
    }

    private fun stopLevel() {
        if (c.level.isRunning) {
            c.level.stop()
            c.eq.pauseForMeasurement(false)
        }
        _levelOn.value = false
    }

    fun measureNow() = run(verify = false)

    fun verify() {
        if (c.eq.status.value !is EqStatus.Active) {
            emit(UiEvent.Message(R.string.verify_need_eq)); return
        }
        run(verify = true)
    }

    fun cancel() { job?.cancel() }

    private fun run(verify: Boolean) {
        if (job?.isActive == true) return
        stopLevel()
        job = viewModelScope.launch {
            val st = _measure.value
            val out = Routes.currentOutput(am).also { _output.value = it }
            val input = selectedInput.value
            _measure.update { it.copy(phase = Phase.Playing, pass = 1, total = st.repeats, progress = 0f, verifying = verify) }
            if (!verify) c.eq.pauseForMeasurement(true)
            val bt = (out.kind == RouteKind.BLUETOOTH.name || out.kind == RouteKind.CAR.name)
            try {
                // nivo pre svakog snimanja — u istom stanju kao merenje (provera: sa EQ, koji stišava za Preamp)
                if (st.autoLevelEach) {
                    _measure.update { it.copy(leveling = true) }
                    when (val r = findLevel(input?.device, bt)) {
                        LevelOutcome.Silent -> throw MeasureException(MeasureException.Reason.SILENT)
                        LevelOutcome.ClipsAtMin -> { emit(UiEvent.Message(R.string.level_auto_min)); return@launch }
                        is LevelOutcome.Set -> if (r.tooQuiet) emit(UiEvent.Message(R.string.level_auto_max))
                    }
                    _measure.update { it.copy(leveling = false) }
                }
                val levelDb = _measure.value.levelDb
                // provera ide sa oba kanala zajedno (ono što se zaista sluša)
                val res = c.measurer.run(st.signal, st.lengthSec, st.repeats, input?.device, bt,
                    levelDb.toDouble(), stereo = st.stereo && !verify) { p ->
                    _measure.update {
                        when (p) {
                            is Measurer.Progress.Playing -> it.copy(phase = Phase.Playing, pass = p.pass, total = p.total,
                                progress = ((p.pass - 1 + p.fraction * 0.92) / p.total).toFloat())
                            is Measurer.Progress.Analyzing -> it.copy(phase = Phase.Analyzing, pass = p.pass, total = p.total,
                                progress = ((p.pass - 0.08) / p.total).toFloat())
                        }
                    }
                }
                _measure.update { it.copy(lastMicPath = res.micPath) }
                if (verify) onVerified(res) else onMeasured(res, out, input, st)
                if (res.quiet) emit(UiEvent.Message(R.string.error_quiet))
                else res.snrDb?.let { if (it < NOISY_SNR_DB) emit(UiEvent.Message(R.string.noise_warning, Fmt.num(it, 0))) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MeasureException) {
                // preseklo: sam spusti nivo za 6 dB, da sledeći pokušaj prođe
                val levelNow = _measure.value.levelDb
                if (e.reason == MeasureException.Reason.CLIPPED && levelNow > LEVEL_MIN_DB) {
                    val v = maxOf(LEVEL_MIN_DB, levelNow - 6)
                    setLevel(v)
                    emit(UiEvent.Message(R.string.error_clipped_lowered, Fmt.num(v.toDouble(), 0)))
                } else emit(UiEvent.Message(when (e.reason) {
                    MeasureException.Reason.SILENT -> R.string.error_silent
                    MeasureException.Reason.CLIPPED -> R.string.error_clipped
                    MeasureException.Reason.BUSY -> R.string.error_busy
                    MeasureException.Reason.AUDIO -> R.string.error_audio
                }, e.message ?: ""))
            } catch (e: Exception) {
                emit(UiEvent.Message(R.string.error_audio, e.message ?: e.javaClass.simpleName))
            } finally {
                if (!verify) c.eq.pauseForMeasurement(false)
                _measure.update { it.copy(phase = Phase.Idle, progress = 0f, verifying = false, leveling = false) }
            }
        }
    }

    private fun onMeasured(res: MeasureResult, out: OutputInfo, input: InputOption?, st: MeasureState) {
        val m = MeasurementData(
            signal = st.signal.name,
            sampleRate = res.sampleRate,
            passes = st.repeats,
            durationSec = st.lengthSec,
            latencyMs = res.latencyMs,
            micPath = res.micPath.name,
            micName = inputLabel(ctx, input),
            output = out,
            response31 = res.response31.toList(),
            response10 = res.response10.toList(),
            measuredAt = System.currentTimeMillis(),
            responseFine = res.responseFine.toList(),
            stereo = stereoOf(res),
            snrDb = res.snrDb,
        )
        // podešavanja: zadrži prethodna ako je isti zvučnik, inače podrazumevana za ovaj izlaz
        val prev = _session.value
        val settings = if (prev != null && prev.measurement.output.key == out.key) prev.settings
        else SettingsData.defaultsFor(out)
        if (st.zoneCount <= 1) {
            _session.value = Session(null, null, m, settings, null, dirty = true)
            emit(UiEvent.Message(R.string.measure_done))
            return
        }
        // zona: dodaj poziciju (nastavak zone u toku) ili započni novu
        val earlier = if (prev != null && continuesZone(prev, out)) prev.measurement.positions else emptyList()
        val target = maxOf(st.zoneCount, earlier.size + 1)
        val ps = earlier + PositionData(res.response31.toList(), res.response10.toList(), res.latencyMs, res.responseFine.toList(), stereoOf(res))
        val zm = zoneMeasurement(m.copy(zoneTarget = target), ps)
        _session.value = Session(null, null, zm, settings, null, dirty = true)
        emit(if (ps.size >= target) UiEvent.Message(R.string.zone_done, ps.size)
             else UiEvent.Message(R.string.zone_position_done, ps.size, target))
    }

    private fun onVerified(res: MeasureResult) {
        val s = _session.value ?: return
        val r = correction.value ?: return
        val nb = s.settings.bandCount
        val lo = s.settings.lowHz
        val hi = s.settings.highHz
        // zona: provera na istim mestima kao osnovno merenje, prosek pozicija
        val zone = s.measurement.isZone
        val target = if (zone) s.measurement.positions.size.coerceAtLeast(2) else 1
        val earlier = s.verification?.takeIf { zone && it.zoneInProgress && it.round == s.settings.refineRounds }?.positions.orEmpty()
        val ps = if (zone) earlier + PositionData(res.response31.toList(), res.response10.toList(), res.latencyMs, res.responseFine.toList()) else emptyList()
        val r31 = if (zone) Response.average(ps.map { it.response31.toDoubleArray() }) else res.response31
        val r10 = if (zone) Response.average(ps.map { it.response10.toDoubleArray() }) else res.response10
        val rf = if (zone) averageFine(ps.map { it.responseFine }) else res.responseFine.toList()
        val after = rs.skrivan.autoeq.data.pickResponse(nb, r31.toList(), r10.toList(), rf)
        val v = VerificationData(
            response31 = r31.toList(),
            response10 = r10.toList(),
            bandCount = nb,
            deviationBefore = Correction.deviation(r.bands, r.system, r.target, lo, hi),
            deviationAfter = Correction.deviation(r.bands, after, r.target, lo, hi),
            measuredAt = System.currentTimeMillis(),
            positions = ps,
            zoneTarget = target,
            round = s.settings.refineRounds,
            responseFine = rf,
        )
        if (zone && v.zoneInProgress) emit(UiEvent.Message(R.string.zone_position_done, ps.size, target))
        val updated = s.copy(verification = v)
        _session.value = updated
        if (s.profileId != null) persist(updated)
    }

    // ---------------- sesija i korekcija ----------------
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _session = MutableStateFlow(restoreSession())
    val session: StateFlow<Session?> = _session.asStateFlow()
    val profiles: StateFlow<List<Profile>> = c.profiles.profiles

    val correction: StateFlow<CorrectionResult?> = combine(_session, profiles) { s, ps -> s?.let { compute(it, ps) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun referenceCurve(s: Session, ps: List<Profile>): DoubleArray? =
        if (s.settings.targetMode == TargetMode.MATCH) {
            ps.firstOrNull { it.id == s.settings.referenceId && it.id != s.profileId }?.measurement?.response(s.settings.bandCount)
        } else null

    private fun compute(s: Session, ps: List<Profile>): CorrectionResult =
        correctionFor(s.measurement, s.settings, referenceCurve(s, ps))

    /**
     * Promena podešavanja korekcije. Dorada i provera važe samo za korekciju za koju su izmerene,
     * pa se uz svaku stvarnu promenu brišu.
     */
    fun updateSettings(f: (SettingsData) -> SettingsData) {
        _session.update { s ->
            if (s == null) return@update null
            val next = f(s.settings)
            if (next == s.settings) s
            else s.copy(settings = next.withoutRefinement(), verification = null, dirty = true)
        }
    }

    // ---------------- dorada (ponovno merenje → dodatna korekcija) ----------------

    /** Da li provera može da se iskoristi za doradu (izmerena sa trenutnom korekcijom, zona kompletna). */
    fun canRefine(s: Session?): Boolean {
        val v = s?.verification ?: return false
        return !v.zoneInProgress && v.round == s.settings.refineRounds && v.bandCount == s.settings.bandCount
    }

    /** Krug dorade: ostatak (cilj − provera) ublažen i dodat korekciji; EQ se ažurira sam. */
    fun refine() {
        val s = _session.value ?: return
        val v = s.verification ?: return
        if (!canRefine(s)) return
        val st = s.settings
        // osnovna korekcija bez dorade (isto poravnanje kao correctionFor)
        val base = correctionForResponse(s.measurement.response(st.bandCount), st.withoutRefinement(), referenceCurve(s, profiles.value))
        val next = Correction.refine(
            base.bands, base.correction, st.refinement.takeIf { it.size == base.bands.size }?.toDoubleArray(),
            v.response(st.bandCount), base.target, st.toCorrection(),
        )
        val history = st.refineHistory.ifEmpty { listOf(v.deviationBefore) } + v.deviationAfter
        val round = st.refineRounds + 1
        _session.value = s.copy(
            settings = st.copy(refinement = next.toList(), refineRounds = round, refineHistory = history),
            verification = null, dirty = true,
        )
        emit(UiEvent.Message(R.string.refine_done, round))
    }

    /** Vrati osnovnu korekciju (bez dorade). */
    fun resetRefinement() {
        val s = _session.value ?: return
        if (s.settings.refineRounds == 0) return
        _session.value = s.copy(settings = s.settings.withoutRefinement(), verification = null, dirty = true)
        emit(UiEvent.Message(R.string.refine_reset_done))
    }

    /** Sledeća pozicija provere za zonu (1-based). */
    fun nextVerifyPosition(s: Session?): Int {
        val v = s?.verification ?: return 1
        return if (v.zoneInProgress && v.round == s.settings.refineRounds) v.positions.size + 1 else 1
    }

    fun setSpeaker(t: SpeakerType) = updateSettings { it.copy(speaker = t.name, lowHz = t.lowHz, highHz = t.highHz) }

    fun displayName(s: Session): String = s.name ?: outputLabel(ctx, s.measurement.output)

    fun suggestedName(): String {
        val s = _session.value ?: return ""
        return s.name ?: "${outputLabel(ctx, s.measurement.output)} · ${Fmt.date(s.measurement.measuredAt)}"
    }

    fun save(name: String) {
        val s = _session.value ?: return
        val updated = s.copy(profileId = s.profileId ?: UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { suggestedName() }, dirty = false)
        _session.value = updated
        persist(updated)
        // ako ekvilajzer radi sa ovom sesijom — ažuriraj naziv u obaveštenju
        val a = c.eq.active()
        if (a != null && a.sessionKey == s.measurement.measuredAt) {
            c.eq.update(a.copy(label = updated.name ?: a.label, profileId = updated.profileId))
            if (c.eq.enabled) assignToOutput(updated)
        }
        emit(UiEvent.Message(if (s.profileId == null) R.string.saved_toast else R.string.updated_toast))
    }

    private fun persist(s: Session) {
        val id = s.profileId ?: return
        val existing = c.profiles.get(id)
        val p = Profile(
            id = id, name = s.name ?: suggestedName(), createdAt = existing?.createdAt ?: s.measurement.measuredAt,
            measurement = s.measurement, settings = s.settings, verification = s.verification,
        )
        viewModelScope.launch(Dispatchers.IO) { c.profiles.save(p) }
    }

    // ---------------- biblioteka ----------------
    fun open(p: Profile, go: Boolean = true) {
        _session.value = Session(p.id, p.name, p.measurement, p.settings, p.verification, dirty = false)
        if (go) {
            emit(UiEvent.Message(R.string.library_opened, p.name))
            emit(UiEvent.GoTo(1))
        }
    }

    fun rename(p: Profile, name: String) {
        val n = name.trim().ifEmpty { return }
        viewModelScope.launch(Dispatchers.IO) { c.profiles.save(p.copy(name = n)) }
        _session.update { s -> if (s?.profileId == p.id) s.copy(name = n) else s }
    }

    fun delete(p: Profile) {
        c.outputProfiles.forgetProfile(p.id)
        viewModelScope.launch(Dispatchers.IO) { c.profiles.delete(p.id) }
        _session.update { s -> if (s?.profileId == p.id) s.copy(profileId = null, dirty = true) else s }
    }

    fun applyProfile(p: Profile) {
        // uvezen ekvilajzer: nema merenja ni korekcije za uređivanje — samo se primeni
        if (p.imported != null) {
            c.eq.turnOn(activeEqFor(p, profiles.value, c.eq.active()?.onlyMatching ?: true))
            c.outputProfiles.assign(p.measurement.output.assignKey, p.id)
            emit(UiEvent.Message(R.string.import_applied, p.name))
            return
        }
        open(p, go = false)
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { compute(_session.value!!, profiles.value) }
            c.eq.turnOn(activeFrom(_session.value!!, r, c.eq.active()?.onlyMatching ?: true))
            assignToOutput(_session.value!!)
            emit(UiEvent.GoTo(2))
        }
    }

    // ---------------- uvoz gotovog ekvilajzera ----------------
    /** Izlaz kome će uvezeni ekvilajzer pripadati (trenutni). */
    fun importTargetLabel(): String = outputLabel(ctx, Routes.currentOutput(am))

    fun importEq(text: String, name: String) {
        viewModelScope.launch {
            val r = runCatching { withContext(Dispatchers.Default) { Import.parse(text) } }.getOrElse {
                emit(UiEvent.Message(R.string.import_error)); return@launch
            }
            val out = Routes.currentOutput(am)
            val now = System.currentTimeMillis()
            val placeholder = MeasurementData(
                signal = "IMPORT", sampleRate = 48000, passes = 0, durationSec = 0, micPath = "", output = out,
                response31 = List(31) { 0.0 }, response10 = List(10) { 0.0 }, measuredAt = now,
            )
            val p = Profile(
                id = UUID.randomUUID().toString(),
                name = name.trim().ifEmpty { ctx.getString(R.string.import_default_name, outputLabel(ctx, out)) },
                createdAt = now, measurement = placeholder, settings = SettingsData(),
                imported = ImportedEq(r.bands.toList(), r.gains.toList(), r.preampDb, r.kind.name),
            )
            withContext(Dispatchers.IO) { c.profiles.save(p) }
            emit(UiEvent.Message(R.string.import_done, p.name, r.filterCount))
        }
    }

    /** Tekst iz izabranog fajla (do 256 KB). */
    fun readText(uri: Uri, onText: (String) -> Unit) {
        viewModelScope.launch {
            val t = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)?.use { s -> s.bufferedReader().readText().take(256 * 1024) } }.getOrNull()
            }
            if (t == null) emit(UiEvent.Message(R.string.import_error)) else onText(t)
        }
    }

    // ---------------- automatska promena profila po izlazu ----------------
    val assignments: StateFlow<Map<String, String>> = c.outputProfiles.assignments
    private val _autoSwitch = MutableStateFlow(c.prefs.autoSwitch)
    val autoSwitch: StateFlow<Boolean> = _autoSwitch.asStateFlow()

    fun setAutoSwitch(on: Boolean) {
        c.prefs.autoSwitch = on
        _autoSwitch.value = on
    }

    /** Sačuvan profil koji je upravo primenjen postaje „onaj" za svoj izlaz. */
    private fun assignToOutput(s: Session) {
        val id = s.profileId ?: return
        c.outputProfiles.assign(s.measurement.output.assignKey, id)
    }

    /** Ručna dodela iz biblioteke. */
    fun assignProfile(p: Profile) {
        c.outputProfiles.assign(p.measurement.output.assignKey, p.id)
        emit(UiEvent.Message(R.string.auto_assigned, p.name, outputLabel(ctx, p.measurement.output)))
    }

    // ---------------- sistemski ekvilajzer ----------------
    val eqStatus: StateFlow<EqStatus> = c.eq.status
    private val _onlyMatching = MutableStateFlow(c.eq.active()?.onlyMatching ?: true)
    val onlyMatching: StateFlow<Boolean> = _onlyMatching.asStateFlow()
    val activeEq: ActiveEq? get() = c.eq.active()

    fun setEq(on: Boolean) {
        if (!on) {
            c.eq.turnOff(); return
        }
        val s = _session.value
        val r = correction.value
        if (s == null || r == null) {
            emit(UiEvent.Message(R.string.apply_need_correction)); return
        }
        c.eq.turnOn(activeFrom(s, r, _onlyMatching.value))
        assignToOutput(s)
    }

    // ---------------- A/B poređenje ----------------
    val comparing: StateFlow<Boolean> = c.eq.comparing
    fun setComparing(flat: Boolean) = c.eq.setComparing(flat)

    /** Koliko je ravna verzija stišana da bi bila iste glasnoće kao korekcija (za prikaz). */
    fun abLevelDb(r: CorrectionResult): Double = Correction.loudnessOffset(r.bands, r.correction, r.preampDb)

    fun setOnlyMatching(b: Boolean) {
        _onlyMatching.value = b
        c.eq.setOnlyMatching(b)
    }

    @Suppress("UNUSED_PARAMETER")
    private fun activeFrom(s: Session, r: CorrectionResult, onlyMatching: Boolean): ActiveEq =
        activeEqOf(displayName(s), s.measurement.measuredAt, s.profileId, s.measurement, s.settings,
            referenceCurve(s, profiles.value), onlyMatching)

    /** Stereo korekcija otvorene sesije (L/D, balans, kašnjenje) — null za mono merenje. */
    val stereo: StateFlow<StereoPlan?> = combine(_session, profiles) { s, ps ->
        s?.let { stereoPlan(it.measurement, it.settings, referenceCurve(it, ps)) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Da li sistemski ekvilajzer trenutno primenjuje korekciju iz otvorene sesije. */
    fun eqIsForSession(s: Session?): Boolean {
        val a = c.eq.active() ?: return false
        return s != null && c.eq.enabled && a.sessionKey == s.measurement.measuredAt
    }

    // ---------------- izvoz ----------------
    fun exportText(kind: ExportKind): String? {
        val s = _session.value ?: return null
        val r = correction.value ?: return null
        return when (kind) {
            ExportKind.WAVELET -> Export.graphicEq(r.bands, r.correction)
            ExportKind.PEACE -> stereo.value?.let { p ->
                Export.peaceStereo(p.left.bands, p.left.correction, p.right.correction, p.preampDb,
                    p.leftGainDb, p.rightGainDb, p.leftDelayMs, p.rightDelayMs)
            } ?: Export.peace(r.bands, r.correction)
            ExportKind.EQMAC -> Export.eqMac(r.bands, r.correction, name = displayName(s))
        }
    }

    fun exportFileName(kind: ExportKind): String = Share.fileName(kind.prefix, _session.value?.let { displayName(it) } ?: "")

    fun share(kind: ExportKind) {
        val t = exportText(kind) ?: return
        val s = _session.value ?: return
        runCatching { Share.shareText(ctx, exportFileName(kind), t, ctx.getString(R.string.share_subject, displayName(s))) }
            .onFailure { emit(UiEvent.Message(R.string.error_audio, it.message ?: "")) }
    }

    fun copy(kind: ExportKind) {
        val t = exportText(kind) ?: return
        Share.copy(ctx, kind.prefix, t)
        emit(UiEvent.Message(R.string.copied_toast))
    }

    fun writeTo(uri: Uri, kind: ExportKind) {
        val t = exportText(kind) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { Share.write(ctx, uri, t) }
                .onSuccess { emit(UiEvent.Message(R.string.file_saved_toast)) }
                .onFailure { emit(UiEvent.Message(R.string.error_audio, it.message ?: "")) }
        }
    }

    init {
        am.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        viewModelScope.launch(Dispatchers.IO) {
            _session.debounce(400).collect { s -> c.sessions.save(s?.let { json.encodeToString(it) }) }
        }
        // promena podešavanja dok ekvilajzer radi sa ovom sesijom → ekvilajzer se ažurira „uživo"
        viewModelScope.launch {
            correction.debounce(350).collect { r ->
                val s = _session.value ?: return@collect
                if (r != null && eqIsForSession(s)) {
                    val a = c.eq.active() ?: return@collect
                    val next = activeFrom(s, r, a.onlyMatching)
                    if (next.gains != a.gains || next.preampDb != a.preampDb ||
                        next.gainsRight != a.gainsRight || next.preampRightDb != a.preampRightDb) c.eq.update(next)
                }
            }
        }
    }

    private fun restoreSession(): Session? {
        val s = c.sessions.load()?.let { runCatching { json.decodeFromString<Session>(it) }.getOrNull() } ?: return null
        // sačuvano merenje je u međuvremenu obrisano iz biblioteke
        return if (s.profileId != null && c.profiles.get(s.profileId) == null) s.copy(profileId = null, dirty = true) else s
    }

    /** Kako će mikrofon biti otvoren — prikazuje se i pre prvog merenja. */
    val expectedMicPath: MicPath = c.audio.expectedMicPath()

    override fun onCleared() {
        runCatching { am.unregisterAudioDeviceCallback(deviceCallback) }
        stopLevel()
        super.onCleared()
    }
}
