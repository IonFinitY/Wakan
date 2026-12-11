#!/usr/bin/env python3
# Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
# Copyright (C) 2026 NickDem
# Licensed under GPL-3.0
"""
Measures a capture of Wakan's equalizer per device (DeviceSoundCapture): a 4-channel WAV holding
the PCM going in (channels 1-2) and out (3-4), with its profile in the JSON beside it.

The expected curve is computed here on its own (RBJ cookbook, its own preamp search), not taken
from the app, so the check is independent. Run with the measuring venv:
  ~/.local/share/wakan-mesure/bin/python scripts/wakan_eq_measure.py capture.wav [capture.json]
"""

import json
import math
import sys
from pathlib import Path

import numpy as np
from scipy import signal
from scipy.io import wavfile
from scipy.ndimage import maximum_filter1d

CEILING = 0.944
WINDOW_DB = 3.0
BANDS = [31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000,
         2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000]


def biquad(kind, f0, gain, q, fs):
    a = 10 ** (gain / 40)
    w = 2 * math.pi * f0 / fs
    c, s = math.cos(w), math.sin(w)
    alpha = s / (2 * q)
    sh = 2 * math.sqrt(a) * alpha
    if kind == "PEAK":
        b, d = [1 + alpha * a, -2 * c, 1 - alpha * a], [1 + alpha / a, -2 * c, 1 - alpha / a]
    elif kind == "LOW_SHELF":
        b = [a * ((a + 1) - (a - 1) * c + sh), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - sh)]
        d = [(a + 1) + (a - 1) * c + sh, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - sh]
    elif kind == "HIGH_SHELF":
        b = [a * ((a + 1) + (a - 1) * c + sh), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - sh)]
        d = [(a + 1) - (a - 1) * c + sh, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - sh]
    elif kind == "HIGH_PASS":
        b, d = [(1 + c) / 2, -(1 + c), (1 + c) / 2], [1 + alpha, -2 * c, 1 - alpha]
    else:
        raise ValueError(kind)
    return np.array(b) / d[0], np.array(d) / d[0]


def filters_db(filters, freqs, fs):
    total = np.zeros_like(freqs, dtype=float)
    for kind, f0, gain, q in filters:
        if f0 <= 0 or f0 >= fs / 2 * 0.98 or q <= 0:
            continue
        b, a = biquad(kind, f0, gain, q, fs)
        _, h = signal.freqz(b, a, worN=freqs, fs=fs)
        total += 20 * np.log10(np.abs(h))
    return total


def expected_curve(profile, fs):
    """Filters scaled by the correction, preamp from the peak above 30 Hz, makeup held within ±3 dB at 1 kHz."""
    share = max(0, min(100, profile["correction"])) / 100
    filters = []
    if share > 0:
        for item in filter(None, profile["filters"].split(";")):
            kind, f0, gain, q = item.split(",")
            gain = float(gain) if kind == "HIGH_PASS" else float(gain) * share
            if kind != "HIGH_PASS" and gain == 0:
                continue
            filters.append((kind, float(f0), gain, float(q)))
    grid = np.geomspace(30, min(20000, fs * 0.49), 8192)
    peak = filters_db(filters, grid, fs).max() if filters else 0.0
    preamp = -max(peak, 0.0)
    level = filters_db(filters, np.array([1000.0]), fs)[0] + preamp
    makeup = min(max(profile["makeupGainDb"], -WINDOW_DB - level), WINDOW_DB - level)
    return filters, preamp, makeup


def legacy_boost(x, gain):
    """What the normalization did alone (normalizationBoostPcm16)."""
    if gain <= 1:
        return x.copy()
    y = x / 32768.0 * gain
    m = np.abs(y)
    limited = np.where(m <= 0.9, y, np.sign(y) * (0.9 + 0.1 * np.tanh((m - 0.9) / 0.1)))
    return np.clip(np.trunc(limited * 32768.0), -32768, 32767).astype(np.int16)


def main():
    wav = Path(sys.argv[1])
    meta = Path(sys.argv[2]) if len(sys.argv) > 2 else wav.with_suffix(".json")
    profile = json.loads(meta.read_text())
    fs, data = wavfile.read(wav)
    x, y = data[:, :2].astype(np.int16), data[:, 2:].astype(np.int16)
    # The app's gain is a 32-bit float: read it back as one, or rounding differs by 1 LSB.
    boost = float(np.float32(profile["normalizationBoost"]))
    print(f"{wav.name}: {len(x) / fs:.1f} s at {fs} Hz, profile {profile.get('displayName') or profile.get('deviceId')}")

    peak = np.abs(y.astype(int)).max()
    full = np.count_nonzero(np.abs(y.astype(int)) >= 32767)
    print(f"Peak out: {20 * math.log10(max(peak, 1) / 32768):.2f} dBFS ({peak}), samples at full scale: {full}")

    if profile.get("deviceId") is None:
        same = np.array_equal(y, legacy_boost(x, boost))
        print("No profile: output identical to the sound without equalizer:", "YES" if same else "NO")
        return

    # Transfer function out/in (H1 estimate), per channel averaged, against the expected curve.
    xf, yf = x.astype(float) / 32768, y.astype(float) / 32768
    nper = 1 << 15
    f, pxx = signal.welch(xf[:, 0], fs, nperseg=nper)
    h = np.zeros_like(f, dtype=complex)
    coh = np.zeros_like(f)
    for ch in range(2):
        _, pxy = signal.csd(xf[:, ch], yf[:, ch], fs, nperseg=nper)
        _, pxxc = signal.welch(xf[:, ch], fs, nperseg=nper)
        _, c = signal.coherence(xf[:, ch], yf[:, ch], fs, nperseg=nper)
        h += pxy / np.maximum(pxxc, 1e-30) / 2
        coh += c / 2
    measured = 20 * np.log10(np.abs(h) + 1e-12)
    filters, preamp, makeup = expected_curve(profile, fs)
    gain_db = preamp + makeup + 20 * math.log10(boost)
    expected = filters_db(filters, np.maximum(f, 1.0), fs) + gain_db
    print(f"Expected: preamp {preamp:.2f} dB, makeup {makeup:.2f} dB, normalization {20 * math.log10(boost):+.2f} dB"
          f" (app said preamp {profile['curvePreampDb']:.2f}, makeup {profile['curveMakeupDb']:.2f})")

    print(f"{'Hz':>7} {'measured':>9} {'expected':>9} {'diff':>6} {'coherence':>9}")
    worst = 0.0
    for band in BANDS:
        if band >= fs / 2:
            continue
        sel = (f >= band / 2 ** (1 / 6)) & (f < band * 2 ** (1 / 6))
        if not sel.any():
            continue
        m = 10 * math.log10(np.mean(10 ** (measured[sel] / 10)))
        e = 10 * math.log10(np.mean(10 ** (expected[sel] / 10)))
        c = coh[sel].mean()
        mark = ""
        if c > 0.95:
            worst = max(worst, abs(m - e))
        else:
            mark = " (weak signal, not counted)"
        print(f"{band:7.0f} {m:9.2f} {e:9.2f} {m - e:6.2f} {c:9.3f}{mark}")
    at1k = (f >= 1000 / 2 ** (1 / 6)) & (f < 1000 * 2 ** (1 / 6))
    level1k = 10 * math.log10(np.mean(10 ** ((measured[at1k] - 20 * math.log10(boost)) / 10)))
    print(f"Largest gap to the expected curve: {worst:.2f} dB")
    print(f"Level at 1 kHz, EQ on against off (normalization aside): {level1k:+.2f} dB "
          f"({'within' if abs(level1k) <= WINDOW_DB + 0.2 else 'OUTSIDE'} ±3 dB)")

    # What the modules add beyond the equalizer: the output minus the input through the expected
    # linear curve (delayed like the limiter). Harmonics of the bass show between the cutoff and
    # 600 Hz; the widener shows in the side channel; with every module off it is only dither.
    delay = round(fs * 0.0015)
    linear = np.zeros_like(xf)
    for ch in range(2):
        z = xf[:, ch] * 10 ** (gain_db / 20)
        for kind, f0, g, q in filters:
            if f0 <= 0 or f0 >= fs / 2 * 0.98 or q <= 0:
                continue
            b, a = biquad(kind, f0, g, q, fs)
            z = signal.lfilter(b, a, z)
        linear[delay:, ch] = z[:-delay]
    residual = yf - linear
    skip = int(fs * 0.2)
    _, pr = signal.welch(residual[skip:, 0], fs, nperseg=8192)
    fr, po = signal.welch(yf[skip:, 0], fs, nperseg=8192)
    print("Added by the modules (residual against the linear curve), left channel:")
    for lo, hi in ((20, 100), (100, 300), (300, 700), (700, 3000), (3000, 12000)):
        sel = (fr >= lo) & (fr < hi)
        rel = 10 * math.log10(pr[sel].sum() / max(po[sel].sum(), 1e-30))
        print(f"  {lo:5d}-{hi:<5d} Hz: {rel:7.1f} dB against the output")
    mid_in = (xf[:, 0] + xf[:, 1]) / 2
    side_in, side_out = (xf[:, 0] - xf[:, 1]) / 2, (yf[:, 0] - yf[:, 1]) / 2
    if np.std(side_in) > 1e-4:
        print(f"Side/mid ratio: in {20 * math.log10(np.std(side_in) / max(np.std(mid_in), 1e-12)):.1f} dB, "
              f"out {20 * math.log10(np.std(side_out) / max(np.std((yf[:, 0] + yf[:, 1]) / 2), 1e-12)):.1f} dB")

    # Limiter: how often it works, and whether anything passed its ceiling.
    over = np.count_nonzero(np.abs(yf) > CEILING + 2 / 32768)
    near = np.count_nonzero(np.abs(yf).max(axis=1) > CEILING * 0.98) / len(yf) * 100
    print(f"Samples over the limiter ceiling (-0.5 dBFS): {over}; frames near it: {near:.2f} %")

    # Clicks: a step in the output far larger than the input's steps around it, scaled by the curve's top gain.
    top = 10 ** ((expected[f > 20].max()) / 20)
    window = int(fs * 0.005)
    clicks = 0
    for ch in range(2):
        din = np.abs(np.diff(xf[:, ch]))
        dout = np.abs(np.diff(yf[:, ch]))
        bound = maximum_filter1d(din, size=2 * window + 1) * top * 2.0 + 8 / 32768
        clicks += int(np.count_nonzero(dout > bound))
    print(f"Suspected clicks: {clicks}")

    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
        sel = (f > 20) & (f < fs / 2)
        plt.figure(figsize=(10, 5))
        plt.semilogx(f[sel], measured[sel], label="measured (in the app)")
        plt.semilogx(f[sel], expected[sel], "--", label="expected (computed here)")
        plt.grid(True, which="both", alpha=0.3)
        plt.xlabel("Hz")
        plt.ylabel("dB")
        plt.title(f"{profile.get('displayName')} — correction {profile['correction']} %")
        plt.legend()
        png = wav.with_suffix(".png")
        plt.savefig(png, dpi=110, bbox_inches="tight")
        print("Plot:", png)
    except ImportError:
        pass


if __name__ == "__main__":
    main()
