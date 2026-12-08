#!/usr/bin/env python3
"""Synthesises the app's sound effects (soft mallet and bell tones) into content/assets/sfx. No samples, no licences needed."""
import os, wave
import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "content", "assets", "sfx")
R = 44100


def note(freq, dur, kind="mallet", vol=1.0):
    t = np.arange(int(R * dur)) / R
    if kind == "mallet":   # marimba-like: fundamental plus a quickly fading 4th harmonic
        x = np.sin(2 * np.pi * freq * t) * np.exp(-t * 7) + 0.35 * np.sin(2 * np.pi * freq * 4 * t) * np.exp(-t * 28)
    elif kind == "bell":   # glockenspiel-like
        x = np.sin(2 * np.pi * freq * t) * np.exp(-t * 4) + 0.4 * np.sin(2 * np.pi * freq * 2.76 * t) * np.exp(-t * 9) + 0.2 * np.sin(2 * np.pi * freq * 5.4 * t) * np.exp(-t * 14)
    else:                  # soft sine blip
        x = np.sin(2 * np.pi * freq * t) * np.exp(-t * 18)
    attack = int(R * 0.004)
    x[:attack] *= np.linspace(0, 1, attack)
    return x * vol


def mix(parts, total):
    out = np.zeros(int(R * total))
    for start, x in parts:
        i = int(R * start); n = min(len(x), len(out) - i)
        out[i:i + n] += x[:n]
    return out


def sweep(f0, f1, dur, vol=0.6, noise=0.0):
    t = np.arange(int(R * dur)) / R
    f = f0 * (f1 / f0) ** (t / dur)
    x = np.sin(2 * np.pi * np.cumsum(f) / R)
    if noise:
        x = (1 - noise) * x + noise * np.random.default_rng(1).uniform(-1, 1, len(t))
    env = np.sin(np.pi * t / dur) ** 0.6
    return x * env * vol


def rattle():
    """Something shaken in a box: three shakes, each a soft knock and a scatter of little clicks."""
    rng = np.random.default_rng(7)
    parts = []
    for k, start in enumerate((0.0, 0.3, 0.6)):
        parts.append((start, note(170 + 20 * k, 0.16, "mallet", 0.6)))
        for j in range(9):
            n = int(R * 0.025)
            t = np.arange(n) / R
            click = rng.uniform(-1, 1, n) * np.exp(-t * 260) * 0.5
            click = np.convolve(click, np.ones(4) / 4, mode="same")
            parts.append((start + 0.01 + j * 0.017 + rng.uniform(0, 0.008), click))
    return mix(parts, 0.9)


N = {"C5": 523.25, "D5": 587.33, "E5": 659.25, "G5": 783.99, "A5": 880.0, "C6": 1046.5, "D6": 1174.66, "E6": 1318.51, "G6": 1567.98, "C7": 2093.0, "G4": 392.0, "E4": 329.63, "C4": 261.63}

SOUNDS = {
    "tap": lambda: mix([(0, note(N["G5"], 0.18, "blip", 0.8))], 0.2),
    "pop": lambda: mix([(0, sweep(300, 1100, 0.07, 0.9)), (0.05, note(N["E6"], 0.25, "mallet", 0.5))], 0.32),
    "step": lambda: mix([(0, note(N["C5"], 0.2, "mallet", 0.7))], 0.22),
    "flip": lambda: mix([(0, sweep(900, 400, 0.08, 0.5, 0.5))], 0.1),
    "ding": lambda: mix([(0, note(N["E6"], 0.9, "bell", 0.7)), (0.0, note(N["C6"], 0.9, "bell", 0.4))], 0.95),
    "coin": lambda: mix([(0, note(N["E6"], 0.12, "bell", 0.6)), (0.08, note(N["G6"], 0.6, "bell", 0.7))], 0.7),
    "munch": lambda: mix([(0, sweep(500, 160, 0.12, 0.9, 0.25)), (0.16, sweep(420, 140, 0.12, 0.8, 0.25))], 0.32),
    "whoosh": lambda: mix([(0, sweep(200, 1800, 0.9, 0.5, 0.6))], 0.95),
    "slide": lambda: mix([(0, sweep(1200, 350, 0.45, 0.6))], 0.5),
    "climb": lambda: mix([(i * 0.07, note(f, 0.25, "mallet", 0.6)) for i, f in enumerate([N["C5"], N["E5"], N["G5"], N["C6"]])], 0.55),
    "sparkle": lambda: mix([(i * 0.06, note(f, 0.6, "bell", 0.45)) for i, f in enumerate([N["C6"], N["E6"], N["G6"], N["C7"], N["G6"], N["C7"]])], 1.1),
    "match": lambda: mix([(0, note(N["G5"], 0.3, "mallet", 0.7)), (0.11, note(N["C6"], 0.6, "mallet", 0.8)), (0.11, note(N["E6"], 0.6, "bell", 0.3))], 0.8),
    "cheer": lambda: mix([(0, note(N["C5"], 0.4, "mallet", 0.7)), (0.13, note(N["E5"], 0.4, "mallet", 0.7)), (0.26, note(N["G5"], 0.4, "mallet", 0.7)),
                          (0.42, note(N["C6"], 1.3, "mallet", 0.9)), (0.42, note(N["E6"], 1.3, "bell", 0.45)), (0.42, note(N["G6"], 1.3, "bell", 0.35)),
                          (0.75, note(N["C7"], 0.8, "bell", 0.25)), (0.9, note(N["G6"], 0.8, "bell", 0.2))], 1.9),
    "rattle": rattle,
    "sticker": lambda: mix([(0, sweep(500, 1500, 0.18, 0.5)), (0.16, note(N["A5"], 0.5, "bell", 0.6)), (0.28, note(N["D6"], 0.9, "bell", 0.7))], 1.2),
}

import sys
only = set(sys.argv[1:])  # e.g. "rattle": write only these
os.makedirs(OUT, exist_ok=True)
for name, make in SOUNDS.items():
    if only and name not in only:
        continue
    x = make()
    x = x / max(np.abs(x).max(), 1e-6) * 0.7
    fade = int(R * 0.01); x[-fade:] *= np.linspace(1, 0, fade)
    w = wave.open(os.path.join(OUT, name + ".wav"), "wb")
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes((x * 32767).astype(np.int16).tobytes()); w.close()
print("wrote", len(only) if only else len(SOUNDS), "sound effects")
