#!/usr/bin/env python3
"""Render TN-HUD's ringtones, message tones and alarm. Original compositions; every file is made here from the notes below.

  ringtones    TN-HUD Breach      128 BPM  D minor      driving spiccato cello, industrial bass, a cello line over it
               TN-HUD Blackwall   116 BPM  F# Phrygian  a low drone, tremolo, a heartbeat, torn data
               TN-HUD Netrunner   122 BPM  C minor      a glass arpeggio against spiccato cello, electro kit, a pad
  messages     TN-HUD Shard       a data chirp                TN-HUD Signal   plucked cello and glass, for someone who matters
               TN-HUD Drift       two soft falling notes      TN-HUD Relay    a wooden double knock and an answer
  alarm        TN-HUD Dawn        84 BPM   D minor      air and single notes first, then the cellos, then a pulse

The three ringtones are the ones in tones/tidal (kept as the scores' first form). This renderer took over from SuperCollider so
that they come out the same every time, in stereo, and made for a phone: tails run over the loop's seam instead of being cut,
the bass gets overtones a small speaker can play, next to nothing under 90 Hz eats the headroom, and all are levelled alike (EBU R128:
ringtones and the alarm -14 LUFS, messages -16, true peak -1.5 dB).

The cellos are VSCO-2 Community Edition (CC0), which tones/tidal/render.sh downloads to tones/tidal/samples; everything else is
synthesised here.

Run:  uv run --python 3.12 --with numpy --with scipy tones/make-tones.py [out_dir] [name ...]
      (needs ffmpeg with libopus; out_dir defaults to app/assets/tones)
"""
import json
import os
import re
import subprocess
import sys
import tempfile

import numpy as np
from scipy.io import wavfile
from scipy.signal import fftconvolve, lfilter

SR = 48000
HERE = os.path.dirname(os.path.abspath(__file__))
SAMPLES = os.path.join(HERE, 'tidal', 'samples')
rng = np.random.default_rng(2077)


def hz(n):
    """MIDI note number to Hz"""
    return 440.0 * 2 ** ((n - 69) / 12)


def pan(x, p):
    """mono to stereo, p 0 left .. 1 right, equal power"""
    return np.stack([x * np.cos(p * np.pi / 2), x * np.sin(p * np.pi / 2)], 1) * 1.414


class Mix:
    """a stereo buffer sounds are placed in; what runs past the loop's end is folded onto its start"""

    def __init__(self, sec, tail=4.0):
        self.n = int(round(sec * SR))
        self.b = np.zeros((self.n + int(tail * SR), 2))

    def add(self, x, at, vol=1.0, p=0.5):
        if x.ndim == 1:
            x = pan(x, p)
        i = int(round(at * SR))
        j = min(len(self.b), i + len(x))
        if 0 <= i < j:
            self.b[i:j] += x[:j - i] * vol

    def folded(self, amount=1.0):
        out, t = self.b[:self.n].copy(), self.b[self.n:]
        out[:len(t)] += t[:self.n] * amount
        return out


# ------------------------------------------------------------------ filters and room
def biquad(x, kind, f, q=0.7, db=0.0, zi=None):
    """RBJ cookbook: 'lp', 'hp', 'bp', 'peak', 'high' (shelf)"""
    w = 2 * np.pi * min(f, SR * 0.45) / SR
    c, s = np.cos(w), np.sin(w)
    a, g = s / (2 * q), 10 ** (db / 40)
    if kind == 'lp':
        b, d = [(1 - c) / 2, 1 - c, (1 - c) / 2], [1 + a, -2 * c, 1 - a]
    elif kind == 'hp':
        b, d = [(1 + c) / 2, -(1 + c), (1 + c) / 2], [1 + a, -2 * c, 1 - a]
    elif kind == 'bp':
        b, d = [a, 0, -a], [1 + a, -2 * c, 1 - a]
    elif kind == 'peak':
        b, d = [1 + a * g, -2 * c, 1 - a * g], [1 + a / g, -2 * c, 1 - a / g]
    else:
        r = 2 * np.sqrt(g) * a
        b = [g * ((g + 1) + (g - 1) * c + r), -2 * g * ((g - 1) + (g + 1) * c), g * ((g + 1) + (g - 1) * c - r)]
        d = [(g + 1) - (g - 1) * c + r, 2 * ((g - 1) - (g + 1) * c), (g + 1) - (g - 1) * c - r]
    b, d = np.array(b) / d[0], np.array(d) / d[0]
    return lfilter(b, d, x, axis=0) if zi is None else lfilter(b, d, x, axis=0, zi=zi)


def sweep(x, freq, q=0.9):
    """a low-pass whose corner follows `freq` (one value a sample), in short blocks"""
    out, z, k = np.zeros_like(x), np.zeros(2), 96
    for i in range(0, len(x), k):
        out[i:i + k], z = biquad(x[i:i + k], 'lp', float(freq[i]), q, zi=z)
    return out


def room(sec, bright=5000, pre=0.012, seed=1):
    """an impulse response: decaying noise, darker as it fades, different left and right"""
    r = np.random.default_rng(seed)
    n = int(sec * SR)
    t = np.arange(n) / SR
    x = r.standard_normal((n, 2)) * np.exp(-6.9 * t / sec)[:, None]
    dark = biquad(x, 'lp', bright * 0.35)
    m = np.minimum(1, t / (sec * 0.5))[:, None]
    x = biquad(biquad(x, 'lp', bright) * (1 - m) + dark * m, 'hp', 220)
    x = np.concatenate([np.zeros((int(pre * SR), 2)), x])
    return x / np.sqrt(np.sum(x ** 2) / 2)


def wet(b, ir, amount):
    return b + np.stack([fftconvolve(b[:, c], ir[:, c])[:len(b)] for c in (0, 1)], 1) * amount


def echo(b, sec, fb=0.35, amount=0.4, n=6):
    """a ping-pong delay"""
    out, d, g = b.copy(), int(sec * SR), amount
    src = b
    for k in range(1, n + 1):
        src = src[:, ::-1]
        out[k * d:] += src[:len(b) - k * d] * g
        g *= fb
    return out


# ------------------------------------------------------------------ instruments
_cache = {}


def bank(name):
    if name not in _cache:
        d = os.path.join(SAMPLES, name)
        if not os.path.isdir(d):
            sys.exit('no cello samples: run tones/tidal/render.sh once, it downloads them')
        L = []
        for f in sorted(os.listdir(d)):
            sr, x = wavfile.read(os.path.join(d, f))
            x = x.astype(float) / np.iinfo(x.dtype).max
            on = np.argmax(np.abs(x).max(1) > 0.02 * np.abs(x).max())       # the sample's silence before the bow
            L.append((int(re.search(r'_(\d+)', f).group(1)), sr, x[max(0, on - 60):]))
        _cache[name] = L
    return _cache[name]


def cello(name, note, sec, vol=1.0, p=0.5, release=0.12):
    """the nearest recorded note, moved to pitch; level evened across the notes"""
    m, sr, x = min(bank(name), key=lambda s: abs(s[0] - note))
    step = 2 ** ((note - m) / 12) * sr / SR
    n = int((sec + release) * SR)
    at = np.arange(n) * step
    at = at[at < len(x) - 1]
    y = np.stack([np.interp(at, np.arange(len(x)), x[:, c]) for c in (0, 1)], 1)
    y /= np.sqrt(np.mean(y[:int(0.4 * SR)] ** 2)) + 1e-9
    e = np.minimum(1, (len(y) - np.arange(len(y))) / (release * SR))
    y = biquad(y, 'hp', max(70, hz(note) * 0.7)) * e[:, None] * 0.09 * vol
    w = np.array([np.cos(p * np.pi / 2), np.sin(p * np.pi / 2)]) * 1.414
    return y * w


def saws(f, n, detune=(-0.09, 0.0, 0.1), top=9000):
    """band-limited saws, a few cents apart, left and right different"""
    t = np.arange(n) / SR
    out = np.zeros((n, 2))
    for i, d in enumerate(detune):
        g = f * 2 ** (d / 12)
        ph = 2 * np.pi * (g * t + rng.random())
        s = sum(np.sin(k * ph) / k for k in range(1, max(2, int(min(top, SR * 0.45) / g))))
        out += pan(s * 0.5, 0.5 + (i - (len(detune) - 1) / 2) * 0.35)
    return out / len(detune)


def reese(note, sec, lo, hi, drive=2.2):
    """an industrial bass: detuned saws through a moving filter, driven so a small speaker hears its overtones"""
    n = int(sec * SR)
    x = saws(hz(note), n, (-0.14, 0.0, 0.13), 5000)
    f = np.linspace(lo, hi, n)
    x = np.stack([sweep(x[:, c], f, 1.6) for c in (0, 1)], 1)
    e = np.minimum(1, np.arange(n) / (0.01 * SR)) * np.minimum(1, (n - np.arange(n)) / (0.03 * SR))
    return np.tanh(x * drive) * e[:, None] * 0.5


def pad(notes, sec, lo, hi):
    n = int((sec + 0.5) * SR)
    x = sum(saws(hz(m), n, (-0.12, -0.04, 0.05, 0.13), 7000) for m in notes) / len(notes)
    f = np.interp(np.arange(n), [0, n / 2, n], [lo, hi, lo])
    x = np.stack([sweep(x[:, c], f, 0.8) for c in (0, 1)], 1)
    e = np.minimum(1, np.arange(n) / (0.25 * SR)) * np.minimum(1, (n - np.arange(n)) / (0.5 * SR))
    return x * e[:, None] * 0.6


def glass(note, sec=0.9, bright=1.0):
    """struck glass: a sine with a quick inharmonic shimmer; the interface's own sounds are its small relatives (Sfx.java)"""
    n = int(sec * SR)
    t = np.arange(n) / SR
    f = hz(note)
    mod = np.sin(2 * np.pi * f * 3.01 * t) * 1.3 * bright * np.exp(-t / 0.05)
    x = np.sin(2 * np.pi * f * t + mod) * np.exp(-t / (sec * 0.26))
    x += 0.22 * bright * np.sin(2 * np.pi * f * 2.76 * t) * np.exp(-t / (sec * 0.08))
    return x * np.minimum(1, t / 0.0015) * np.minimum(1, (sec - t) / 0.05) * 0.5


def chip(note, sec=0.09):
    n = int(sec * SR)
    t = np.arange(n) / SR
    x = sum(np.sin(2 * np.pi * hz(note) * k * t) / k for k in (1, 3, 5, 7) if hz(note) * k < SR * 0.4)
    return x * np.exp(-t / (sec * 0.35)) * np.minimum(1, t / 0.001) * 0.35


def kick(deep=1.0):
    n = int(0.32 * SR)
    t = np.arange(n) / SR
    f = 54 + 120 * np.exp(-t / 0.028)
    x = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / (0.11 * deep))
    x += biquad(rng.standard_normal(n), 'bp', 2600, 0.8) * np.exp(-t / 0.004) * 0.5     # the beater: what a phone plays of a kick
    return np.tanh(x * 2.0) * 0.6


def snare():
    n = int(0.24 * SR)
    t = np.arange(n) / SR
    x = biquad(rng.standard_normal(n), 'bp', 2100, 0.5) * np.exp(-t / 0.055) * 1.6
    x += np.sin(2 * np.pi * 196 * t) * np.exp(-t / 0.05) * 0.5
    for d in (0.0, 0.011, 0.021):
        x += biquad(rng.standard_normal(n), 'bp', 1300, 1.0) * (t >= d) * np.exp(-np.clip(t - d, 0, None) / 0.007) * 0.9
    return np.tanh(x) * 0.42


def hat(acc=1.0, open_=False):
    n = int((0.16 if open_ else 0.05) * SR)
    t = np.arange(n) / SR
    x = sum(np.sign(np.sin(2 * np.pi * f * t + f)) for f in (4021, 5333, 6217, 7411, 8630)) * 0.12 + rng.standard_normal(n) * 0.4
    return biquad(x, 'hp', 7000) * np.exp(-t / (0.05 if open_ else 0.012)) * 0.2 * acc


def pump(n, beats, beat, depth=0.4, sec=0.22):
    """the strings step back under each kick"""
    g = np.ones(n)
    k = int(sec * SR)
    s = 1 - depth * (1 - np.arange(k) / k) ** 1.6
    for b in beats:
        i = int(b * beat * SR)
        j = min(n, i + k)
        if i < n:
            g[i:j] = np.minimum(g[i:j], s[:j - i])
    return g[:, None]


# ------------------------------------------------------------------ the ringtones
MINOR = [0, 2, 3, 5, 7, 8, 10]


def breach():
    beat = 60 / 128
    bar, bars = 4 * beat, 12
    S, D, B, X = (Mix(bars * bar) for _ in range(4))
    r = np.random.default_rng(12)
    prog = [50, 46, 41, 48]                                       # D Bb F C
    ost = [0, 0, 7, 0, 12, 0, 7, -5]
    acc = [1, .62, .7, 1, .62, .7, 1, .7]
    kicks = []
    for b in range(bars):
        root, at = prog[b % 4], b * bar
        for s, iv in enumerate(ost):
            S.add(cello('cellospicc', root + iv, 0.30, 1.15 * acc[s] * (1.1 if b < 2 else 0.95), 0.42), at + s * beat / 2)
            if b >= 2:
                S.add(cello('cellospicc', root + iv + 12, 0.26, 0.6 * acc[s], 0.66), at + s * beat / 2 + 0.006)
        for q in range(4):
            S.add(cello('cellosus', root - 12, beat * 1.02, 0.6 if q % 2 == 0 else 0.45, 0.55), at + q * beat)
        if b >= 2:
            B.add(reese(root - 12, bar * 0.96, 420 + 90 * (b % 4), 900 + 160 * (b % 4)), at, 0.5)
            for q in (0, 2, 2.5):
                if not (b == 5 and q > 1):
                    kicks.append(b * 4 + q)
                    D.add(kick(), at + q * beat, 0.95)
            for s in range(16):
                if r.random() > 0.18 or s % 4 == 2:
                    D.add(hat(1.2 if s % 4 == 2 else 0.6), at + s * beat / 4, 0.8, 0.35 + 0.3 * r.random())
        if b >= 4:
            for q in (1, 3):
                if not (b == 5 and q == 3):                         # a beat held back before the line comes in
                    D.add(snare(), at + q * beat, 0.8, 0.52)
            scale = [62 + 12 * (k // 7) + MINOR[k % 7] for k in range(10)]
            for s in range(16):                                      # runs, thinner under the line
                if r.random() < (0.45 if b < 6 else 0.22):
                    S.add(cello('cellospicc', scale[r.integers(10)], 0.16, 0.55, 0.2 + 0.6 * r.random()), at + s * beat / 4)
        if b >= 2 and b != 5:
            S.add(cello('cellotrem', root + [0, 7, 12][r.integers(3)], beat * 2, 0.42, 0.75), at + beat * 2)
        if b == 5:
            for k in range(8):
                S.add(cello('cellotrem', 62 + 12 * (k // 7) + MINOR[k % 7], beat / 2 * 1.1, 0.7 + 0.05 * k, 0.5), at + k * beat / 2)
    line = [(62, 2), (65, 1), (64, 1), (62, 3), (60, 1), (60, 2), (62, 1), (64, 1), (65, 2), (64, 2), (69, 3), (67, 1), (65, 2), (64, 1), (62, 1)]
    t = 6 * bar
    for m, q in line:
        S.add(cello('cellosus', m, q * beat, 1.35, 0.5, 0.22), t)
        S.add(cello('cellosus', m - 12, q * beat, 0.7, 0.58, 0.22), t)
        t += q * beat
    for b in range(8, bars):
        for s, iv in enumerate([0, 7, 12, 15, 12, 7, 19, 12]):
            if r.random() < 0.6:
                X.add(glass(prog[b % 4] + 24 + iv, 0.4), b * bar + s * beat / 2, 0.32, 0.25 + 0.5 * (s % 2))
    g = pump(len(S.b), kicks, beat)
    S.b = wet(S.b, room(1.5), 0.32) * g
    B.b *= pump(len(B.b), kicks, beat, 0.7)
    D.b = wet(D.b, room(0.5, 7000, 0.004, 2), 0.12)
    X.b = wet(echo(X.b, beat * 0.75), room(1.8, 8000), 0.3)
    return S.folded(.5) + B.folded(.5) * 0.55 + D.folded(.5) * 0.62 + X.folded(.5)


def blackwall():
    beat = 60 / 116
    bar, bars = 4 * beat, 12
    S, D, B, X = (Mix(bars * bar) for _ in range(4))
    r = np.random.default_rng(66)
    prog = [54, 50, 52, 49]                                       # F# D E C#
    phr = [0, 1, 3, 5, 7, 8, 10]
    kicks = []
    for b in range(bars):
        root, at = prog[b % 4], b * bar
        B.add(reese(root - 12, bar * 1.0, 300 + 500 * abs(np.sin(b * .8)), 950, 2.8), at, 0.62)
        S.add(cello('cellosus', root - 12, bar, 0.9, 0.5, 0.3), at)
        S.add(cello('cellotrem', root + 12 + [0, 1, 7, 6][b % 4], bar, 0.5 if b < 8 else 0.7, 0.3, 0.3), at)
        S.add(cello('cellospicc', root, 0.4, 0.9, 0.55), at)          # a bow stroke on each bar, so the first ring speaks at once
        if b >= 2:
            for q in ((0, .75) if b < 8 else (0, .75, 2)):
                kicks.append(b * 4 + q)
                D.add(kick(1.3), at + q * beat, 1.0 if q != .75 else 0.7)
            for s in range(8):
                if r.random() < 0.6:
                    D.add(hat(0.8, r.random() < .2), at + s * beat / 2, 0.8, 0.2 + 0.6 * r.random())
        if b >= 4:
            for s in range(16):
                if r.random() < 0.34:
                    k = int(r.integers(12))
                    x = chip(78 + 12 * (k // 7) + phr[k % 7], 0.05)
                    x = np.round(x * 7) / 7                             # torn: seven steps of level
                    for j in range(3 if r.random() < .35 else 1):
                        X.add(x, at + s * beat / 4 + j * beat / 12, 0.42, r.random())
        if b >= 8:
            S.add(cello('cellotrem', root + 24, bar, 0.5, 0.72, 0.3), at)
            for s in range(8):
                X.add(chip(root + 12, 0.12), at + s * beat / 2, 0.75 if s % 2 == 0 else 0.45, 0.62)
    motif = [(66, 2), (67, 1), (66, 1), (64, 3), (62, 1), (61, 2), (62, 1), (64, 1), (66, 2), (67, 2), (69, 2), (67, 1), (66, 1), (67, 2), (66, 1), (61, 1)]
    t = 6 * bar
    for m, q in motif:
        S.add(cello('cellosus', m, q * beat, 1.3, 0.55, 0.25), t)
        S.add(cello('cellosus', m + 12 if m < 65 else m - 12, q * beat, 0.5, 0.45, 0.25), t)
        t += q * beat
    S.b = wet(S.b, room(2.6, 4200), 0.45) * pump(len(S.b), kicks, beat, 0.3)
    B.b *= pump(len(B.b), kicks, beat, 0.6)
    X.b = wet(echo(biquad(X.b, 'hp', 1200), beat * .75, 0.45, 0.45), room(2.0, 7000), 0.25)
    return S.folded(.5) + B.folded(.5) * 0.6 + wet(D.b, room(.7, 5000, .004, 2), .15)[:S.n] * 0.62 + X.folded(.5) * 0.8


def netrunner():
    beat = 60 / 122
    bar, bars = 4 * beat, 12
    S, D, B, X = (Mix(bars * bar) for _ in range(4))
    r = np.random.default_rng(7)
    prog = [48, 44, 41, 43]                                       # Cm9 Abmaj7 Fm9 G7sus4
    arp = [[0, 7, 12, 15, 14, 12, 7, 3], [0, 7, 12, 16, 14, 12, 7, 4], [0, 7, 12, 15, 14, 12, 7, 3], [0, 5, 7, 12, 10, 7, 5, 2]]
    chord = [[0, 7, 14, 15], [0, 7, 11, 16], [0, 7, 14, 15], [0, 5, 10, 14]]
    kicks = []
    for b in range(bars):
        i, at = b % 4, b * bar
        root = prog[i]
        for s in range(16):                                       # sixteenths: the arpeggio and its answer an octave up
            iv = arp[i][s % 8]
            X.add(glass(root + 24 + iv + (12 if s >= 8 and s % 2 else 0), 0.45, 0.8 + 0.5 * (b % 4) / 3), at + s * beat / 4, 0.5 if s % 4 == 0 else 0.34, 0.3 + 0.4 * (s % 2))
        for s, iv in enumerate([0, None, 7, 0, None, 12, 7, None]):
            if iv is not None:
                S.add(cello('cellospicc', root + 12 + iv, 0.3, 0.95, 0.6), at + s * beat / 2)
        if b >= 2:
            B.add(reese(root - 12 if root > 42 else root, bar * .94, 340, 520, 1.6), at, 0.6)
            for q in (0, 2.5):
                kicks.append(b * 4 + q)
                D.add(kick(), at + q * beat, 0.9)
            for q in (1, 3):
                D.add(snare(), at + q * beat, 0.6)
            for s in range(16):
                D.add(hat([1.1, .5, .85, .45][s % 4], s == 14), at + s * beat / 4, 0.75, 0.4 + 0.2 * np.sin(s))
        if b >= 4:
            B.add(pad([root + 12 + k for k in chord[i]], bar, 700, 2300), at, 0.42)
    lead = [(67, 2), (63, 1), (62, 1), (60, 3), (63, 1), (65, 2), (67, 1), (68, 1), (67, 3), (62, 1), (72, 2), (70, 1), (67, 1), (65, 2), (63, 1), (62, 1)]
    t = 6 * bar
    for m, q in lead:
        S.add(cello('cellosus', m, q * beat, 1.25, 0.5, 0.25), t)
        S.add(cello('cellosus', m - 12, q * beat, 0.65, 0.46, 0.25), t)
        t += q * beat
    g = pump(len(S.b), kicks, beat, 0.35)
    S.b = wet(S.b, room(1.7), 0.32) * g
    B.b = wet(B.b, room(2.0, 5000), 0.2) * pump(len(B.b), kicks, beat, 0.6)
    X.b = wet(echo(X.b, beat * .75, 0.4, 0.35), room(2.2, 9000), 0.28)
    return S.folded(.5) + B.folded(.5) * 0.6 + wet(D.b, room(.5, 7000, .004, 2), .12)[:S.n] * 0.55 + X.folded(.5) * 0.85


# ------------------------------------------------------------------ the messages
def shard():
    X = Mix(1.1, 0.4)
    for i, (m, v) in enumerate(((86, .6), (86, .5), (93, .9))):       # D6 D6 A6
        X.add(glass(m, 0.5 if i == 2 else 0.16, 1.2), i * 0.062, v, 0.35 + 0.15 * i)
        X.add(chip(m, 0.03), i * 0.062, 0.3 * v)
    return wet(echo(X.b, 0.13, 0.3, 0.25, 3), room(0.8, 9000), 0.16)[:X.n]


def signal():
    X = Mix(1.5, 0.4)
    X.add(cello('cellospicc', 50, 0.5, 1.5, 0.45), 0)
    X.add(cello('cellospicc', 57, 0.5, 1.5, 0.55), 0.13)
    X.add(glass(86, 0.7), 0.13, 0.5, 0.4)
    X.add(cello('cellospicc', 62, 0.6, 1.3, 0.5), 0.26)
    X.add(glass(93, 1.0), 0.26, 0.6, 0.6)
    return wet(X.b, room(1.1, 7000), 0.22)[:X.n]


def drift():
    X = Mix(1.9, 0.4)
    X.add(glass(81, 1.2, 0.35), 0, 0.7, 0.4)                          # A5 to F5, hardly struck
    X.add(glass(77, 1.6, 0.3), 0.2, 0.8, 0.6)
    X.add(glass(65, 1.5, 0.1), 0.2, 0.5)
    return wet(X.b, room(1.8, 4500), 0.4)[:X.n]


def relay():
    X = Mix(1.0, 0.4)
    n = int(.12 * SR)
    t = np.arange(n) / SR
    for i, (f, v) in enumerate(((587, .8), (587, .55))):
        k = (np.sin(2 * np.pi * f * t) * np.exp(-t / .018) + np.sin(2 * np.pi * f * 2.9 * t) * np.exp(-t / .006) * .5) * np.minimum(1, t / .0008)
        X.add(k, i * .11, v, .4 + .2 * i)
    X.add(glass(81, .55, .7), .24, .55)
    return wet(X.b, room(.7, 6000), .2)[:X.n]


# ------------------------------------------------------------------ the alarm
def dawn():
    beat = 60 / 84
    bar, bars = 4 * beat, 16
    S, B, X, D = (Mix(bars * bar) for _ in range(4))
    r = np.random.default_rng(3)
    prog = [50, 46, 41, 48]
    chord = [[0, 7, 14, 15], [0, 7, 14, 16], [0, 7, 14, 16], [0, 7, 14, 16]]
    bell = [0, 7, 14, 12, 19, 14, 12, 7]
    for b in range(bars):
        i, at, up = b % 4, b * bar, min(1, 0.35 + b / 9)
        root = prog[i]
        B.add(pad([root + 12 + k for k in chord[i]], bar, 500 + 60 * b, 900 + 130 * b), at, 0.55 * up)
        for s, iv in enumerate(bell):
            if b >= 3 or s in (0, 2, 5):
                X.add(glass(root + 24 + iv, 1.2, 0.3 + 0.05 * b), at + s * beat / 2, (0.55 if s % 2 == 0 else 0.38) * up, 0.3 + 0.4 * r.random())
        if b >= 4:
            for s, iv in enumerate([0, None, 7, None, 12, None, 7, 5]):
                if iv is not None:
                    S.add(cello('cellospicc', root + 12 + iv, 0.35, 0.75 * up, 0.4), at + s * beat / 2)
        if b >= 8:
            S.add(cello('cellosus', root, bar, 0.4, 0.55, 0.4), at)
            for q in range(4):
                D.add(kick(), at + q * beat, 0.3)
            for s in range(8):
                D.add(hat(0.8 if s % 2 else 0.4), at + s * beat / 2, 0.6, 0.6)
    line = [(69, 3), (67, 1), (65, 3), (62, 1), (60, 2), (65, 2), (67, 4), (69, 2), (72, 2), (70, 2), (69, 1), (65, 1), (67, 2), (65, 2), (64, 3), (62, 1)]
    t = 8 * bar
    for m, q in line:
        S.add(cello('cellosus', m, q * beat, 1.15, 0.5, 0.35), t)
        t += q * beat
    S.b = wet(S.b, room(2.2, 5000), 0.4)
    X.b = wet(echo(X.b, beat * .75, 0.45, 0.4), room(2.8, 7000), 0.35)
    B.b = wet(B.b, room(2.8, 4000), 0.3)
    return S.folded(.4) + B.folded(.4) * 0.5 + X.folded(.4) * 0.9 + D.folded(.4) * 0.6


# ------------------------------------------------------------------ mastering
def master(x, loop):
    """for a phone's speakers: no rumble, overtones for the bass, a little presence, held together, then a limiter"""
    x = biquad(biquad(x, 'hp', 95), 'hp', 80)
    low = biquad(x, 'lp', 180)
    x = x - low * 0.35 + biquad(np.tanh(low * 6) * 0.25, 'bp', 420, 0.5)
    x = biquad(biquad(x, 'peak', 330, 0.9, -1.5), 'peak', 2600, 0.6, 4.0)
    x = biquad(x, 'high', 7000, 0.7, 3.0)
    p = np.sqrt(biquad(np.mean(x ** 2, 1), 'lp', 12).clip(0)) + 1e-6
    ref = np.percentile(p, 80)
    g = np.minimum(1, (p / ref) ** -0.35)                             # gently: loud parts come down by a third
    x = x * g[:, None]
    f = int((0.004 if loop else 0.0005) * SR)
    x[:f] *= np.linspace(0, 1, f)[:, None]
    f = int((0.004 if loop else 0.12) * SR)
    x[-f:] *= np.linspace(1, 0, f)[:, None]
    return x


def limit(x, ceil):
    """a look-ahead limiter: 2 ms ahead, 60 ms to let go; peaks measured four times oversampled"""
    from scipy.ndimage import maximum_filter1d, uniform_filter1d
    from scipy.signal import resample_poly
    up = np.abs(resample_poly(x, 4, 1, axis=0)).max(1)
    pk = up[:len(x) * 4].reshape(-1, 4).max(1)
    need = np.minimum(1, ceil / np.maximum(pk, 1e-9))
    w = int(.002 * SR)
    hold = -maximum_filter1d(-need, 2 * w + 1)
    rel = np.exp(-1 / (.06 * SR))
    out, y = np.empty_like(hold), 1.0
    for i, v in enumerate(hold):
        y = v if v < y else 1 - (1 - y) * rel if 1 - (1 - y) * rel < v else v
        out[i] = y
    return x * uniform_filter1d(out, w)[:, None]


def loudness(path):
    r = subprocess.run(['ffmpeg', '-hide_banner', '-i', path, '-af', 'loudnorm=print_format=json', '-f', 'null', '-'], capture_output=True, text=True).stderr
    j = json.loads(r[r.rindex('{'):r.rindex('}') + 1])
    return float(j['input_i']), float(j['input_tp'])


def save(name, x, loop, target):
    x = master(x, loop)
    x /= np.abs(x).max()
    with tempfile.TemporaryDirectory() as d:
        wav = os.path.join(d, 'a.wav')
        gain = 0.3
        for _ in range(4):                                            # level, limit, measure, again
            y = limit(x * gain, 10 ** (-1.8 / 20))
            wavfile.write(wav, SR, (y * 8388607).astype(np.int32) * 256)
            got, tp = loudness(wav)
            if abs(got - target) < 0.2:
                break
            gain *= 10 ** ((target - got) / 20)
        out = os.path.join(OUT, name + '.ogg')
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', wav, '-c:a', 'libopus', '-b:a', '96k', '-vbr', 'on', '-metadata', 'title=' + name,
                        '-metadata', 'artist=TN-HUD', out], check=True)
    i, tp = loudness(out)
    print('%-18s %6.2f s  %6.1f LUFS  %5.1f dBTP  %4d kB' % (name, len(x) / SR, i, tp, os.path.getsize(out) // 1024))


TONES = {'Breach': (breach, True, -14), 'Blackwall': (blackwall, True, -14), 'Netrunner': (netrunner, True, -14), 'Dawn': (dawn, True, -14),
         'Shard': (shard, False, -16), 'Signal': (signal, False, -16), 'Drift': (drift, False, -16), 'Relay': (relay, False, -16)}

if __name__ == '__main__':
    OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, '..', 'app', 'assets', 'tones')
    os.makedirs(OUT, exist_ok=True)
    for n in sys.argv[2:] or TONES:
        make, loop, level = TONES[n]
        save('TN-HUD ' + n, make(), loop, level)
