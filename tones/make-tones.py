#!/usr/bin/env python3
"""Synthesise TN-HUD's ringtone and message tone (original compositions, no samples).

  TN-HUD Breach.ogg   ringtone, ~21 s, loops cleanly: 140 BPM dark synthwave / industrial combat cue in
                      A minor with a Phrygian Bb, four-on-the-floor kick, distorted 16th-note bass, an
                      arpeggio and a lead hook that enter in waves.
  TN-HUD Shard.ogg    message tone, ~1.3 s: a sub hit, a bit-crushed rising arpeggio and a short echo.

Run:  uv run --with numpy tones/make-tones.py [out_dir]     (needs ffmpeg with libopus for .ogg; writes .wav without it)
"""
import os
import shutil
import subprocess
import sys
import wave

import numpy as np

SR = 44100
rng = np.random.default_rng(2077)


def t_axis(sec):
    return np.arange(int(sec * SR)) / SR


def note(n):
    """MIDI note number to Hz"""
    return 440.0 * 2 ** ((n - 69) / 12)


def saw(f, sec):
    ph = np.cumsum(np.full(int(sec * SR), f) / SR) if np.isscalar(f) else np.cumsum(f / SR)
    return 2 * (ph % 1) - 1


def square(f, sec, duty=0.5):
    ph = np.cumsum(np.full(int(sec * SR), f) / SR)
    return np.where(ph % 1 < duty, 1.0, -1.0)


def lowpass(x, cutoff):
    """one-pole low-pass; cutoff may be an array (a filter sweep)"""
    c = np.broadcast_to(np.asarray(cutoff, dtype=float), x.shape)
    a = 1 - np.exp(-2 * np.pi * c / SR)
    y = np.empty_like(x)
    s = 0.0
    for i in range(len(x)):
        s += a[i] * (x[i] - s)
        y[i] = s
    return y


def highpass(x, cutoff):
    return x - lowpass(x, cutoff)


def env(n, attack, decay):
    t = np.arange(n) / SR
    return np.minimum(1, t / max(attack, 1e-4)) * np.exp(-t / decay)


def place(buf, sound, at):
    i = int(at * SR)
    j = min(len(buf), i + len(sound))
    if i < len(buf):
        buf[i:j] += sound[: j - i]


# ------------------------------------------------------------------ drums
def kick():
    n = int(0.32 * SR)
    t = np.arange(n) / SR
    f = 45 + 110 * np.exp(-t / 0.035)
    body = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.16)
    click = rng.standard_normal(n) * np.exp(-t / 0.003) * 0.3
    return np.tanh(2.2 * (body + click)) * 0.9


def snare():
    n = int(0.22 * SR)
    t = np.arange(n) / SR
    noise = highpass(rng.standard_normal(n), 1800) * np.exp(-t / 0.06)
    body = np.sin(2 * np.pi * 190 * t) * np.exp(-t / 0.04)
    return np.tanh(1.6 * (0.7 * noise + 0.6 * body)) * 0.55


def hat(open_=False):
    n = int((0.12 if open_ else 0.035) * SR)
    t = np.arange(n) / SR
    return highpass(rng.standard_normal(n), 7000) * np.exp(-t / (0.04 if open_ else 0.009)) * 0.12


# ------------------------------------------------------------------ ringtone
def breach():
    bpm = 140
    beat = 60 / bpm
    bar = 4 * beat
    bars = 12
    total = bars * bar
    mix = np.zeros(int(total * SR) + SR)

    # chords per bar (root MIDI note, minor/major third): Am Am F E | Am Am Bb E | Am F Bb E
    prog = [(45, 'm'), (45, 'm'), (41, 'M'), (40, 'M'),
            (45, 'm'), (45, 'm'), (46, 'M'), (40, 'M'),
            (45, 'm'), (41, 'M'), (46, 'M'), (40, 'M')]

    K, S, H, HO = kick(), snare(), hat(), hat(True)
    for b in range(bars):
        t0 = b * bar
        for q in range(4):                                     # four on the floor from bar 3; bars 1-2 build
            if b >= 2 or q in (0, 2):
                place(mix, K * (1.0 if b >= 2 else 0.7), t0 + q * beat)
            if b >= 2 and q in (1, 3):
                place(mix, S, t0 + q * beat)
        for s in range(16):
            if s % 4 == 2:
                place(mix, HO, t0 + s * beat / 4)
            else:
                place(mix, H * (0.6 + 0.4 * (s % 2 == 0)), t0 + s * beat / 4)
        if b in (3, 7, 11):                                    # snare roll into the next wave
            for s in range(8):
                place(mix, S * (0.3 + 0.08 * s), t0 + 3 * beat + s * beat / 8)

    # distorted 16th-note bass, octave pumping, filter opening over the first 4 bars
    bass = np.zeros_like(mix)
    for b, (root, _) in enumerate(prog):
        for s in range(16):
            n = root - 12 + (12 if s % 4 == 3 else 0)
            dur = beat / 4 * 0.9
            x = saw(note(n), dur) + 0.5 * square(note(n) * 1.005, dur)
            x *= env(len(x), 0.002, 0.08)
            place(bass, x, b * bar + s * beat / 4)
    sweep = np.clip(np.arange(len(bass)) / (4 * bar * SR), 0, 1)
    bass = np.tanh(3.0 * lowpass(bass, 180 + 1600 * sweep ** 1.5)) * 0.45
    # sidechain: duck the bass under each kick
    duck = np.ones_like(mix)
    for b in range(2, bars):
        for q in range(4):
            i = int((b * bar + q * beat) * SR)
            k = np.arange(int(0.18 * SR))
            duck[i:i + len(k)] = np.minimum(duck[i:i + len(k)], 0.25 + 0.75 * (k / len(k)))
    mix += bass * duck

    # arpeggio (bars 5-12): minor or major triad, up-down in 16ths, square through a bright filter
    arp = np.zeros_like(mix)
    for b in range(4, bars):
        root, q = prog[b]
        third = 3 if q == 'm' else 4
        pattern = [0, third, 7, 12, 7, third, 0, 12, 0, third, 7, 15 if q == 'm' else 16, 12, 7, third, 7]
        for s, iv in enumerate(pattern):
            dur = beat / 4 * 0.8
            x = square(note(root + 24 + iv), dur, 0.3) * env(int(dur * SR), 0.001, 0.06)
            place(arp, x, b * bar + s * beat / 4)
    arp = lowpass(arp, 3800) * 0.16
    mix += arp * (0.5 + 0.5 * duck)

    # lead hook (bars 9-12): an original phrase in A minor/Phrygian, detuned saws with a slide
    hook = [(69, 1.5), (72, 0.5), (71, 1.0), (69, 1.0),      # bar 9
            (65, 1.5), (64, 0.5), (65, 1.0), (67, 1.0),      # bar 10
            (70, 1.5), (69, 0.5), (67, 1.0), (65, 1.0),      # bar 11
            (64, 2.0), (68, 1.0), (69, 1.0)]                 # bar 12 (G# leading back to A)
    lead = np.zeros_like(mix)
    t = 8 * bar
    prev = hook[0][0]
    for n, beats in hook:
        dur = beats * beat
        k = int(dur * SR)
        slide = np.minimum(1, np.arange(k) / (0.04 * SR))
        f = note(prev) + (note(n) - note(prev)) * slide
        vib = 1 + 0.004 * np.sin(2 * np.pi * 5.5 * np.arange(k) / SR) * np.minimum(1, np.arange(k) / (0.25 * SR))
        x = saw(f * vib, dur) + saw(f * vib * 1.007, dur) + 0.5 * saw(f * vib * 0.5, dur)
        e = np.minimum(1, np.arange(k) / (0.01 * SR)) * np.minimum(1, (k - np.arange(k)) / (0.03 * SR))
        place(lead, x * e, t)
        t += dur
        prev = n
    lead = np.tanh(1.5 * lowpass(lead, 2600)) * 0.17
    # a simple stereo-less echo on the lead (dotted eighth)
    d = int(0.75 * beat * SR)
    echo = np.zeros_like(lead)
    echo[d:] = lead[:-d] * 0.35
    echo[2 * d:] += lead[:-2 * d] * 0.15
    mix += lead + echo

    mix = mix[: int(total * SR)]
    fade = int(0.01 * SR)                                       # click-free loop point
    mix[:fade] *= np.linspace(0, 1, fade)
    mix[-fade:] *= np.linspace(1, 0, fade)
    return mix


# ------------------------------------------------------------------ message tone
def shard():
    total = 1.3
    mix = np.zeros(int(total * SR))
    n = int(0.25 * SR)
    t = np.arange(n) / SR
    sub = np.sin(2 * np.pi * np.cumsum(55 + 60 * np.exp(-t / 0.03)) / SR) * np.exp(-t / 0.12)
    place(mix, sub * 0.8, 0)
    seq = [81, 84, 88, 93, 91]                                  # A5 C6 E6 A6 G6: a quick rising "link" figure
    for i, m in enumerate(seq):
        dur = 0.055 if i < 4 else 0.22
        x = square(note(m), dur, 0.25) * env(int(dur * SR), 0.001, 0.05 if i < 4 else 0.12)
        x = np.round(x * 6) / 6                                 # bit-crush for the data edge
        place(mix, x * 0.28, 0.02 + i * 0.06)
    glitch = highpass(rng.standard_normal(int(0.03 * SR)), 5000) * 0.12
    place(mix, glitch, 0.30)
    d = int(0.16 * SR)                                          # two echoes
    out = mix.copy()
    out[d:] += mix[:-d] * 0.4
    out[2 * d:] += mix[:-2 * d] * 0.16
    fade = int(0.2 * SR)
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
