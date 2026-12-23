"""Export the correction curve in three formats:

* parametric (``format_peace_eq``) — the ``Preamp:`` + ``Filter N: ON PK ...``
  format used by Equalizer APO and Peace on Windows;
* GraphicEQ (``format_graphic_eq``) — the single-line ``GraphicEQ: f g; ...``
  format that Wavelet (Android) and Equalizer APO import;
* eqMac (``format_eqmac_manual``) — a readable 10-band gain list for entering
  the correction by hand into eqMac's Advanced Equalizer on macOS.

Wavelet does NOT read the parametric format, so its file must use GraphicEQ.

Note on eqMac: it has NO parametric (Filter/Q) importer — its Advanced
Equalizer is a fixed 10-band graphic EQ, and its file-import UI is unreliable
(known bugs). So the correction is delivered as a plain list of 10 gains to
type into eqMac's sliders, which is the one path that always works.
"""

import numpy as np


# Q value per band resolution per APO convention
Q_31_BAND = 4.32   # 1/3-octave
Q_10_BAND = 1.41   # 1-octave

HEADROOM_DB = 0.5  # dB of headroom subtracted from preamp

# GraphicEQ frequency grid — must match AutoEq exactly, or Wavelet rejects the
# file. AutoEq builds it as int(20 * 1.0563**i) for i in range(n), de-duplicated
# and sorted: 127 points from 20 Hz to 19871 Hz.
GRAPHIC_EQ_STEP = 1.0563

# eqMac's Advanced equalizer is a fixed 10-band, 1-octave graphic EQ. Its
# sliders sit at these standard ISO 1-octave centers, low → high. The
# correction is interpolated onto them for manual entry.
EQMAC_BANDS_HZ = np.array(
    [32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000], dtype=np.float64
)


def graphic_eq_frequencies(f_step: float = GRAPHIC_EQ_STEP) -> np.ndarray:
    """Return the fixed AutoEq / Wavelet GraphicEQ frequency grid (Hz)."""
    n = int(np.ceil(np.log(20000 / 20) / np.log(f_step)))
    freqs = 20 * f_step ** np.arange(n)
    return np.sort(np.unique(freqs.astype(int)))


def compute_preamp(gains_db: np.ndarray) -> float:
    """Compute the Preamp value so no filter exceeds 0 dBFS.

    Preamp = -(max positive gain) - HEADROOM_DB.
    Returns 0.0 if no positive gains exist (only attenuation needed).
    """
    max_positive = float(np.max(gains_db)) if np.any(gains_db > 0) else 0.0
    if max_positive <= 0.0:
        return 0.0
    return -(max_positive + HEADROOM_DB)


def format_peace_eq(
    bands: np.ndarray,
    gains_db: np.ndarray,
    min_gain_db: float = 0.1,
) -> str:
    """Generate a parametric EQ file in the AutoEq / Equalizer APO format.

    The output is the plain AutoEq "ParametricEQ.txt" format — no comment
    lines — so it imports unchanged into Equalizer APO, Peace, AutoEq and
    Wavelet (Android). Example::

        Preamp: -6.5 dB
        Filter 1: ON PK Fc 200 Hz Gain -3.20 dB Q 4.32

    Args:
        bands: ISO center frequencies in Hz.
        gains_db: Correction gains in dB, one per band.
        min_gain_db: Filters with |gain| < this value are skipped.

    Returns:
        Multi-line string ready to be written to a .txt file.
    """
    q_value = Q_31_BAND if len(bands) == 31 else Q_10_BAND

    active_gains = gains_db[np.abs(gains_db) >= min_gain_db]
    preamp = compute_preamp(active_gains) if len(active_gains) > 0 else 0.0

    # No blank lines: some importers (e.g. Wavelet on Android) reject a file
    # with an empty line between the Preamp and the filters.
    lines = [f"Preamp: {preamp:.1f} dB"]

    filter_index = 1
    for freq, gain in zip(bands, gains_db):
        if abs(gain) < min_gain_db:
            continue
        lines.append(
            f"Filter {filter_index}: ON PK Fc {int(round(freq))} Hz "
            f"Gain {gain:.1f} dB Q {q_value:.2f}"
        )
        filter_index += 1

    return "\n".join(lines) + "\n"


def format_graphic_eq(bands: np.ndarray, gains_db: np.ndarray) -> str:
    """Generate a one-line GraphicEQ string for Wavelet / Equalizer APO.

    The correction is interpolated (in log-frequency space) onto the fixed
    AutoEq frequency grid, then shifted so its peak sits at 0 dB — GraphicEQ
    has no separate preamp line, so making the curve all-cuts prevents
    clipping (Wavelet re-normalizes loudness on top of this). Example::

        GraphicEQ: 20 -3.1; 21 -3.0; 22 -2.9; ...

    Args:
        bands: ISO center frequencies in Hz.
        gains_db: Correction gains in dB, one per band.

    Returns:
        Single ``GraphicEQ: ...`` line terminated by a newline.
    """
    freqs = graphic_eq_frequencies()
    gains = np.interp(np.log10(freqs), np.log10(bands), gains_db)
    gains = gains - float(np.max(gains))  # bake in preamp: peak at 0 dB
    pairs = "; ".join(f"{int(f)} {g:.1f}" for f, g in zip(freqs, gains))
    return "GraphicEQ: " + pairs + "\n"


def _eqmac_band_label(freq_hz: float) -> str:
    """Human label for an eqMac slider frequency, e.g. 1000 -> '1 kHz'."""
    if freq_hz >= 1000:
        khz = freq_hz / 1000
        return (f"{khz:.0f} kHz" if khz == int(khz) else f"{khz:.1f} kHz")
    return f"{int(freq_hz)} Hz"


def format_eqmac_manual(
    bands: np.ndarray,
    gains_db: np.ndarray,
    name: str = "AutoEQ Correction",
) -> str:
    """Generate a readable 10-band gain list for eqMac's Advanced Equalizer.

    eqMac has no parametric (Filter/Q) importer — its Advanced Equalizer is a
    fixed 10-band graphic EQ, and its file-import UI is unreliable — so the
    correction is delivered as a plain list of gains to type into the 10
    sliders by hand, which always works. The correction is interpolated (in
    log-frequency space) onto eqMac's 10 fixed 1-octave bands. Example::

        # eqMac — Advanced Equalizer (10 bands)
        # AutoEQ Correction — enter these gains on the sliders:
        #    32 Hz   -12.0 dB
        #    64 Hz    -9.9 dB
        #   ...

    Args:
        bands: ISO center frequencies in Hz (must be ascending).
        gains_db: Correction gains in dB, one per band.
        name: Preset name (shown in the header comment only).

    Returns:
        A multi-line text block terminated by a newline.
    """
    band_gains = np.interp(np.log10(EQMAC_BANDS_HZ), np.log10(bands), gains_db)
    lines = [
        "# eqMac — Advanced Equalizer (10 bands)",
        f"# {name} — enter these gains on the sliders by hand:",
    ]
    for freq, gain in zip(EQMAC_BANDS_HZ, band_gains):
        lines.append(f"{_eqmac_band_label(freq):>8}   {gain:+5.1f} dB")
    return "\n".join(lines) + "\n"


def export_to_file(
    path: str,
    bands: np.ndarray,
    gains_db: np.ndarray,
    fmt: str = "parametric",
    name: str = "AutoEQ Correction",
) -> str:
    """Write the EQ file to *path* and return the generated content.

    Args:
        path: Destination file path (e.g. 'output/correction.txt').
        bands: ISO center frequencies in Hz.
        gains_db: Correction gains in dB.
        fmt: "parametric" (Peace / Equalizer APO), "graphic" (Wavelet) or
            "eqmac" (readable 10-band list for eqMac's Advanced Equalizer).
        name: Preset name (used by the eqMac list header).

    Returns:
        The text content that was written.
    """
    if fmt == "graphic":
        content = format_graphic_eq(bands, gains_db)
    elif fmt == "eqmac":
        content = format_eqmac_manual(bands, gains_db, name=name)
    else:
        content = format_peace_eq(bands, gains_db)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(content)
    return content
