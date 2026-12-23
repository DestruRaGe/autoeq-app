package rs.skrivan.autoeq.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import rs.skrivan.autoeq.data.OutputInfo

enum class RouteKind { PHONE_SPEAKER, BLUETOOTH, WIRED, USB, HDMI, CAR, OTHER }

enum class InputKind { BUILTIN, USB, WIRED }

/** Mikrofon koji korisnik može da izabere (ugrađeni, USB merni mikrofon, mikrofon slušalica). */
data class InputOption(val id: Int, val kind: InputKind, val name: String, val device: AudioDeviceInfo?)

/** Određivanje trenutnog izlaza za muziku i dostupnih mikrofona. */
object Routes {
    private const val TYPE_BLE_HEADSET = 26
    private const val TYPE_BLE_SPEAKER = 27
    private const val TYPE_BLE_BROADCAST = 30

    private val mediaAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun kindOf(type: Int): RouteKind = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> RouteKind.PHONE_SPEAKER
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST -> RouteKind.BLUETOOTH
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE -> RouteKind.WIRED
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> RouteKind.USB
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> RouteKind.HDMI
        // Android Auto (projekcija): zvuk ide kroz „remote submix" / magistralu ka automobilu
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX, AudioDeviceInfo.TYPE_BUS -> RouteKind.CAR
        else -> RouteKind.OTHER
    }

    /** Redosled kojim Android bira izlaz za muziku kad je više uređaja povezano. */
    private fun priority(type: Int): Int = when (type) {
        TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 0
        AudioDeviceInfo.TYPE_USB_HEADSET -> 1
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> 2
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> 3
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE -> 4
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> 5
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 9
        else -> 20
    }

    /** Uređaj na koji trenutno ide muzika (Android 13+ to kaže direktno; ranije — po prioritetu). */
    fun currentOutputDevice(am: AudioManager): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching { am.getAudioDevicesForAttributes(mediaAttributes).firstOrNull() }.getOrNull()?.let { return it }
        }
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink && priority(it.type) < 20 }
            .minByOrNull { priority(it.type) }
    }

    fun currentOutput(am: AudioManager): OutputInfo {
        val d = currentOutputDevice(am) ?: return OutputInfo(RouteKind.PHONE_SPEAKER.name)
        val kind = kindOf(d.type)
        // zvučnik telefona i Android Auto nemaju korisno ime (productName je model telefona)
        val name = if (kind == RouteKind.PHONE_SPEAKER || kind == RouteKind.CAR) "" else d.productName?.toString().orEmpty().trim()
        return OutputInfo(kind = kind.name, name = name, address = d.address.orEmpty(), type = d.type)
    }

    fun inputs(am: AudioManager): List<InputOption> {
        val list = am.getDevices(AudioManager.GET_DEVICES_INPUTS).mapNotNull { d ->
            val kind = when (d.type) {
                AudioDeviceInfo.TYPE_BUILTIN_MIC -> InputKind.BUILTIN
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> InputKind.USB
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> InputKind.WIRED
                else -> null
            } ?: return@mapNotNull null
            InputOption(d.id, kind, d.productName?.toString().orEmpty().trim(), d)
        }
        // jedan ugrađeni mikrofon je dovoljan (telefoni prijavljuju i više njih: dole, gore, pozadi)
        val builtin = list.firstOrNull { it.kind == InputKind.BUILTIN }
        return listOfNotNull(builtin) + list.filter { it.kind != InputKind.BUILTIN }
    }
}
