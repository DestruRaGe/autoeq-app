"""Main tkinter application window with tabbed layout."""

import tkinter as tk
from tkinter import ttk

from auto_eq.gui.tab_reference import ReferenceTab
from auto_eq.gui.tab_target import TargetTab
from auto_eq.gui.tab_export import ExportTab

APP_TITLE = "Auto Speaker EQ Correction"
WINDOW_SIZE = "1000x680"
MIN_SIZE = (820, 560)

# Dark theme palette (ttk styling)
DARK_BG = "#111827"
DARK_SURFACE = "#1f2937"
ACCENT = "#2dd4bf"
FG = "#f3f4f6"
FG_DIM = "#9ca3af"
BORDER = "#374151"


def _apply_dark_theme(root: tk.Tk) -> None:
    """Configure ttk styles for a dark UI."""
    style = ttk.Style(root)
    style.theme_use("clam")

    style.configure(".", background=DARK_BG, foreground=FG, bordercolor=BORDER, troughcolor=DARK_SURFACE)
    style.configure("TFrame", background=DARK_BG)
    style.configure("TLabel", background=DARK_BG, foreground=FG)
    style.configure("TLabelframe", background=DARK_BG, foreground=FG_DIM, bordercolor=BORDER)
    style.configure("TLabelframe.Label", background=DARK_BG, foreground=FG_DIM)
    style.configure(
        "TButton",
        background=DARK_SURFACE,
        foreground=FG,
        bordercolor=BORDER,
        focuscolor=ACCENT,
        relief="flat",
        padding=(8, 4),
    )
    style.map(
        "TButton",
        background=[("active", "#374151"), ("pressed", "#4b5563")],
        foreground=[("active", FG)],
    )
    style.configure(
        "TNotebook",
        background=DARK_BG,
        bordercolor=BORDER,
        tabmargins=(2, 2, 2, 0),
    )
    style.configure(
        "TNotebook.Tab",
        background=DARK_SURFACE,
        foreground=FG_DIM,
        padding=(14, 6),
    )
    style.map(
        "TNotebook.Tab",
        background=[("selected", DARK_BG)],
        foreground=[("selected", ACCENT)],
    )
    style.configure("TEntry", fieldbackground=DARK_SURFACE, foreground=FG, bordercolor=BORDER)
    style.configure("TRadiobutton", background=DARK_BG, foreground=FG)
    style.configure("TScrollbar", background=DARK_SURFACE, troughcolor=DARK_BG, bordercolor=BORDER)
    style.configure("TCheckbutton", background=DARK_BG, foreground=FG)

    # Combobox and spinbox need their states mapped explicitly: a readonly
    # combobox draws its text with the *selection* colours, so without the
    # map below the light default selection background is left under the
    # light foreground and the value becomes unreadable.
    style.configure(
        "TCombobox",
        fieldbackground=DARK_SURFACE,
        background=DARK_SURFACE,
        foreground=FG,
        arrowcolor=ACCENT,
        bordercolor=BORDER,
        lightcolor=DARK_SURFACE,
        darkcolor=DARK_SURFACE,
        padding=(6, 3),
    )
    style.map(
        "TCombobox",
        fieldbackground=[("readonly", DARK_SURFACE), ("disabled", DARK_BG)],
        background=[("readonly", DARK_SURFACE), ("active", DARK_SURFACE)],
        foreground=[("readonly", FG), ("disabled", FG_DIM)],
        selectbackground=[("readonly", DARK_SURFACE), ("!focus", DARK_SURFACE)],
        selectforeground=[("readonly", FG), ("!focus", FG)],
        arrowcolor=[("disabled", BORDER), ("active", ACCENT)],
    )
    style.configure(
        "TSpinbox",
        fieldbackground=DARK_SURFACE,
        background=DARK_SURFACE,
        foreground=FG,
        arrowcolor=ACCENT,
        bordercolor=BORDER,
        lightcolor=DARK_SURFACE,
        darkcolor=DARK_SURFACE,
        padding=(4, 2),
    )
    style.map(
        "TSpinbox",
        fieldbackground=[("readonly", DARK_SURFACE), ("disabled", DARK_BG)],
        foreground=[("readonly", FG), ("disabled", FG_DIM)],
        selectbackground=[("!focus", DARK_SURFACE)],
        selectforeground=[("!focus", FG)],
    )

    # The dropdown list itself is a classic Tk listbox, not a ttk widget, so
    # it is themed through the option database rather than through styles.
    root.option_add("*TCombobox*Listbox.background", DARK_SURFACE)
    root.option_add("*TCombobox*Listbox.foreground", FG)
    root.option_add("*TCombobox*Listbox.selectBackground", ACCENT)
    root.option_add("*TCombobox*Listbox.selectForeground", DARK_BG)
    root.option_add("*TCombobox*Listbox.borderWidth", 0)


class AutoEQApp(tk.Tk):
    """Root window for the Auto EQ application."""

    def __init__(self):
        super().__init__()
        self.title(APP_TITLE)
        self.geometry(WINDOW_SIZE)
        self.minsize(*MIN_SIZE)
        self.configure(bg=DARK_BG)

        _apply_dark_theme(self)

        # Shared mutable state passed to all tabs
        self._state: dict = {}

        self._build_layout()

    def _build_layout(self) -> None:
        self.columnconfigure(0, weight=1)
        self.rowconfigure(1, weight=1)

        # ── Header bar ────────────────────────────────────────────────
        header = tk.Frame(self, bg="#0f172a", height=48)
        header.grid(row=0, column=0, sticky="ew")
        tk.Label(
            header,
            text="  Auto Speaker EQ Correction",
            bg="#0f172a",
            fg=ACCENT,
            font=("Segoe UI", 13, "bold"),
        ).pack(side=tk.LEFT, padx=4, pady=8)
        tk.Label(
            header,
            text="measure · correct · export for Equalizer APO, Peace & Wavelet",
            bg="#0f172a",
            fg=FG_DIM,
            font=("Segoe UI", 9),
        ).pack(side=tk.LEFT, pady=8)

        # ── Notebook ──────────────────────────────────────────────────
        notebook = ttk.Notebook(self)
        notebook.grid(row=1, column=0, sticky="nsew", padx=6, pady=6)

        self._tab_ref = ReferenceTab(notebook, self._state)
        self._tab_target = TargetTab(notebook, self._state)
        self._tab_export = ExportTab(notebook, self._state)

        notebook.add(self._tab_ref, text="  Reference System  ")
        notebook.add(self._tab_target, text="  Target System  ")
        notebook.add(self._tab_export, text="  Export  ")

        # Auto-refresh export preview when tab is selected
        notebook.bind("<<NotebookTabChanged>>", self._on_tab_change)
        self._notebook = notebook

        # ── Status bar ────────────────────────────────────────────────
        status_bar = tk.Frame(self, bg="#0f172a", height=22)
        status_bar.grid(row=2, column=0, sticky="ew")
        self._status_var = tk.StringVar(value="Ready")
        tk.Label(
            status_bar,
            textvariable=self._status_var,
            bg="#0f172a",
            fg=FG_DIM,
            font=("Segoe UI", 8),
        ).pack(side=tk.LEFT, padx=8)

    def _on_tab_change(self, event) -> None:
        selected = self._notebook.index(self._notebook.select())
        if selected == 2:  # Export tab
            self._tab_export.on_tab_focus()
