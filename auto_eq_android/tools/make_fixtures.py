"""Referentni rezultati iz desktop (Python) DSP-a za proveru Kotlin porta.

Svi ulazni signali su deterministički (LCG generator + IIR filtar) i Kotlin test ih
pravi na isti način, pa se porede samo izlazi: krive odziva, korekcije i izvozni tekst.

Pokretanje (iz foldera auto_eq_android):
    ../auto_eq/.venv/bin/python tools/make_fixtures.py
Izlaz: dsp/src/test/resources/fixtures.json
"""
import json
import os
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "..", "auto_eq"))

from auto_eq import dsp, eq_export  # noqa: E402

OUT = os.path.join(HERE, "..", "dsp", "src", "test", "resources", "fixtures.json")


# ---------- deterministički signali (isti algoritam je u Kotlin testu) ----------
def lcg_noise(n, seed):
    """Numerical Recipes LCG → uniformni šum u [-1, 1)."""
    out = np.empty(n)
    x = seed & 0xFFFFFFFF
    for i in range(n):
        x = (1664525 * x + 1013904223) & 0xFFFFFFFF
        out[i] = 2.0 * (x / 4294967296.0) - 1.0
    return out


def iir(x, a=0.7):
    """y(n) = x(n) + a·y(n−1) — sistem sa poznatim odzivom iz rada (pogl. 4.1)."""
    y = np.empty_like(x)
    prev = 0.0
    for i, v in enumerate(x):
        prev = v + a * prev
        y[i] = prev
    return y


def theory_db(bands, fs, a=0.7):
    w = 2 * np.pi * bands / fs
    h = 1.0 / np.abs(1.0 - a * np.exp(-1j * w))
    db = 20 * np.log10(h)
    return db - db.mean()


def lst(a):
    return [float(v) for v in np.asarray(a, dtype=np.float64)]


fx = {}
SR = 48000

# ---------- A) svip kroz poznati sistem ----------
sweep = dsp.generate_sweep(3.0, SR)
inv = dsp.sweep_inverse_filter(sweep, SR)
DELAY, TAIL = 2000, 24000
rec_sweep = iir(np.concatenate([np.zeros(DELAY), sweep, np.zeros(TAIL)]))
idx = [0, 1, 7, 100, 959, 1000, 47999, 100000, 143000, 143999]
sw = {"sr": SR, "duration": 3.0, "delay": DELAY, "tail": TAIL,
      "idx": idx, "sweep": lst(sweep[idx]), "inverse": lst(inv[idx]), "length": len(sweep)}
for nb in (31, 10):
    bands, sys_db = dsp.measure_system_response_sweep(rec_sweep, sweep, SR, n_bands=nb)
    th = theory_db(bands, SR)
    sw[f"bands{nb}"] = lst(bands)
    sw[f"system{nb}"] = lst(sys_db)
    sw[f"theory{nb}"] = lst(th)
    sw[f"mean_abs_err{nb}"] = float(np.mean(np.abs(sys_db - th)))
fx["sweep"] = sw

# ---------- B) šum kroz poznati sistem (Velč) ----------
stim = 0.5 * lcg_noise(96000, seed=12345)
rec_noise = 0.3 * iir(stim) + 0.001 * lcg_noise(96000, seed=777)
freqs, psd_db = dsp.compute_psd(stim, SR)
pidx = [0, 1, 9, 100, 511, 1000, 2046]
pn = {"sr": SR, "n": 96000, "seed_stim": 12345, "seed_noise": 777,
      "psd_idx": pidx, "psd_freqs": lst(freqs[pidx]), "psd_db": lst(psd_db[pidx]),
      "psd_len": len(psd_db)}
for nb in (31, 10):
    bands, sys_db = dsp.measure_system_response(rec_noise, stim, SR, n_bands=nb)
    pn[f"system{nb}"] = lst(sys_db)
# kratak signal (< nperseg) — grana koja smanjuje segment
short = 0.5 * lcg_noise(3000, seed=4242)
f2, p2 = dsp.compute_psd(short, SR)
pn["short_n"] = 3000
pn["short_seed"] = 4242
pn["short_len"] = len(p2)
pn["short_db"] = lst(p2[[0, 5, 50, len(p2) - 1]])
pn["short_idx"] = [0, 5, 50, len(p2) - 1]
fx["noise"] = pn

# ---------- C) ciljne krive, izglađivanje, prosečenje ----------
fx["target"] = {
    "room31": lst(dsp.target_curve(dsp.ISO_31_BANDS, "room")),
    "flat31": lst(dsp.target_curve(dsp.ISO_31_BANDS, "flat")),
    "room10": lst(dsp.target_curve(dsp.ISO_10_BANDS, "room")),
}
vec31 = 10.0 * lcg_noise(31, seed=99)
vec10 = 10.0 * lcg_noise(10, seed=98)
fx["smooth"] = {"in31": lst(vec31), "out31": lst(dsp.smooth_curve(vec31, 0.8)),
                "in10": lst(vec10), "out10": lst(dsp.smooth_curve(vec10, 0.8)),
                "out31_s2": lst(dsp.smooth_curve(vec31, 2.0))}
c1, c2, c3 = (lcg_noise(31, seed=s) for s in (1, 2, 3))
fx["average"] = {"in": [lst(c1), lst(c2), lst(c3)], "out": lst(dsp.average_responses([c1, c2, c3]))}

# ---------- D) korekcija: sve kombinacije opcija ----------
system31 = np.array(fx["sweep"]["system31"])
system10 = np.array(fx["sweep"]["system10"])
cases = []
for nb, system, bands in ((31, system31, dsp.ISO_31_BANDS), (10, system10, dsp.ISO_10_BANDS)):
    for kind in ("flat", "room"):
        for boost in (0.0, 3.0, 6.0):
            for low, high in ((20.0, 20000.0), (60.0, 20000.0), (200.0, 16000.0), (300.0, 16000.0)):
                target = dsp.target_curve(bands, kind)
                corr = dsp.build_correction_to_target(system, target, max_boost_db=boost, max_cut_db=12.0)
                corr = dsp.apply_speaker_limits(bands, corr, low_hz=low, high_hz=high, max_cut_db=12.0)
                cases.append({"bands": nb, "kind": kind, "boost": boost, "low": low, "high": high,
                              "correction": lst(corr)})
fx["correction"] = cases

# referentni režim (desktop): ref − sys, clip, izglađivanje, clip
ref = 5.0 * lcg_noise(31, seed=5)
sysr = 5.0 * lcg_noise(31, seed=6)
cr = dsp.compute_correction(ref, sysr, max_boost_db=3.0, max_cut_db=12.0)
fx["reference"] = {"ref": lst(ref), "sys": lst(sysr), "out": lst(cr)}

# ---------- E) izvozni formati — tekst mora biti identičan ----------
exports = []
for case in cases:
    if (case["kind"], case["low"]) == ("room", 200.0) or (case["kind"], case["boost"], case["low"]) == ("flat", 6.0, 20.0):
        bands = dsp.ISO_31_BANDS if case["bands"] == 31 else dsp.ISO_10_BANDS
        corr = np.array(case["correction"])
        exports.append({
            "bands": case["bands"], "kind": case["kind"], "boost": case["boost"], "low": case["low"],
            "peace": eq_export.format_peace_eq(bands, corr),
            "graphic": eq_export.format_graphic_eq(bands, corr),
            "eqmac": eq_export.format_eqmac_manual(bands, corr),
            "preamp": eq_export.compute_preamp(corr[np.abs(corr) >= 0.1]) if np.any(np.abs(corr) >= 0.1) else 0.0,
        })
fx["exports"] = exports
fx["graphic_freqs"] = [int(f) for f in eq_export.graphic_eq_frequencies()]

os.makedirs(os.path.dirname(OUT), exist_ok=True)
with open(OUT, "w") as fh:
    json.dump(fx, fh)
print(f"✓ {os.path.relpath(OUT)} — {os.path.getsize(OUT) / 1024:.0f} KB")
print(f"  svip: srednja greška 31 = {sw['mean_abs_err31']:.3f} dB, 10 = {sw['mean_abs_err10']:.3f} dB")
print(f"  korekcija: {len(cases)} kombinacija, izvoz: {len(exports)} slučajeva, GraphicEQ tačaka: {len(fx['graphic_freqs'])}")
