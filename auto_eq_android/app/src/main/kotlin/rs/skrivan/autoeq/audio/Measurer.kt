package rs.skrivan.autoeq.audio

import android.media.AudioDeviceInfo
import android.media.AudioRecord
import android.media.AudioTrack
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rs.skrivan.autoeq.dsp.Fine
import rs.skrivan.autoeq.dsp.Response
import rs.skrivan.autoeq.dsp.Signals
import rs.skrivan.autoeq.dsp.TestSignal
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Nivo na mikrofonu u dBFS (vršni i RMS) tokom provere nivoa. */
data class Level(val peakDb: Double, val rmsDb: Double)

/**
 * Provera nivoa: ružičasti šum u petlji kroz zvučnik, a mikrofon se meri ~16 puta u sekundi
 * (isto kao „Check Level" u desktop aplikaciji). Zona „dobro" je −24 … −6 dBFS.
 */
class LevelMonitor(private val io: AudioIo) {
    private val _level = MutableStateFlow<Level?>(null)
    val level: StateFlow<Level?> = _level.asStateFlow()
    private var running: AtomicBoolean? = null
    private var threads: List<Thread> = emptyList()

    val isRunning: Boolean get() = running?.get() == true

    /** Nivo signala (linearno) — menja se uživo dok provera traje (klizač). */
    @Volatile var gain: Double = 1.0

    fun start(input: AudioDeviceInfo?) {
        if (isRunning) return
        val rate = io.outputSampleRate()
        val opened = io.openRecord(rate, input)
        val track = try { io.openTrack(rate, bufferMs = 120) } catch (e: Exception) { opened.release(); throw e }
        val run = AtomicBoolean(true)
        running = run
        val noise = Signals.pinkNoise(1 shl 17, seed = 2024, loopable = true) // ~2,7 s, bez „šava" u petlji
        val play = thread(name = "autoeq-level-play") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val block = 1024
            val out = FloatArray(block * 2)
            var i = 0
            runCatching {
                track.play()
                while (run.get()) {
                    val g = gain
                    for (k in 0 until block) {
                        val v = (noise[(i + k) % noise.size] * g).toFloat()
                        out[2 * k] = v; out[2 * k + 1] = v
                    }
                    i = (i + block) % noise.size
                    if (track.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING) < 0) break
                }
            }
            runCatching { track.pause(); track.flush(); track.release() }
        }
        val rec = thread(name = "autoeq-level-rec") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val r = opened.record
            val n = (rate * 0.06).toInt() // 60 ms ≈ 16 očitavanja u sekundi
            val fb = FloatArray(n)
            val sb = ShortArray(n)
            runCatching {
                r.startRecording()
                while (run.get()) {
                    val got = if (opened.isFloat) r.read(fb, 0, n, AudioRecord.READ_BLOCKING) else {
                        val g = r.read(sb, 0, n, AudioRecord.READ_BLOCKING)
                        for (k in 0 until max(g, 0)) fb[k] = sb[k] / 32768f
                        g
                    }
                    if (got <= 0) break
                    var mean = 0.0
                    for (k in 0 until got) mean += fb[k]
                    mean /= got
                    var peak = 0.0
                    var sq = 0.0
                    for (k in 0 until got) {
                        val v = fb[k] - mean
                        peak = max(peak, kotlin.math.abs(v))
                        sq += v * v
                    }
                    val rms = sqrt(sq / got)
                    _level.value = Level(if (peak > 1e-9) 20 * log10(peak) else -120.0, if (rms > 1e-9) 20 * log10(rms) else -120.0)
                }
            }
            runCatching { r.stop() }
            opened.release()
        }
        threads = listOf(play, rec)
    }

    fun stop() {
        running?.set(false)
        running = null
        threads.forEach { it.join(800) }
        threads = emptyList()
        _level.value = null
    }
}

/** Rezultat jednog merenja (prosek svih prolaza). */
class MeasureResult(
    val response31: DoubleArray,
    val response10: DoubleArray,
    /** 1/12 oktave ([Fine.COUNT] tačaka) */
    val responseFine: DoubleArray,
    val sampleRate: Int,
    val micPath: MicPath,
    val latencyMs: Int?,
    val quiet: Boolean,
    /** stereo merenje: levi i desni kanal posebno (inače null) */
    val left: ChannelResult? = null,
    val right: ChannelResult? = null,
    /** odnos signal/šum (dB): nivo snimka signala − nivo tišine pre merenja */
    val snrDb: Double? = null,
)

class MeasureException(val reason: Reason, message: String = reason.name) : Exception(message) {
    enum class Reason { SILENT, CLIPPED, AUDIO, BUSY }
}

/** Jedan kanal stereo merenja: odziv, tačno kašnjenje (ms) i nivo snimka (dB, za balans L/D). */
class ChannelResult(
    val response31: DoubleArray,
    val response10: DoubleArray,
    val responseFine: DoubleArray,
    val latencyMs: Double?,
    val levelDb: Double,
)

/** Rezultat probnog svipa za automatsko podešavanje nivoa. */
class Probe(val peakDb: Double, val clipped: Boolean)

fun dbToGain(db: Double) = Math.pow(10.0, db / 20.0)

/** Ceo postupak merenja: test-signal → N prolaza → odziv po ISO opsezima (isti DSP kao desktop). */
class Measurer(private val io: AudioIo) {

    sealed interface Progress {
        data class Playing(val pass: Int, val total: Int, val fraction: Double) : Progress
        data class Analyzing(val pass: Int, val total: Int) : Progress
    }

    suspend fun run(
        signal: TestSignal,
        durationSec: Int,
        repeats: Int,
        input: AudioDeviceInfo?,
        bluetooth: Boolean,
        levelDb: Double,
        /** L i D zasebno: svaki prolaz pušta signal prvo samo levo, pa samo desno */
        stereo: Boolean = false,
        onProgress: (Progress) -> Unit,
    ): MeasureResult {
        val rate = io.outputSampleRate()
        // Nivo signala skalira i pušteni i referentni signal — dekonvolucija/odnos spektara ga poništava,
        // pa izmereni odziv ne zavisi od nivoa (samo odnos signal/šum i rezerva do zasićenja).
        val g = dbToGain(levelDb)
        val stimulus = withContext(Dispatchers.Default) {
            when (signal) {
                TestSignal.SWEEP -> Signals.sweep(durationSec.toDouble(), rate)
                TestSignal.PINK_NOISE -> Signals.pinkNoise(durationSec * rate, seed = 12345)
            }.also { x -> for (i in x.indices) x[i] *= g }
        }
        val tail = if (bluetooth) 1.0 else 0.5
        // buka u sobi: pola sekunde tišine pre merenja
        val noiseDb = runCatching { levelDb(io.playAndRecord(DoubleArray(rate / 2), rate, input, 0.3) { }.samples) }.getOrNull()
        val channels = if (stereo) listOf(1, 2) else listOf(0)
        class Acc {
            val c31 = ArrayList<DoubleArray>(); val c10 = ArrayList<DoubleArray>(); val cf = ArrayList<DoubleArray>()
            val lat = ArrayList<Int>(); val level = ArrayList<Double>()
        }
        val acc = channels.associateWith { Acc() }
        var micPath = MicPath.STANDARD
        var quiet = false
        // Stereo: levi i desni u ISTOM puštanju (levo → pauza → desno). Svako novo puštanje ima drugačije
        // kašnjenje izlaza, pa samo zajednička vremenska osa daje tačnu razliku dolaska L/D.
        val gap = (tail * rate).toInt()
        val off = stimulus.size + gap
        val playLeft = if (stereo) DoubleArray(off + stimulus.size) { if (it < stimulus.size) stimulus[it] else 0.0 } else stimulus
        val playRight = if (stereo) DoubleArray(off + stimulus.size) { if (it >= off) stimulus[it - off] else 0.0 } else null

        suspend fun analyze(samples: DoubleArray, playStart: Int, a: Acc) = withContext(Dispatchers.Default) {
            a.level += levelDb(samples)
            when (signal) {
                TestSignal.SWEEP -> {
                    val ir = Response.deconvolve(samples, stimulus, rate)
                    val r31 = Response.fromImpulse(ir, stimulus.size, rate, 31)
                    a.c31 += r31.response
                    a.c10 += Response.fromImpulse(ir, stimulus.size, rate, 10).response
                    a.cf += Fine.fromImpulse(ir, rate)
                    a.lat += r31.latencySamples - playStart
                }
                TestSignal.PINK_NOISE -> {
                    val lag = Response.estimateDelay(samples, stimulus, rate)
                    val aligned = DoubleArray(stimulus.size)
                    val n = min(stimulus.size, samples.size - lag)
                    if (n > 0) System.arraycopy(samples, lag, aligned, 0, n)
                    a.c31 += Response.fromNoise(aligned, stimulus, rate, 31)
                    a.c10 += Response.fromNoise(aligned, stimulus, rate, 10)
                    a.cf += Fine.fromNoise(aligned, stimulus, rate)
                    a.lat += lag - playStart
                }
            }
        }

        for (pass in 1..repeats) {
            val cap = try {
                io.playAndRecord(playLeft, rate, input, tail, 0, playRight) { f -> onProgress(Progress.Playing(pass, repeats, f)) }
            } catch (e: AudioException) {
                throw MeasureException(if (e.busy) MeasureException.Reason.BUSY else MeasureException.Reason.AUDIO, e.message ?: "")
            }
            micPath = cap.micPath
            if (cap.peak < 1e-5) throw MeasureException(MeasureException.Reason.SILENT)
            if (cap.clippedFraction > 1e-4) throw MeasureException(MeasureException.Reason.CLIPPED)
            if (cap.peak < 0.003) quiet = true // ispod ≈ −50 dBFS
            onProgress(Progress.Analyzing(pass, repeats))
            if (!stereo) {
                analyze(cap.samples, cap.playStartFrame, acc.getValue(0))
            } else {
                // levi deo: do početka desnog svipa; desni deo: pomeren tako da desni svip počne kao i levi
                val x = cap.samples
                val cut = min(x.size, cap.playStartFrame + off)
                analyze(x.copyOfRange(0, cut), cap.playStartFrame, acc.getValue(1))
                analyze(x.copyOfRange(min(off, x.size), x.size), cap.playStartFrame, acc.getValue(2))
            }
        }
        fun medianMs(l: List<Int>): Double? = l.sorted()[l.size / 2].takeIf { it >= 0 }?.let { it * 1000.0 / rate }
        val perChannel = acc.mapValues { (_, a) ->
            ChannelResult(Response.average(a.c31), Response.average(a.c10), Response.average(a.cf), medianMs(a.lat), a.level.average())
        }
        val all = perChannel.values.toList()
        val latencyMs = acc.values.flatMap { it.lat }.let { medianMs(it) }?.roundToInt()
        return MeasureResult(
            Response.average(all.map { it.response31 }), Response.average(all.map { it.response10 }),
            Response.average(all.map { it.responseFine }), rate, micPath, latencyMs, quiet,
            left = if (stereo) perChannel[1] else null, right = if (stereo) perChannel[2] else null,
            snrDb = noiseDb?.let { n -> all.map { it.levelDb }.average() - n },
        )
    }

    /** RMS nivo snimka u dB (relativno; bitna je samo razlika). */
    private fun levelDb(x: DoubleArray): Double {
        var ms = 0.0
        for (v in x) ms += v * v
        return 10 * log10(max(ms / max(1, x.size), 1e-20))
    }

    /**
     * Kratak svip (3 s) na zadatom nivou — samo vrh snimka, bez analize. Svip, a ne šum, jer svip
     * u jednom trenutku nosi svu energiju na jednoj frekvenciji, pa na rezonanciji zvučnika „udari" jače.
     */
    suspend fun probe(input: AudioDeviceInfo?, bluetooth: Boolean, levelDb: Double): Probe {
        val rate = io.outputSampleRate()
        val g = dbToGain(levelDb)
        val x = withContext(Dispatchers.Default) { Signals.sweep(3.0, rate).also { for (i in it.indices) it[i] *= g } }
        val cap = try {
            io.playAndRecord(x, rate, input, if (bluetooth) 1.0 else 0.5) { }
        } catch (e: AudioException) {
            throw MeasureException(if (e.busy) MeasureException.Reason.BUSY else MeasureException.Reason.AUDIO, e.message ?: "")
        }
        val peakDb = if (cap.peak > 1e-9) 20 * log10(cap.peak) else -120.0
        return Probe(peakDb, cap.clippedFraction > 1e-4)
    }
}
