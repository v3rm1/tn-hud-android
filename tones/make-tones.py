#!/usr/bin/env python3
"""Synthesise TN-HUD's ringtone and message tone (original compositions, no samples).

  TN-HUD Breach.ogg   ringtone, ~22.5 s, loops cleanly: a dynamic combat cue at 128 BPM in D minor
                      (Dm - Bb - F - C). Driving spiccato cello ostinato with a contrabass under it, a light
                      EDM beat (soft kick, clap, shaker), then a legato cello line over it, all in a small hall.
  TN-HUD Shard.ogg    message tone, ~0.7 s: a data chirp, three bright pulses with a little pitch flick and echo.

The cello is modelled, not sampled: band-limited saws (several detuned players) with bow noise, vibrato that
grows into each note, and body resonances from a bank of peaking filters.

Run:  uv run --python 3.12 --with numpy --with scipy tones/make-tones.py [out_dir]
      (needs ffmpeg with libopus for .ogg; writes .wav without it)
"""
import os
import shutil
import subprocess
import sys
import wave

import numpy as np
from scipy.signal import lfilter

SR = 44100
rng = np.random.default_rng(2077)


def note(n):
    """MIDI note number to Hz"""
    return 440.0 * 2 ** ((n - 69) / 12)


def place(buf, sound, at):
    i = int(at * SR)
    j = min(len(buf), i + len(sound))
    if 0 <= i < len(buf):
        buf[i:j] += sound[: j - i]


# ------------------------------------------------------------------ filters
def biquad(x, kind, f, q=0.7, gain_db=0.0):
    """RBJ cookbook biquads: 'lp', 'hp', 'bp', 'peak'"""
    w = 2 * np.pi * f / SR
    cw, sw = np.cos(w), np.sin(w)
    a = sw / (2 * q)
    A = 10 ** (gain_db / 40)
    if kind == 'lp':
        b = [(1 - cw) / 2, 1 - cw, (1 - cw) / 2]; aa = [1 + a, -2 * cw, 1 - a]
    elif kind == 'hp':
        b = [(1 + cw) / 2, -(1 + cw), (1 + cw) / 2]; aa = [1 + a, -2 * cw, 1 - a]
    elif kind == 'bp':
        b = [a, 0, -a]; aa = [1 + a, -2 * cw, 1 - a]
    else:
        b = [1 + a * A, -2 * cw, 1 - a * A]; aa = [1 + a / A, -2 * cw, 1 - a / A]
    return lfilter(b, aa, x)


def reverb(x, wet=0.25, size=1.0):
    """Schroeder: four combs into two all-passes"""
    out = np.zeros_like(x)
    for d, g in ((1557, 0.84), (1617, 0.83), (1491, 0.85), (1422, 0.86)):
        d = int(d * size)
        a = np.zeros(d + 1); a[0] = 1; a[d] = -g
        out += lfilter([1], a, x)
    out /= 4
    for d, g in ((225, 0.5), (556, 0.5)):
        b = np.zeros(d + 1); b[0] = -g; b[d] = 1
        a = np.zeros(d + 1); a[0] = 1; a[d] = -g
        out = lfilter(b, a, out)
    out = biquad(out, 'lp', 5000)
    return x * (1 - wet) + out * wet


# ------------------------------------------------------------------ cello
def blsaw(f, n):
    """band-limited saw by additive partials (f may be an array of instantaneous Hz)"""
    f = np.broadcast_to(np.asarray(f, dtype=float), (n,))
    ph = 2 * np.pi * np.cumsum(f) / SR
    out = np.zeros(n)
    fmax = float(np.max(f))
    for k in range(1, int(min(60, (SR / 2 - 500) / fmax)) + 1):
        out += np.sin(k * ph) / k
    return out * 0.6


def cello(midi, sec, style='legato', vol=1.0, players=3):
    """style 'legato' (slow bow, growing vibrato) or 'spiccato' (short bounced bow)"""
    n = int(sec * SR)
    t = np.arange(n) / SR
    f0 = note(midi)
    out = np.zeros(n)
    for p in range(players):
        det = 1 + (p - (players - 1) / 2) * 0.0035
        if style == 'legato':
            depth = 0.006 * np.minimum(1, t / 0.45)
            vib = 1 + depth * np.sin(2 * np.pi * (5.2 + 0.3 * p) * t + p)
        else:
            vib = 1 + 0.0015 * np.sin(2 * np.pi * 6 * t + p)
        out += blsaw(f0 * det * vib, n)
    out /= players
    bow = biquad(rng.standard_normal(n), 'bp', min(3500, f0 * 6), 0.8) * 0.06   # rosin and hair
    if style == 'spiccato':
        e = np.minimum(1, t / 0.006) * np.exp(-t / 0.07)
        bow *= np.exp(-t / 0.02) * 3
    else:
        e = np.minimum(1, t / 0.12) * np.minimum(1, (sec - t) / 0.15).clip(0, 1)
    x = (out + bow) * e
    # body: the cello's main resonances, then soften the top
    for f, g, q in ((110, 4, 1.2), (220, 5, 1.4), (440, 3, 1.5), (1100, 2, 1.0), (2600, -6, 0.8)):
        x = biquad(x, 'peak', f, q, g)
    x = biquad(x, 'lp', 4200 if style == 'legato' else 5200, 0.6)
    x = biquad(x, 'hp', 50)
    return x * vol


# ------------------------------------------------------------------ light EDM kit
def kick():
    n = int(0.35 * SR)
    t = np.arange(n) / SR
    f = 48 + 85 * np.exp(-t / 0.03)
    body = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.18)
    click = biquad(rng.standard_normal(n), 'hp', 3000) * np.exp(-t / 0.002) * 0.15
    return np.tanh(1.4 * (body + click)) * 0.8


def clap():
    n = int(0.25 * SR)
    t = np.arange(n) / SR
    x = biquad(rng.standard_normal(n), 'bp', 1400, 0.9)
    e = np.zeros(n)
    for d in (0, 0.009, 0.018):                                 # three hands, then the tail
        e += (t >= d) * np.exp(-np.clip(t - d, 0, None) / 0.008)
    e += (t >= 0.025) * np.exp(-np.clip(t - 0.025, 0, None) / 0.08) * 0.6
    return x * e * 0.35


def shaker(accent=False):
    n = int(0.06 * SR)
    t = np.arange(n) / SR
    x = biquad(rng.standard_normal(n), 'hp', 6500)
    e = np.minimum(1, t / 0.008) * np.exp(-t / 0.018)
    return x * e * (0.09 if accent else 0.055)


# ------------------------------------------------------------------ ringtone
def breach():
    bpm = 128
    beat = 60 / bpm
    bar = 4 * beat
    bars = 12
    total = bars * bar
    n = int(total * SR) + SR
    strings = np.zeros(n)
    drums = np.zeros(n)

    prog = [50, 46, 41, 48]                                      # D Bb F C (as cello roots around D3)
    thirds = {50: 3, 46: 4, 41: 4, 48: 4}                        # Dm, Bb, F, C

    # spiccato ostinato in 8ths: root, root, fifth, root, third, root, fifth, octave-down; accents on 1 and the "and" of 2
    for b in range(bars):
        root = prog[b % 4]
        pat = [0, 0, 7, 0, thirds[root], 0, 7, -5]
        for s, iv in enumerate(pat):
            acc = 1.0 if s in (0, 3, 6) else 0.65
            place(strings, cello(root + iv, beat / 2 * 0.95, 'spiccato', 0.55 * acc), b * bar + s * beat / 2)
        # contrabass: one long low root per bar, from bar 3
        if b >= 2:
            place(strings, cello(root - 12, bar * 0.98, 'legato', 0.35, players=2), b * bar)

    # legato cello line (bars 7-12), an original phrase in the cello's singing register
    line = [(62, 2), (65, 1), (64, 1),       # over Dm
            (62, 3), (60, 1),                # over Bb
            (60, 2), (62, 1), (64, 1),       # over F
            (65, 2), (64, 2),                # over C
            (69, 3), (67, 1),                # over Dm
            (65, 2), (64, 1), (62, 1)]       # over Bb, back to D for the loop
    t = 6 * bar
    for m, beats in line:
        place(strings, cello(m, beats * beat * 1.02, 'legato', 0.42), t)
        place(strings, cello(m - 12, beats * beat * 1.02, 'legato', 0.22, players=2), t)   # a second section an octave down
        t += beats * beat

    # light EDM beat: kick from bar 3, shaker 16ths from bar 3, clap on 2 and 4 from bar 5, a lift before bar 7
    K, C = kick(), clap()
    for b in range(2, bars):
        for q in range(4):
            if not (b == 5 and q == 3):                          # drop one kick before the line enters
                place(drums, K, b * bar + q * beat)
            if b >= 4 and q in (1, 3):
                place(drums, C, b * bar + q * beat)
        for s in range(16):
            place(drums, shaker(s % 4 == 2), b * bar + s * beat / 4)

    # sidechain the strings a little under the kick (the EDM pump), only once the beat is in
    duck = np.ones(n)
    for b in range(2, bars):
        for q in range(4):
            i = int((b * bar + q * beat) * SR)
            k = np.arange(int(0.2 * SR))
            seg = 0.55 + 0.45 * (k / len(k)) ** 0.7
            duck[i:i + len(k)] = np.minimum(duck[i:i + len(k)], seg[: max(0, min(len(k), n - i))])
    strings = reverb(strings, 0.28, 1.2) * duck
    mix = strings * 1.0 + reverb(drums, 0.08, 0.8) * 0.55

    mix = mix[: int(total * SR)]
    fade = int(0.012 * SR)                                      # click-free loop point
    mix[:fade] *= np.linspace(0, 1, fade)
    mix[-fade:] *= np.linspace(1, 0, fade)
    return mix


# ------------------------------------------------------------------ message tone: data chirp
def shard():
    total = 0.7
    mix = np.zeros(int(total * SR))
    for i, (f, d) in enumerate(((3100, 0.030), (3100, 0.030), (3700, 0.045))):
        k = int(d * SR)
        t = np.arange(k) / SR
        flick = f * (1 + 0.04 * np.exp(-t / 0.004))             # a tiny downward flick at the start of each pulse
        x = np.sin(2 * np.pi * np.cumsum(flick) / SR) + 0.25 * np.sin(4 * np.pi * np.cumsum(flick) / SR)
        e = np.minimum(1, t / 0.002) * np.exp(-t / (0.012 if i < 2 else 0.02))
        place(mix, x * e * (0.5 if i < 2 else 0.6), i * 0.055)
    d = int(0.11 * SR)
    out = mix.copy()
    out[d:] += mix[:-d] * 0.3
    out[2 * d:] += mix[:-2 * d] * 0.1
    out = biquad(out, 'hp', 400)
    fade = int(0.1 * SR)
    out[-fade:] *= np.linspace(1, 0, fade)
    return out


def save(x, path):
    x = x / max(1e-9, np.max(np.abs(x))) * 0.89               # about -1 dBFS
    pcm = (x * 32767).astype('<i2')
    wav = path + '.wav'
    with wave.open(wav, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
    if shutil.which('ffmpeg'):
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', wav, '-c:a', 'libopus', '-b:a', '128k',
                        '-metadata', 'title=' + os.path.basename(path), '-metadata', 'artist=TN-HUD', path + '.ogg'], check=True)
        os.remove(wav)
        return path + '.ogg'
    return wav


if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.abspath(__file__))
    os.makedirs(out, exist_ok=True)
    print(save(breach(), os.path.join(out, 'TN-HUD Breach')))
    print(save(shard(), os.path.join(out, 'TN-HUD Shard')))
