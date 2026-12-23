package rs.skrivan.autoeq.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/** Testovi delova koji nemaju direktan pandan u Python verziji (FFT, šum, poravnanje, formatiranje). */
class DspTest {

    private fun naiveDft(re: DoubleArray, im: DoubleArray, inverse: Boolean): Pair<DoubleArray, DoubleArray> {
        val n = re.size
        val sgn = if (inverse) 1.0 else -1.0
        val or = DoubleArray(n)
        val oi = DoubleArray(n)
        for (k in 0 until n) {
            var sr = 0.0
            var si = 0.0
            for (j in 0 until n) {
                val a = sgn * 2.0 * PI * ((j.toLong() * k) % n) / n
                sr += re[j] * cos(a) - im[j] * sin(a)
                si += re[j] * sin(a) + im[j] * cos(a)
            }
            or[k] = if (inverse) sr / n else sr
            oi[k] = if (inverse) si / n else si
        }
        return or to oi
    }

    @Test
    fun complexFftMatchesNaiveDftForPow2AndOtherSizes() {
        val rnd = Random(1)
        for (n in listOf(1, 2, 3, 5, 8, 12, 16, 100, 128, 1000, 1024)) {
            for (inverse in listOf(false, true)) {
                val re = DoubleArray(n) { rnd.nextGaussian() }
                val im = DoubleArray(n) { rnd.nextGaussian() }
                val (er, ei) = naiveDft(re, im, inverse)
                val r = re.copyOf(); val i = im.copyOf()
                Fft.complex(r, i, inverse)
                for (k in 0 until n) {
                    assertEquals("n=$n re[$k]", er[k], r[k], 1e-9 * n)
                    assertEquals("n=$n im[$k]", ei[k], i[k], 1e-9 * n)
                }
            }
        }
    }

    @Test
    fun realFftRoundTripAndAgainstComplex() {
        val rnd = Random(2)
        for (n in listOf(2, 4, 6, 8, 30, 64, 1000, 4096, 65536)) {
            val x = DoubleArray(n) { rnd.nextGaussian() }
            val sp = Fft.rfft(x, n)
            val re = x.copyOf(); val im = DoubleArray(n)
            Fft.complex(re, im)
            for (k in 0..n / 2) {
                assertEquals("rfft n=$n re[$k]", re[k], sp.re[k], 1e-9 * n)
                assertEquals("rfft n=$n im[$k]", im[k], sp.im[k], 1e-9 * n)
            }
            val back = Fft.irfft(sp, n)
            for (j in 0 until n) assertEquals("irfft n=$n [$j]", x[j], back[j], 1e-9)
        }
        // dopuna nulama: rfft(x, n) za x kraći od n
        val x = DoubleArray(100) { rnd.nextGaussian() }
        val a = Fft.rfft(x, 256)
        val b = Fft.rfft(x.copyOf(256), 256)
        for (k in 0 until a.size) assertEquals(b.re[k], a.re[k], 1e-12)
    }

    @Test
    fun pinkNoiseHasMinus3dBPerOctaveAndHalfScalePeak() {
        val sr = 48000
        val pink = Signals.pinkNoise(10 * sr, seed = 7)
        assertEquals(10 * sr, pink.size)
        assertEquals(0.5, pink.maxOf { abs(it) }, 1e-12)
        val (f, db) = Response.psdDb(pink, sr)
        val at = { hz: Double -> Interp.logFrequency(f, db, doubleArrayOf(hz))[0] }
        val slope = (at(1600.0) - at(100.0)) / 4.0 // 4 oktave
        println("Ružičasti šum: nagib ${"%.2f".format(slope)} dB/okt (očekivano −3)")
        assertEquals(-3.0, slope, 0.5)
        // dužina 2^k se može puštati u petlji bez skoka
        val loop = Signals.pinkNoise(1 shl 17, seed = 3, loopable = true)
        assertEquals(1 shl 17, loop.size)
    }

    @Test
    fun delayEstimationFindsExactLag() {
        val sr = 48000
        val stim = Signals.pinkNoise(3 * sr, seed = 11)
        for (lag in listOf(0, 37, 4800, 14000, 60000)) {
            val rec = DoubleArray(lag + stim.size + 4800)
            val filtered = ParityTest.iir(stim)
            for (i in stim.indices) rec[lag + i] = 0.2 * filtered[i]
            assertEquals("lag $lag", lag, Response.estimateDelay(rec, stim, sr))
        }
    }

    /** Ceo lanac sa šumom kao na telefonu: kašnjenje → poravnanje → odziv blizu teorije. */
    @Test
    fun alignedNoiseMeasurementMatchesTheory() {
        val sr = 48000
        val stim = Signals.pinkNoise(5 * sr, seed = 5)
        val lag = 7200 // 150 ms, tipično za Bluetooth
        val rec = DoubleArray(lag + stim.size + 24000)
        val filtered = ParityTest.iir(DoubleArray(lag + stim.size + 24000).also { System.arraycopy(stim, 0, it, lag, stim.size) })
        for (i in rec.indices) rec[i] = 0.3 * filtered[i]
        val d = Response.estimateDelay(rec, stim, sr)
        assertEquals(lag, d)
        val aligned = rec.copyOfRange(d, d + stim.size)
        val resp = Response.fromNoise(aligned, stim, sr, 31)
        val theory = theory(IsoBands.BANDS_31, sr)
        val err = resp.indices.map { abs(resp[it] - theory[it]) }.average()
        println("Šum sa kašnjenjem 150 ms: srednja greška ${"%.3f".format(err)} dB")
        assertTrue(err < 0.3)
    }

    @Test
    fun sweepMeasurementToleratesLatencyAndReportsIt() {
        val sr = 48000
        val sweep = Signals.sweep(5.0, sr)
        for (lag in listOf(0, 4321, 15000)) {
            val padded = DoubleArray(lag + sweep.size + sr)
            System.arraycopy(sweep, 0, padded, lag, sweep.size)
            val rec = ParityTest.iir(padded)
            val r = Response.fromSweep(rec, sweep, sr, 31)
            assertEquals(lag, r.latencySamples)
            val theory = theory(IsoBands.BANDS_31, sr)
            val err = r.response.indices.map { abs(r.response[it] - theory[it]) }.average()
            assertTrue("lag $lag: greška $err", err < 0.3)
        }
    }

    @Test
    fun pythonStyleNumberFormatting() {
        assertEquals("-0.0", Export.py(-0.04, 1))
        assertEquals("0.0", Export.py(0.0, 1))
        assertEquals("-0.0", Export.py(-0.0, 1))
        assertEquals("0.12", Export.py(0.125, 2))     // half-even na tačnoj vrednosti, kao Python
        assertEquals("2.67", Export.py(2.675, 2))     // binarno 2.67499…
        assertEquals("+3.0", Export.py(3.0, 1, plus = true))
        assertEquals("-12.0", Export.py(-12.0, 1, plus = true))
        assertEquals("4.32", Export.py(4.32, 2))
        assertEquals("1 kHz", Export.label(1000.0))
        assertEquals("16 kHz", Export.label(16000.0))
        assertEquals("64 Hz", Export.label(64.0))
    }

    @Test
    fun correctionResultIsConsistent() {
        val sr = 48000
        val sweep = Signals.sweep(3.0, sr)
        val rec = ParityTest.iir(DoubleArray(sweep.size + sr).also { System.arraycopy(sweep, 0, it, 0, sweep.size) })
        val sys = Response.fromSweep(rec, sweep, sr, 31).response
        for (boost in listOf(0.0, 3.0, 6.0)) {
            val r = Correction.compute(sys, CorrectionSettings(target = TargetKind.FLAT, maxBoostDb = boost))
            assertTrue(r.correction.all { it <= boost + 1e-12 && it >= -12.0 - 1e-12 })
            if (boost == 0.0) assertEquals(0.0, r.preampDb, 0.0)
            assertTrue("korekcija treba da smanji odstupanje", r.deviationPredicted < r.deviationBefore)
        }
        // „uskladi sa drugim zvučnikom": cilj je odziv drugog sistema
        val other = DoubleArray(31) { 3.0 * sin(it / 3.0) }
        val r = Correction.compute(sys, CorrectionSettings(maxBoostDb = 6.0), referenceCurve = other)
        val m = other.average()
        for (i in other.indices) assertEquals(other[i] - m, r.target[i], 1e-12)
    }

    private fun theory(bands: DoubleArray, fs: Int, a: Double = 0.7): DoubleArray {
        val db = DoubleArray(bands.size) {
            val w = 2 * PI * bands[it] / fs
            val re = 1 - a * cos(w)
            val im = a * sin(w)
            -10 * log10(re * re + im * im)
        }
        val m = db.average()
        return DoubleArray(db.size) { db[it] - m }
    }

    @Test
    fun loudnessOffsetOfFlatAndCutCorrections() {
        val bands = IsoBands.forCount(31)
        assertEquals(-3.0, Correction.loudnessOffset(bands, DoubleArray(31), -3.0), 1e-9)
        // −6 dB svuda u opsegu = −6 dB glasnoće
        assertEquals(-6.0, Correction.loudnessOffset(bands, DoubleArray(31) { -6.0 }, 0.0), 1e-9)
        // jedan uzan rez malo menja ukupnu glasnoću
        val notch = DoubleArray(31).also { it[17] = -12.0 }
        val off = Correction.loudnessOffset(bands, notch, 0.0)
        assertTrue(off < 0 && off > -0.5)
    }

    /**
     * Iterativna dorada: ekvilajzer koji ostvari samo 60 % zadatog (i dodaje sopstvenu grešku)
     * — svaki krug provere + dorade mora da smanji odstupanje od cilja.
     */
    @Test
    fun refinementConvergesWhenEqUndershoots() {
        val bands = IsoBands.forCount(31)
        val rnd = Random(7)
        val system = DoubleArray(bands.size) { 6 * sin(it * 0.9) + rnd.nextGaussian() * 1.5 }.zeroMean()
        val eqError = DoubleArray(bands.size) { 1.2 * cos(it * 0.5) }
        val settings = CorrectionSettings(target = TargetKind.ROOM, maxBoostDb = 6.0)
        val base = Correction.compute(system, settings)
        fun measure(corr: DoubleArray) = DoubleArray(bands.size) { system[it] + 0.6 * corr[it] + eqError[it] }.zeroMean()
        fun dev(x: DoubleArray) = Correction.deviation(bands, x, base.target, settings.lowHz, settings.highHz)

        var refinement: DoubleArray? = null
        var current = base
        var last = dev(measure(current.correction))
        val history = mutableListOf(base.deviationBefore, last)
        repeat(4) {
            refinement = Correction.refine(bands, base.correction, refinement, measure(current.correction), base.target, settings)
            current = Correction.withRefinement(base, refinement!!, settings)
            val now = dev(measure(current.correction))
            assertTrue("krug $it: $now nije manje od $last", now < last)
            assertTrue(current.correction.all { it in -12.0..6.0 })
            last = now
            history += now
        }
        println("Dorada (EQ ostvari 60 %): " + history.joinToString(" → ") { "%.2f".format(it) } + " dB")
        // ostatak je fina struktura greške koju izglađivanje namerno ne juri
        assertTrue(last < history[1] * 0.8)
    }
}
