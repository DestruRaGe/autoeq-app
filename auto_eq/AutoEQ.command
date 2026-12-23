#!/bin/bash
# Dupli-klik za pokretanje AutoEQ aplikacije na macOS.
cd "$(dirname "$0")" || exit 1
exec .venv/bin/python main.py
