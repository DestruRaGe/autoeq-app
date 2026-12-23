package rs.skrivan.autoeq.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Uvoz gotovih ekvilajzera (npr. AutoEq baza za slušalice): GraphicEQ (Wavelet) ili Equalizer APO /
 * Peace parametarski (PK, LSC/HSC, LS/HS). Rezultat je kriva na finoj mreži + Preamp.
 */
object Import {

    enum class Kind { GRAPHIC_EQ, PARAMETRIC }

    class Result(val kind: Kind, val bands: DoubleArray, val gains: DoubleArray, val preampDb: Double, val filterCount: Int)

    class ImportException(message: String) : Exception(message)

    /** Biquad filtar u APO smislu. */
    enum class Type { PEAK, LOW_SHELF, HIGH_SHELF }
    class Filter(val type: Type, val freq: Double, val gainDb: Double, val q: Double)

    fun parse(text: String): Result {
        val t = text.replace('−', '-') // pravi minus iz kopiranog teksta
        val graphic = Regex("""GraphicEQ:\s*(.+)""", RegexOption.IGNORE_CASE).find(t)
        if (graphic != null) return parseGraphic(graphic.groupValues[1])
        val filters = parseFilters(t)
        if (filters.isEmpty()) throw ImportException("no GraphicEQ line or filters found")
        val pre = Regex("""Preamp:\s*(-?\d+(?:[.,]\d+)?)\s*dB""", RegexOption.IGNORE_CASE).find(t)
            ?.groupValues?.get(1)?.replace(',', '.')?.toDouble()
        val bands = Fine.BANDS
        val gains = DoubleArray(bands.size) { i -> filters.sumOf { response(it, bands[i]) } }
        return Result(Kind.PARAMETRIC, bands, gains, pre ?: autoPreamp(gains), filters.size)
    }

    private fun parseGraphic(body: String): Result {
        val pts = body.split(';').mapNotNull { p ->
            val parts = p.trim().split(Regex("""\s+"""))
            if (parts.size < 2) return@mapNotNull null
            val f = parts[0].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            val g = parts[1].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            if (f > 0) f to g else null
        }.sortedBy { it.first }.distinctBy { it.first }
        if (pts.size < 2) throw ImportException("GraphicEQ has fewer than 2 points")
        val f = DoubleArray(pts.size) { pts[it].first }
        val g = DoubleArray(pts.size) { pts[it].second }
        val bands = Fine.BANDS
        val gains = Interp.logFrequency(f, g, bands)
        return Result(Kind.GRAPHIC_EQ, bands, gains, autoPreamp(gains), pts.size)
    }

    /** „Filter 3: ON PK Fc 105 Hz Gain -3.4 dB Q 0.70" (broj filtra nije obavezan; OFF se preskače). */
    fun parseFilters(text: String): List<Filter> {
        val re = Regex(
            """Filter(?:\s*\d+)?\s*:\s*(ON|OFF)\s+(PK|PEQ|LSC|HSC|LS|HS|LSQ|HSQ)\s+Fc\s+(\d+(?:[.,]\d+)?)\s*Hz\s+Gain\s+(-?\d+(?:[.,]\d+)?)\s*dB(?:\s+Q\s+(\d+(?:[.,]\d+)?))?""",
            RegexOption.IGNORE_CASE,
        )
        return re.findAll(text).mapNotNull { m ->
            if (m.groupValues[1].equals("OFF", true)) return@mapNotNull null
            val type = when (m.groupValues[2].uppercase()) {
                "LSC", "LS", "LSQ" -> Type.LOW_SHELF
                "HSC", "HS", "HSQ" -> Type.HIGH_SHELF
                else -> Type.PEAK
            }
            val q = m.groupValues[5].takeIf { it.isNotEmpty() }?.replace(',', '.')?.toDouble() ?: if (type == Type.PEAK) 1.41 else 0.707
            Filter(type, m.groupValues[3].replace(',', '.').toDouble(), m.groupValues[4].replace(',', '.').toDouble(), q)
        }.toList()
    }

    /** Odziv (dB) RBJ bikvadratnog filtra (peaking / low shelf / high shelf) na [f]. */
    fun response(p: Filter, f: Double, fs: Double = 48000.0): Double {
        val a = 10.0.pow(p.gainDb / 40)
        val w0 = 2 * PI * p.freq / fs
        val cw = cos(w0)
        val alpha = sin(w0) / (2 * p.q)
        val sa = 2 * sqrt(a) * alpha
        val (b, d) = when (p.type) {
            Type.PEAK -> doubleArrayOf(1 + alpha * a, -2 * cw, 1 - alpha * a) to doubleArrayOf(1 + alpha / a, -2 * cw, 1 - alpha / a)
            Type.LOW_SHELF -> doubleArrayOf(
                a * ((a + 1) - (a - 1) * cw + sa), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - sa),
            ) to doubleArrayOf((a + 1) + (a - 1) * cw + sa, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - sa)
            Type.HIGH_SHELF -> doubleArrayOf(
                a * ((a + 1) + (a - 1) * cw + sa), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - sa),
            ) to doubleArrayOf((a + 1) - (a - 1) * cw + sa, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - sa)
        }
        val w = 2 * PI * f / fs
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b[0] + b[1] * c1 + b[2] * c2; val ni = -(b[1] * s1 + b[2] * s2)
        val dr = d[0] + d[1] * c1 + d[2] * c2; val di = -(d[1] * s1 + d[2] * s2)
        return 20 * log10(hypot(nr, ni) / hypot(dr, di))
    }

    /** Bez Preamp-a u fajlu: najveće pojačanje + 0,5 dB rezerve (kao naša korekcija). */
    private fun autoPreamp(gains: DoubleArray): Double {
        val mx = gains.max()
        return if (mx <= 0) 0.0 else -(mx + Export.HEADROOM_DB)
    }

    @Suppress("unused")
    private fun near(a: Double, b: Double) = abs(a - b) < 1e-9
}
