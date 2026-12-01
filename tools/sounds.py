"""Synthesizes the session sound cues into app/src/main/res/raw (16-bit mono WAV)."""
import math, os, random, struct, wave

RATE = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/res/raw")

def write(name, samples):
    peak = max(1e-9, max(abs(x) for x in samples))
    if peak > 0.85:
        samples = [x * 0.85 / peak for x in samples]
    with wave.open(os.path.join(OUT, name + ".wav"), "w") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, x)) * 32767)) for x in samples))

def tone(dur, parts, tau, amp, attack=0.003):
    n = int(dur * RATE)
    out = []
    for i in range(n):
        t = i / RATE
        env = (min(1.0, t / attack)) * math.exp(-t / tau)
        out.append(amp * env * sum(a * math.sin(2 * math.pi * f * t) for f, a in parts))
    return out

def mix(*tracks):
    n = max(off + len(tr) for off, tr in tracks)
    out = [0.0] * n
    for off, tr in tracks:
        for i, x in enumerate(tr):
            out[off + i] += x
    return out

random.seed(4)
# Wood-block tick: short, warm, no ring.
tick = tone(0.07, [(820, 1.0), (2050, 0.35), (3300, 0.08)], 0.012, 0.42)
for i in range(60):
    tick[i] += (random.random() - 0.5) * 0.08 * (1 - i / 60)
write("cue_tick", tick)
# Drive: lighter and higher, marks the lift.
write("cue_drive", tone(0.06, [(1480, 1.0), (2960, 0.2)], 0.010, 0.26))
# Countdown pip.
write("cue_count", tone(0.16, [(880, 1.0), (1760, 0.12)], 0.06, 0.32, attack=0.006))
# Go: two rising notes.
write("cue_go", mix((0, tone(0.14, [(659, 1.0), (1318, 0.15)], 0.07, 0.34)), (int(0.09 * RATE), tone(0.22, [(988, 1.0), (1976, 0.15)], 0.09, 0.36))))
# Set done: a short falling pair.
write("cue_done", mix((0, tone(0.14, [(988, 1.0)], 0.06, 0.3)), (int(0.08 * RATE), tone(0.2, [(784, 1.0), (1568, 0.1)], 0.08, 0.3))))
# Finish: a small bell arpeggio (inharmonic partials for a bell feel).
def bell(f, dur=1.3):
    return tone(dur, [(f, 1.0), (f * 2.0, 0.35), (f * 2.76, 0.18), (f * 5.4, 0.05)], 0.45, 0.22, attack=0.004)
write("cue_finish", mix(*[(int(k * 0.11 * RATE), bell(f)) for k, f in enumerate([523.25, 659.25, 783.99, 1046.5])]))
print("ok")
