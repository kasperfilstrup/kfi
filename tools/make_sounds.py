#!/usr/bin/env python3
"""Synthesises the workout cue sounds as small WAV files (no external assets, no licensing)."""
import math, struct, wave, os

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")
os.makedirs(OUT, exist_ok=True)

def bell(freq, dur, decay=7.0, partials=((1, 1.0), (2.0, 0.35), (2.76, 0.18), (5.4, 0.08))):
    n = int(SR * dur)
    out = [0.0] * n
    for i in range(n):
        t = i / SR
        env = min(1.0, t / 0.004) * math.exp(-decay * t)
        out[i] = sum(a * math.sin(2 * math.pi * freq * m * t) for m, a in partials) * env
    return out

def tone(freq, dur, vol=1.0):
    n = int(SR * dur)
    out = []
    for i in range(n):
        t = i / SR
        env = min(1.0, t / 0.005) * min(1.0, (dur - t) / 0.02)
        out.append(math.sin(2 * math.pi * freq * t) * env * vol)
    return out

def mix(parts, total):
    n = int(SR * total)
    buf = [0.0] * n
    for start, samples in parts:
        s = int(SR * start)
        for i, v in enumerate(samples):
            if s + i < n:
                buf[s + i] += v
    peak = max(1e-9, max(abs(v) for v in buf))
    return [v / peak * 0.85 for v in buf]

def save(name, samples):
    with wave.open(os.path.join(OUT, name + ".wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, v)) * 32767)) for v in samples))

# round start: bright rising two-note pling
save("start", mix([(0.0, bell(660, 0.5)), (0.09, bell(990, 0.55))], 0.65))
# round end: falling two-note pling, a bit warmer
save("end", mix([(0.0, bell(880, 0.5, 6)), (0.13, bell(587, 0.6, 6))], 0.75))
# countdown tick for 3-2-1
save("tick", mix([(0.0, tone(760, 0.09))], 0.1))
# hydration break: gentle three-note arpeggio
save("hydrate", mix([(0.0, bell(523, 0.5, 5)), (0.16, bell(659, 0.5, 5)), (0.32, bell(784, 0.7, 5))], 1.05))
# switch sides: soft double chime
save("switch_side", mix([(0.0, bell(440, 0.45, 8)), (0.14, bell(554, 0.5, 8))], 0.65))
# done: little fanfare
save("done", mix([(0.0, bell(523, 0.6, 4)), (0.15, bell(659, 0.6, 4)), (0.30, bell(784, 0.6, 4)), (0.46, bell(1047, 1.0, 3.5))], 1.5))
print("sounds written to", os.path.normpath(OUT))
