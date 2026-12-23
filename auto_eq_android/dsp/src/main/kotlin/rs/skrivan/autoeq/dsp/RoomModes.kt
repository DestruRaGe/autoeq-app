package rs.skrivan.autoeq.dsp

import kotlin.math.abs
import kotlin.math.log2

/**
 * Sobni modovi u basu: istaknuti vrhovi (rezonance — EQ ih seče, a pomeranje zvučnika ih smanjuje) i
 * duboke rupe (poništavanja — EQ ne pomaže, pomaže drugo mesto slušanja/zvučnika).
 * Istaknutost se meri u odnosu na lokalni prosek (≈1 oktava), ne u odnosu na 0 dB.
 */
object RoomModes {

    class Mode(val freq: Double, val prominenceDb: Double) {
        val isPeak: Boolean get() = prominenceDb > 0
    }

    fun find(
        bands: DoubleArray, system: DoubleArray, target: DoubleArray,
        maxHz: Double = 300.0, minPeakDb: Double = 4.0, minDipDb: Double = 6.0,
        maxPeaks: Int = 3, maxDips: Int = 2,
    ): List<Mode> {
        if (bands.size < 5) return emptyList()
        val d = DoubleArray(bands.size) { system[it] - target[it] }.finiteOrZero()
        // tačaka po oktavi: 12 na finoj mreži, 3 po tercama
        val perOct = (bands.size - 1) / log2(bands.last() / bands.first())
        val base = Smooth.gaussian(d, perOct / 2)
        val p = DoubleArray(d.size) { d[it] - base[it] }
        val candidates = (1 until p.size - 1).filter { i ->
            bands[i] <= maxHz && (
                (p[i] >= minPeakDb && p[i] >= p[i - 1] && p[i] >= p[i + 1]) ||
                    (p[i] <= -minDipDb && p[i] <= p[i - 1] && p[i] <= p[i + 1]))
        }.map { Mode(bands[it], p[it]) }
        // susedni kandidati bliži od 1/6 oktave su isti mod — ostaje izraženiji
        val merged = ArrayList<Mode>()
        for (m in candidates.sortedByDescending { abs(it.prominenceDb) }) {
            if (merged.none { it.isPeak == m.isPeak && abs(log2(it.freq / m.freq)) < 1.0 / 6 }) merged += m
        }
        return merged.filter { it.isPeak }.take(maxPeaks) + merged.filter { !it.isPeak }.take(maxDips)
    }
}
