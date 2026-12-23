package rs.skrivan.autoeq.dsp

import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class TargetKind { FLAT, ROOM }

/** Upotrebljiv opseg po tipu zvučnika (`SPEAKER_PROFILES` iz desktop aplikacije). */
enum class SpeakerType(val lowHz: Double, val highHz: Double) {
    FULL(20.0, 20000.0),       // sa vuferom / punog opsega
    BOOKSHELF(60.0, 20000.0),  // mali vufer (polični / stoni)
    SMALL(200.0, 16000.0),     // bez vufera (monitor / laptop / telefon)
    TINY(300.0, 16000.0),      // vrlo mali — i dalje zuji
}

data class CorrectionSettings(
    val target: TargetKind = TargetKind.ROOM,
    val speaker: SpeakerType = SpeakerType.FULL,
    val lowHz: Double = speaker.lowHz,
    val highHz: Double = speaker.highHz,
    /** Najveće pojačanje: 0 (samo rezovi), 3 ili 6 dB. */
    val maxBoostDb: Double = 6.0,
    val maxCutDb: Double = 12.0,
    val bandCount: Int = 31,
    val smoothSigma: Double = 0.8,
    val tiltDbPerOctave: Double = 1.0,
)

/** Sve što prikaz i izvoz trebaju: krive po opsezima, Preamp i očekivani odziv posle korekcije. */
class CorrectionResult(
    val bands: DoubleArray,
    val system: DoubleArray,
    val target: DoubleArray,
    val correction: DoubleArray,
    val preampDb: Double,
    /** Očekivani odziv sa korekcijom (sistem + korekcija), sveden na nultu srednju vrednost. */
    val predicted: DoubleArray,
    /** Odstupanje oblika od cilja (RMS, dB) u upotrebljivom opsegu — pre i (očekivano) posle. */
    val deviationBefore: Double,
    val deviationPredicted: Double,
)

object Correction {

    /** `target_curve`: ravna (0 dB) ili „room" (−tilt dB po oktavi oko pivot), nulta srednja vrednost. */
    fun targetCurve(bands: DoubleArray, kind: TargetKind, tiltDbPerOctave: Double = 1.0, pivotHz: Double = 1000.0): DoubleArray {
        val t = when (kind) {
            TargetKind.ROOM -> DoubleArray(bands.size) { -tiltDbPerOctave * log2(bands[it] / pivotHz) }
            TargetKind.FLAT -> DoubleArray(bands.size)
        }
        return t.zeroMean()
    }

    /** `build_correction_to_target`: cilj − sistem, Gausovo izglađivanje, asimetrične granice. */
    fun toTarget(system: DoubleArray, target: DoubleArray, maxBoostDb: Double = 6.0, maxCutDb: Double = 12.0,
                 smoothSigma: Double = 0.8): DoubleArray {
        val c = DoubleArray(system.size) { target[it] - system[it] }.finiteOrZero()
        val s = Smooth.gaussian(c, smoothSigma)
        return DoubleArray(s.size) { s[it].coerceIn(-maxCutDb, maxBoostDb) }
    }

    /** `compute_correction` (referentni režim desktop aplikacije): ref − sis, granice. */
    fun reference(ref: DoubleArray, sys: DoubleArray, maxBoostDb: Double = 6.0, maxCutDb: Double = 12.0): DoubleArray {
        val c = DoubleArray(ref.size) { ref[it] - sys[it] }.finiteOrZero()
        return DoubleArray(c.size) { c[it].coerceIn(-maxCutDb, maxBoostDb) }
    }

    /**
     * `apply_speaker_limits`: ispod donje granice nema pojačanja i dodaje se rez od [rolloffDbPerOctave]
     * po oktavi naniže; iznad gornje granice nema pojačanja.
     */
    fun speakerLimits(bands: DoubleArray, correction: DoubleArray, lowHz: Double, highHz: Double,
                      rolloffDbPerOctave: Double = 6.0, maxCutDb: Double = 12.0): DoubleArray {
        val out = correction.copyOf()
        for (i in bands.indices) {
            if (bands[i] < lowHz) {
                val rolloff = -rolloffDbPerOctave * log2(lowHz / bands[i])
                out[i] = max(min(out[i], 0.0) + rolloff, -maxCutDb)
            }
            if (bands[i] > highHz) out[i] = min(out[i], 0.0)
        }
        return out
    }

    /** `compute_preamp`: −(najveće pojačanje) − 0,5 dB; 0 ako nema pojačanja. */
    fun preamp(gains: DoubleArray, headroomDb: Double = Export.HEADROOM_DB): Double {
        val maxPositive = if (gains.any { it > 0 }) gains.max() else 0.0
        return if (maxPositive <= 0.0) 0.0 else -(maxPositive + headroomDb)
    }

    /**
     * Ceo postupak iz aplikacije: cilj (ravna / room / odziv drugog zvučnika) − izmereni odziv,
     * izglađivanje, asimetrične granice, granice zvučnika, Preamp.
     */
    fun compute(system: DoubleArray, settings: CorrectionSettings, referenceCurve: DoubleArray? = null): CorrectionResult {
        val bands = IsoBands.forCount(settings.bandCount)
        require(system.size == bands.size) { "odziv ima ${system.size} tačaka, a opsega je ${bands.size}" }
        val target = referenceCurve?.also { require(it.size == bands.size) }?.zeroMean()
            ?: targetCurve(bands, settings.target, settings.tiltDbPerOctave)
        var corr = if (Fine.isFine(bands)) Fine.correction(system, target, bands, settings.maxBoostDb, settings.maxCutDb)
        else toTarget(system, target, settings.maxBoostDb, settings.maxCutDb, settings.smoothSigma)
        corr = speakerLimits(bands, corr, settings.lowHz, settings.highHz, maxCutDb = settings.maxCutDb)
        val active = corr.filter { kotlin.math.abs(it) >= 0.1 }.toDoubleArray()
        val pre = if (active.isNotEmpty()) preamp(active) else 0.0
        val predicted = DoubleArray(bands.size) { system[it] + corr[it] }.zeroMean()
        return CorrectionResult(
            bands = bands, system = system, target = target, correction = corr, preampDb = pre,
            predicted = predicted,
            deviationBefore = deviation(bands, system, target, settings.lowHz, settings.highHz),
            deviationPredicted = deviation(bands, predicted, target, settings.lowHz, settings.highHz),
        )
    }

    /**
     * Poravnanje nivoa merenja sa ciljem samo u upotrebljivom opsegu: odziv je sveden na nultu srednju
     * vrednost preko CELOG opsega, pa zvučniku bez basa (−40 dB ispod 300 Hz) sve iznad izgleda „preglasno"
     * i korekcija bi sve srezala do granice. Pomera ceo odziv tako da je u [lowHz]–[highHz] u proseku na cilju
     * (oblik se ne menja).
     */
    fun alignToTarget(bands: DoubleArray, system: DoubleArray, target: DoubleArray, lowHz: Double, highHz: Double): DoubleArray {
        val idx = bands.indices.filter { bands[it] >= lowHz && bands[it] <= highHz && system[it].isFinite() }
        if (idx.isEmpty()) return system
        val m = idx.sumOf { system[it] - target[it] } / idx.size
        return DoubleArray(system.size) { system[it] - m }
    }

    /** Ciljna kriva kao u [compute] (za poravnanje pre računanja). */
    fun targetFor(bands: DoubleArray, settings: CorrectionSettings, referenceCurve: DoubleArray?): DoubleArray =
        referenceCurve?.zeroMean() ?: targetCurve(bands, settings.target, settings.tiltDbPerOctave)

    /**
     * Dorada posle provere (iterativna korekcija): ono što je ostalo — cilj − odziv izmeren SA ukljucenim
     * ekvilajzerom — izgladi se i doda prethodnoj doradi, ublaženo faktorom [step] (0,7) da se ne „klacka"
     * od kruga do kruga. Samo u upotrebljivom opsegu; najviše ±[maxStepDb] po krugu. Vraća novu doradu
     * (razliku u odnosu na osnovnu korekciju [base]), tako da base + dorada ostane u granicama.
     */
    fun refine(
        bands: DoubleArray, base: DoubleArray, previous: DoubleArray?, measuredWithEq: DoubleArray, target: DoubleArray,
        settings: CorrectionSettings, step: Double = 0.7, maxStepDb: Double = 6.0,
    ): DoubleArray {
        val inRange = BooleanArray(bands.size) { bands[it] >= settings.lowHz && bands[it] <= settings.highHz }
        val d = DoubleArray(bands.size) { if (inRange[it]) target[it] - measuredWithEq[it] else 0.0 }.finiteOrZero()
        val n = inRange.count { it }
        if (n < 2) return previous?.copyOf() ?: DoubleArray(bands.size)
        // samo oblik: srednja vrednost u opsegu nije greška (nivo se ne koriguje)
        val mean = d.indices.filter { inRange[it] }.sumOf { d[it] } / n
        for (i in d.indices) if (inRange[i]) d[i] -= mean
        val sm = if (Fine.isFine(bands)) Fine.smoothVariable(d, bands) else Smooth.gaussian(d, settings.smoothSigma)
        val prev = previous?.takeIf { it.size == bands.size } ?: DoubleArray(bands.size)
        return DoubleArray(bands.size) { i ->
            if (!inRange[i]) prev[i] else {
                val wanted = prev[i] + (step * sm[i]).coerceIn(-maxStepDb, maxStepDb)
                (base[i] + wanted).coerceIn(-settings.maxCutDb, settings.maxBoostDb) - base[i]
            }
        }
    }

    /** Osnovna korekcija + dorada iz prethodnih krugova: nove krive, Preamp i očekivani odziv. */
    fun withRefinement(base: CorrectionResult, refinement: DoubleArray, settings: CorrectionSettings): CorrectionResult {
        if (refinement.size != base.bands.size) return base
        val corr = DoubleArray(base.bands.size) {
            (base.correction[it] + refinement[it]).coerceIn(-settings.maxCutDb, settings.maxBoostDb)
        }
        val active = corr.filter { kotlin.math.abs(it) >= 0.1 }.toDoubleArray()
        val predicted = DoubleArray(corr.size) { base.system[it] + corr[it] }.zeroMean()
        return CorrectionResult(
            bands = base.bands, system = base.system, target = base.target, correction = corr,
            preampDb = if (active.isNotEmpty()) preamp(active) else 0.0,
            predicted = predicted,
            deviationBefore = base.deviationBefore,
            deviationPredicted = deviation(base.bands, predicted, base.target, settings.lowHz, settings.highHz),
        )
    }

    /**
     * Za koliko dB korekcija (sa Preamp-om) menja ukupnu glasnoću muzike: energetski prosek pojačanja
     * po tercama u opsegu [loHz]–[hiHz] (muzika ima približno jednaku energiju po tercama, kao ružičasti šum).
     * Koristi se za A/B poređenje izjednačene glasnoće.
     */
    fun loudnessOffset(bands: DoubleArray, gains: DoubleArray, preampDb: Double, loHz: Double = 50.0, hiHz: Double = 12000.0): Double {
        val idx = bands.indices.filter { bands[it] in loHz..hiHz }
        if (idx.isEmpty()) return preampDb
        val mean = idx.sumOf { Math.pow(10.0, gains[it] / 10.0) } / idx.size
        return preampDb + 10 * kotlin.math.log10(mean)
    }

    /**
     * Odstupanje oblika krive od cilja: RMS razlike posle uklanjanja srednje vrednosti, samo u opsegu
     * koji zvučnik reprodukuje (van njega se ionako ne koriguje).
     */
    fun deviation(bands: DoubleArray, curve: DoubleArray, target: DoubleArray, lowHz: Double, highHz: Double): Double {
        val idx = bands.indices.filter { bands[it] >= lowHz && bands[it] <= highHz }
        if (idx.size < 2) return 0.0
        // fina mreža: uske rupe (poništavanja) se namerno ne koriguju — meri se oblik na ≈1/6 oktave,
        // da broj bude uporediv sa merenjem po tercama
        val full = DoubleArray(bands.size) { curve[it] - target[it] }
        val diff = if (Fine.isFine(bands)) Smooth.gaussian(full, 2.0) else full
        val d = idx.map { diff[it] }
        val m = d.average()
        return sqrt(d.sumOf { (it - m) * (it - m) } / d.size)
    }
}
