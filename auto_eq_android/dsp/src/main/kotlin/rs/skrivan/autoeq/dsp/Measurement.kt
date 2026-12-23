package rs.skrivan.autoeq.dsp

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** ISO 266 centralne frekvencije: 31 opseg trećine oktave i 10 oktavnih opsega. */
object IsoBands {
    val BANDS_31 = doubleArrayOf(
        20.0, 25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0,
        200.0, 250.0, 315.0, 400.0, 500.0, 630.0, 800.0, 1000.0, 1250.0, 1600.0,
        2000.0, 2500.0, 3150.0, 4000.0, 5000.0, 6300.0, 8000.0, 10000.0, 12500.0, 16000.0, 20000.0,
    )
    val BANDS_10 = doubleArrayOf(31.5, 63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)

    /** 10, 31 ili [Fine.COUNT] (1/12 oktave). */
    fun forCount(n: Int): DoubleArray = when (n) {
        10 -> BANDS_10
        Fine.COUNT -> Fine.BANDS
        else -> BANDS_31
    }
}

enum class TestSignal { SWEEP, PINK_NOISE }

/** Test-signali: eksponencijalni sinusni svip (Farina) i ružičasti šum. */
object Signals {
    /** Svip počinje ispod analiziranog opsega — ivice svipa i dekonvolucije su nepouzdane. */
    const val SWEEP_F_START = 10.0

    /** Najviša frekvencija svipa — malo ispod Nikvistove. */
    fun sweepFEnd(sampleRate: Int): Double = 0.98 * sampleRate / 2.0

    /** `generate_sweep`: frekvencija raste eksponencijalno, jednako vremena po oktavi; vrh 0,5 (−6 dBFS). */
    fun sweep(
        duration: Double,
        sampleRate: Int,
        fStart: Double = SWEEP_F_START,
        fEnd: Double? = null,
        amplitude: Double = 0.5,
        fadeIn: Double = 0.02,
        fadeOut: Double = 0.005,
    ): DoubleArray {
        val fe = min(fEnd ?: sweepFEnd(sampleRate), sweepFEnd(sampleRate))
        val n = max(64, (duration * sampleRate).toInt())
        val total = n.toDouble() / sampleRate
        val ratio = ln(fe / fStart)
        val k = 2.0 * PI * fStart * total / ratio
        val x = DoubleArray(n) { i ->
            val t = i.toDouble() / sampleRate
            sin(k * expm1(t * ratio / total))
        }
        val nIn = (fadeIn * sampleRate).toInt()
        if (nIn in 1 until n) {
            val w = Windows.hanningSym(2 * nIn)
            for (i in 0 until nIn) x[i] *= w[i]
        }
        val nOut = (fadeOut * sampleRate).toInt()
        if (nOut in 1 until n) {
            val w = Windows.hanningSym(2 * nOut)
            for (i in 0 until nOut) x[n - nOut + i] *= w[nOut + i]
        }
        for (i in 0 until n) x[i] *= amplitude
        return x
    }

    /** Inverzni filtar: vremenski obrnut svip sa eksponencijalnom anvelopom (kompenzuje −3 dB/okt). */
    fun sweepInverse(sweep: DoubleArray, sampleRate: Int, fStart: Double = SWEEP_F_START, fEnd: Double? = null): DoubleArray {
        val fe = fEnd ?: sweepFEnd(sampleRate)
        val n = sweep.size
        val total = n.toDouble() / sampleRate
        val ratio = ln(fe / fStart)
        return DoubleArray(n) { i ->
            val t = i.toDouble() / sampleRate
            sweep[n - 1 - i] * exp(-t * ratio / total)
        }
    }

    /**
     * Ružičasti šum (PSD ∝ 1/f): spektar belog šuma pomnožen sa 1/√f. Dužina se zaokružuje na
     * stepen dvojke pa se signal skrati — ceo niz je periodičan, pa se dužina 2^k može puštati u petlji bez „šava".
     */
    fun pinkNoise(length: Int, seed: Long = 12345L, amplitude: Double = 0.5, loopable: Boolean = false): DoubleArray {
        val n = max(64, length)
        val nfft = Fft.nextPow2(n)
        val rnd = Random(seed)
        val white = DoubleArray(nfft) { rnd.nextGaussian() }
        val sp = Fft.rfft(white, nfft)
        sp.re[0] = 0.0; sp.im[0] = 0.0
        for (k in 1 until sp.size) {
            val s = 1.0 / sqrt(k.toDouble()) // ∝ 1/√f (konstanta se gubi normalizacijom)
            sp.re[k] *= s; sp.im[k] *= s
        }
        val full = Fft.irfft(sp, nfft)
        val out = if (loopable) full else full.copyOf(n)
        var peak = 0.0
        for (v in out) peak = max(peak, abs(v))
        if (peak > 0) for (i in out.indices) out[i] = out[i] / peak * amplitude
        return out
    }
}

/** Procena odziva sistema iz snimka poznatog test-signala (port `dsp.py`). */
object Response {

    /** `compute_psd`: Velčova PSD u dB, bez DC bina. */
    fun psdDb(samples: DoubleArray, sampleRate: Int, nperseg: Int = 4096): Pair<DoubleArray, DoubleArray> {
        val seg = if (samples.size < nperseg) max(64, samples.size) else nperseg
        val r = Welch.psd(samples, sampleRate.toDouble(), seg)
        val f = ArrayList<Double>(r.freqs.size)
        val db = ArrayList<Double>(r.freqs.size)
        for (k in r.freqs.indices) {
            if (r.freqs[k] > 0) {
                f.add(r.freqs[k])
                db.add(10.0 * log10(if (r.psd[k] <= 0) TINY else r.psd[k]))
            }
        }
        return f.toDoubleArray() to db.toDoubleArray()
    }

    /** `measure_system_response`: PSD(snimak) − PSD(stimulus) po ISO opsezima, nulta srednja vrednost. */
    fun fromNoise(recording: DoubleArray, stimulus: DoubleArray, sampleRate: Int, nBands: Int = 31): DoubleArray {
        val bands = IsoBands.forCount(nBands)
        val (rf, rdb) = psdDb(recording, sampleRate)
        val (sf, sdb) = psdDb(stimulus, sampleRate)
        val rec = Interp.logFrequency(rf, rdb, bands)
        val stim = Interp.logFrequency(sf, sdb, bands)
        return DoubleArray(bands.size) { rec[it] - stim[it] }.finiteOrZero().zeroMean()
    }

    /** `deconvolve_sweep`: konvolucija snimka sa inverznim filtrom preko FFT → impulsni odziv. */
    fun deconvolve(recording: DoubleArray, sweep: DoubleArray, sampleRate: Int,
                   fStart: Double = Signals.SWEEP_F_START, fEnd: Double? = null): DoubleArray {
        val inverse = Signals.sweepInverse(sweep, sampleRate, fStart, fEnd)
        val n = recording.size + inverse.size - 1
        val nfft = Fft.nextPow2(n)
        val a = Fft.rfft(recording, nfft)
        val b = Fft.rfft(inverse, nfft)
        for (k in 0 until a.size) {
            val r = a.re[k] * b.re[k] - a.im[k] * b.im[k]
            val i = a.re[k] * b.im[k] + a.im[k] * b.re[k]
            a.re[k] = r; a.im[k] = i
        }
        return Fft.irfft(a, nfft)
    }

    /** Rezultat merenja svipom: odziv po opsezima i kašnjenje (u odbircima) do glavnog pika. */
    class SweepResult(val response: DoubleArray, val latencySamples: Int)

    /**
     * `measure_system_response_sweep`: dekonvolucija, prozor oko glavnog pika impulsnog odziva
     * (5 ms pre, 300 ms posle, Hanov rep) i FFT prozoriranog segmenta.
     */
    fun fromSweep(recording: DoubleArray, sweep: DoubleArray, sampleRate: Int, nBands: Int = 31,
                  fStart: Double = Signals.SWEEP_F_START, fEnd: Double? = null,
                  preMs: Double = 5.0, postMs: Double = 300.0): SweepResult {
        val ir = deconvolve(recording, sweep, sampleRate, fStart, fEnd)
        return fromImpulse(ir, sweep.size, sampleRate, nBands, preMs, postMs)
    }

    /** Odziv iz već izračunatog impulsnog odziva (deli se između 31 i 10 opsega). */
    fun fromImpulse(ir: DoubleArray, sweepLength: Int, sampleRate: Int, nBands: Int,
                    preMs: Double = 5.0, postMs: Double = 300.0): SweepResult {
        val bands = IsoBands.forCount(nBands)
        var peak = 0
        var best = -1.0
        for (i in ir.indices) {
            val a = abs(ir[i])
            if (a > best) { best = a; peak = i }
        }
        val pre = (preMs * 1e-3 * sampleRate).toInt()
        val post = (postMs * 1e-3 * sampleRate).toInt()
        val start = max(0, peak - pre)
        val stop = min(ir.size, peak + post)
        val segment = ir.copyOfRange(start, stop)
        val nFade = max(16, (0.25 * segment.size).toInt())
        if (nFade < segment.size) {
            val w = Windows.hanningSym(2 * nFade)
            val off = segment.size - nFade
            for (i in 0 until nFade) segment[off + i] *= w[nFade + i]
        }
        val nfft = Fft.nextPow2(max(1024, segment.size))
        val sp = Fft.rfft(segment, nfft)
        val freqs = Fft.rfftFreq(nfft, sampleRate.toDouble())
        val f = ArrayList<Double>(freqs.size)
        val db = ArrayList<Double>(freqs.size)
        for (k in freqs.indices) {
            if (freqs[k] > 0) {
                var mag = hypot(sp.re[k], sp.im[k])
                if (mag <= 0) mag = TINY
                f.add(freqs[k]); db.add(20.0 * log10(mag))
            }
        }
        val sys = Interp.logFrequency(f.toDoubleArray(), db.toDoubleArray(), bands).finiteOrZero().zeroMean()
        // Bez kašnjenja pik pada na indeks (dužina svipa − 1) jer je inverzni filtar obrnut svip.
        return SweepResult(sys, peak - (sweepLength - 1))
    }

    /** `average_responses`: prosek više prolaza, ponovo sveden na nultu srednju vrednost. */
    fun average(curves: List<DoubleArray>): DoubleArray {
        require(curves.isNotEmpty()) { "nema merenja" }
        val n = curves[0].size
        val mean = DoubleArray(n) { i -> curves.sumOf { it[i] } / curves.size }
        return mean.zeroMean()
    }

    /**
     * Kašnjenje stimulusa unutar snimka (u odbircima) — unakrsna korelacija (GCC-PHAT) prvih [probeSec]
     * sekundi stimulusa sa početkom snimka; traži se do [maxLagSec] (Bluetooth ume da kasni i 300 ms).
     */
    fun estimateDelay(recording: DoubleArray, stimulus: DoubleArray, sampleRate: Int,
                      probeSec: Double = 1.0, maxLagSec: Double = 1.5): Int {
        val probe = min(stimulus.size, (probeSec * sampleRate).toInt())
        val maxLag = min(recording.size - 1, (maxLagSec * sampleRate).toInt())
        if (probe <= 0 || maxLag <= 0) return 0
        val recLen = min(recording.size, probe + maxLag)
        val nfft = Fft.nextPow2(recLen + probe)
        val a = Fft.rfft(recording.copyOf(recLen), nfft)
        val b = Fft.rfft(stimulus.copyOf(probe), nfft)
        // GCC-PHAT: unakrsni spektar a·conj(b) normalizovan po amplitudi — ostaje samo faza, pa je pik
        // oštar i na pravom kašnjenju i kad je signal obojen (ružičasti šum, zvučnik, odjek prostorije).
        var maxMag = 0.0
        for (k in 0 until a.size) {
            val r = a.re[k] * b.re[k] + a.im[k] * b.im[k]
            val i = a.im[k] * b.re[k] - a.re[k] * b.im[k]
            a.re[k] = r; a.im[k] = i
            maxMag = max(maxMag, hypot(r, i))
        }
        val eps = 1e-9 * maxMag + TINY
        for (k in 0 until a.size) {
            val m = hypot(a.re[k], a.im[k]) + eps
            a.re[k] /= m; a.im[k] /= m
        }
        val corr = Fft.irfft(a, nfft)
        var lag = 0
        var best = Double.NEGATIVE_INFINITY
        for (l in 0..maxLag) {
            val v = abs(corr[l])
            if (v > best) { best = v; lag = l }
        }
        return lag
    }
}
