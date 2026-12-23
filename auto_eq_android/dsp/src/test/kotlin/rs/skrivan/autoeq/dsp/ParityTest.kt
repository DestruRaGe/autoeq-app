package rs.skrivan.autoeq.dsp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Poređenje sa desktop (Python) verzijom: isti ulazi → isti izlazi.
 * Referentni rezultati: tools/make_fixtures.py → src/test/resources/fixtures.json.
 */
class ParityTest {

    companion object {
        val fx: JsonObject by lazy {
            val text = ParityTest::class.java.getResource("/fixtures.json")!!.readText()
            Json.parseToJsonElement(text).jsonObject
        }

        /** Isti LCG kao u make_fixtures.py → uniformni šum u [-1, 1). */
        fun lcgNoise(n: Int, seed: Long): DoubleArray {
            var x = seed and 0xFFFFFFFFL
            return DoubleArray(n) {
                x = (1664525L * x + 1013904223L) and 0xFFFFFFFFL
                2.0 * (x / 4294967296.0) - 1.0
            }
        }

        /** y(n) = x(n) + a·y(n−1). */
        fun iir(x: DoubleArray, a: Double = 0.7): DoubleArray {
            var prev = 0.0
            return DoubleArray(x.size) { prev = x[it] + a * prev; prev }
        }

        fun JsonObject.arr(key: String): DoubleArray = this[key]!!.jsonArray.map { it.jsonPrimitive.double }.toDoubleArray()
        fun JsonObject.ints(key: String): IntArray = this[key]!!.jsonArray.map { it.jsonPrimitive.int }.toIntArray()
        fun JsonObject.num(key: String): Double = this[key]!!.jsonPrimitive.double
        fun JsonObject.str(key: String): String = this[key]!!.jsonPrimitive.content

        fun assertClose(msg: String, expected: DoubleArray, actual: DoubleArray, tol: Double) {
            assertEquals("$msg: dužina", expected.size, actual.size)
            var worst = 0.0
            var at = -1
            for (i in expected.indices) {
                val d = abs(expected[i] - actual[i])
                if (d > worst) { worst = d; at = i }
            }
            assertTrue("$msg: najveća razlika $worst na indeksu $at (dozvoljeno $tol)", worst <= tol)
        }
    }

    private val sweepFx get() = fx["sweep"]!!.jsonObject
    private val noiseFx get() = fx["noise"]!!.jsonObject

    private fun sweepRecording(): Pair<DoubleArray, DoubleArray> {
        val s = sweepFx
        val sr = s.num("sr").toInt()
        val sweep = Signals.sweep(s.num("duration"), sr)
        val delay = s.num("delay").toInt()
        val tail = s.num("tail").toInt()
        val padded = DoubleArray(delay + sweep.size + tail)
        System.arraycopy(sweep, 0, padded, delay, sweep.size)
        return sweep to iir(padded)
    }

    @Test
    fun sweepSignalMatchesPython() {
        val s = sweepFx
        val sr = s.num("sr").toInt()
        val sweep = Signals.sweep(s.num("duration"), sr)
        val inv = Signals.sweepInverse(sweep, sr)
        assertEquals(s.num("length").toInt(), sweep.size)
        val idx = s.ints("idx")
        // sin(ugla od ~5·10⁴ rad) prenosi razliku od 1 ulp u fazi kao ~10⁻¹¹ u vrednosti
        assertClose("svip", s.arr("sweep"), DoubleArray(idx.size) { sweep[idx[it]] }, 1e-10)
        assertClose("inverzni filtar", s.arr("inverse"), DoubleArray(idx.size) { inv[idx[it]] }, 1e-10)
    }

    @Test
    fun sweepResponseMatchesPython() {
        val s = sweepFx
        val sr = s.num("sr").toInt()
        val (sweep, rec) = sweepRecording()
        val ir = Response.deconvolve(rec, sweep, sr)
        for (nb in listOf(31, 10)) {
            val r = Response.fromImpulse(ir, sweep.size, sr, nb)
            assertClose("odziv svipom ($nb opsega)", s.arr("system$nb"), r.response, 1e-6)
            assertEquals("kašnjenje", s.num("delay").toInt(), r.latencySamples)
        }
    }

    /** Isti test kao u radu (pogl. 4.1): sistem sa poznatim odzivom, srednja greška ≈ 0,21 dB. */
    @Test
    fun verificationAgainstKnownSystem() {
        val s = sweepFx
        val sr = s.num("sr").toInt()
        val (sweep, rec) = sweepRecording()
        val r = Response.fromSweep(rec, sweep, sr, 31)
        val theory = s.arr("theory31")
        val err = r.response.indices.map { abs(r.response[it] - theory[it]) }.average()
        println("Verifikacija (31 opseg): srednja greška = ${"%.3f".format(err)} dB (Python: ${"%.3f".format(s.num("mean_abs_err31"))} dB)")
        assertEquals(s.num("mean_abs_err31"), err, 1e-6)
        assertTrue("greška mora biti ispod praga čujnosti", err < 0.3)
    }

    @Test
    fun welchPsdMatchesScipy() {
        val n = noiseFx
        val sr = n.num("sr").toInt()
        val stim = lcgNoise(n.num("n").toInt(), n.num("seed_stim").toLong()).map { 0.5 * it }.toDoubleArray()
        val (f, db) = Response.psdDb(stim, sr)
        assertEquals(n.num("psd_len").toInt(), db.size)
        val idx = n.ints("psd_idx")
        assertClose("PSD frekvencije", n.arr("psd_freqs"), DoubleArray(idx.size) { f[idx[it]] }, 1e-9)
        assertClose("PSD dB", n.arr("psd_db"), DoubleArray(idx.size) { db[idx[it]] }, 1e-9)

        // kratak signal: segment = dužina signala (FFT dužine koja nije stepen dvojke)
        val short = lcgNoise(n.num("short_n").toInt(), n.num("short_seed").toLong()).map { 0.5 * it }.toDoubleArray()
        val (_, sdb) = Response.psdDb(short, sr)
        assertEquals(n.num("short_len").toInt(), sdb.size)
        val sidx = n.ints("short_idx")
        assertClose("PSD kratkog signala", n.arr("short_db"), DoubleArray(sidx.size) { sdb[sidx[it]] }, 1e-9)
    }

    @Test
    fun noiseResponseMatchesPython() {
        val n = noiseFx
        val sr = n.num("sr").toInt()
        val len = n.num("n").toInt()
        val stim = lcgNoise(len, n.num("seed_stim").toLong()).map { 0.5 * it }.toDoubleArray()
        val extra = lcgNoise(len, n.num("seed_noise").toLong())
        val filtered = iir(stim)
        val rec = DoubleArray(len) { 0.3 * filtered[it] + 0.001 * extra[it] }
        for (nb in listOf(31, 10)) {
            assertClose("odziv šumom ($nb)", n.arr("system$nb"), Response.fromNoise(rec, stim, sr, nb), 1e-6)
        }
    }

    @Test
    fun targetSmoothAverageMatchPython() {
        val t = fx["target"]!!.jsonObject
        assertClose("room 31", t.arr("room31"), Correction.targetCurve(IsoBands.BANDS_31, TargetKind.ROOM), 1e-12)
        assertClose("flat 31", t.arr("flat31"), Correction.targetCurve(IsoBands.BANDS_31, TargetKind.FLAT), 1e-12)
        assertClose("room 10", t.arr("room10"), Correction.targetCurve(IsoBands.BANDS_10, TargetKind.ROOM), 1e-12)

        val s = fx["smooth"]!!.jsonObject
        assertClose("Gaus 31", s.arr("out31"), Smooth.gaussian(s.arr("in31"), 0.8), 1e-12)
        assertClose("Gaus 10", s.arr("out10"), Smooth.gaussian(s.arr("in10"), 0.8), 1e-12)
        assertClose("Gaus σ=2", s.arr("out31_s2"), Smooth.gaussian(s.arr("in31"), 2.0), 1e-12)

        val a = fx["average"]!!.jsonObject
        val ins = a["in"]!!.jsonArray.map { row -> (row as JsonArray).map { it.jsonPrimitive.double }.toDoubleArray() }
        assertClose("prosek", a.arr("out"), Response.average(ins), 1e-12)
    }

    @Test
    fun correctionMatchesPythonForAllOptionCombinations() {
        val cases = fx["correction"]!!.jsonArray
        for (c in cases) {
            val o = c.jsonObject
            val nb = o.num("bands").toInt()
            val bands = IsoBands.forCount(nb)
            val system = sweepFx.arr("system$nb")
            val kind = if (o.str("kind") == "room") TargetKind.ROOM else TargetKind.FLAT
            val target = Correction.targetCurve(bands, kind)
            var corr = Correction.toTarget(system, target, o.num("boost"), 12.0)
            corr = Correction.speakerLimits(bands, corr, o.num("low"), o.num("high"))
            assertClose("korekcija $nb/${o.str("kind")}/+${o.num("boost")}/${o.num("low")}", o.arr("correction"), corr, 1e-9)
        }
        val r = fx["reference"]!!.jsonObject
        assertClose("referentni režim", r.arr("out"), Correction.reference(r.arr("ref"), r.arr("sys"), 3.0, 12.0), 1e-12)
    }

    @Test
    fun exportTextIsIdenticalToDesktop() {
        assertArrayEquals(fx.ints("graphic_freqs"), Export.graphicEqFrequencies())
        for (e in fx["exports"]!!.jsonArray) {
            val o = e.jsonObject
            val bands = IsoBands.forCount(o.num("bands").toInt())
            val corr = fx["correction"]!!.jsonArray.map { it.jsonObject }.first {
                it.num("bands") == o.num("bands") && it.str("kind") == o.str("kind") &&
                    it.num("boost") == o.num("boost") && it.num("low") == o.num("low")
            }.arr("correction")
            assertEquals("Peace", o.str("peace"), Export.peace(bands, corr))
            assertEquals("GraphicEQ", o.str("graphic"), Export.graphicEq(bands, corr))
            assertEquals("eqMac", o.str("eqmac"), Export.eqMac(bands, corr))
            assertEquals("Preamp", o.num("preamp"), Correction.preamp(corr.filter { abs(it) >= 0.1 }.toDoubleArray()), 1e-12)
        }
    }
}
