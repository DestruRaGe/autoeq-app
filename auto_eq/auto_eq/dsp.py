"""DSP utilities: Welch PSD, interpolation onto ISO bands, smoothing."""

import numpy as np
from scipy.signal import welch
from scipy.ndimage import gaussian_filter1d

# ISO 1/3-octave center frequencies (31 bands)
ISO_31_BANDS = np.array([
    20, 25, 31.5, 40, 50, 63, 80, 100, 125, 160,
    200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600,
    2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 20000,
], dtype=np.float64)

# ISO 1-octave center frequencies (10 bands)
ISO_10_BANDS = np.array([
    31.5, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000,
], dtype=np.float64)


def compute_psd(
    samples: np.ndarray,
    sample_rate: int,
    nperseg: int = 4096,
) -> tuple[np.ndarray, np.ndarray]:
    """Compute the power spectral density using Welch's method.

    Args:
        samples: 1-D float64 audio signal.
        sample_rate: Sample rate in Hz.
        nperseg: FFT window length (samples per segment).

    Returns:
        (frequencies, psd_db) — both 1-D float64 arrays.
        psd_db is in dB (10 * log10(PSD)), NaN-safe.
    """
    if len(samples) < nperseg:
        nperseg = max(64, len(samples))

    freqs, psd = welch(samples, fs=sample_rate, window="hann", nperseg=nperseg)

    # Avoid log of zero
    psd = np.where(psd <= 0, np.finfo(float).tiny, psd)
    psd_db = 10.0 * np.log10(psd)

    # Drop DC bin (freq = 0)
    mask = freqs > 0
    return freqs[mask], psd_db[mask]


def interpolate_to_bands(
    freqs: np.ndarray,
    psd_db: np.ndarray,
    bands: np.ndarray,
) -> np.ndarray:
    """Interpolate a PSD curve onto specified ISO center frequencies.

    Interpolation is performed in log10(frequency) space.

    Args:
        freqs: Frequency axis from compute_psd (must be > 0).
        psd_db: dB PSD values matching freqs.
        bands: Target ISO center frequencies in Hz.

    Returns:
        1-D array of dB values at each band center, same length as *bands*.
    """
    log_freqs = np.log10(freqs)
    log_bands = np.log10(bands)
    return np.interp(log_bands, log_freqs, psd_db)


def smooth_curve(values: np.ndarray, sigma: float = 0.8) -> np.ndarray:
    """Apply a Gaussian filter to a 1-D array of band gains.

    Args:
        values: Input gains in dB per band.
        sigma: Standard deviation for Gaussian kernel (in band units).

    Returns:
        Smoothed gains array of same length.
    """
    return gaussian_filter1d(values, sigma=sigma)


def compute_correction(
    ref_db: np.ndarray,
    sys_db: np.ndarray,
    max_boost_db: float = 6.0,
    max_cut_db: float = 12.0,
) -> np.ndarray:
    """Compute the EQ correction curve as ref - sys, with asymmetric limits.

    H_eq(f) = H_ref(f) / H_sys(f)  →  in dB: ref_db - sys_db.

    Boosts (positive gains) and cuts (negative gains) are limited separately:
    cuts may be large (to tame peaks), but boosts are kept small, because
    boosting frequencies the speaker barely reproduces (the band extremes)
    forces a large negative Preamp and makes the output very quiet.

    Args:
        ref_db: Reference system response in dB per band.
        sys_db: Target system response in dB per band.
        max_boost_db: Maximum positive gain in dB (small, e.g. 0–6).
        max_cut_db: Maximum cut depth in dB (may be larger, e.g. 12).

    Returns:
        Correction gains in dB, clipped to [-max_cut_db, +max_boost_db].
    """
    correction = ref_db - sys_db
    correction = np.nan_to_num(correction, nan=0.0, posinf=0.0, neginf=0.0)
    return np.clip(correction, -max_cut_db, max_boost_db)


def get_band_psd(
    samples: np.ndarray,
    sample_rate: int,
    n_bands: int = 31,
) -> tuple[np.ndarray, np.ndarray]:
    """Compute PSD and interpolate onto ISO bands for display.

    Returns:
        (bands, psd_db_per_band)
    """
    bands = ISO_31_BANDS if n_bands == 31 else ISO_10_BANDS
    freqs, psd_db = compute_psd(samples, sample_rate)
    band_psd = interpolate_to_bands(freqs, psd_db, bands)
    return bands, band_psd


# ----------------------------------------------------------------------
# Pink-noise stimulus + target-curve based measurement
# ----------------------------------------------------------------------

def generate_pink_noise(
    duration: float,
    sample_rate: int,
    seed: int | None = None,
) -> np.ndarray:
    """Generate pink noise (equal energy per octave) of *duration* seconds.

    Pink noise has power spectral density proportional to 1/f, i.e. an
    amplitude spectrum proportional to 1/sqrt(f). It is produced here by
    shaping the spectrum of white noise in the frequency domain, which
    yields an accurate 1/f slope across the whole audible range.

    Args:
        duration: Length of the signal in seconds.
        sample_rate: Sample rate in Hz.
        seed: Optional RNG seed for reproducibility.

    Returns:
        1-D float64 array normalized to a peak of 0.5 (−6 dBFS headroom).
    """
    n = max(64, int(duration * sample_rate))
    rng = np.random.default_rng(seed)
    white = rng.standard_normal(n)

    spectrum = np.fft.rfft(white)
    freqs = np.fft.rfftfreq(n, d=1.0 / sample_rate)

    scale = np.ones_like(freqs)
    scale[1:] = 1.0 / np.sqrt(freqs[1:])  # amplitude ∝ 1/sqrt(f)
    scale[0] = 0.0                        # drop DC

    pink = np.fft.irfft(spectrum * scale, n=n)
    peak = float(np.max(np.abs(pink))) if pink.size else 0.0
    if peak > 0:
        pink = pink / peak * 0.5
    return pink.astype(np.float64)


def measure_system_response(
    recording: np.ndarray,
    stimulus: np.ndarray,
    sample_rate: int,
    n_bands: int = 31,
) -> tuple[np.ndarray, np.ndarray]:
    """Estimate a system's magnitude response from a known-stimulus recording.

    The recorded signal has a spectrum equal to the stimulus spectrum shaped
    by the system (speaker + room + microphone). Subtracting the known
    stimulus PSD (in dB) from the recorded PSD removes the stimulus colour,
    leaving the system's relative magnitude response:

        system_db(f) = recorded_db(f) − stimulus_db(f)

    The result is normalized to zero mean, so only the shape (not the
    absolute level) is retained.

    Args:
        recording: Microphone recording of the played stimulus (mono float64).
        stimulus: The exact stimulus samples that were played (mono float64).
        sample_rate: Sample rate in Hz (same for both signals).
        n_bands: 10 or 31 ISO bands.

    Returns:
        (bands, system_db) — ISO band centers and the zero-mean relative
        magnitude response in dB.
    """
    bands = ISO_31_BANDS if n_bands == 31 else ISO_10_BANDS

    rec_freqs, rec_db = compute_psd(recording, sample_rate)
    stim_freqs, stim_db = compute_psd(stimulus, sample_rate)

    rec_band = interpolate_to_bands(rec_freqs, rec_db, bands)
    stim_band = interpolate_to_bands(stim_freqs, stim_db, bands)

    system_db = rec_band - stim_band
    system_db = np.nan_to_num(system_db, nan=0.0, posinf=0.0, neginf=0.0)
    system_db = system_db - float(np.mean(system_db))  # relative to its mean
    return bands, system_db


def target_curve(
    bands: np.ndarray,
    kind: str = "flat",
    tilt_db_per_octave: float = 1.0,
    pivot_hz: float = 1000.0,
) -> np.ndarray:
    """Return the desired target response (in dB) at each ISO band center.

    Args:
        bands: ISO center frequencies in Hz.
        kind: "flat" for a perfectly flat target (0 dB everywhere), or
            "room" for a gently downward-tilted target — the loudspeaker
            in-room analogue of the Harman headphone curve (bass slightly
            lifted, treble slightly lowered).
        tilt_db_per_octave: Slope magnitude for the "room" target.
        pivot_hz: Frequency held at 0 dB for the "room" target.

    Returns:
        1-D array of target dB values, one per band, zero-mean.
    """
    bands = np.asarray(bands, dtype=np.float64)
    if kind == "room":
        octaves = np.log2(bands / pivot_hz)
        target = -tilt_db_per_octave * octaves
    else:  # flat
        target = np.zeros_like(bands)
    return target - float(np.mean(target))


# The sweep deliberately extends beyond the 20 Hz–20 kHz analysis range: the
# fade-in/out and the deconvolution are unreliable at the very edges of the
# swept band, so those edges are kept outside the range we actually measure.
SWEEP_F_START = 10.0


def sweep_f_end(sample_rate: int) -> float:
    """Highest sweep frequency for a given sample rate (just under Nyquist)."""
    return 0.98 * sample_rate / 2.0


def generate_sweep(
    duration: float,
    sample_rate: int,
    f_start: float = SWEEP_F_START,
    f_end: float | None = None,
    amplitude: float = 0.5,
    fade_in: float = 0.02,
    fade_out: float = 0.005,
) -> np.ndarray:
    """Generate an exponential (logarithmic) sine sweep — the Farina stimulus.

    The instantaneous frequency rises exponentially from *f_start* to
    *f_end*, so the signal spends equal time in each octave. Because all of
    the energy is concentrated at one frequency at a time, a sweep achieves a
    far better signal-to-noise ratio than noise of the same peak level, and
    (after deconvolution) lets harmonic distortion be separated from the
    linear response.

    Args:
        duration: Sweep length in seconds.
        sample_rate: Sample rate in Hz.
        f_start: Start frequency in Hz (below the analysis range on purpose).
        f_end: End frequency in Hz; defaults to just under Nyquist.
        amplitude: Peak amplitude (0.5 leaves −6 dBFS headroom).
        fade_in: Fade-in length in seconds (affects only the lowest octave).
        fade_out: Fade-out length in seconds; kept short so it does not eat
            into the top of the audible range.

    Returns:
        1-D float64 array containing the sweep.
    """
    if f_end is None:
        f_end = sweep_f_end(sample_rate)
    f_end = min(f_end, sweep_f_end(sample_rate))

    n = max(64, int(duration * sample_rate))
    t = np.arange(n) / sample_rate
    total = n / sample_rate
    ratio = np.log(f_end / f_start)

    phase = 2.0 * np.pi * f_start * total / ratio * np.expm1(t * ratio / total)
    x = np.sin(phase)

    n_in = int(fade_in * sample_rate)
    if n_in > 0 and n_in < n:
        x[:n_in] *= np.hanning(2 * n_in)[:n_in]
    n_out = int(fade_out * sample_rate)
    if n_out > 0 and n_out < n:
        x[-n_out:] *= np.hanning(2 * n_out)[n_out:]

    return (amplitude * x).astype(np.float64)


def sweep_inverse_filter(
    sweep: np.ndarray,
    sample_rate: int,
    f_start: float = SWEEP_F_START,
    f_end: float | None = None,
) -> np.ndarray:
    """Build the inverse filter that deconvolves an exponential sine sweep.

    The filter is the time-reversed sweep with an exponential amplitude
    envelope that compensates the sweep's −3 dB/octave (pink) spectrum, so
    that convolving the sweep with this filter yields (approximately) a unit
    impulse with a flat magnitude spectrum.

    Args:
        sweep: The sweep produced by generate_sweep.
        sample_rate: Sample rate in Hz.
        f_start: Start frequency used to generate the sweep.
        f_end: End frequency used to generate the sweep.

    Returns:
        1-D float64 inverse filter, same length as *sweep*.
    """
    if f_end is None:
        f_end = sweep_f_end(sample_rate)
    n = len(sweep)
    total = n / sample_rate
    ratio = np.log(f_end / f_start)
    t = np.arange(n) / sample_rate
    return (sweep[::-1] * np.exp(-t * ratio / total)).astype(np.float64)


def deconvolve_sweep(
    recording: np.ndarray,
    sweep: np.ndarray,
    sample_rate: int,
    f_start: float = SWEEP_F_START,
    f_end: float | None = None,
) -> np.ndarray:
    """Deconvolve a sweep recording into the system's impulse response.

    Convolution is performed in the frequency domain for speed. In the
    resulting sequence the linear impulse response appears as the main peak,
    while harmonic distortion products appear *before* it — which is exactly
    why the sweep method can separate distortion from the linear response.

    Args:
        recording: Microphone recording of the played sweep.
        sweep: The sweep that was played.
        sample_rate: Sample rate in Hz.
        f_start: Start frequency of the sweep.
        f_end: End frequency of the sweep.

    Returns:
        1-D float64 impulse response (unnormalized).
    """
    inverse = sweep_inverse_filter(sweep, sample_rate, f_start, f_end)
    n = len(recording) + len(inverse) - 1
    nfft = 1 << int(np.ceil(np.log2(n)))
    spectrum = np.fft.rfft(recording, nfft) * np.fft.rfft(inverse, nfft)
    return np.fft.irfft(spectrum, nfft)


def measure_system_response_sweep(
    recording: np.ndarray,
    sweep: np.ndarray,
    sample_rate: int,
    n_bands: int = 31,
    f_start: float = SWEEP_F_START,
    f_end: float | None = None,
    pre_ms: float = 5.0,
    post_ms: float = 300.0,
) -> tuple[np.ndarray, np.ndarray]:
    """Measure a system's magnitude response from a sweep recording.

    The recording is deconvolved into an impulse response, a window is placed
    around the main peak (which also removes the harmonic-distortion products
    that precede it, and makes the measurement immune to the unknown
    playback/recording latency), and the windowed impulse response is
    transformed back to the frequency domain.

    Args:
        recording: Microphone recording of the played sweep.
        sweep: The sweep that was played.
        sample_rate: Sample rate in Hz.
        n_bands: 10 or 31 ISO bands.
        f_start: Start frequency of the sweep.
        f_end: End frequency of the sweep.
        pre_ms: Milliseconds kept before the impulse peak.
        post_ms: Milliseconds kept after the peak (room decay).

    Returns:
        (bands, system_db) — ISO band centers and the zero-mean relative
        magnitude response in dB.
    """
    bands = ISO_31_BANDS if n_bands == 31 else ISO_10_BANDS

    ir = deconvolve_sweep(recording, sweep, sample_rate, f_start, f_end)
    peak = int(np.argmax(np.abs(ir)))

    pre = int(pre_ms * 1e-3 * sample_rate)
    post = int(post_ms * 1e-3 * sample_rate)
    start = max(0, peak - pre)
    stop = min(len(ir), peak + post)
    segment = ir[start:stop].copy()

    # Fade the tail so truncation does not smear the spectrum.
    n_fade = max(16, int(0.25 * len(segment)))
    if n_fade < len(segment):
        segment[-n_fade:] *= np.hanning(2 * n_fade)[n_fade:]

    nfft = 1 << int(np.ceil(np.log2(max(1024, len(segment)))))
    spectrum = np.fft.rfft(segment, nfft)
    freqs = np.fft.rfftfreq(nfft, d=1.0 / sample_rate)

    magnitude = np.abs(spectrum)
    magnitude = np.where(magnitude <= 0, np.finfo(float).tiny, magnitude)
    mag_db = 20.0 * np.log10(magnitude)

    valid = freqs > 0
    system_db = interpolate_to_bands(freqs[valid], mag_db[valid], bands)
    system_db = np.nan_to_num(system_db, nan=0.0, posinf=0.0, neginf=0.0)
    return bands, system_db - float(np.mean(system_db))


def average_responses(curves: list[np.ndarray]) -> np.ndarray:
    """Average several measured response curves to reduce measurement noise.

    Repeating a measurement and averaging the resulting curves lowers the
    variance of the estimate without changing the stimulus or its length.

    Args:
        curves: List of equal-length per-band response arrays in dB.

    Returns:
        The element-wise mean, re-centered to zero mean.
    """
    if not curves:
        raise ValueError("No measurements to average.")
    stacked = np.vstack([np.asarray(c, dtype=np.float64) for c in curves])
    mean_curve = stacked.mean(axis=0)
    return mean_curve - float(np.mean(mean_curve))


# Usable frequency range per speaker type. Correcting outside this range is
# pointless (the driver cannot reproduce it) and boosting below the low limit
# drives a small cone past its excursion limit, causing buzzing and distortion.
SPEAKER_PROFILES = {
    "full": {
        "label": "Has subwoofer / full-range woofer",
        "low_hz": 20.0,
        "high_hz": 20000.0,
    },
    "bookshelf": {
        "label": "Small woofer (bookshelf / desktop)",
        "low_hz": 60.0,
        "high_hz": 20000.0,
    },
    "small": {
        "label": "No woofer (monitor / laptop built-in)",
        "low_hz": 200.0,
        "high_hz": 16000.0,
    },
    "tiny": {
        "label": "Very small / still buzzing (phone, thin monitor)",
        "low_hz": 300.0,
        "high_hz": 16000.0,
    },
}


def apply_speaker_limits(
    bands: np.ndarray,
    correction: np.ndarray,
    low_hz: float = 20.0,
    high_hz: float = 20000.0,
    rolloff_db_per_octave: float = 6.0,
    max_cut_db: float = 12.0,
) -> np.ndarray:
    """Restrict a correction to the frequency range the speaker can reproduce.

    Below *low_hz* the driver cannot move enough air: boosting there produces
    excessive cone excursion, audible buzzing and distortion rather than bass.
    Such bands therefore get no boost at all, plus a progressive roll-off
    (*rolloff_db_per_octave* per octave below the limit) that removes energy
    the speaker cannot use, relieving the driver and freeing headroom.

    Above *high_hz* boosting is likewise suppressed, since the tweeter (or a
    full-range driver) rolls off there and boosting only adds harshness.

    Args:
        bands: ISO center frequencies in Hz.
        correction: Correction gains in dB, one per band.
        low_hz: Lowest frequency the speaker usefully reproduces.
        high_hz: Highest frequency the speaker usefully reproduces.
        rolloff_db_per_octave: Cut slope applied below *low_hz*.
        max_cut_db: Maximum cut depth in dB.

    Returns:
        A new correction array limited to the speaker's usable range.
    """
    bands = np.asarray(bands, dtype=np.float64)
    out = np.asarray(correction, dtype=np.float64).copy()

    below = bands < low_hz
    if np.any(below):
        octaves_below = np.log2(low_hz / bands[below])
        rolloff = -rolloff_db_per_octave * octaves_below
        # no boost below the limit, then roll off further the lower we go
        out[below] = np.minimum(out[below], 0.0) + rolloff
        out[below] = np.maximum(out[below], -max_cut_db)

    above = bands > high_hz
    if np.any(above):
        out[above] = np.minimum(out[above], 0.0)

    return out


def build_correction_to_target(
    system_db: np.ndarray,
    target_db: np.ndarray,
    max_boost_db: float = 6.0,
    max_cut_db: float = 12.0,
    smooth_sigma: float = 0.8,
) -> np.ndarray:
    """Compute correction that shapes a measured system toward a target curve.

        correction(f) = target(f) − system(f)

    Boosts and cuts are limited separately (see compute_correction): cuts may
    be deep to tame peaks, but boosts are kept small so the required Preamp
    (and thus the loss of loudness) stays modest. Setting max_boost_db = 0
    gives a cuts-only correction, whose Preamp is ~0 dB (loudest output).

    Args:
        system_db: Measured relative system response per band (see
            measure_system_response).
        target_db: Desired target response per band (see target_curve).
        max_boost_db: Maximum positive gain in dB (0 = cuts only).
        max_cut_db: Maximum cut depth in dB.
        smooth_sigma: Gaussian smoothing sigma in band units.

    Returns:
        Correction gains in dB, one per band.
    """
    correction = target_db - system_db
    correction = np.nan_to_num(correction, nan=0.0, posinf=0.0, neginf=0.0)
    correction = smooth_curve(correction, sigma=smooth_sigma)
    return np.clip(correction, -max_cut_db, max_boost_db)
