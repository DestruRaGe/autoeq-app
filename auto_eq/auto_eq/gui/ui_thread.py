"""Marshalling of worker-thread results onto the tkinter main thread.

tkinter — and the Tcl interpreter behind it — may only be touched from the
thread that runs the main loop. ``widget.after()`` is itself a Tcl call, so
calling it from a worker or from an audio callback is *not* a safe way to
marshal an update: depending on the Tcl build the timer is either registered
in the worker's own event queue and never runs, or it races the main loop and
kills the process ("PyEval_RestoreThread ... the current Python thread state
is NULL").

Worker threads therefore hand their updates to a thread-safe queue, which a
polling callback owned by the main thread drains — the same style as the
level-meter poll in the target tab.
"""

import queue
import tkinter as tk


class UiDispatcher:
    """Runs callables submitted by worker threads on the tkinter main thread."""

    POLL_MS = 50

    def __init__(self, widget: tk.Misc):
        self._widget = widget
        self._queue: queue.Queue = queue.Queue()
        self._widget.after(self.POLL_MS, self._drain)

    def post(self, func, *args) -> None:
        """Queue a call to *func* with *args* on the main thread (safe from any thread)."""
        self._queue.put((func, args))

    def _drain(self) -> None:
        try:
            while True:
                try:
                    func, args = self._queue.get_nowait()
                except queue.Empty:
                    break
                func(*args)
        finally:
            # Keep polling even if a queued callback raised.
            self._widget.after(self.POLL_MS, self._drain)
