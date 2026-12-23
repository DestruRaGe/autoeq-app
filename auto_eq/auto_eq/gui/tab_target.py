"""Tab 2 — Target system: measure it with a known test signal (sweep or pink
noise), then correct it either toward a target curve (Flat / Room) or toward a
saved reference profile.
"""

import json
import os
import threading
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

import numpy as np

from auto_eq.audio_capture import LevelMonitor, play_and_record
from auto_eq.dsp import (
    ISO_10_BANDS,
    ISO_31_BANDS,
    SPEAKER_PROFILES,
    apply_speaker_limits,
    average_responses,
    build_correction_to_target,
    compute_correction,
    compute_psd,
    generate_pink_noise,
    generate_sweep,
    get_band_psd,
    interpolate_to_bands,
    measure_system_response,
    measure_system_response_sweep,
    smooth_curve,
    target_curve,
)
from auto_eq.gui.paths import profiles_dir
from auto_eq.gui.recorder_widget import RecorderFrame
from auto_eq.gui.ui_thread import UiDispatcher
from auto_eq.gui.plot_helpers import (
    COLOR_CORRECTION,
    COLOR_REF,
    COLOR_SYS,
    add_legend,
    embed_figure,
    make_ax,
    make_figure,
    plot_response,
    style_ax,
)

class TargetTab(ttk.Frame):
    """Tab 2: measure/record the target system and compute the correction."""

    def __init__(self, parent: ttk.Notebook, shared_state: dict):
        super().__init__(parent)
        self._state = shared_state
        self._samples: np.ndarray | None = None   # last recording/loaded audio
        self._rate: int = 44100
        self._measuring = False
        self._monitor: LevelMonitor | None = None  # live level check
        self._monitoring = False
        self._measurements: list = []        # [(recording, stimulus, rate), ...]
        self._stimulus_kind: str | None = None

        self._build_ui()
        self._ui = UiDispatcher(self)   # measurement thread → main thread

    # ------------------------------------------------------------------
    # UI construction
    # ------------------------------------------------------------------

    def _build_ui(self) -> None:
        self.columnconfigure(0, weight=1)
        self.rowconfigure(3, weight=1)

        # ── Measurement with a known test signal ──────────────────────
        meas = ttk.LabelFrame(self, text="Measure Target System", padding=8)
        meas.grid(row=0, column=0, sticky="ew", padx=10, pady=(10, 4))
        meas.columnconfigure(2, weight=1)

        self._measure_btn = ttk.Button(
            meas, text="Measure System ⏺", command=self._start_measure
        )
        self._measure_btn.grid(row=0, column=0, padx=(0, 6), pady=4, sticky="w")

        ttk.Label(meas, text="Microphone:").grid(row=0, column=1, sticky="e")
        self._mic_var = tk.StringVar()
        self._mic_combo = ttk.Combobox(meas, textvariable=self._mic_var, state="readonly", width=34)
        self._mic_combo.grid(row=0, column=2, padx=6, sticky="ew")
        ttk.Button(meas, text="↻", width=3, command=self._refresh_mics).grid(row=0, column=3)

        # Test-signal options
        sig = ttk.Frame(meas)
        sig.grid(row=1, column=0, columnspan=4, sticky="w", pady=(4, 0))

        ttk.Label(sig, text="Test signal:").pack(side=tk.LEFT)
        self._signal_var = tk.StringVar(value="Sweep (best in noisy rooms)")
        ttk.Combobox(sig, textvariable=self._signal_var, state="readonly", width=28,
                     values=["Sweep (best in noisy rooms)", "Pink noise"]).pack(side=tk.LEFT, padx=(4, 12))

        ttk.Label(sig, text="Length:").pack(side=tk.LEFT)
        self._duration_var = tk.IntVar(value=10)
        ttk.Combobox(sig, textvariable=self._duration_var, state="readonly", width=4,
                     values=[5, 10, 15]).pack(side=tk.LEFT, padx=(4, 2))
        ttk.Label(sig, text="s").pack(side=tk.LEFT, padx=(0, 12))

        ttk.Label(sig, text="Repeats:").pack(side=tk.LEFT)
        self._repeats_var = tk.IntVar(value=2)
        ttk.Combobox(sig, textvariable=self._repeats_var, state="readonly", width=3,
                     values=[1, 2, 3]).pack(side=tk.LEFT, padx=4)

        self._meas_status = tk.StringVar(
            value="Plays the test signal through the speakers and records it."
        )
        ttk.Label(meas, textvariable=self._meas_status, foreground="#9ca3af").grid(
            row=2, column=0, columnspan=4, sticky="w", pady=(2, 0)
        )

        # ── Live level check (set the volume before measuring) ─────────
        self._level_btn = ttk.Button(meas, text="Check Level ▶", command=self._toggle_level)
        self._level_btn.grid(row=3, column=0, padx=(0, 6), pady=(6, 2), sticky="w")

        self._meter = tk.Canvas(meas, width=260, height=20, highlightthickness=1,
                                highlightbackground="#374151", bg="#1f2937")
        self._meter.grid(row=3, column=1, columnspan=2, sticky="w", pady=(6, 2))
        self._draw_meter(-120.0)

        self._level_verdict = tk.StringVar(value="Idle")
        ttk.Label(meas, textvariable=self._level_verdict, foreground="#9ca3af").grid(
            row=4, column=0, columnspan=4, sticky="w"
        )

        # ── Fallback: load a WAV / record without a test signal ───────
        # (less accurate than "Measure System" — used mainly for reference mode)
        self._recorder = RecorderFrame(
            self, "Advanced: load a WAV file or record raw audio", on_audio=self._on_audio
        )
        self._recorder.grid(row=1, column=0, sticky="ew", padx=10, pady=4)

        # ── Correction options ────────────────────────────────────────
        opt = ttk.LabelFrame(self, text="Correction Options", padding=8)
        opt.grid(row=2, column=0, sticky="ew", padx=10, pady=4)
        opt.columnconfigure(1, weight=1)

        # Mode: target curve vs reference profile
        ttk.Label(opt, text="Correct toward:").grid(row=0, column=0, sticky="w", pady=4)
        self._mode = tk.StringVar(value="target")
        mode_frame = ttk.Frame(opt)
        mode_frame.grid(row=0, column=1, sticky="w")
        ttk.Radiobutton(mode_frame, text="Target curve", variable=self._mode,
                        value="target", command=self._on_mode).pack(side=tk.LEFT, padx=6)
        ttk.Radiobutton(mode_frame, text="Reference profile", variable=self._mode,
                        value="reference", command=self._on_mode).pack(side=tk.LEFT, padx=6)

        # Target curve chooser
        self._curve_row = ttk.Frame(opt)
        self._curve_row.grid(row=1, column=0, columnspan=2, sticky="w")
        ttk.Label(self._curve_row, text="Target curve:").pack(side=tk.LEFT, padx=(0, 6))
        self._curve_var = tk.StringVar(value="Flat (neutral)")
        ttk.Combobox(
            self._curve_row, textvariable=self._curve_var, state="readonly", width=26,
            values=["Flat (neutral)", "Room target (gentle downward tilt)"],
        ).pack(side=tk.LEFT)

        # Reference profile chooser (hidden unless reference mode)
        self._ref_row = ttk.Frame(opt)
        ttk.Button(self._ref_row, text="Load Reference Profile (JSON)",
                   command=self._load_profile).pack(side=tk.LEFT, padx=(0, 6))
        self._ref_label = tk.StringVar(value="No profile loaded")
        ttk.Label(self._ref_row, textvariable=self._ref_label, foreground="#9ca3af").pack(side=tk.LEFT)

        # Speaker type — decides the usable frequency range (see dsp.SPEAKER_PROFILES)
        ttk.Label(opt, text="Speaker type:").grid(row=2, column=0, sticky="w", pady=4)
        self._speaker_keys = list(SPEAKER_PROFILES.keys())
        self._speaker_var = tk.StringVar(value=SPEAKER_PROFILES["bookshelf"]["label"])
        speaker_combo = ttk.Combobox(
            opt, textvariable=self._speaker_var, state="readonly", width=42,
            values=[SPEAKER_PROFILES[k]["label"] for k in self._speaker_keys],
        )
        speaker_combo.grid(row=2, column=1, sticky="w")
        speaker_combo.bind("<<ComboboxSelected>>", self._on_speaker_change)

        # Manual override of the boost band — no boost is applied outside it.
        # Raise the low limit until bass buzzing stops; lower the high limit
        # until the treble stops being over-boosted.
        cutoff_row = ttk.Frame(opt)
        cutoff_row.grid(row=2, column=2, sticky="w", padx=(8, 0))
        ttk.Label(cutoff_row, text="No boost below:").pack(side=tk.LEFT)
        self._cutoff_var = tk.IntVar(value=int(SPEAKER_PROFILES["bookshelf"]["low_hz"]))
        ttk.Spinbox(cutoff_row, from_=20, to=500, increment=10,
                    textvariable=self._cutoff_var, width=5).pack(side=tk.LEFT, padx=4)
        ttk.Label(cutoff_row, text="Hz   above:").pack(side=tk.LEFT)
        self._cutoff_hi_var = tk.IntVar(value=int(SPEAKER_PROFILES["bookshelf"]["high_hz"]))
        ttk.Spinbox(cutoff_row, from_=2000, to=20000, increment=1000,
                    textvariable=self._cutoff_hi_var, width=6).pack(side=tk.LEFT, padx=4)
        ttk.Label(cutoff_row, text="Hz").pack(side=tk.LEFT)

        # Max boost (positive gains only). Cuts are always allowed up to −12 dB.
        ttk.Label(opt, text="Max boost (+):").grid(row=4, column=0, sticky="w", pady=4)
        self._max_boost = tk.IntVar(value=6)
        boost_frame = ttk.Frame(opt)
        boost_frame.grid(row=4, column=1, sticky="w")
        for val, label in ((0, "0 dB (cuts only, loudest)"), (3, "3 dB"), (6, "6 dB")):
            ttk.Radiobutton(boost_frame, text=label, variable=self._max_boost,
                            value=val).pack(side=tk.LEFT, padx=6)
        ttk.Label(opt, text="(cuts always allowed down to −12 dB)",
                  foreground="#6b7280").grid(row=4, column=2, sticky="w")

        # Band count
        ttk.Label(opt, text="Band count:").grid(row=5, column=0, sticky="w", pady=4)
        self._n_bands = tk.IntVar(value=31)
        band_frame = ttk.Frame(opt)
        band_frame.grid(row=5, column=1, sticky="w")
        for val, label in ((31, "31 bands (1/3-oct)"), (10, "10 bands (1-oct)")):
            ttk.Radiobutton(band_frame, text=label, variable=self._n_bands,
                            value=val).pack(side=tk.LEFT, padx=6)

        ttk.Button(opt, text="Compute Correction ▶", command=self._compute).grid(
            row=6, column=0, columnspan=2, pady=(8, 4)
        )
        self._corr_status = tk.StringVar(value="")
        ttk.Label(opt, textvariable=self._corr_status, foreground="#2dd4bf").grid(
            row=7, column=0, columnspan=2, sticky="w"
        )

        # ── Plot ──────────────────────────────────────────────────────
        plot_frame = ttk.LabelFrame(self, text="Measured Response, Target & Correction", padding=4)
        plot_frame.grid(row=3, column=0, sticky="nsew", padx=10, pady=(4, 10))
        plot_frame.rowconfigure(0, weight=1)
        plot_frame.columnconfigure(0, weight=1)

        self._fig = make_figure()
        self._ax = make_ax(self._fig)
        self._canvas = embed_figure(self._fig, plot_frame)

        self._refresh_mics()
        self._on_mode()

    # ------------------------------------------------------------------
    # Microphone list (for pink-noise measurement)
    # ------------------------------------------------------------------

    def _refresh_mics(self) -> None:
        from auto_eq.audio_capture import list_input_devices
        self._mics = list_input_devices()
        if not self._mics:
            self._mic_combo["values"] = ["(no input devices)"]
            self._mic_combo.current(0)
            self._measure_btn.configure(state="disabled")
            return
        labels = [
            f"{d['name']}" + ("  (default)" if d["is_default"] else "")
            for d in self._mics
        ]
        self._mic_combo["values"] = labels
        self._mic_combo.current(0)
        self._measure_btn.configure(state="normal")

    def _selected_mic(self) -> int | None:
        sel = self._mic_combo.current()
        if 0 <= sel < len(self._mics):
            return self._mics[sel]["index"]
        return None

    # ------------------------------------------------------------------
    # Live level check
    # ------------------------------------------------------------------

    def _toggle_level(self) -> None:
        if self._monitoring:
            self._stop_level()
        else:
            self._start_level()

    def _start_level(self) -> None:
        if self._measuring:
            return
        try:
            from auto_eq.audio_capture import _probe_settings
            device = self._selected_mic()
            rate, _ = _probe_settings(device)
            stimulus = generate_pink_noise(2.0, rate, seed=777)
            self._monitor = LevelMonitor(stimulus, input_device=device)
            self._monitor.start()
        except Exception as exc:
            messagebox.showerror("Level Check Error", str(exc))
            self._monitor = None
            return
        self._monitoring = True
        self._level_btn.configure(text="Stop Level Check ■")
        self._poll_level()

    def _stop_level(self) -> None:
        self._monitoring = False
        if self._monitor is not None:
            self._monitor.stop()
            self._monitor = None
        self._level_btn.configure(text="Check Level ▶")
        self._level_verdict.set("Idle")
        self._draw_meter(-120.0)

    def _poll_level(self) -> None:
        if not self._monitoring or self._monitor is None:
            return
        peak = self._monitor.peak_db
        self._draw_meter(peak)
        verdict, color = self._level_verdict_for(peak)
        self._level_verdict.set(verdict)
        # reschedule ~20 fps
        self.after(60, self._poll_level)

    @staticmethod
    def _level_verdict_for(peak_db: float) -> tuple[str, str]:
        """Return (message, color) for the current peak level in dBFS."""
        if peak_db < -40:
            return ("Too quiet — increase the system volume", "#f59e0b")
        if peak_db < -24:
            return ("A bit low — increase the volume a little", "#f59e0b")
        if peak_db <= -6:
            return (f"Good level ✓  (peak {peak_db:.0f} dBFS)", "#22c55e")
        if peak_db <= -1:
            return ("Loud — reduce the volume a little", "#f59e0b")
        return ("Too loud — clipping! decrease the volume", "#ef4444")

    def _draw_meter(self, peak_db: float) -> None:
        """Render the horizontal level meter with a green 'good' zone."""
        c = self._meter
        c.delete("all")
        w, h = 260, 20

        def x_of(db):
            db = max(-60.0, min(0.0, db))
            return int((db + 60.0) / 60.0 * w)

        # good zone -24..-6 dBFS (subtle green band)
        c.create_rectangle(x_of(-24), 0, x_of(-6), h, fill="#14532d", outline="")
        # current level fill, colored by zone
        if peak_db > -60:
            if peak_db < -24:
                color = "#f59e0b"      # amber (too quiet)
            elif peak_db <= -6:
                color = "#22c55e"      # green (good)
            else:
                color = "#ef4444"      # red (too loud)
            c.create_rectangle(0, 0, x_of(peak_db), h, fill=color, outline="")
        # marker at -6 dBFS (upper edge of good zone)
        c.create_line(x_of(-6), 0, x_of(-6), h, fill="#9ca3af")

    def _speaker_profile(self) -> dict:
        """Return the SPEAKER_PROFILES entry matching the current selection."""
        label = self._speaker_var.get()
        for key in self._speaker_keys:
            if SPEAKER_PROFILES[key]["label"] == label:
                return SPEAKER_PROFILES[key]
        return SPEAKER_PROFILES["full"]

    def _on_speaker_change(self, _event=None) -> None:
        """Preset the cutoff spinboxes when a speaker type is chosen."""
        prof = self._speaker_profile()
        self._cutoff_var.set(int(prof["low_hz"]))
        self._cutoff_hi_var.set(int(prof["high_hz"]))

    def _low_cutoff(self) -> float:
        """Current low-frequency limit (manual spinbox value wins)."""
        try:
            value = float(self._cutoff_var.get())
        except Exception:
            value = float(self._speaker_profile()["low_hz"])
        return min(max(value, 20.0), 500.0)

    def _high_cutoff(self) -> float:
        """Current high-frequency limit above which no boost is applied."""
        try:
            value = float(self._cutoff_hi_var.get())
        except Exception:
            value = float(self._speaker_profile()["high_hz"])
        return min(max(value, 2000.0), 20000.0)

    def _on_mode(self) -> None:
        """Show the curve chooser or the reference chooser based on mode."""
        if self._mode.get() == "target":
            self._ref_row.grid_forget()
            self._curve_row.grid(row=1, column=0, columnspan=2, sticky="w")
        else:
            self._curve_row.grid_forget()
            self._ref_row.grid(row=1, column=0, columnspan=2, sticky="w", pady=2)

    # ------------------------------------------------------------------
    # Pink-noise measurement
    # ------------------------------------------------------------------

    def _start_measure(self) -> None:
        if self._measuring:
            return
        if self._monitoring:          # free the audio device first
            self._stop_level()
        self._measuring = True
        self._measure_btn.configure(state="disabled")
        self._meas_status.set("Measuring… playing pink noise, please keep quiet.")
        # Read every widget value here — the worker thread must not touch tkinter.
        device = self._selected_mic()
        use_sweep = self._signal_var.get().startswith("Sweep")
        duration = float(self._duration_var.get())
        repeats = int(self._repeats_var.get())
        threading.Thread(
            target=self._measure_thread,
            args=(device, use_sweep, duration, repeats),
            daemon=True,
        ).start()

    def _measure_thread(self, device, use_sweep: bool, duration: float, repeats: int) -> None:
        try:
            from auto_eq.audio_capture import _probe_settings
            rate, _ = _probe_settings(device)

            measurements = []
            for i in range(repeats):
                self._ui.post(self._meas_status.set,
                              f"Measuring… pass {i + 1} of {repeats}, please keep quiet.")
                if use_sweep:
                    stimulus = generate_sweep(duration, rate)
                else:
                    stimulus = generate_pink_noise(duration, rate, seed=12345 + i)
                recording, stim, actual_rate = play_and_record(stimulus, input_device=device)
                measurements.append((recording, stim, actual_rate))

            self._ui.post(self._on_measure_done, measurements,
                          "sweep" if use_sweep else "pink", None)
        except Exception as exc:
            self._ui.post(self._on_measure_done, None, None, exc)

    def _system_curve(self, n_bands: int) -> np.ndarray | None:
        """Average the measured system response over all recorded passes."""
        if not self._measurements:
            return None
        curves = []
        for recording, stimulus, rate in self._measurements:
            if self._stimulus_kind == "sweep":
                _, curve = measure_system_response_sweep(recording, stimulus, rate, n_bands)
            else:
                _, curve = measure_system_response(recording, stimulus, rate, n_bands)
            curves.append(curve)
        return average_responses(curves)

    def _on_measure_done(self, measurements, kind, error) -> None:
        self._measuring = False
        self._measure_btn.configure(state="normal")
        if error is not None:
            messagebox.showerror("Measurement Error", str(error))
            self._meas_status.set("Measurement failed.")
            return

        self._measurements = measurements
        self._stimulus_kind = kind
        # keep the last pass around for the raw-spectrum fallback path
        self._samples, _, self._rate = measurements[-1]

        total = sum(len(r) for r, _, _ in measurements) / self._rate
        self._meas_status.set(
            f"Measured {len(measurements)} pass(es), {total:.0f} s total @ "
            f"{self._rate} Hz using {kind}."
        )
        n_bands = self._n_bands.get()
        bands = ISO_31_BANDS if n_bands == 31 else ISO_10_BANDS
        curve = self._system_curve(n_bands)
        if curve is not None:
            plot_response(self._ax, self._canvas, bands, curve,
                          color=COLOR_SYS, label="Measured system", clear=True)

    # ------------------------------------------------------------------
    # WAV load / manual record (fallback)
    # ------------------------------------------------------------------

    def _on_audio(self, samples: np.ndarray, rate: int) -> None:
        """Audio from the load/record widget — no known stimulus available."""
        self._samples = samples
        self._measurements = []
        self._stimulus_kind = None
        self._rate = rate
        freqs, psd_db = compute_psd(samples, rate)
        plot_response(self._ax, self._canvas, freqs, psd_db,
                      color=COLOR_SYS, label="Target (raw)", clear=True)

    def _load_profile(self) -> None:
        path = filedialog.askopenfilename(
            title="Select Reference Profile", initialdir=profiles_dir(),
            filetypes=[("JSON profiles", "*.json"), ("All files", "*.*")],
        )
        if not path:
            return
        try:
            with open(path, "r", encoding="utf-8") as fh:
                profile = json.load(fh)
            if "bands" not in profile or "psd_db" not in profile:
                raise ValueError("Not a valid reference profile (missing bands/psd_db).")
            self._state["reference_profile"] = profile
            self._ref_label.set(f"{profile.get('name', 'Unknown')}  ({os.path.basename(path)})")
        except Exception as exc:
            messagebox.showerror("Profile Load Error", str(exc))

    # ------------------------------------------------------------------
    # Compute correction
    # ------------------------------------------------------------------

    def _compute(self) -> None:
        if self._samples is None:
            messagebox.showwarning("No Measurement",
                                   "Measure the system with pink noise (or load/record audio) first.")
            return

        n_bands = self._n_bands.get()
        max_boost = self._max_boost.get()
        bands = ISO_31_BANDS if n_bands == 31 else ISO_10_BANDS

        try:
            if self._mode.get() == "target":
                self._compute_target(bands, n_bands, max_boost)
            else:
                self._compute_reference(bands, n_bands, max_boost)
        except Exception as exc:
            messagebox.showerror("Computation Error", str(exc))

    def _compute_target(self, bands, n_bands, max_boost) -> None:
        # Measure system relative response (averaged over all passes)
        sys_db = self._system_curve(n_bands)
        if sys_db is None:
            # No known stimulus: fall back to raw PSD (less accurate) and warn
            messagebox.showinfo(
                "No pink-noise measurement",
                "You loaded/recorded audio without a known stimulus, so the "
                "system response can only be approximated from its raw spectrum.\n\n"
                "For accurate results use 'Measure with Pink Noise'.",
            )
            _, sys_band = get_band_psd(self._samples, self._rate, n_bands=n_bands)
            sys_db = sys_band - float(np.mean(sys_band))

        kind = "room" if self._curve_var.get().startswith("Room") else "flat"
        target = target_curve(bands, kind=kind, tilt_db_per_octave=1.0)
        correction = build_correction_to_target(
            sys_db, target, max_boost_db=max_boost, max_cut_db=12.0
        )

        # Keep the correction inside the range the speaker can actually reproduce
        low_hz = self._low_cutoff()
        high_hz = self._high_cutoff()
        correction = apply_speaker_limits(
            bands, correction, low_hz=low_hz, high_hz=high_hz,
            max_cut_db=12.0,
        )

        self._state["correction_bands"] = bands
        self._state["correction_gains"] = correction
        self._state["n_bands"] = n_bands

        self._plot_all(bands, sys_db, bands, target, bands, correction,
                       sys_label="Measured system", ref_label=f"Target ({kind})",
                       low_limit=low_hz)
        preamp = -(max(0.0, float(correction.max())) + 0.5) if correction.max() > 0 else 0.0
        self._corr_status.set(
            f"Correction computed — {n_bands} bands, target: {kind}, "
            f"boost +{max_boost} dB / cut −12 dB, no boost below {low_hz:.0f} Hz, "
            f"Preamp ≈ {preamp:.1f} dB"
        )

    def _compute_reference(self, bands, n_bands, max_boost) -> None:
        profile = self._state.get("reference_profile")
        if profile is None:
            messagebox.showwarning("No Reference", "Load a reference profile first.")
            return
        ref_bands = np.array(profile["bands"], dtype=np.float64)
        ref_psd = np.array(profile["psd_db"], dtype=np.float64)
        ref_interp = interpolate_to_bands(ref_bands, ref_psd, bands)

        _, sys_psd = get_band_psd(self._samples, self._rate, n_bands=n_bands)

        correction = compute_correction(ref_interp, sys_psd, max_boost_db=max_boost, max_cut_db=12.0)
        correction = smooth_curve(correction, sigma=0.8)
        correction = np.clip(correction, -12.0, max_boost)

        low_hz = self._low_cutoff()
        high_hz = self._high_cutoff()
        correction = apply_speaker_limits(
            bands, correction, low_hz=low_hz, high_hz=high_hz,
            max_cut_db=12.0,
        )

        self._state["correction_bands"] = bands
        self._state["correction_gains"] = correction
        self._state["n_bands"] = n_bands

        self._plot_all(bands, sys_psd, bands, ref_interp, bands, correction,
                       sys_label="Target system", ref_label="Reference",
                       low_limit=low_hz)
        preamp = -(max(0.0, float(correction.max())) + 0.5) if correction.max() > 0 else 0.0
        self._corr_status.set(
            f"Correction computed — {n_bands} bands (reference profile), "
            f"boost +{max_boost} dB / cut −12 dB, no boost below {low_hz:.0f} Hz, "
            f"Preamp ≈ {preamp:.1f} dB"
        )

    # ------------------------------------------------------------------
    # Plotting
    # ------------------------------------------------------------------

    def _plot_all(self, sys_bands, sys_vals, ref_bands, ref_vals,
                  corr_bands, correction, sys_label="System", ref_label="Reference",
                  low_limit: float | None = None) -> None:
        self._ax.cla()
        style_ax(self._ax)

        self._ax.plot(ref_bands, ref_vals, color=COLOR_REF, linewidth=1.5,
                      label=ref_label, marker="o", markersize=2)
        self._ax.plot(sys_bands, sys_vals, color=COLOR_SYS, linewidth=1.5,
                      label=sys_label, marker="o", markersize=2)
        self._ax.plot(corr_bands, correction, color=COLOR_CORRECTION, linewidth=2,
                      label="Correction", marker="s", markersize=3)
        self._ax.axhline(0, color="#6b7280", linewidth=0.7, linestyle=":")
        if low_limit is not None and low_limit > 20:
            # Everything left of this line is outside the speaker's usable range
            self._ax.axvline(low_limit, color="#ef4444", linewidth=1.0, linestyle="--")
            self._ax.axvspan(20, low_limit, color="#ef4444", alpha=0.08)
        add_legend(self._ax)
        self._canvas.draw()
