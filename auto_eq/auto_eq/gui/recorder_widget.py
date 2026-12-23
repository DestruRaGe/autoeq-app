"""Reusable audio-source widget: WAV loading + mic recording with device picker."""

import os
import threading
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

from auto_eq.audio_capture import list_input_devices, load_wav, record_audio
from auto_eq.gui.ui_thread import UiDispatcher


class RecorderFrame(ttk.LabelFrame):
    """A LabelFrame with 'Load WAV', microphone selection, and 'Record' controls.

    Calls *on_audio(samples, rate)* on the tkinter main thread whenever new
    audio is available (from file or recording).
    """

    RECORD_SECONDS = 10

    def __init__(self, parent: tk.Widget, title: str, on_audio):
        super().__init__(parent, text=title, padding=8)
        self._on_audio = on_audio
        self._recording = False
        self._devices: list[dict] = []

        self.columnconfigure(2, weight=1)

        # Row 0: load + record buttons
        ttk.Button(self, text="Load WAV File", command=self._load_wav).grid(
            row=0, column=0, padx=(0, 6), pady=4, sticky="w"
        )
        self._record_btn = ttk.Button(
            self, text=f"Record ({self.RECORD_SECONDS} s)", command=self._start_record
        )
        self._record_btn.grid(row=0, column=1, padx=6, pady=4, sticky="w")

        self._countdown_var = tk.StringVar(value="")
        ttk.Label(self, textvariable=self._countdown_var, foreground="#fbbf24").grid(
            row=0, column=2, padx=8, sticky="w"
        )

        # Row 1: microphone device picker
        ttk.Label(self, text="Microphone:").grid(row=1, column=0, sticky="w", pady=(4, 0))
        self._device_var = tk.StringVar()
        self._device_combo = ttk.Combobox(
            self, textvariable=self._device_var, state="readonly", width=48
        )
        self._device_combo.grid(row=1, column=1, columnspan=2, sticky="ew", padx=6, pady=(4, 0))
        ttk.Button(self, text="↻", width=3, command=self._refresh_devices).grid(
            row=1, column=3, padx=(0, 2), pady=(4, 0)
        )

        # Row 2: status line
        self._status_var = tk.StringVar(value="No audio loaded.")
        ttk.Label(self, textvariable=self._status_var, foreground="#9ca3af").grid(
            row=2, column=0, columnspan=4, sticky="w", pady=(4, 0)
        )

        self._refresh_devices()
        self._ui = UiDispatcher(self)   # recording thread → main thread

    # ------------------------------------------------------------------

    def set_status(self, text: str) -> None:
        """Update the status line."""
        self._status_var.set(text)

    def _refresh_devices(self) -> None:
        """Re-enumerate input devices and repopulate the combobox."""
        self._devices = list_input_devices()
        if not self._devices:
            self._device_combo["values"] = ["(no input devices found)"]
            self._device_combo.current(0)
            self._record_btn.configure(state="disabled")
            return

        labels = [
            f"{d['name']}  [{d['default_rate']} Hz]" + ("  (default)" if d["is_default"] else "")
            for d in self._devices
        ]
        self._device_combo["values"] = labels
        self._device_combo.current(0)
        self._record_btn.configure(state="normal")

    def _selected_device_index(self) -> int | None:
        """Return the sounddevice index of the selected mic, or None for default."""
        sel = self._device_combo.current()
        if 0 <= sel < len(self._devices):
            return self._devices[sel]["index"]
        return None

    # ------------------------------------------------------------------

    def _load_wav(self) -> None:
        path = filedialog.askopenfilename(
            title="Select WAV file",
            filetypes=[("WAV files", "*.wav"), ("All files", "*.*")],
        )
        if not path:
            return
        try:
            samples, rate = load_wav(path)
            self._status_var.set(
                f"Loaded: {os.path.basename(path)}  "
                f"({len(samples)/rate:.1f} s @ {rate} Hz)"
            )
            self._on_audio(samples, rate)
        except Exception as exc:
            messagebox.showerror("Load Error", str(exc))

    def _start_record(self) -> None:
        if self._recording:
            return
        self._recording = True
        self._record_btn.configure(state="disabled")
        device = self._selected_device_index()
        threading.Thread(
            target=self._record_thread, args=(device,), daemon=True
        ).start()

    def _record_thread(self, device: int | None) -> None:
        def progress(elapsed: float):
            remaining = max(0.0, self.RECORD_SECONDS - elapsed)
            # Marshal the UI update to the main thread — tkinter is not
            # thread-safe and must not be touched from the audio callback
            # (not even via after(), which is a Tcl call itself).
            self._ui.post(self._countdown_var.set, f"Recording… {remaining:.0f}s")

        try:
            samples, rate = record_audio(
                duration=self.RECORD_SECONDS,
                device=device,
                progress_callback=progress,
            )
            self._ui.post(self._on_record_done, samples, rate, None)
        except Exception as exc:
            self._ui.post(self._on_record_done, None, 0, exc)

    def _on_record_done(self, samples, rate: int, error) -> None:
        self._recording = False
        self._record_btn.configure(state="normal")
        self._countdown_var.set("")
        if error is not None:
            messagebox.showerror("Recording Error", str(error))
            self._status_var.set("Recording failed.")
            return
        self._status_var.set(f"Recorded {len(samples)/rate:.1f} s @ {rate} Hz")
        self._on_audio(samples, rate)
