package rs.skrivan.autoeq.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.sqrt

/** Visoka rezolucija (1/12 oktave): odziv, korekcija sobnih modova i parametarski filtri. */
class FineTest {
    private val bands = Fine.BANDS

    /** Gausovo „brdo" širine [octaves] (σ) na [f0] — model sobnog moda ili rupe. */
    private fun bump(f0: Double, db: Double, octaves: Double) =
        DoubleArray(bands.size) { val x = log2(bands[it] / f0) / octaves; db * exp(-0.5 * x * x) }

    @Test
    fun gridIsTwelfthOctaveFrom20Hz() {
        assertEquals(120, bands.size)
        assertEquals(20.0, bands[0], 1e-9)
        assertEquals(40.0, bands[12], 1e-9)
        assertTrue(bands.last() in 19000.0..20000.0)
    }

    @Test
    fun impulseGivesFlatFineResponse() {
        val ir = DoubleArray(48000).also { it[1000] = 1.0 }
        val r = Fine.fromImpulse(ir, 48000)
        assertTrue(r.all { abs(it) < 0.05 })
    }

    @Test
    fun narrowRoomModeIsCutButNarrowDipIsNotFilled() {
        // mod +10 dB na 50 Hz (σ 1/12 okt.) i rupa −10 dB na 120 Hz iste širine
        val sys = DoubleArray(bands.size).also { s ->
            val m = bump(50.0, 10.0, 1.0 / 12); val d = bump(120.0, -10.0, 1.0 / 12)
            for (i in s.indices) s[i] = m[i] + d[i]
        }.zeroMean()
        val settings = CorrectionSettings(target = TargetKind.FLAT, maxBoostDb = 6.0, bandCount = Fine.COUNT)
        val r = Correction.compute(sys, settings)
        val i50 = bands.indices.minBy { abs(bands[it] - 50.0) }
        val i120 = bands.indices.minBy { abs(bands[it] - 120.0) }
        println("Fino: rez na 50 Hz = %.1f dB, na 120 Hz = %.1f dB".format(r.correction[i50], r.correction[i120]))
        assertTrue("mod se seče skoro ceo", r.correction[i50] < -6.5)
        assertTrue("uska rupa se ne puni", r.correction[i120] < 3.0)

        // isto merenje po tercama: mod se razmaže i seče mnogo slabije
        val sys31 = Interp.logFrequency(bands, sys, IsoBands.BANDS_31)
        val r31 = Correction.compute(sys31, settings.copy(bandCount = 31))
        val atMode31 = Interp.logFrequency(IsoBands.BANDS_31, r31.correction, doubleArrayOf(50.0))[0]
        println("Po tercama: rez na 50 Hz = %.1f dB".format(atMode31))
        assertTrue(r.correction[i50] < atMode31 - 1.5)
    }

    @Test
    fun peqFitReproducesCurve() {
        val truth = listOf(Fine.Peq(45.0, -8.0, 6.0), Fine.Peq(2500.0, 3.0, 1.2))
        val curve = DoubleArray(bands.size) { i -> truth.sumOf { Fine.peqDb(it, bands[i]) } }
        val fit = Fine.fitPeq(bands, curve)
        val err = DoubleArray(bands.size) { i -> curve[i] - fit.sumOf { Fine.peqDb(it, bands[i]) } }
        val rms = sqrt(err.sumOf { it * it } / err.size)
        println("PEQ: ${fit.size} filtara, RMS greška %.2f dB".format(rms))
        assertTrue(rms < 0.5)
        assertTrue(fit.size <= 20)
        assertTrue(fit.all { it.gainDb in curve.min() - 1e-9..curve.max() + 1e-9 })
    }

    @Test
    fun peaceStereoHasChannelsBalanceAndDelay() {
        val b = IsoBands.BANDS_31
        val l = DoubleArray(31).also { it[10] = -3.0 }
        val r = DoubleArray(31).also { it[20] = 2.0 }
        val txt = Export.peaceStereo(b, l, r, -2.5, leftGainDb = -1.2, rightGainDb = 0.0, leftDelayMs = 0.0, rightDelayMs = 0.83)
        val expected = """
            Preamp: -2.5 dB
            Channel: L
            Preamp: -1.2 dB
            Filter 1: ON PK Fc 200 Hz Gain -3.0 dB Q 4.32
            Channel: R
            Delay: 0.83 ms
            Filter 2: ON PK Fc 2000 Hz Gain 2.0 dB Q 4.32
            Channel: all
        """.trimIndent() + "\n"
        assertEquals(expected, txt)
    }

    @Test
    fun peaceExportForFineUsesFittedFilters() {
        val g = bump(60.0, -9.0, 1.0 / 10)
        val txt = Export.peace(bands, g)
        val lines = txt.trim().lines()
        assertTrue(lines[0].startsWith("Preamp: "))
        assertTrue(lines.size in 2..21)
        assertTrue(lines.drop(1).all { it.matches(Regex("""Filter \d+: ON PK Fc \d+ Hz Gain -?\d+\.\d dB Q \d+\.\d\d""")) })
    }

    @Test
    fun roomModesFindsPeakAndDipButIgnoresTreble() {
        val sys = DoubleArray(bands.size).also { s ->
            val a = bump(48.0, 9.0, 1.0 / 12); val b = bump(140.0, -12.0, 1.0 / 14); val c = bump(3000.0, 10.0, 1.0 / 12)
            for (i in s.indices) s[i] = a[i] + b[i] + c[i]
        }
        val modes = RoomModes.find(bands, sys, DoubleArray(bands.size))
        val peak = modes.first { it.isPeak }
        val dip = modes.first { !it.isPeak }
        assertEquals(48.0, peak.freq, 3.0)
        assertTrue(peak.prominenceDb > 6)
        assertEquals(140.0, dip.freq, 8.0)
        assertTrue(modes.none { it.freq > 300 })
        // ravna kriva — nema modova
        assertTrue(RoomModes.find(bands, DoubleArray(bands.size), DoubleArray(bands.size)).isEmpty())
    }

    @Test
    fun speakerWithoutBassIsAlignedInUsableRange() {
        // zvučnik bez basa: −40 dB ispod 300 Hz, iznad ravan sa jednim vrhom +8 dB na 3 kHz
        val sys = DoubleArray(bands.size) { i -> if (bands[i] < 300) -40.0 else 0.0 }
            .also { s -> val b = bump(3000.0, 8.0, 1.0 / 3); for (i in s.indices) s[i] += b[i] }.zeroMean()
        val cs = CorrectionSettings(target = TargetKind.FLAT, speaker = SpeakerType.TINY, maxBoostDb = 0.0, bandCount = Fine.COUNT)
        val t = Correction.targetFor(bands, cs, null)
        val r = Correction.compute(Correction.alignToTarget(bands, sys, t, cs.lowHz, cs.highHz), cs)
        val i1k = bands.indices.minBy { abs(bands[it] - 1000.0) }
        val i3k = bands.indices.minBy { abs(bands[it] - 3000.0) }
        println("Bez basa: korekcija na 1 kHz = %.1f dB, na 3 kHz = %.1f dB".format(r.correction[i1k], r.correction[i3k]))
        assertTrue("ravan deo se ne seče", r.correction[i1k] > -2.0)
        assertTrue("vrh se seče", r.correction[i3k] < -5.0)
    }
}
