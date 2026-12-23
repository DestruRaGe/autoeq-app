"""Shared matplotlib helpers for embedding plots in tkinter frames."""

import tkinter as tk
import numpy as np
import matplotlib
matplotlib.use("TkAgg")
from matplotlib.figure import Figure
from matplotlib.backends.backend_tkagg import FigureCanvasTkAgg
import matplotlib.pyplot as plt

plt.style.use("dark_background")

# Palette
COLOR_REF = "#2dd4bf"         # teal
COLOR_SYS = "#f87171"         # coral
COLOR_CORRECTION = "#fbbf24"  # amber
COLOR_GRID = "#374151"
COLOR_TEXT = "#9ca3af"

_XTICKS = [20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000]
_XLABELS = ["20", "50", "100", "200", "500", "1k", "2k", "5k", "10k", "20k"]


def make_figure(width_in: float = 6.5, height_in: float = 3.2) -> Figure:
    """Return a dark-themed matplotlib Figure sized for embedding."""
    return Figure(figsize=(width_in, height_in), dpi=100, facecolor="#111827")


def style_ax(ax) -> None:
    """Apply the shared log-frequency styling (20 Hz – 20 kHz, dark grid).

    Safe to call repeatedly — used both when creating an axis and after
    clearing it with cla().
    """
    ax.set_facecolor("#1f2937")
    ax.set_xscale("log")
    ax.set_xlim(20, 20000)
    ax.set_xlabel("Frequency (Hz)", color=COLOR_TEXT, fontsize=8)
    ax.set_ylabel("Amplitude (dB)", color=COLOR_TEXT, fontsize=8)
    ax.tick_params(colors=COLOR_TEXT, labelsize=7)
    ax.grid(True, which="both", color=COLOR_GRID, linewidth=0.5, linestyle="--")
    ax.set_xticks(_XTICKS)
    ax.set_xticklabels(_XLABELS, fontsize=7)
    for spine in ax.spines.values():
        spine.set_edgecolor(COLOR_GRID)


def add_legend(ax) -> None:
    """Add the dark-themed legend to *ax*."""
    ax.legend(fontsize=7, labelcolor="#e5e7eb", facecolor="#1f2937",
              edgecolor=COLOR_GRID)


def make_ax(fig: Figure):
    """Add a styled log-frequency axis to *fig* and return it."""
    ax = fig.add_subplot(111)
    style_ax(ax)
    fig.tight_layout(pad=1.2)
    return ax


def embed_figure(fig: Figure, parent: tk.Widget) -> FigureCanvasTkAgg:
    """Embed *fig* into *parent* tkinter widget and return the canvas."""
    canvas = FigureCanvasTkAgg(fig, master=parent)
    canvas.draw()
    canvas.get_tk_widget().pack(fill=tk.BOTH, expand=True)
    return canvas


def plot_response(
    ax,
    canvas: FigureCanvasTkAgg,
    freqs: np.ndarray,
    values: np.ndarray,
    color: str = COLOR_REF,
    label: str = "",
    clear: bool = True,
) -> None:
    """Plot a frequency response line on *ax* and refresh the canvas."""
    if clear:
        ax.cla()
        style_ax(ax)

    ax.plot(freqs, values, color=color, linewidth=1.5, label=label)
    if label:
        add_legend(ax)
    canvas.draw()
