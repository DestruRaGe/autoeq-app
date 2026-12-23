package rs.skrivan.autoeq.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Kompleksni spektar kao dva niza (realni i imaginarni deo) — bez alokacije objekata po tački. */
class Spectrum(val re: DoubleArray, val im: DoubleArray) {
    val size: Int get() = re.size
}

/**
 * Brza Furijeova transformacija.
 *
 *  - [complex]: in-place, radix-2 (Kuli–Taki) za dužine stepena dvojke, Blustajnov algoritam za ostale;
 *  - [rfft] / [irfft]: realni signal kao u NumPy (`np.fft.rfft(x, n)` / `np.fft.irfft(X, n)`);
 *    za parne stepene dvojke realni signal se pakuje u kompleksni upola manje dužine — dvostruko
 *    manje memorije i vremena, što je bitno za dekonvoluciju dugog svipa na telefonu.
 */
object Fft {

    fun isPow2(n: Int): Boolean = n > 0 && (n and (n - 1)) == 0

    fun nextPow2(n: Int): Int {
        require(n in 1..(1 shl 30)) { "n=$n" }
        var p = 1
        while (p < n) p = p shl 1
        return p
    }

    // ---- tabele sinusa/kosinusa (keš po dužini; koristi se mali broj različitih dužina) ----
    private class Twiddles(val cos: DoubleArray, val sin: DoubleArray)

    private val cache = object : LinkedHashMap<Int, Twiddles>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Twiddles>?) = size > 6
    }

    private fun twiddles(n: Int): Twiddles = synchronized(cache) {
        cache.getOrPut(n) {
            val half = n / 2
            val c = DoubleArray(half)
            val s = DoubleArray(half)
            for (k in 0 until half) {
                val a = 2.0 * PI * k / n
                c[k] = cos(a)
                s[k] = -sin(a)
            }
            Twiddles(c, s)
        }
    }

    /** In-place DFT proizvoljne dužine; [inverse] = true daje IDFT skaliran sa 1/n (kao NumPy). */
    fun complex(re: DoubleArray, im: DoubleArray, inverse: Boolean = false) {
        require(re.size == im.size)
        val n = re.size
        if (n <= 1) return
        if (isPow2(n)) radix2(re, im, inverse) else bluestein(re, im, inverse)
        if (inverse) {
            val s = 1.0 / n
            for (i in 0 until n) {
                re[i] *= s; im[i] *= s
            }
        }
    }

    /** Neskalirana radix-2 FFT (inverse samo menja znak eksponenta). */
    private fun radix2(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        // obrtanje bitova
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        val tw = twiddles(n)
        val sgn = if (inverse) -1.0 else 1.0
        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val step = n / len
            var start = 0
            while (start < n) {
                var t = 0
                for (k in 0 until halfLen) {
                    val wr = tw.cos[t]
                    val wi = sgn * tw.sin[t]
                    val a = start + k
                    val b = a + halfLen
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                    t += step
                }
                start += len
            }
            len = len shl 1
        }
    }

    /** Blustajnov algoritam: DFT proizvoljne dužine preko konvolucije dužine 2^k (neskaliran). */
    private fun bluestein(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        val m = nextPow2(2 * n - 1)
        val sgn = if (inverse) 1.0 else -1.0
        // w[k] = exp(sgn·iπ·k²/n); k² po modulu 2n zbog tačnosti ugla
        val wr = DoubleArray(n)
        val wi = DoubleArray(n)
        val twoN = 2L * n
        for (k in 0 until n) {
            val kk = (k.toLong() * k) % twoN
            val a = PI * kk / n
            wr[k] = cos(a)
            wi[k] = sgn * sin(a)
        }
        val ar = DoubleArray(m)
        val ai = DoubleArray(m)
        for (k in 0 until n) { // a = x·w
            ar[k] = re[k] * wr[k] - im[k] * wi[k]
            ai[k] = re[k] * wi[k] + im[k] * wr[k]
        }
        val br = DoubleArray(m)
        val bi = DoubleArray(m)
        br[0] = wr[0]; bi[0] = -wi[0]
        for (k in 1 until n) { // b = conj(w), simetrično
            br[k] = wr[k]; bi[k] = -wi[k]
            br[m - k] = wr[k]; bi[m - k] = -wi[k]
        }
        radix2(ar, ai, false)
        radix2(br, bi, false)
        for (k in 0 until m) {
            val r = ar[k] * br[k] - ai[k] * bi[k]
            val i = ar[k] * bi[k] + ai[k] * br[k]
            ar[k] = r; ai[k] = i
        }
        radix2(ar, ai, true)
        val s = 1.0 / m
        for (k in 0 until n) {
            val cr = ar[k] * s
            val ci = ai[k] * s
            re[k] = cr * wr[k] - ci * wi[k]
            im[k] = cr * wi[k] + ci * wr[k]
        }
    }

    /** `np.fft.rfft(x, n)`: x se dopuni nulama ili skrati na n; vraća n/2+1 binova. */
    fun rfft(x: DoubleArray, n: Int = x.size): Spectrum {
        require(n >= 1)
        val bins = n / 2 + 1
        if (n >= 4 && isPow2(n)) {
            // pakovanje: z[m] = x[2m] + i·x[2m+1], FFT dužine n/2, pa razdvajanje parnih/neparnih
            val h = n / 2
            val zr = DoubleArray(h)
            val zi = DoubleArray(h)
            val lim = minOf(x.size, n)
            var m = 0
            while (2 * m < lim) {
                zr[m] = x[2 * m]
                if (2 * m + 1 < lim) zi[m] = x[2 * m + 1]
                m++
            }
            radix2(zr, zi, false)
            val tw = twiddles(n)
            val outR = DoubleArray(bins)
            val outI = DoubleArray(bins)
            for (k in 0..h) {
                val k1 = if (k == h) 0 else k
                val k2 = if (k == 0) 0 else h - k
                val z1r = zr[k1]; val z1i = zi[k1]
                val z2r = zr[k2]; val z2i = -zi[k2] // conj(Z[h-k])
                val er = 0.5 * (z1r + z2r)
                val ei = 0.5 * (z1i + z2i)
                // O = (Z[k] − conj(Z[h−k])) / (2i)
                val dr = z1r - z2r
                val di = z1i - z2i
                val or = 0.5 * di
                val oi = -0.5 * dr
                // W^k = exp(−2πik/n)
                val wr: Double
                val wi: Double
                if (k < h) {
                    wr = tw.cos[k]; wi = tw.sin[k]
                } else {
                    wr = -1.0; wi = 0.0
                }
                outR[k] = er + (or * wr - oi * wi)
                outI[k] = ei + (or * wi + oi * wr)
            }
            return Spectrum(outR, outI)
        }
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        System.arraycopy(x, 0, re, 0, minOf(x.size, n))
        complex(re, im, false)
        return Spectrum(re.copyOf(bins), im.copyOf(bins))
    }

    /** `np.fft.irfft(X, n)`: realni signal dužine n iz n/2+1 binova (višak se ignoriše, manjak su nule). */
    fun irfft(s: Spectrum, n: Int): DoubleArray {
        require(n >= 1)
        val bins = n / 2 + 1
        fun bin(k: Int, re: Boolean): Double =
            if (k < s.size) (if (re) s.re[k] else s.im[k]) else 0.0
        if (n >= 4 && isPow2(n)) {
            val h = n / 2
            val tw = twiddles(n)
            val zr = DoubleArray(h)
            val zi = DoubleArray(h)
            for (k in 0 until h) {
                // kao NumPy: imaginarni deo DC i Nikvistovog bina se ignoriše
                val x1r = bin(k, true); val x1i = if (k == 0) 0.0 else bin(k, false)
                val x2r = bin(h - k, true); val x2i = if (k == 0) 0.0 else -bin(h - k, false) // conj(X[h−k])
                val er = 0.5 * (x1r + x2r)
                val ei = 0.5 * (x1i + x2i)
                val dr = 0.5 * (x1r - x2r)
                val di = 0.5 * (x1i - x2i)
                // O = D · W^{−k}, W^{−k} = cos + i·sin(2πk/n) = (tw.cos, −tw.sin)
                val wr = tw.cos[k]
                val wi = -tw.sin[k]
                val or = dr * wr - di * wi
                val oi = dr * wi + di * wr
                // Z = E + i·O
                zr[k] = er - oi
                zi[k] = ei + or
            }
            radix2(zr, zi, true)
            val out = DoubleArray(n)
            val sc = 1.0 / h
            for (m in 0 until h) {
                out[2 * m] = zr[m] * sc
                out[2 * m + 1] = zi[m] * sc
            }
            return out
        }
        // opšti slučaj: hermitski simetričan spektar pune dužine
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (k in 0 until bins) {
            re[k] = bin(k, true); im[k] = bin(k, false)
        }
        for (k in 1 until n - bins + 1) {
            re[n - k] = re[k]; im[n - k] = -im[k]
        }
        // NumPy ignoriše imaginarni deo DC (i Nikvistovog bina za parno n)
        im[0] = 0.0
        if (n % 2 == 0) im[n / 2] = 0.0
        complex(re, im, true)
        return re
    }

    /** `np.fft.rfftfreq(n, 1/fs)`. */
    fun rfftFreq(n: Int, fs: Double): DoubleArray {
        val v = 1.0 / (n * (1.0 / fs))
        return DoubleArray(n / 2 + 1) { it * v }
    }
}
