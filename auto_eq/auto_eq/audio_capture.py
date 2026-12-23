"""Audio capture: WAV file loading and robust live microphone recording.

Recording is designed to work with any input device (laptop mics, USB mics,
headset mics, phone-over-USB interfaces): it enumerates devices, probes
supported sample rates / channel counts, and falls back gracefully instead
of failing on the first unsupported configuration.
"""

import time
import wave
import numpy as np

try:
    import sounddevice as sd
    SOUNDDEVICE_AVAILABLE = True
except ImportError:
    SOUNDDEVICE_AVAILABLE = False

try:
    from scipy.io import wavfile as _scipy_wavfile
    SCIPY_WAV_AVAILABLE = True
except ImportError:
    SCIPY_WAV_AVAILABLE = False

# Sample rates to try, in order of preference. The device's own default
# rate is inserted at the front at probe time.
_FALLBACK_RATES = (44100, 48000, 96000, 32000, 22050, 16000, 8000)


# ----------------------------------------------------------------------
# WAV loading
# ----------------------------------------------------------------------

def load_wav(path: str) -> tuple[np.ndarray, int]:
    """Load a WAV file and return (samples, sample_rate).

    Handles 8/16/24/32-bit PCM and 32/64-bit float WAVs (phones often
    record 24-bit or float). Stereo/multichannel is downmixed to mono.
    Returns float64 samples normalized to [-1, 1] with DC offset removed.
    """
    samples = None
    framerate = None

    # Preferred path: scipy handles float WAVs and WAVE_FORMAT_EXTENSIBLE.
    if SCIPY_WAV_AVAILABLE:
        try:
            framerate, data = _scipy_wavfile.read(path)
            samples = _to_normalized_mono(data)
        except Exception:
            samples = None

    # Fallback: stdlib wave module (also covers 24-bit which older scipy
    # versions handled poorly).
    if samples is None:
        samples, framerate = _load_wav_stdlib(path)

    if len(samples) == 0:
        raise ValueError("WAV file contains no audio data.")

    # Remove DC offset (common with cheap mics) so it doesn't skew the PSD.
    samples = samples - float(np.mean(samples))
    return samples, framerate


def _to_normalized_mono(data: np.ndarray) -> np.ndarray:
    """Convert an integer/float sample array to normalized mono float64."""
    arr = np.asarray(data)
    if arr.ndim > 1:
        arr = arr.astype(np.float64).mean(axis=1)
    else:
        arr = arr.astype(np.float64)

    if np.issubdtype(data.dtype, np.integer):
        arr = arr / float(np.iinfo(data.dtype).max)
    else:
        # Float WAVs are nominally in [-1, 1] already; renormalize only if
        # they exceed that (some recorders write unscaled floats).
        peak = float(np.max(np.abs(arr))) if arr.size else 0.0
        if peak > 1.0:
            arr = arr / peak
    return arr


def _load_wav_stdlib(path: str) -> tuple[np.ndarray, int]:
    """Load PCM WAV via the stdlib wave module, including 24-bit files."""
    with wave.open(path, "rb") as wf:
        n_channels = wf.getnchannels()
        sampwidth = wf.getsampwidth()
        framerate = wf.getframerate()
        raw = wf.readframes(wf.getnframes())

    if sampwidth == 3:
        # 24-bit: expand each 3-byte little-endian sample to int32.
        as_bytes = np.frombuffer(raw, dtype=np.uint8).reshape(-1, 3)
        padded = np.zeros((as_bytes.shape[0], 4), dtype=np.uint8)
        padded[:, 1:] = as_bytes  # left-shift by 8 bits
        ints = padded.view(np.int32).ravel()
        samples = ints.astype(np.float64) / float(np.iinfo(np.int32).max)
    else:
        dtype_map = {1: np.uint8, 2: np.int16, 4: np.int32}
        dtype = dtype_map.get(sampwidth, np.int16)
        ints = np.frombuffer(raw, dtype=dtype)
        if dtype == np.uint8:
            samples = (ints.astype(np.float64) - 128.0) / 128.0
        else:
            samples = ints.astype(np.float64) / float(np.iinfo(dtype).max)

    if n_channels > 1:
        samples = samples.reshape(-1, n_channels).mean(axis=1)
    return samples, framerate


# ----------------------------------------------------------------------
# Device enumeration
# ----------------------------------------------------------------------

def list_input_devices() -> list[dict]:
    """Enumerate available input (microphone) devices.

    Returns a list of dicts: {"index", "name", "channels", "default_rate",
    "is_default"}. The system default input device is listed first.
    Returns an empty list if sounddevice is unavailable.
    """
    if not SOUNDDEVICE_AVAILABLE:
        return []

    devices = []
    try:
        default_in = sd.default.device[0]
    except Exception:
        default_in = -1

    try:
        all_devices = sd.query_devices()
    except Exception:
        return []

    for idx, dev in enumerate(all_devices):
        if dev.get("max_input_channels", 0) < 1:
            continue
        devices.append({
            "index": idx,
            "name": dev["name"],
            "channels": dev["max_input_channels"],
            "default_rate": int(dev.get("default_samplerate") or 44100),
            "is_default": idx == default_in,
        })

    devices.sort(key=lambda d: not d["is_default"])
    return devices


def _probe_settings(device: int | None) -> tuple[int, int]:
    """Find a (sample_rate, channels) combination the device accepts.

    Tries the device's default rate first, then common fallbacks, with
    mono preferred over stereo. Raises RuntimeError if nothing works.
    """
    try:
        info = sd.query_devices(device, kind="input")
        default_rate = int(info.get("default_samplerate") or 44100)
        max_channels = max(1, int(info.get("max_input_channels", 1)))
    except Exception:
        default_rate, max_channels = 44100, 1

    rates = [default_rate] + [r for r in _FALLBACK_RATES if r != default_rate]
    channel_options = [c for c in (1, 2) if c <= max_channels] or [max_channels]

    for rate in rates:
        for ch in channel_options:
            try:
                sd.check_input_settings(
                    device=device, samplerate=rate, channels=ch, dtype="float32"
                )
                return rate, ch
            except Exception:
                continue

    raise RuntimeError(
        "No supported sample rate / channel combination found for this "
        "microphone. Try selecting a different input device."
    )


# ----------------------------------------------------------------------
# Recording
# ----------------------------------------------------------------------

def record_audio(
    duration: float,
    sample_rate: int | None = None,
    channels: int | None = None,
    device: int | None = None,
    progress_callback=None,
) -> tuple[np.ndarray, int]:
    """Record audio from a microphone for *duration* seconds.

    Works with any input device: if *sample_rate* / *channels* are not
    given (or the given ones are rejected), the device is probed for a
    supported combination automatically.

    Args:
        duration: Recording length in seconds.
        sample_rate: Preferred sample rate; auto-detected when None.
        channels: Preferred channel count; auto-detected when None.
        device: sounddevice device index; None = system default input.
        progress_callback: Optional callable(elapsed_seconds), invoked from
            the audio thread — the caller must marshal to the UI thread.

    Returns:
        (samples, actual_sample_rate) where samples is 1-D mono float64.

    Raises:
        RuntimeError: If sounddevice is missing, no device works, or the
            captured signal is essentially silence.
    """
    if not SOUNDDEVICE_AVAILABLE:
        raise RuntimeError(
            "sounddevice is not installed. Install it with: pip install sounddevice"
        )

    # Validate/auto-detect a working configuration.
    if sample_rate is not None and channels is not None:
        try:
            sd.check_input_settings(
                device=device, samplerate=sample_rate, channels=channels,
                dtype="float32",
            )
            rate, ch = sample_rate, channels
        except Exception:
            rate, ch = _probe_settings(device)
    else:
        rate, ch = _probe_settings(device)

    recorded_chunks: list[np.ndarray] = []

    def _callback(indata, frames, time_info, status):
        recorded_chunks.append(indata.copy())
        if progress_callback is not None:
            elapsed = sum(c.shape[0] for c in recorded_chunks) / rate
            try:
                progress_callback(elapsed)
            except Exception:
                pass

    try:
        with sd.InputStream(
            device=device,
            samplerate=rate,
            channels=ch,
            dtype="float32",
            callback=_callback,
        ):
            sd.sleep(int(duration * 1000))
    except Exception as exc:
        raise RuntimeError(
            f"Recording failed: {exc}\n"
            "Check that the microphone is connected and not in use by "
            "another application."
        ) from exc

    if not recorded_chunks:
        raise RuntimeError("No audio was captured from the microphone.")

    samples = np.concatenate(recorded_chunks, axis=0)
    if samples.ndim > 1:
        samples = samples.mean(axis=1)
    samples = samples.astype(np.float64)
    samples = samples - float(np.mean(samples))

    peak = float(np.max(np.abs(samples))) if samples.size else 0.0
    if peak < 1e-5:
        raise RuntimeError(
            "The recording is silent. Check the microphone volume in "
            "Windows sound settings, or select a different input device."
        )

    return samples, rate


class LevelMonitor:
    """Live input-level monitor for setting the playback volume before a measurement.

    Plays *stimulus* on a loop through the speakers while continuously
    measuring the microphone input level, so the user can adjust the system
    volume until the level is in the optimal range. Peak and RMS levels (in
    dBFS) are updated in real time and can be polled from the GUI thread.
    """

    def __init__(
        self,
        stimulus: np.ndarray,
        input_device: int | None = None,
        output_device: int | None = None,
    ):
        self._stim = np.asarray(stimulus, dtype="float32").reshape(-1)
        self._pos = 0
        self._input_device = input_device
        self._output_device = output_device
        self.peak_db = -120.0
        self.rms_db = -120.0
        self._stream = None
        self._running = False
        self.sample_rate: int | None = None

    def _callback(self, indata, outdata, frames, time_info, status):
        # The callback runs on a PortAudio thread and can still fire while the
        # stream is being torn down — once disarmed it only outputs silence.
        if not self._running:
            outdata.fill(0.0)
            return

        # Fill the output with the next chunk of the looping stimulus.
        stim = self._stim
        n = frames
        if len(stim) == 0:
            outdata.fill(0.0)
        else:
            end = self._pos + n
            if end <= len(stim):
                chunk = stim[self._pos:end]
                self._pos = end % len(stim)
            else:
                first = stim[self._pos:]
                rem = n - len(first)
                chunk = np.concatenate([first, stim[:rem]])
                self._pos = rem
            outdata[:, 0] = chunk

        # Measure the microphone input level.
        x = indata[:, 0].astype(np.float64)
        if x.size:
            peak = float(np.max(np.abs(x)))
            rms = float(np.sqrt(np.mean(x * x)))
            self.peak_db = 20.0 * np.log10(peak) if peak > 1e-9 else -120.0
            self.rms_db = 20.0 * np.log10(rms) if rms > 1e-9 else -120.0

    def start(self) -> None:
        """Open the duplex stream and begin playing/monitoring."""
        if not SOUNDDEVICE_AVAILABLE:
            raise RuntimeError("sounddevice is not installed.")
        rate, _ = _probe_settings(self._input_device)
        self.sample_rate = rate
        device = None
        if self._input_device is not None or self._output_device is not None:
            device = (self._input_device, self._output_device)
        self._stream = sd.Stream(
            samplerate=rate, channels=1, dtype="float32",
            device=device, callback=self._callback,
        )
        self._running = True
        self._stream.start()

    def stop(self) -> None:
        """Stop and close the stream (safe to call multiple times).

        Returns only once the device is fully released, so the caller can
        open a new stream (a measurement) straight afterwards: the callback
        is disarmed first, then the stream is stopped and closed, then a
        short settle delay gives the audio backend time to let go.
        """
        self._running = False
        stream, self._stream = self._stream, None
        if stream is not None:
            try:
                stream.stop()
                stream.close()
            except Exception:
                pass
            time.sleep(0.15)


def play_and_record(
    stimulus: np.ndarray,
    input_device: int | None = None,
    output_device: int | None = None,
) -> tuple[np.ndarray, np.ndarray, int]:
    """Play *stimulus* through the speakers while recording the microphone.

    Both streams run simultaneously (sounddevice.playrec), so the recording
    is time-aligned with the played stimulus. The stimulus is resampled in
    time only implicitly — it is generated at the probed sample rate by the
    caller — so the returned sample rate must be used to generate it.

    Args:
        stimulus: Mono stimulus samples (float64) to play, generated at the
            sample rate returned by this function (call with the probed rate).
        input_device: sounddevice input index; None = default microphone.
        output_device: sounddevice output index; None = default speakers.

    Returns:
        (recording, stimulus, sample_rate) — the mono microphone recording
        (DC-removed float64), the stimulus actually played, and the sample
        rate used for both.

    Raises:
        RuntimeError: If sounddevice is missing, playback/recording fails,
            or the captured signal is essentially silence.
    """
    if not SOUNDDEVICE_AVAILABLE:
        raise RuntimeError(
            "sounddevice is not installed. Install it with: pip install sounddevice"
        )

    rate, _ = _probe_settings(input_device)
    stim = np.asarray(stimulus, dtype="float32").reshape(-1, 1)
    device = None
    if input_device is not None or output_device is not None:
        device = (input_device, output_device)

    try:
        recording = sd.playrec(
            stim,
            samplerate=rate,
            channels=1,
            dtype="float32",
            device=device,
        )
        sd.wait()
    except Exception as exc:
        raise RuntimeError(
            f"Measurement failed: {exc}\n"
            "Check that both the microphone and the speakers are available "
            "and not in use by another application."
        ) from exc

    rec = np.asarray(recording).reshape(-1).astype(np.float64)
    rec = rec - float(np.mean(rec))

    peak = float(np.max(np.abs(rec))) if rec.size else 0.0
    if peak < 1e-5:
        raise RuntimeError(
            "The recording is silent. Increase the system volume and make "
            "sure the microphone can hear the speakers, then try again."
        )

    return rec, stim.reshape(-1).astype(np.float64), rate
