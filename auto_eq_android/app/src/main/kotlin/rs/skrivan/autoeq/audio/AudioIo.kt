package rs.skrivan.autoeq.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Kako je mikrofon otvoren — UNPROCESSED je bez automatskog pojačanja i potiskivanja šuma. */
enum class MicPath { UNPROCESSED, STANDARD, PROCESSED }

class AudioException(message: String, val busy: Boolean = false) : Exception(message)

/** Snimak jednog prolaza merenja. */
class Captured(
    val samples: DoubleArray,
    val sampleRate: Int,
    val micPath: MicPath,
    val peak: Double,
    val clippedFraction: Double,
    /** odbirak snimka u kom je pokrenuta reprodukcija (za prikaz kašnjenja) */
    val playStartFrame: Int,
)

/**
 * Niskonivovski rad sa zvukom: istovremena reprodukcija (AudioTrack) i snimanje (AudioRecord).
 *
 * Mikrofon se otvara tako da Android NE menja signal: izvor UNPROCESSED kad ga telefon podržava,
 * inače VOICE_RECOGNITION (bez automatskog pojačanja), a efekti AGC / potiskivanje šuma / poništavanje
 * eha se isključuju — poništavač eha bi inače „izbrisao" upravo test-signal koji puštamo.
 */
class AudioIo(context: Context) {
    /** Javlja otvaranje/zatvaranje sesije našeg AudioTrack-a — da EQ po sesiji važi i za proveru. */
    @Volatile var trackSessionListener: ((sessionId: Int, open: Boolean) -> Unit)? = null

    private val am = context.getSystemService(AudioManager::class.java)

    fun outputSampleRate(): Int =
        am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()?.takeIf { it in 8000..192000 } ?: 48000

    /** Kako će mikrofon biti otvoren (za prikaz pre merenja). */
    fun expectedMicPath(): MicPath = if (unprocessedSupported()) MicPath.UNPROCESSED else MicPath.STANDARD

    private fun unprocessedSupported(): Boolean =
        am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"

    /** Otvoren mikrofon zajedno sa isključenim efektima (oslobađaju se zajedno). */
    inner class OpenedRecord(val record: AudioRecord, val path: MicPath, val isFloat: Boolean) {
        private val effects = ArrayList<AudioEffect>()

        init {
            val s = record.audioSessionId
            if (AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(s) }.getOrNull()?.let { effects += it }
            if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(s) }.getOrNull()?.let { effects += it }
            if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(s) }.getOrNull()?.let { effects += it }
            effects.forEach { runCatching { it.enabled = false } }
        }

        fun release() {
            effects.forEach { runCatching { it.release() } }
            runCatching { record.release() }
        }
    }

    @SuppressLint("MissingPermission") // dozvola se proverava u UI pre svakog merenja
    fun openRecord(rate: Int, input: AudioDeviceInfo?): OpenedRecord {
        val sources = buildList {
            if (unprocessedSupported()) add(MediaRecorder.AudioSource.UNPROCESSED to MicPath.UNPROCESSED)
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION to MicPath.STANDARD)
            add(MediaRecorder.AudioSource.MIC to MicPath.PROCESSED)
        }
        var lastError = "AudioRecord"
        for ((source, path) in sources) {
            for (encoding in listOf(AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_16BIT)) {
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, encoding)
                if (minBuf <= 0) continue
                val bytesPerSample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
                val rec = try {
                    AudioRecord.Builder()
                        .setAudioSource(source)
                        .setAudioFormat(
                            AudioFormat.Builder().setEncoding(encoding).setSampleRate(rate)
                                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
                        )
                        .setBufferSizeInBytes(max(minBuf * 4, rate * bytesPerSample / 2))
                        .build()
                } catch (e: Exception) {
                    lastError = e.message ?: e.javaClass.simpleName
                    null
                } ?: continue
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    rec.release(); continue
                }
                input?.let { rec.setPreferredDevice(it) }
                return OpenedRecord(rec, path, encoding == AudioFormat.ENCODING_PCM_FLOAT)
            }
        }
        throw AudioException(lastError, busy = true)
    }

    fun openTrack(rate: Int, bufferMs: Int = 200): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(max(minBuf, rate * 2 * 4 * bufferMs / 1000))
            .build()
    }

    /**
     * Pusti [stimulus] (mono, na oba kanala) i istovremeno snimaj. Snimanje počinje ~0,15 s pre
     * reprodukcije i traje [tailSec] posle kraja, da kašnjenje izlaza (Bluetooth!) i odjek uđu u snimak.
     * [onProgress] dobija udeo puštenog signala (0…1).
     */
    suspend fun playAndRecord(
        stimulus: DoubleArray,
        rate: Int,
        input: AudioDeviceInfo?,
        tailSec: Double,
        /** 0 = oba kanala, 1 = samo levi, 2 = samo desni */
        channel: Int = 0,
        /** poseban signal za desni kanal (iste dužine) — tada [stimulus] ide samo levo, a [channel] se ne koristi */
        stimulusRight: DoubleArray? = null,
        onProgress: (Double) -> Unit,
    ): Captured = withContext(Dispatchers.IO) {
        val opened = openRecord(rate, input)
        val track = try { openTrack(rate) } catch (e: Exception) { opened.release(); throw AudioException(e.message ?: "AudioTrack") }
        val capacity = ((0.4 + stimulus.size.toDouble() / rate + tailSec + 0.6) * rate).toInt()
        val buf = FloatArray(capacity)
        val pos = AtomicInteger(0)
        val stop = AtomicBoolean(false)
        val recError = AtomicReference<Throwable?>(null)

        val recThread = thread(name = "autoeq-record") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val rec = opened.record
            try {
                rec.startRecording()
                if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw AudioException("recording did not start", busy = true)
                val chunk = max(256, rate / 50)
                val fb = FloatArray(chunk)
                val sb = if (opened.isFloat) null else ShortArray(chunk)
                while (!stop.get()) {
                    val p = pos.get()
                    if (p >= capacity) break
                    val want = min(chunk, capacity - p)
                    val n = if (sb == null) rec.read(fb, 0, want, AudioRecord.READ_BLOCKING) else {
                        val r = rec.read(sb, 0, want, AudioRecord.READ_BLOCKING)
                        for (i in 0 until max(r, 0)) fb[i] = sb[i] / 32768f
                        r
                    }
                    if (n < 0) throw AudioException("AudioRecord.read = $n")
                    System.arraycopy(fb, 0, buf, p, n)
                    pos.addAndGet(n)
                }
            } catch (t: Throwable) {
                recError.set(t)
            } finally {
                runCatching { rec.stop() }
            }
        }

        var playStart = 0
        try {
            // sačekaj da snimanje stvarno teče (pred-snimak ~150 ms)
            val t0 = SystemClock.elapsedRealtime()
            while (pos.get() < rate * 0.15 && recThread.isAlive && SystemClock.elapsedRealtime() - t0 < 3000) {
                coroutineContext.ensureActive(); delay(5)
            }
            recError.get()?.let { throw it }
            if (pos.get() == 0) throw AudioException("no audio from microphone", busy = true)

            playStart = pos.get()
            trackSessionListener?.invoke(track.audioSessionId, true)
            track.play()
            val block = 1024
            val out = FloatArray(block * 2)
            var i = 0
            while (i < stimulus.size) {
                coroutineContext.ensureActive()
                val n = min(block, stimulus.size - i)
                for (k in 0 until n) {
                    val v = stimulus[i + k].toFloat()
                    if (stimulusRight != null) {
                        out[2 * k] = v
                        out[2 * k + 1] = stimulusRight[i + k].toFloat()
                    } else {
                        out[2 * k] = if (channel != 2) v else 0f
                        out[2 * k + 1] = if (channel != 1) v else 0f
                    }
                }
                var written = 0
                while (written < 2 * n) {
                    val w = track.write(out, written, 2 * n - written, AudioTrack.WRITE_BLOCKING)
                    if (w < 0) throw AudioException("AudioTrack.write = $w")
                    written += w
                }
                i += n
                onProgress(i.toDouble() / stimulus.size)
            }
            // čekaj da izlaz zaista odsvira i poslednji odbirak
            val deadline = SystemClock.elapsedRealtime() + 4000
            while (track.playbackHeadPosition < stimulus.size && SystemClock.elapsedRealtime() < deadline) {
                coroutineContext.ensureActive(); delay(10)
            }
            // rep: kašnjenje izlaza + odjek
            val target = min(capacity, pos.get() + (tailSec * rate).toInt())
            while (pos.get() < target && recThread.isAlive) {
                coroutineContext.ensureActive(); delay(10)
            }
            recError.get()?.let { throw it }
        } finally {
            stop.set(true)
            runCatching { track.pause(); track.flush() }
            trackSessionListener?.let { l -> runCatching { l(track.audioSessionId, false) } }
            runCatching { track.release() }
            recThread.join(1500)
            opened.release()
        }

        val n = pos.get()
        val x = DoubleArray(n) { buf[it].toDouble() }
        var mean = 0.0
        for (v in x) mean += v
        mean /= max(1, n)
        var peak = 0.0
        var clipped = 0
        for (k in x.indices) {
            val a = abs(x[k])
            if (a >= 0.999) clipped++
            x[k] -= mean // jednosmerna komponenta (česta kod jeftinih mikrofona)
            peak = max(peak, abs(x[k]))
        }
        Captured(x, rate, opened.path, peak, clipped.toDouble() / max(1, n), playStart)
    }
}
