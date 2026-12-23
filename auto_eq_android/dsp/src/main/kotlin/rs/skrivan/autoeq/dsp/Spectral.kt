package rs.skrivan.autoeq.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10

/** Najmanji normalan double — `np.finfo(float).tiny`; zamena za nulu pre logaritma. */
const val TINY: Double = 2.2250738585072014E-308

object Windows {
    /** `np.hanning(M)` — simetričan Hanov prozor, ista formula kao u NumPy. */
    fun hanningSym(m: Int): DoubleArray {
        if (m < 1) return DoubleArray(0)
        if (m == 1) return doubleArrayOf(1.0)
        return DoubleArray(m) { k ->
            val nn = (1 - m) + 2 * k
            0.5 + 0.5 * cos(PI * nn / (m - 1))
        }
    }

    /** `scipy.signal.get_window("hann", n)` — periodični Hanov prozor za spektralnu analizu. */
    fun hannPeriodic(n: Int): DoubleArray {
        if (n == 1) return doubleArrayOf(1.0)
        val m = n + 1 // SciPy: prozor dužine n+1, pa odseče poslednji odbirak
        val step = (PI - (-PI)) / (m - 1)
        return DoubleArray(n) { i -> 0.5 + 0.5 * cos(i * step + (-PI)) }
    }
}

/** Velčova procena spektralne gustine snage — isto ponašanje kao `scipy.signal.welch`. */
object Welch {
    class Result(val freqs: DoubleArray, val psd: DoubleArray)

    /**
     * Hanov prozor, segment [nperseg], preklapanje 50 %, uklanjanje srednje vrednosti po segmentu,
     * skaliranje „density", jednostrani spektar, usrednjavanje periodograma.
     */
    fun psd(x: DoubleArray, fs: Double, nperseg: Int = 4096): Result {
        val n = minOf(nperseg, x.size)
        require(n >= 1) { "prazan signal" }
        val win = Windows.hannPeriodic(n)
        val step = n - n / 2
        val nseg = (x.size - n) / step + 1
        var wss = 0.0
        for (w in win) wss += w * w
        val scale = 1.0 / (fs * wss)
        val bins = n / 2 + 1
        val acc = DoubleArray(bins)
        val seg = DoubleArray(n)
        for (s in 0 until nseg) {
            val start = s * step
            var mean = 0.0
            for (i in 0 until n) mean += x[start + i]
            mean /= n
            for (i in 0 until n) seg[i] = (x[start + i] - mean) * win[i]
            val sp = Fft.rfft(seg, n)
            for (k in 0 until bins) {
                var p = (sp.re[k] * sp.re[k] + sp.im[k] * sp.im[k]) * scale
                val doubled = if (n % 2 == 0) k in 1 until bins - 1 else k >= 1
                if (doubled) p *= 2.0
                acc[k] += p
            }
        }
        for (k in 0 until bins) acc[k] /= nseg
        return Result(Fft.rfftFreq(n, fs), acc)
    }
}

object Interp {
    /** `np.interp(x, xp, fp)` — xp rastući; van opsega vraća krajnju vrednost. */
    fun at(x: Double, xp: DoubleArray, fp: DoubleArray): Double {
        val last = xp.size - 1
        if (x.isNaN()) return Double.NaN
        if (x < xp[0]) return fp[0]
        if (x > xp[last]) return fp[last]
        if (x == xp[last]) return fp[last]
        // binarna pretraga: xp[j] <= x < xp[j+1]
        var lo = 0
        var hi = last
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (xp[mid] <= x) lo = mid else hi = mid
        }
        if (x == xp[lo]) return fp[lo]
        val slope = (fp[lo + 1] - fp[lo]) / (xp[lo + 1] - xp[lo])
        return slope * (x - xp[lo]) + fp[lo]
    }

    fun at(x: DoubleArray, xp: DoubleArray, fp: DoubleArray): DoubleArray =
        DoubleArray(x.size) { at(x[it], xp, fp) }

    /** Interpolacija krive na zadate frekvencije u log10(f) prostoru (kao `interpolate_to_bands`). */
    fun logFrequency(freqs: DoubleArray, values: DoubleArray, targets: DoubleArray): DoubleArray {
        val lf = DoubleArray(freqs.size) { log10(freqs[it]) }
        return DoubleArray(targets.size) { at(log10(targets[it]), lf, values) }
    }
}

object Smooth {
    /**
     * `scipy.ndimage.gaussian_filter1d(v, sigma)` — Gausovo jezgro poluprečnika int(4σ + 0,5),
     * proširenje niza „reflect" (d c b a | a b c d | d c b a).
     */
    fun gaussian(v: DoubleArray, sigma: Double, truncate: Double = 4.0): DoubleArray {
        val n = v.size
        if (n == 0 || sigma <= 0.0) return v.copyOf()
        val r = (truncate * sigma + 0.5).toInt()
        val w = DoubleArray(2 * r + 1) { k ->
            val x = (k - r).toDouble()
            exp(-0.5 / (sigma * sigma) * x * x)
        }
        val sum = w.sum()
        for (k in w.indices) w[k] /= sum
        fun reflect(i: Int): Int {
            var j = i
            while (j < 0 || j >= n) {
                if (j < 0) j = -j - 1
                if (j >= n) j = 2 * n - j - 1
            }
            return j
        }
        return DoubleArray(n) { i ->
            var acc = 0.0
            for (k in -r..r) acc += w[k + r] * v[reflect(i + k)]
            acc
        }
    }
}

/** Zamena NaN/±∞ nulom (`np.nan_to_num(x, nan=0, posinf=0, neginf=0)`). */
internal fun DoubleArray.finiteOrZero(): DoubleArray = DoubleArray(size) { if (this[it].isFinite()) this[it] else 0.0 }

/** Oduzimanje srednje vrednosti — ostaje samo oblik krive. */
internal fun DoubleArray.zeroMean(): DoubleArray {
    val m = average()
    return DoubleArray(size) { this[it] - m }
}
