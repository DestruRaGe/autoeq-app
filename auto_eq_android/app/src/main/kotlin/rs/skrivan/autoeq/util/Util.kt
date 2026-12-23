package rs.skrivan.autoeq.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.audio.InputKind
import rs.skrivan.autoeq.audio.InputOption
import rs.skrivan.autoeq.audio.MicPath
import rs.skrivan.autoeq.audio.RouteKind
import rs.skrivan.autoeq.data.OutputInfo
import java.io.File
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Brojevi za prikaz: decimalni znak po jeziku telefona (srpski: zarez) i pravi znak minus „−". */
object Fmt {
    private fun df(pattern: String) = DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.getDefault()))

    fun num(x: Double, decimals: Int = 1, plus: Boolean = false): String {
        val p = if (decimals == 0) "0" else "0." + "0".repeat(decimals)
        val s = df(p).format(abs(x))
        val zero = s.all { it == '0' || !it.isDigit() }
        return when {
            x < 0 && !zero -> "−$s"
            plus && !zero -> "+$s"
            else -> s
        }
    }

    fun db(x: Double, plus: Boolean = false) = num(x, 1, plus)

    /** 1000 → „1k", 31.5 → „31,5", 12500 → „12,5k". */
    fun freq(hz: Double): String = if (hz >= 1000) {
        val k = hz / 1000
        (if (abs(k - k.roundToInt()) < 1e-9) df("0").format(k) else df("0.#").format(k)) + "k"
    } else if (abs(hz - hz.roundToInt()) < 1e-9) df("0").format(hz) else df("0.#").format(hz)

    fun freqWithUnit(hz: Double): String = if (hz >= 1000) freq(hz).removeSuffix("k") + " kHz" else freq(hz) + " Hz"

    fun date(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
}

fun outputLabel(ctx: Context, o: OutputInfo): String = when (runCatching { RouteKind.valueOf(o.kind) }.getOrDefault(RouteKind.OTHER)) {
    RouteKind.PHONE_SPEAKER -> ctx.getString(R.string.route_phone_speaker)
    RouteKind.BLUETOOTH -> o.name.ifBlank { ctx.getString(R.string.route_bluetooth) }
    RouteKind.WIRED -> ctx.getString(R.string.route_wired)
    RouteKind.USB -> o.name.ifBlank { ctx.getString(R.string.route_usb) }
    RouteKind.HDMI -> ctx.getString(R.string.route_hdmi)
    RouteKind.CAR -> ctx.getString(R.string.route_car)
    RouteKind.OTHER -> o.name.ifBlank { ctx.getString(R.string.route_unknown) }
}

fun inputLabel(ctx: Context, i: InputOption?): String = when (i?.kind) {
    null, InputKind.BUILTIN -> ctx.getString(R.string.mic_builtin)
    InputKind.USB -> i.name.ifBlank { ctx.getString(R.string.mic_usb) }
    InputKind.WIRED -> ctx.getString(R.string.mic_wired)
}

fun micPathLabel(ctx: Context, p: MicPath?): String = when (p) {
    MicPath.UNPROCESSED -> ctx.getString(R.string.mic_path_unprocessed)
    MicPath.STANDARD, null -> ctx.getString(R.string.mic_path_standard)
    MicPath.PROCESSED -> ctx.getString(R.string.mic_path_processed)
}

object Share {
    private fun file(ctx: Context, name: String, text: String): File {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        return File(dir, name).apply { writeText(text) }
    }

    /** Deljenje kao .txt fajl (Wavelet, Drive, mejl…) — preko FileProvider-a, bez dozvola za skladište. */
    fun shareText(ctx: Context, fileName: String, text: String, subject: String) {
        val f = file(ctx, fileName, text)
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, subject).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun copy(ctx: Context, label: String, text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun write(ctx: Context, uri: Uri, text: String) {
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
    }

    /** Bezbedan naziv fajla od imena merenja. */
    fun fileName(prefix: String, name: String): String {
        val clean = name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().replace(' ', '_').take(40)
        return if (clean.isEmpty()) "$prefix.txt" else "${prefix}_$clean.txt"
    }
}
