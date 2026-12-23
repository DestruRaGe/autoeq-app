"""Shared filesystem locations for saved reference profiles and exported files."""

import os

# Project root: the folder that contains the `auto_eq` package and main.py.
_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def profiles_dir() -> str:
    """Return the reference-profiles directory, creating it if needed."""
    path = os.path.join(_ROOT, "profiles")
    os.makedirs(path, exist_ok=True)
    return path


def output_dir() -> str:
    """Return the exported-files directory, creating it if needed."""
    path = os.path.join(_ROOT, "output")
    os.makedirs(path, exist_ok=True)
    return path
