package rs.skrivan.autoeq.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Visoka rezolucija (1/12 oktave, 120 tačaka 20 Hz – 19,3 kHz) — za sobne modove u basu, koji su uži
 * od terce. Analiza po 31/10 ISO opsegu (kao u radu) ostaje nepromenjena; ovo je dodatak.
 */
object Fine {
    const val COUNT = 120
    const val PER_OCTAVE = 12
    val BANDS: DoubleArray = DoubleArray(COUNT) { 20.0 * 2.0.pow(it / PER_OCTAVE.toDouble()) }

    fun isFine(bands: DoubleArray) = bands.size > 31

    /**
     * Glađenje snage u razlomku oktave oko svake tačke ([fraction] = 12 → ±1/24 oktave).
     * [power] je linearna snaga po binu. Tačka bez ijednog bina dobija log-interpolaciju.
     */
    fun fractionalPowerDb(freqs: DoubleArray, power: DoubleArray, centers: DoubleArray, fraction: Int = PER_OCTAVE): DoubleArray {
        val half = 2.0.pow(1.0 / (2 * fraction))
        val out = DoubleArray(centers.size)
        val lf = DoubleArray(freqs.size) { log10(max(freqs[it], 1e-9)) }
        val pdb = DoubleArray(freqs.size) { 10 * log10(max(power[it], 1e-30)) }
        var j0 = 0
        for (c in centers.indices) {
            val lo = centers[c] / half
            val hi = centers[c] * half
            while (j0 < freqs.size && freqs[j0] < lo) j0++
            var sum = 0.0
            var n = 0
            var j = j0
            while (j < freqs.size && freqs[j] <= hi) { sum += power[j]; n++; j++ }
            out[c] = if (n > 0) 10 * log10(max(sum / n, 1e-30)) else Interp.at(log10(centers[c]), lf, pdb)
        }
        return out
    }

    /**
     * Fini odziv iz impulsnog odziva: duži prozor nego za terce (500 ms) — bolja rezolucija u basu,
     * a sobni modovi (koje i želimo da vidimo) su u tom delu.
     */
    fun fromImpulse(ir: DoubleArray, sampleRate: Int, preMs: Double = 5.0, postMs: Double = 500.0): DoubleArray {
        var peak = 0
        var best = -1.0
        for (i in ir.indices) {
            val a = abs(ir[i])
            if (a > best) { best = a; peak = i }
        }
        val start = max(0, peak - (preMs * 1e-3 * sampleRate).toInt())
        val stop = min(ir.size, peak + (postMs * 1e-3 * sampleRate).toInt())
        val seg = ir.copyOfRange(start, stop)
        val nFade = max(16, (0.25 * seg.size).toInt())
        if (nFade < seg.size) {
            val w = Windows.hanningSym(2 * nFade)
            val off = seg.size - nFade
            for (i in 0 until nFade) seg[off + i] *= w[nFade + i]
        }
        val nfft = Fft.nextPow2(max(1 shl 15, seg.size))
        val sp = Fft.rfft(seg, nfft)
        val freqs = Fft.rfftFreq(nfft, sampleRate.toDouble())
        val pw = DoubleArray(freqs.size) { val m = hypot(sp.re[it], sp.im[it]); m * m }
        return fractionalPowerDb(freqs, pw, BANDS).finiteOrZero().zeroMean()
    }

    /** Fini odziv iz ružičastog šuma: Velč sa dugim segmentom (≈1,5 Hz rezolucije na 48 kHz). */
    fun fromNoise(recording: DoubleArray, stimulus: DoubleArray, sampleRate: Int): DoubleArray {
        val seg = min(1 shl 15, max(64, min(recording.size, stimulus.size)))
        val r = Welch.psd(recording, sampleRate.toDouble(), seg)
        val s = Welch.psd(stimulus, sampleRate.toDouble(), seg)
        val rd = fractionalPowerDb(r.freqs, r.psd, BANDS)
        val sd = fractionalPowerDb(s.freqs, s.psd, BANDS)
        return DoubleArray(COUNT) { rd[it] - sd[it] }.finiteOrZero().zeroMean()
    }

    /**
     * Glađenje koje zavisi od frekvencije: u basu skoro nikakvo (σ ≈ 1 tačka = 1/12 okt. — vide se modovi),
     * od 1 kHz naviše kao u radu (σ 0,8 terce = 3,2 tačke) — iznad basa uske promene zavise od položaja i ne vredi ih juriti.
     */
    fun smoothVariable(v: DoubleArray, bands: DoubleArray, sigmaLow: Double = 1.0, sigmaHigh: Double = 3.2,
                       fLow: Double = 200.0, fHigh: Double = 1000.0): DoubleArray {
        val out = DoubleArray(v.size)
        for (i in v.indices) {
            val t = ((log10(bands[i]) - log10(fLow)) / (log10(fHigh) - log10(fLow))).coerceIn(0.0, 1.0)
            val s = sigmaLow + (sigmaHigh - sigmaLow) * t
            val r = (4 * s).toInt() + 1
            var sw = 0.0
            var sv = 0.0
            for (j in max(0, i - r)..min(v.size - 1, i + r)) {
                val d = (j - i) / s
                val w = exp(-0.5 * d * d)
                sw += w; sv += w * v[j]
            }
            out[i] = sv / sw
        }
        return out
    }

    /**
     * Fina korekcija: cilj − sistem. Rezovi idu po fino izglađenoj krivoj (uski vrhovi = modovi se seku tačno),
     * a pojačanje nikad više od onog po tercama — uske rupe su poništavanja u sobi; pojačavati ih samo troši snagu.
     */
    fun correction(system: DoubleArray, target: DoubleArray, bands: DoubleArray, maxBoostDb: Double, maxCutDb: Double): DoubleArray {
        val c = DoubleArray(system.size) { target[it] - system[it] }.finiteOrZero()
        val fine = smoothVariable(c, bands)
        val wide = Smooth.gaussian(c, 4.0)
        return DoubleArray(c.size) { i ->
            val v = if (fine[i] < 0) fine[i] else min(fine[i], max(wide[i], 0.0))
            v.coerceIn(-maxCutDb, maxBoostDb)
        }
    }

    // ---------------- parametarski filtri (Equalizer APO / Peace) ----------------

    class Peq(val freq: Double, val gainDb: Double, val q: Double)

    /** Odziv (dB) RBJ „peaking" bikvadratnog filtra na frekvenciji [f]. */
    fun peqDb(p: Peq, f: Double, fs: Double = 48000.0): Double {
        val a = 10.0.pow(p.gainDb / 40)
        val w0 = 2 * PI * p.freq / fs
        val alpha = sin(w0) / (2 * p.q)
        val cw = cos(w0)
        val b0 = 1 + alpha * a; val b1 = -2 * cw; val b2 = 1 - alpha * a
        val a0 = 1 + alpha / a; val a1 = -2 * cw; val a2 = 1 - alpha / a
        val w = 2 * PI * f / fs
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = -(b1 * s1 + b2 * s2)
        val dr = a0 + a1 * c1 + a2 * c2; val di = -(a1 * s1 + a2 * s2)
        return 20 * log10(hypot(nr, ni) / hypot(dr, di))
    }

    /**
     * Pohlepno uklapanje do [maxFilters] parametarskih filtara u krivu korekcije: najveće preostalo odstupanje
     * → filtar sa širinom procenjenom na pola visine → oduzmi njegov odziv → ponovi; na kraju fino doterivanje pojačanja.
     */
    fun fitPeq(bands: DoubleArray, gains: DoubleArray, maxFilters: Int = 20, minGainDb: Double = 0.5): List<Peq> {
        val n = bands.size
        // pojedinačan filtar ne sme preći granice same korekcije (npr. −12 dB), i kad kompenzuje susede
        val gMin = minOf(gains.min(), 0.0)
        val gMax = maxOf(gains.max(), 0.0)
        val filters = ArrayList<Peq>()
        fun residual(): DoubleArray = DoubleArray(n) { i -> gains[i] - filters.sumOf { peqDb(it, bands[i]) } }
        var r = residual()
        repeat(maxFilters) {
            var k = 0
            for (i in 1 until n) if (abs(r[i]) > abs(r[k])) k = i
            val g = r[k]
            if (abs(g) < minGainDb) return@repeat
            var lo = k
            while (lo > 0 && r[lo - 1] * g > 0 && abs(r[lo - 1]) > abs(g) / 2) lo--
            var hi = k
            while (hi < n - 1 && r[hi + 1] * g > 0 && abs(r[hi + 1]) > abs(g) / 2) hi++
            val bw = max(log2(bands[hi] / bands[lo]), 1.0 / 12)
            val p2 = 2.0.pow(bw)
            val q = (sqrt(p2) / (p2 - 1)).coerceIn(0.4, 12.0)
            filters += Peq(bands[k], g.coerceIn(gMin, gMax), q)
            r = residual()
        }
        // doterivanje: svaki filtar preuzme ostatak na svojoj frekvenciji
        repeat(4) {
            for (j in filters.indices) {
                val f = filters[j]
                val k = bands.indices.minBy { abs(log10(bands[it] / f.freq)) }
                filters[j] = Peq(f.freq, (f.gainDb + 0.8 * r[k]).coerceIn(gMin, gMax), f.q)
                r = residual()
            }
        }
        return filters.filter { abs(it.gainDb) >= 0.1 }.sortedBy { it.freq }
    }
}
