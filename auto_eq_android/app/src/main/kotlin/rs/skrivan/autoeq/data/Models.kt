package rs.skrivan.autoeq.data

import kotlinx.serialization.Serializable
import rs.skrivan.autoeq.dsp.Correction
import rs.skrivan.autoeq.dsp.CorrectionResult
import rs.skrivan.autoeq.dsp.CorrectionSettings
import rs.skrivan.autoeq.dsp.Fine
import rs.skrivan.autoeq.dsp.Interp
import rs.skrivan.autoeq.dsp.IsoBands
import rs.skrivan.autoeq.dsp.SpeakerType
import rs.skrivan.autoeq.dsp.TargetKind

/** Izlazni uređaj kroz koji je mereno (da bi se korekcija primenjivala samo na njega). */
@Serializable
data class OutputInfo(
    /** RouteKind.name */
    val kind: String,
    /** naziv uređaja (npr. ime Bluetooth zvučnika); prazno za zvučnik telefona */
    val name: String = "",
    /** Bluetooth adresa, kad je dostupna — stabilnija od imena */
    val address: String = "",
    /** AudioDeviceInfo.type */
    val type: Int = 0,
) {
    val key: String get() = if (address.isNotEmpty()) "$type|$address" else "$type|$name"

    /** Ključ za dodelu profila izlazu — zvučnik telefona je uvek isti, bez obzira na ime. */
    val assignKey: String get() = if (kind == "PHONE_SPEAKER") "PHONE_SPEAKER" else key
}

@Serializable
data class MeasurementData(
    /** TestSignal.name */
    val signal: String,
    val sampleRate: Int,
    val passes: Int,
    val durationSec: Int,
    val latencyMs: Int? = null,
    /** MicPath.name */
    val micPath: String,
    val micName: String = "",
    val output: OutputInfo,
    /** za zonu: prosek svih pozicija */
    val response31: List<Double>,
    val response10: List<Double>,
    val measuredAt: Long,
    /** visoka rezolucija (1/12 oktave, [Fine.COUNT] tačaka); prazno kod starih merenja */
    val responseFine: List<Double> = emptyList(),
    /** zona slušanja: odziv svake pozicije posebno (prazno = merenje u jednoj tački) */
    val positions: List<PositionData> = emptyList(),
    /** koliko pozicija je zona planirana da ima (1 = jedna tačka) */
    val zoneTarget: Int = 1,
    /** levi i desni kanal posebno (stereo merenje); glavni odziv je tada njihov prosek */
    val stereo: StereoData? = null,
    /** odnos signal/šum pri merenju (dB) */
    val snrDb: Double? = null,
) {
    fun response(bands: Int): DoubleArray = pickResponse(bands, response31, response10, responseFine)

    val isZone: Boolean get() = zoneTarget > 1
    /** zona započeta, a nisu izmerene sve pozicije */
    val zoneInProgress: Boolean get() = isZone && positions.size < zoneTarget
}

/** Jedna pozicija u zoni slušanja. */
@Serializable
data class PositionData(
    val response31: List<Double>,
    val response10: List<Double>,
    val latencyMs: Int? = null,
    val responseFine: List<Double> = emptyList(),
    val stereo: StereoData? = null,
)

/** Jedan kanal stereo merenja. */
@Serializable
data class ChannelData(
    val response31: List<Double>,
    val response10: List<Double>,
    val responseFine: List<Double> = emptyList(),
    /** kašnjenje do mikrofona, ms (tačno na odbirak) */
    val latencyMs: Double? = null,
    /** nivo snimka, dB — samo razlika L/D ima smisla */
    val levelDb: Double = 0.0,
) {
    fun response(bands: Int): DoubleArray = pickResponse(bands, response31, response10, responseFine)
}

@Serializable
data class StereoData(val left: ChannelData, val right: ChannelData) {
    /** L − D u dB: pozitivno = levi je glasniji */
    val levelDiffDb: Double get() = left.levelDb - right.levelDb
    /** L − D u ms: pozitivno = levi stiže kasnije (tada se desni kasni za toliko) */
    val delayDiffMs: Double?
        get() = if (left.latencyMs != null && right.latencyMs != null) left.latencyMs - right.latencyMs else null
}

/**
 * Odziv za traženi broj opsega. Fina mreža kod starih merenja (bez fine krive) se dobija
 * interpolacijom terci — radi, ali bez dobitka u rezoluciji.
 */
internal fun pickResponse(bands: Int, r31: List<Double>, r10: List<Double>, fine: List<Double>): DoubleArray = when (bands) {
    10 -> r10.toDoubleArray()
    Fine.COUNT -> if (fine.size == Fine.COUNT) fine.toDoubleArray()
        else Interp.logFrequency(IsoBands.BANDS_31, r31.toDoubleArray(), Fine.BANDS)
    else -> r31.toDoubleArray()
}

/** Ciljna kriva u aplikaciji: dve iz rada + „kao drugi zvučnik" (referentni režim). */
enum class TargetMode { FLAT, ROOM, MATCH }

@Serializable
data class SettingsData(
    val target: String = TargetMode.ROOM.name,
    val speaker: String = SpeakerType.FULL.name,
    val lowHz: Double = SpeakerType.FULL.lowHz,
    val highHz: Double = SpeakerType.FULL.highHz,
    val maxBoostDb: Double = 6.0,
    val bandCount: Int = 31,
    /** id profila čiji odziv je cilj (TargetMode.MATCH) */
    val referenceId: String? = null,
    /** dorada iz provera (dB po opsegu, za bandCount) — dodaje se osnovnoj korekciji */
    val refinement: List<Double> = emptyList(),
    /** koliko krugova dorade je urađeno */
    val refineRounds: Int = 0,
    /** odstupanje od cilja kroz krugove: [pre korekcije, posle 1. provere, posle 2. …] */
    val refineHistory: List<Double> = emptyList(),
    /** stereo merenje: zasebna korekcija za levi i desni kanal */
    val perChannel: Boolean = true,
    /** stereo merenje: izjednači glasnoću kanala (glasniji se stiša) */
    val balance: Boolean = true,
) {
    /** isto podešavanje, bez dorade (dorada važi samo za korekciju za koju je izmerena) */
    fun withoutRefinement() = copy(refinement = emptyList(), refineRounds = 0, refineHistory = emptyList())

    val targetMode: TargetMode get() = runCatching { TargetMode.valueOf(target) }.getOrDefault(TargetMode.ROOM)
    val speakerType: SpeakerType get() = runCatching { SpeakerType.valueOf(speaker) }.getOrDefault(SpeakerType.FULL)

    fun toCorrection(): CorrectionSettings = CorrectionSettings(
        target = if (targetMode == TargetMode.FLAT) TargetKind.FLAT else TargetKind.ROOM,
        speaker = speakerType,
        lowHz = lowHz,
        highHz = highHz,
        maxBoostDb = maxBoostDb,
        bandCount = bandCount,
    )

    companion object {
        /** Podrazumevano po vrsti izlaza — mali zvučnici: samo rezovi i viša donja granica (zaključak rada). */
        fun defaultsFor(output: OutputInfo): SettingsData {
            val speaker = if (output.kind == "PHONE_SPEAKER") SpeakerType.TINY else SpeakerType.FULL
            return SettingsData(
                bandCount = Fine.COUNT,
                speaker = speaker.name,
                lowHz = speaker.lowHz,
                highHz = speaker.highHz,
                maxBoostDb = if (speaker == SpeakerType.FULL || speaker == SpeakerType.BOOKSHELF) 6.0 else 0.0,
            )
        }
    }
}

@Serializable
data class VerificationData(
    /** za zonu: prosek pozicija provere */
    val response31: List<Double>,
    val response10: List<Double>,
    val bandCount: Int,
    val deviationBefore: Double,
    val deviationAfter: Double,
    val measuredAt: Long,
    /** zona: provera se meri na istim mestima kao i osnovno merenje */
    val positions: List<PositionData> = emptyList(),
    val zoneTarget: Int = 1,
    /** krug dorade sa kojim je provera izmerena */
    val round: Int = 0,
    val responseFine: List<Double> = emptyList(),
) {
    val zoneInProgress: Boolean get() = zoneTarget > 1 && positions.size < zoneTarget
    fun response(bands: Int): DoubleArray = pickResponse(bands, response31, response10, responseFine)
}

/** Korekcija sačuvanog profila, spremna za sistemski ekvilajzer (koristi i servis pri automatskoj promeni). */
fun activeEqFor(p: Profile, all: List<Profile>, onlyMatching: Boolean): ActiveEq {
    p.imported?.let { im ->
        return ActiveEq(p.name, p.createdAt, p.id, im.bands, im.gains, im.preampDb, p.measurement.output, onlyMatching)
    }
    val ref = if (p.settings.targetMode == TargetMode.MATCH) {
        all.firstOrNull { it.id == p.settings.referenceId && it.id != p.id }?.measurement?.response(p.settings.bandCount)
    } else null
    return activeEqOf(p.name, p.measurement.measuredAt, p.id, p.measurement, p.settings, ref, onlyMatching)
}

/** Ekvilajzer za merenje i podešavanja: jedna kriva, ili L/D zasebno sa balansom (stereo). */
fun activeEqOf(label: String, sessionKey: Long, profileId: String?, m: MeasurementData, st: SettingsData,
               ref: DoubleArray?, onlyMatching: Boolean): ActiveEq {
    val plan = stereoPlan(m, st, ref)
    if (plan == null) {
        val r = correctionFor(m, st, ref)
        return ActiveEq(label, sessionKey, profileId, r.bands.toList(), r.correction.toList(), r.preampDb, m.output, onlyMatching)
    }
    return ActiveEq(
        label, sessionKey, profileId, plan.left.bands.toList(), plan.left.correction.toList(), plan.preampDb + plan.leftGainDb,
        m.output, onlyMatching, gainsRight = plan.right.correction.toList(), preampRightDb = plan.preampDb + plan.rightGainDb,
    )
}

/** Stereo korekcija: krive po kanalu, zajednički Preamp, balans i (samo za izvoz) kašnjenje po kanalu. */
class StereoPlan(
    val left: CorrectionResult, val right: CorrectionResult, val preampDb: Double,
    val leftGainDb: Double, val rightGainDb: Double, val leftDelayMs: Double, val rightDelayMs: Double,
)

fun stereoPlan(m: MeasurementData, st: SettingsData, ref: DoubleArray?): StereoPlan? {
    val sd = m.stereo ?: return null
    if (!st.perChannel && !st.balance) return null
    val nb = st.bandCount
    val l = if (st.perChannel) correctionForResponse(sd.left.response(nb), st, ref) else correctionFor(m, st, ref)
    val r = if (st.perChannel) correctionForResponse(sd.right.response(nb), st, ref) else l
    // glasniji kanal se stiša za razliku (najviše 6 dB — veća razlika znači da nešto nije u redu sa merenjem)
    val d = if (st.balance) sd.levelDiffDb.coerceIn(-6.0, 6.0) else 0.0
    val dl = sd.delayDiffMs ?: 0.0
    return StereoPlan(
        l, r, minOf(l.preampDb, r.preampDb),
        leftGainDb = if (d > 0) -d else 0.0, rightGainDb = if (d < 0) d else 0.0,
        leftDelayMs = if (dl < 0) -dl else 0.0, rightDelayMs = if (dl > 0) dl else 0.0,
    )
}

/** Korekcija za merenje i podešavanja — osnovna + dorada iz provera (ako je ima). */
fun correctionFor(m: MeasurementData, st: SettingsData, referenceCurve: DoubleArray? = null): CorrectionResult =
    correctionForResponse(m.response(st.bandCount), st, referenceCurve)

/** Korekcija za dati odziv (npr. jedan kanal) uz ista podešavanja i doradu. */
fun correctionForResponse(system: DoubleArray, st: SettingsData, referenceCurve: DoubleArray? = null): CorrectionResult {
    val cs = st.toCorrection()
    // nivo merenja poravnat sa ciljem samo u upotrebljivom opsegu (zvučnik bez basa inače „preglasan" svuda)
    val bands = IsoBands.forCount(cs.bandCount)
    val aligned = Correction.alignToTarget(bands, system, Correction.targetFor(bands, cs, referenceCurve), cs.lowHz, cs.highHz)
    val base = Correction.compute(aligned, cs, referenceCurve)
    return if (st.refinement.size == base.bands.size) Correction.withRefinement(base, st.refinement.toDoubleArray(), cs) else base
}

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val createdAt: Long,
    val measurement: MeasurementData,
    val settings: SettingsData,
    val verification: VerificationData? = null,
    /** uvezen gotov ekvilajzer (npr. AutoEq za slušalice) — nema merenja, kriva se primenjuje kakva jeste */
    val imported: ImportedEq? = null,
)

@Serializable
data class ImportedEq(
    val bands: List<Double>,
    val gains: List<Double>,
    val preampDb: Double,
    /** Import.Kind.name */
    val kind: String,
)

/** Korekcija koju sistemski ekvilajzer trenutno primenjuje (čita je servis, i posle restarta). */
@Serializable
data class ActiveEq(
    val label: String,
    /** measuredAt merenja iz kog je korekcija — veza sa sesijom u aplikaciji */
    val sessionKey: Long,
    val profileId: String? = null,
    val bands: List<Double>,
    val gains: List<Double>,
    val preampDb: Double,
    val output: OutputInfo? = null,
    val onlyMatching: Boolean = true,
    /** stereo: korekcija desnog kanala ([gains] je tada levi) */
    val gainsRight: List<Double>? = null,
    /** stereo: ulazno pojačanje desnog kanala ([preampDb] je tada levi) */
    val preampRightDb: Double? = null,
)
