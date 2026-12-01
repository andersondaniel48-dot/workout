"""Anatomy check: steps through every animation and flags joints bent the wrong way or past their range.

Side-view figures face right. Moves lying face-up (supine) are mirrored: their chest faces the
other way, so flexion directions flip. Front-on views are skipped (joint directions aren't in plane).
"""
import json, os, sys
here = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, here)
from render import interp

SUPINE = {"dead_bug", "hollow", "lying_leg_raise"}

def norm(a):
    return ((a + 180) % 360) - 180

# (name, min, max) in degrees of flexion; positive = natural bending direction
# Shoulder: up to ~190 of flexion (arm overhead, slightly past the ear) reads as a wrap near +-180,
# so extension is only flagged between 95 and 165. Dips legitimately reach ~90 of extension.
LIMITS = dict(elbow=(-8, 160), knee=(-8, 165), hip_ext=(-150, 55), ankle=(-45, 80))

def check(name, m):
    if m.get("front"):
        return []
    sgn = -1 if name in SUPINE else 1
    issues = []
    for k in range(0, 101):
        t = k / 100
        p = interp(m["frames"], t)
        down = p["torso"] + 180
        for side in "NF":
            ua, fa = p["a" + side]
            th, sh, ft = p["l" + side]
            elbow = -norm(fa - ua) * sgn           # flexion brings forearm forward
            knee = norm(sh - th) * sgn             # flexion brings shin backward
            shoulder = norm(ua - down) * sgn       # positive = arm behind the body (extension)
            hip = norm(th - down) * sgn            # positive = leg behind the body (extension)
            ankle = norm(ft - sh) * sgn + 90       # 0 = foot at right angle to shin
            if 95 < shoulder < 165:
                issues.append(("shoulder_ext" + side, round(t, 2), round(shoulder)))
            for jn, v in [("elbow", elbow), ("knee", knee), ("hip_ext", hip), ("ankle", ankle)]:
                lo, hi = LIMITS[jn]
                if not (lo <= v <= hi):
                    issues.append((jn + side, round(t, 2), round(v)))
    # collapse repeats
    seen = {}
    for j, t, v in issues:
        if j not in seen:
            seen[j] = (t, v, t, v)
        else:
            a = seen[j]
            worst = v if abs(v) > abs(a[1]) else a[1]
            seen[j] = (a[0], worst, t, v)
    return [f"{j}: t={a[0]}..{a[2]} worst={a[1]}" for j, a in seen.items()]

if __name__ == "__main__":
    M = json.load(open(os.path.join(here, "moves-preview.json")))["moves"]
    bad = 0
    for n, m in M.items():
        r = check(n, m)
        if r:
            bad += 1
            print(n)
            for line in r:
                print("   ", line)
    print(f"{bad} moves with issues of {len(M)}")
    sys.exit(1 if bad else 0)
