package rs.skrivan.autoeq.eq

import android.media.audiofx.DynamicsProcessing
import rs.skrivan.autoeq.data.ActiveEq
import rs.skrivan.autoeq.dsp.Export
import rs.skrivan.autoeq.dsp.IsoBands
import rs.skrivan.autoeq.dsp.Interp
import kotlin.math.sqrt

/**
 * Sistemski ekvilajzer preko Android `DynamicsProcessing` efekta na izlaznom miksu (sesija 0) —
 * isti mehanizam koji koristi Wavelet. Korekcija se interpolira na istih 127 tačaka kao GraphicEQ
 * izvoz, pa telefon primenjuje tačno ono što bi primenio i Wavelet; Preamp ide kao ulazno pojačanje.
 */
/**
 * [session] 0 = globalni izlazni miks (zastarelo; ne radi na svim izlazima, npr. Android Auto),
 * > 0 = audio sesija jedne aplikacije — efekat ide uz zvuk te aplikacije, na bilo koji izlaz (kao Wavelet).
 */
class DynamicsEq(val session: Int = 0) {

    enum class Reason { UNSUPPORTED, NO_CONTROL, ERROR }

    sealed interface Outcome {
        data object Ok : Outcome
        data class Failed(val reason: Reason, val detail: String) : Outcome
    }

    private var dp: DynamicsProcessing? = null
    private var bandCount = 0
    var bypassed = false
        private set

    fun apply(eq: ActiveEq): Outcome {
        return try {
            val (cutoffs, gains) = bandsFor(eq.bands, eq.gains, fine = true)
            val right = eq.gainsRight?.let { bandsFor(eq.bands, it, fine = true).second }
            applyBands(cutoffs, gains, right, eq.preampDb.toFloat(), (eq.preampRightDb ?: eq.preampDb).toFloat())
        } catch (first: RuntimeException) {
            // neki uređaji ne prihvataju 127 opsega — pokušaj sa 31 ISO opsegom
            release()
            try {
                val (cutoffs, gains) = bandsFor(eq.bands, eq.gains, fine = false)
                val right = eq.gainsRight?.let { bandsFor(eq.bands, it, fine = false).second }
                applyBands(cutoffs, gains, right, eq.preampDb.toFloat(), (eq.preampRightDb ?: eq.preampDb).toFloat())
            } catch (e: UnsupportedOperationException) {
                release(); Outcome.Failed(Reason.UNSUPPORTED, e.message ?: "")
            } catch (e: RuntimeException) {
                release(); Outcome.Failed(Reason.UNSUPPORTED, e.message ?: first.message ?: "")
            }
        }
    }

    /** [gainsRight] = null → isti EQ na oba kanala; inače levi = [gains], desni = [gainsRight]. */
    private fun applyBands(cutoffs: FloatArray, gains: FloatArray, gainsRight: FloatArray?, preamp: Float, preampRight: Float): Outcome {
        val n = cutoffs.size
        fun eqOf(g: FloatArray) = DynamicsProcessing.Eq(true, true, n).also { q ->
            for (i in 0 until n) q.setBand(i, DynamicsProcessing.EqBand(true, cutoffs[i], g[i]))
        }
        val eqCfg = eqOf(gains)
        val eqRight = gainsRight?.let { eqOf(it) } ?: eqCfg
        var d = dp
        if (d == null || bandCount != n) {
            release()
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CHANNELS,
                true, n, false, 0, false, 0, false,
            )
                .setPreferredFrameDuration(FRAME_MS)
                .setPreEqAllChannelsTo(eqCfg)
                .setInputGainAllChannelsTo(preamp)
                .setPreEqByChannelIndex(1, eqRight)
                .setInputGainByChannelIndex(1, preampRight)
                .build()
            d = DynamicsProcessing(PRIORITY, session, cfg)
            dp = d
            bandCount = n
        } else {
            d.setPreEqByChannelIndex(0, eqCfg)
            d.setPreEqByChannelIndex(1, eqRight)
            d.setInputGainbyChannel(0, preamp)
            d.setInputGainbyChannel(1, preampRight)
        }
        d.enabled = !bypassed
        return if (!d.hasControl()) Outcome.Failed(Reason.NO_CONTROL, "") else Outcome.Ok
    }

    fun setBypassed(b: Boolean) {
        val d = dp
        if (d != null && b == bypassed && d.enabled == !b) return
        bypassed = b
        runCatching { d?.enabled = !b }
    }

    fun release() {
        runCatching { dp?.release() }
        dp = null
        bandCount = 0
    }

    companion object {
        private const val CHANNELS = 2
        private const val PRIORITY = Int.MAX_VALUE
        /** Duži okvir = finija rezolucija na niskim frekvencijama (bas), uz nešto veće kašnjenje. */
        private const val FRAME_MS = 20f

        /** Granice opsega su geometrijske sredine susednih tačaka; poslednji opseg ide do kraja spektra. */
        fun bandsFor(bandList: List<Double>, gainList: List<Double>, fine: Boolean): Pair<FloatArray, FloatArray> {
            val bands = bandList.toDoubleArray()
            val gains = gainList.toDoubleArray()
            val centers: DoubleArray
            val values: DoubleArray
            if (fine) {
                val (f, g) = Export.graphicEqGains(bands, gains, shiftPeakToZero = false)
                centers = DoubleArray(f.size) { f[it].toDouble() }
                values = g
            } else {
                centers = IsoBands.BANDS_31
                values = Interp.logFrequency(bands, gains, centers)
            }
            val n = centers.size
            val cut = FloatArray(n) { i -> if (i < n - 1) sqrt(centers[i] * centers[i + 1]).toFloat() else 24000f }
            return cut to FloatArray(n) { values[it].toFloat() }
        }
    }
}
