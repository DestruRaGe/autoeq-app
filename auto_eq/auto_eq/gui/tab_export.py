"""Tab 3 — export the correction as a parametric or GraphicEQ .txt file."""

import os
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

import numpy as np

from auto_eq.eq_export import (
    format_eqmac_manual, format_graphic_eq, format_peace_eq, export_to_file,
)
from auto_eq.gui.paths import output_dir


class ExportTab(ttk.Frame):
    """Tab 3: preview the generated EQ file and export / copy to clipboard."""

    def __init__(self, parent: ttk.Notebook, shared_state: dict):
        super().__init__(parent)
        self._state = shared_state
        self._build_ui()

    # ------------------------------------------------------------------
    # UI construction
    # ------------------------------------------------------------------

    def _build_ui(self) -> None:
        self.columnconfigure(0, weight=1)
        self.rowconfigure(2, weight=1)

        # ── Export options ────────────────────────────────────────────
        meta = ttk.LabelFrame(self, text="Export Options", padding=8)
        meta.grid(row=0, column=0, sticky="ew", padx=10, pady=(10, 4))
        meta.columnconfigure(1, weight=1)

        ttk.Label(meta, text="File name:").grid(row=0, column=0, sticky="w", pady=3)
        self._preset_name = tk.StringVar(value="AutoEQ Correction")
        ttk.Entry(meta, textvariable=self._preset_name, width=30).grid(
            row=0, column=1, padx=6, sticky="ew"
        )

        # Export format — parametric for Peace / Equalizer APO, GraphicEQ for
        # Wavelet, and a readable 10-band list for eqMac's Advanced Equalizer
        # (eqMac has no parametric import, so it is manual entry of 10 gains).
        ttk.Label(meta, text="For:").grid(row=1, column=0, sticky="w", pady=3)
        self._format_var = tk.StringVar(value="Equalizer APO / Peace (parametric)")
        fmt_combo = ttk.Combobox(
            meta, textvariable=self._format_var, state="readonly", width=44,
            values=[
                "Equalizer APO / Peace (parametric)",
                "eqMac Advanced (macOS, 10-band manual entry)",
                "Wavelet (Android, GraphicEQ)",
            ],
        )
        fmt_combo.grid(row=1, column=1, padx=6, sticky="w")
        fmt_combo.bind("<<ComboboxSelected>>", lambda _e: self._generate_preview())

        # ── Preview text ──────────────────────────────────────────────
        prev = ttk.LabelFrame(self, text="File Preview", padding=4)
        prev.grid(row=2, column=0, sticky="nsew", padx=10, pady=4)
        prev.rowconfigure(0, weight=1)
        prev.columnconfigure(0, weight=1)

        self._preview_text = tk.Text(
            prev,
            wrap=tk.NONE,
            font=("Consolas", 9),
            bg="#111827",
            fg="#d1fae5",
            insertbackground="#d1fae5",
            relief=tk.FLAT,
        )
        self._preview_text.grid(row=0, column=0, sticky="nsew")

        vscroll = ttk.Scrollbar(prev, orient=tk.VERTICAL, command=self._preview_text.yview)
        vscroll.grid(row=0, column=1, sticky="ns")
        self._preview_text.configure(yscrollcommand=vscroll.set)

        hscroll = ttk.Scrollbar(prev, orient=tk.HORIZONTAL, command=self._preview_text.xview)
        hscroll.grid(row=1, column=0, sticky="ew")
        self._preview_text.configure(xscrollcommand=hscroll.set)

        # ── Action buttons ────────────────────────────────────────────
        btn_frame = ttk.Frame(self)
        btn_frame.grid(row=3, column=0, pady=(4, 10))

        self._save_btn = ttk.Button(btn_frame, text="Save .txt File", command=self._export)
        self._save_btn.pack(side=tk.LEFT, padx=8)
        ttk.Button(btn_frame, text="Copy to Clipboard", command=self._copy).pack(
            side=tk.LEFT, padx=8
        )

        self._action_status = tk.StringVar(value="")
        ttk.Label(self, textvariable=self._action_status, foreground="#2dd4bf").grid(
            row=4, column=0, pady=(0, 4)
        )

    # ------------------------------------------------------------------
    # Callbacks
    # ------------------------------------------------------------------

    def _get_correction(self) -> tuple[np.ndarray, np.ndarray] | None:
        """Return (bands, gains) from shared state, or None if not computed."""
        bands = self._state.get("correction_bands")
        gains = self._state.get("correction_gains")
        if bands is None or gains is None:
            messagebox.showwarning(
                "No Correction",
                "Go to the Target tab and click 'Compute Correction' first.",
            )
            return None
        return bands, gains

    def _is_graphic(self) -> bool:
        return self._format_var.get().startswith("Wavelet")

    def _is_eqmac(self) -> bool:
        return self._format_var.get().startswith("eqMac")

    def _generate_preview(self) -> str | None:
        result = self._get_correction()
        if result is None:
            return None
        bands, gains = result
        if self._is_eqmac():
            content = format_eqmac_manual(bands, gains, name=self._preset_name.get().strip() or "AutoEQ Correction")
        elif self._is_graphic():
            content = format_graphic_eq(bands, gains)
        else:
            content = format_peace_eq(bands, gains)
        self._preview_text.delete("1.0", tk.END)
        self._preview_text.insert(tk.END, content)
        self._save_btn.configure(text="Save .txt File")
        self._action_status.set("Preview generated.")
        return content

    def _export(self) -> None:
        content = self._generate_preview()
        if content is None:
            return

        base = output_dir()
        name = self._preset_name.get().strip()
        safe = "".join(
            c if c.isalnum() or c in " _-" else "_" for c in name
        ) or "AutoEQ"

        if self._is_eqmac():
            fmt, target = "eqmac", "eqMac Advanced (10-band manual entry)"
        elif self._is_graphic():
            fmt, target = "graphic", "Wavelet (GraphicEQ)"
        else:
            fmt, target = "parametric", "Equalizer APO / Peace"

        path = filedialog.asksaveasfilename(
            title="Save EQ File",
            initialdir=base,
            initialfile=f"{safe}.txt",
            defaultextension=".txt",
            filetypes=[("Text files", "*.txt"), ("All files", "*.*")],
        )
        if not path:
            return

        bands = self._state["correction_bands"]
        gains = self._state["correction_gains"]
        export_to_file(path, bands, gains, fmt=fmt, name=name or "AutoEQ Correction")
        self._action_status.set(f"Saved for {target}: {os.path.basename(path)}")
        messagebox.showinfo("Export Complete", f"Saved for {target}:\n{path}")

    def _copy(self) -> None:
        content = self._generate_preview()
        if content is None:
            return
        self.clipboard_clear()
        self.clipboard_append(content)
        self._action_status.set("Copied to clipboard.")

    def on_tab_focus(self) -> None:
        """Called when this tab becomes active; auto-generates preview if data is ready."""
        if self._state.get("correction_bands") is not None:
            self._generate_preview()
