"""Entry point — launches the Auto EQ GUI application."""

import sys
import os

# Ensure the package root is on the path when run directly
sys.path.insert(0, os.path.dirname(__file__))

from auto_eq.gui.app import AutoEQApp


def main() -> None:
    """Create and run the main application window."""
    app = AutoEQApp()
    app.mainloop()


if __name__ == "__main__":
    main()
