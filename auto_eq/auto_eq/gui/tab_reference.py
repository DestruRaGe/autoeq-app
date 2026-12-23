"""Tab 1 — Reference system recording and profile management."""

import json
import os
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

import numpy as np

from auto_eq.dsp import compute_psd, get_band_psd
from auto_eq.gui.paths import profiles_dir
from auto_eq.gui.recorder_widget import RecorderFrame
from auto_eq.gui.plot_helpers import (
    COLOR_REF,
    embed_figure,
    make_ax,
    make_figure,
    plot_response,
)


class ReferenceTab(ttk.Frame):
    """Tab 1: load or record a reference system response and save it as a JSON profile."""

    def __init__(self, parent: ttk.Notebook, shared_state: dict):
        super().__init__(parent)
        self._state = shared_state  # shared dict with other tabs
        self._samples: np.ndarray | None = None
        self._rate: int = 44100

        self._build_ui()

    # ------------------------------------------------------------------
    # UI construction
    # ------------------------------------------------------------------

    def _build_ui(self) -> None:
        self.columnconfigure(0, weight=1)
        self.rowconfigure(2, weight=1)

        # ── Audio source (load / record with device picker) ───────────
        self._recorder = RecorderFrame(
            self, "Reference Audio Source", on_audio=self._on_audio
        )
        self._recorder.grid(row=0, column=0, sticky="ew", padx=10, pady=(10, 4))

        # ── Save profile ──────────────────────────────────────────────
        save_frame = ttk.LabelFrame(self, text="Profile", padding=8)
        save_frame.grid(row=1, column=0, sticky="ew", padx=10, pady=4)
        save_frame.columnconfigure(1, weight=1)

        ttk.Label(save_frame, text="Profile name:").grid(row=0, column=0, sticky="w")
        self._profile_name = tk.StringVar(value="My Reference")
        ttk.Entry(save_frame, textvariable=self._profile_name, width=30).grid(
            row=0, column=1, padx=6, sticky="ew"
        )
        ttk.Button(save_frame, text="Save as Reference Profile", command=self._save_profile).grid(
            row=0, column=2, padx=(6, 0)
        )

        # ── Plot ──────────────────────────────────────────────────────
        plot_frame = ttk.LabelFrame(self, text="Frequency Response", padding=4)
        plot_frame.grid(row=2, column=0, sticky="nsew", padx=10, pady=(4, 10))
        plot_frame.rowconfigure(0, weight=1)
        plot_frame.columnconfigure(0, weight=1)

        self._fig = make_figure()
        self._ax = make_ax(self._fig)
        self._canvas = embed_figure(self._fig, plot_frame)

    # ------------------------------------------------------------------
    # Callbacks
    # ------------------------------------------------------------------

    def _on_audio(self, samples: np.ndarray, rate: int) -> None:
        """Receive new audio from the recorder widget and plot it."""
        self._samples = samples
        self._rate = rate
        freqs, psd_db = compute_psd(samples, rate)
        plot_response(
            self._ax, self._canvas, freqs, psd_db,
            color=COLOR_REF, label="Reference", clear=True,
        )

    def _save_profile(self) -> None:
        if self._samples is None:
            messagebox.showwarning("No Audio", "Load or record audio first.")
            return

        base = profiles_dir()
        name = self._profile_name.get().strip() or "reference"
        safe_name = "".join(c if c.isalnum() or c in " _-" else "_" for c in name)

        path = filedialog.asksaveasfilename(
            title="Save Reference Profile",
            initialdir=base,
            initialfile=f"{safe_name}.json",
            defaultextension=".json",
            filetypes=[("JSON profiles", "*.json"), ("All files", "*.*")],
        )
        if not path:
            return

        bands, psd_bands = get_band_psd(self._samples, self._rate, n_bands=31)

        profile = {
            "name": name,
            "sample_rate": self._rate,
            "n_samples": len(self._samples),
            "bands": bands.tolist(),
            "psd_db": psd_bands.tolist(),
        }
        with open(path, "w", encoding="utf-8") as fh:
            json.dump(profile, fh, indent=2)

        # Share with other tabs
        self._state["reference_profile"] = profile
        self._state["reference_path"] = path

        messagebox.showinfo("Saved", f"Profile saved to:\n{path}")
        self._recorder.set_status(f"Profile saved: {os.path.basename(path)}")
