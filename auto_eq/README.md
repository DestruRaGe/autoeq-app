# Auto Speaker EQ Correction

Measures the frequency response of an audio system with a microphone, compares
it to a saved reference system, and exports the correction as a
**Peace EQ / Equalizer APO** compatible `.txt` file.

DSP pipeline: Welch PSD, ISO 1/3-octave bands, Gaussian smoothing.

## Desktop app (Python / tkinter)

```
pip install -r requirements.txt
py main.py
```

- Works with **any microphone**: pick the input device from the dropdown
  (laptop mic, USB interface, headset…). Sample rate and channel count are
  probed automatically, so unsupported configurations fall back gracefully.
- Loads WAV files recorded elsewhere (e.g. on a phone): 8/16/24/32-bit PCM
  and float WAVs are all supported, stereo is downmixed to mono, and DC
  offset is removed.
- Reference profiles are saved as JSON in `profiles/`, exports go to `output/`.

## Workflow

1. **Reference tab** — record or load the system whose sound you like,
   then save it as a reference profile.
2. **Target tab** — record or load the system you want to correct, load the
   reference profile, pick max boost (6/9/12 dB) and band count (10/31),
   click *Compute Correction*.
3. **Export tab** — preview the generated file, then export the `.txt` or
   copy it to the clipboard, and load it in Peace EQ / Equalizer APO.

For best results play the same wide-band content (pink noise, or the same
song section) through both systems, hold the mic at your listening position,
and keep the room quiet during the 10-second recording.
