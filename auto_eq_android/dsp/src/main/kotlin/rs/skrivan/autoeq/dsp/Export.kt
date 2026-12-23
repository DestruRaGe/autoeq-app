package rs.skrivan.autoeq.dsp

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

/**
 * Izvozni formati korekcije (port `eq_export.py`), tekst identičan desktop aplikaciji:
 *  - parametarski — Equalizer APO / Peace (Windows);
 *  - GraphicEQ — Wavelet (Android), 127 tačaka na fiksnoj AutoEq mreži;
 *  - eqMac — čitljiva lista 10 vrednosti za ručni unos (macOS).
 */
object Export {
    const val Q_31_BAND = 4.32
    const val Q_10_BAND = 1.41
    const val HEADROOM_DB = 0.5
    const val GRAPHIC_EQ_STEP = 1.0563
    val EQMAC_BANDS_HZ = doubleArrayOf(32.0, 64.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)

    /** AutoEq / Wavelet mreža: int(20·1,0563^i), bez duplikata, sortirano — 127 tačaka, 20 – 19 871 Hz. */
    fun graphicEqFrequencies(step: Double = GRAPHIC_EQ_STEP): IntArray {
        val n = ceil(ln(20000.0 / 20.0) / ln(step)).toInt()
        return (0 until n).map { (20.0 * step.pow(it)).toInt() }.distinct().sorted().toIntArray()
    }

    /** `format_peace_eq`: „Preamp: X dB" + „Filter N: ON PK Fc f Hz Gain g dB Q q" (|g| < 0,1 dB se izostavlja). */
    fun peace(bands: DoubleArray, gains: DoubleArray, minGainDb: Double = 0.1): String {
        if (Fine.isFine(bands)) return peaceFitted(bands, gains)
        val q = if (bands.size == 31) Q_31_BAND else Q_10_BAND
        val active = gains.filter { abs(it) >= minGainDb }.toDoubleArray()
        val preamp = if (active.isNotEmpty()) Correction.preamp(active) else 0.0
        val sb = StringBuilder("Preamp: ${py(preamp, 1)} dB\n")
        var idx = 1
        for (i in bands.indices) {
            if (abs(gains[i]) < minGainDb) continue
            sb.append("Filter $idx: ON PK Fc ${Math.rint(bands[i]).toLong()} Hz Gain ${py(gains[i], 1)} dB Q ${py(q, 2)}\n")
            idx++
        }
        return sb.toString()
    }

    /** Filtri bez zaglavlja („ON PK Fc … Hz Gain … dB Q …") — po tercama/oktavama kao [peace], fino uklopljeni za 1/12. */
    fun peaceFilterSpecs(bands: DoubleArray, gains: DoubleArray, minGainDb: Double = 0.1): List<String> =
        if (Fine.isFine(bands)) {
            Fine.fitPeq(bands, gains).map { "ON PK Fc ${Math.rint(it.freq).toLong()} Hz Gain ${py(it.gainDb, 1)} dB Q ${py(it.q, 2)}" }
        } else {
            val q = if (bands.size == 31) Q_31_BAND else Q_10_BAND
            bands.indices.filter { abs(gains[it]) >= minGainDb }
                .map { "ON PK Fc ${Math.rint(bands[it]).toLong()} Hz Gain ${py(gains[it], 1)} dB Q ${py(q, 2)}" }
        }

    /**
     * Stereo za Equalizer APO / Peace: zajednički Preamp, pa po kanalu (L, R) balans, kašnjenje i filtri.
     * APO sabira više „Preamp" linija za izabrani kanal; „Delay" poravnava dolazak zvuka.
     */
    fun peaceStereo(
        bands: DoubleArray, left: DoubleArray, right: DoubleArray, preampDb: Double,
        leftGainDb: Double, rightGainDb: Double, leftDelayMs: Double, rightDelayMs: Double,
    ): String {
        val sb = StringBuilder("Preamp: ${py(preampDb, 1)} dB\n")
        var n = 1
        for ((ch, g, gain, delay) in listOf(
            Quad("L", left, leftGainDb, leftDelayMs), Quad("R", right, rightGainDb, rightDelayMs),
        )) {
            sb.append("Channel: $ch\n")
            if (abs(gain) >= 0.05) sb.append("Preamp: ${py(gain, 1)} dB\n")
            if (delay >= 0.01) sb.append("Delay: ${py(delay, 2)} ms\n")
            for (spec in peaceFilterSpecs(bands, g)) sb.append("Filter ${n++}: $spec\n")
        }
        sb.append("Channel: all\n")
        return sb.toString()
    }

    private data class Quad(val ch: String, val g: DoubleArray, val gain: Double, val delay: Double)

    /** Fina korekcija → do 20 pravih parametarskih filtara (frekvencija, pojačanje, Q). */
    fun peaceFitted(bands: DoubleArray, gains: DoubleArray, maxFilters: Int = 20): String {
        val filters = Fine.fitPeq(bands, gains, maxFilters)
        val pre = Correction.preamp(gains.filter { abs(it) >= 0.1 }.toDoubleArray())
        val sb = StringBuilder("Preamp: ${py(pre, 1)} dB\n")
        filters.forEachIndexed { i, f ->
            sb.append("Filter ${i + 1}: ON PK Fc ${Math.rint(f.freq).toLong()} Hz Gain ${py(f.gainDb, 1)} dB Q ${py(f.q, 2)}\n")
        }
        return sb.toString()
    }

    /** Korekcija interpolirana (log f) na GraphicEQ mrežu. [shiftPeakToZero] pomera vrh na 0 dB (format nema Preamp). */
    fun graphicEqGains(bands: DoubleArray, gains: DoubleArray, shiftPeakToZero: Boolean = true): Pair<IntArray, DoubleArray> {
        val freqs = graphicEqFrequencies()
        val lb = DoubleArray(bands.size) { log10(bands[it]) }
        val g = DoubleArray(freqs.size) { Interp.at(log10(freqs[it].toDouble()), lb, gains) }
        if (shiftPeakToZero) {
            val mx = g.max()
            for (i in g.indices) g[i] = g[i] - mx
        }
        return freqs to g
    }

    /** `format_graphic_eq`: jedna linija „GraphicEQ: 20 g; 21 g; …". */
    fun graphicEq(bands: DoubleArray, gains: DoubleArray): String {
        val (f, g) = graphicEqGains(bands, gains)
        return "GraphicEQ: " + f.indices.joinToString("; ") { "${f[it]} ${py(g[it], 1)}" } + "\n"
    }

    /** `format_eqmac_manual`: 10 vrednosti za klizače eqMac-ovog naprednog ekvilajzera. */
    fun eqMac(bands: DoubleArray, gains: DoubleArray, name: String = "AutoEQ Correction"): String {
        val lb = DoubleArray(bands.size) { log10(bands[it]) }
        val sb = StringBuilder()
        sb.append("# eqMac — Advanced Equalizer (10 bands)\n")
        sb.append("# $name — enter these gains on the sliders by hand:\n")
        for (f in EQMAC_BANDS_HZ) {
            val g = Interp.at(log10(f), lb, gains)
            sb.append(label(f).padStart(8)).append("   ").append(py(g, 1, plus = true).padStart(5)).append(" dB\n")
        }
        return sb.toString()
    }

    /** Vrednosti za eqMac klizače (za prikaz u aplikaciji). */
    fun eqMacGains(bands: DoubleArray, gains: DoubleArray): DoubleArray {
        val lb = DoubleArray(bands.size) { log10(bands[it]) }
        return DoubleArray(EQMAC_BANDS_HZ.size) { Interp.at(log10(EQMAC_BANDS_HZ[it]), lb, gains) }
    }

    fun label(freqHz: Double): String {
        if (freqHz >= 1000) {
            val khz = freqHz / 1000
            return if (khz == khz.toLong().toDouble()) "${py(khz, 0)} kHz" else "${py(khz, 1)} kHz"
        }
        return "${freqHz.toInt()} Hz"
    }

    /**
     * Formatiranje kao Python `f"{x:.Nf}"` (i `+` varijanta): zaokruživanje tačne binarne vrednosti
     * „half-even", uvek decimalna tačka, a negativne vrednosti koje se zaokruže na nulu zadržavaju znak („-0.0").
     */
    fun py(x: Double, decimals: Int, plus: Boolean = false): String {
        val s = BigDecimal(x).setScale(decimals, RoundingMode.HALF_EVEN).abs().toPlainString()
        val negative = x < 0.0 || (x == 0.0 && 1.0 / x < 0.0)
        return when {
            negative -> "-$s"
            plus -> "+$s"
            else -> s
        }
    }
}
