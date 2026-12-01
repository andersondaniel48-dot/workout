import math, json, sys
from PIL import Image, ImageDraw, ImageFont
import os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from rig import fk, L

INK=(20,40,58); BEACON=(255,91,31); GLACIER=(79,132,176); FAINT=(170,196,214); SNOW=(238,243,244)

def lerp_angle(a, b, t):
    dlt = ((b - a + 540) % 360) - 180
    return a + dlt*t
def smooth(t): return t*t*(3-2*t)
def interp(frames, t):
    if len(frames) == 1: return frames[0]
    for i in range(len(frames)-1):
        f0, f1 = frames[i], frames[i+1]
        if f0["t"] <= t <= f1["t"]:
            u = 0 if f1["t"] == f0["t"] else (t - f0["t"])/(f1["t"]-f0["t"]); u = smooth(u)
            p = {"hip": [f0["hip"][0]+(f1["hip"][0]-f0["hip"][0])*u, f0["hip"][1]+(f1["hip"][1]-f0["hip"][1])*u],
                 "torso": lerp_angle(f0["torso"], f1["torso"], u),
                 "head": lerp_angle(f0.get("head", f0["torso"]), f1.get("head", f1["torso"]), u)}
            for k in ["aN","aF","lN","lF"]:
                p[k] = [lerp_angle(a, b, u) for a, b in zip(f0[k], f1[k])]
            return p
    return frames[-1]

def points_of(m):
    pts = []
    for f in m["frames"]:
        j = fk(f); pts += list(j.values())
    for pr in m.get("props", []):
        if pr["type"] == "bar": pts += [(pr["x0"], pr["y"]), (pr["x1"], pr["y"])]
        if pr["type"] == "chair": pts += [(pr["x"], pr["y"]), (pr["x"]+pr["w"], 0), (pr["x"], pr["y"] - (0.3 if pr.get("back") else 0))]
        if pr["type"] == "wall": pts += [(pr["x"], -0.9), (pr["x"], 0)]
        if pr["type"] == "door": pts += [(pr["x"] + 0.05, -0.9), (pr["x"], 0)]
    pts.append((pts[0][0], 0.0))
    return pts

def draw(m, t, size=300):
    img = Image.new("RGB", (size, size), SNOW); dr = ImageDraw.Draw(img)
    pts = points_of(m)
    x0 = min(p[0] for p in pts); x1 = max(p[0] for p in pts); y0 = min(p[1] for p in pts); y1 = max(max(p[1] for p in pts), 0)
    pad = 0.12
    w = x1 - x0 + 2*pad; h = y1 - y0 + 2*pad
    s = size / max(w, h)
    ox = (size - (x1-x0)*s)/2 - x0*s; oy = (size - (y1-y0)*s)/2 - y0*s
    P = lambda p: (p[0]*s+ox, p[1]*s+oy)
    def line(a, b, col, wd):
        a, b = P(a), P(b); dr.line([a, b], fill=col, width=int(wd*s))
        r = wd*s/2
        for q in (a, b): dr.ellipse([q[0]-r, q[1]-r, q[0]+r, q[1]+r], fill=col)
    # floor
    dr.line([P((x0-pad, 0)), P((x1+pad, 0))], fill=GLACIER, width=2)
    for pr in m.get("props", []):
        if pr["type"] == "bar":
            line((pr["x0"], pr["y"]), (pr["x1"], pr["y"]), GLACIER, 0.025)
        if pr["type"] == "wall":
            dr.line([P((pr["x"], -1.0)), P((pr["x"], 0))], fill=GLACIER, width=3)
        if pr["type"] == "chair":
            x, y, cw = pr["x"], pr["y"], pr["w"]
            line((x, y), (x+cw, y), GLACIER, 0.025)
            line((x+0.02, y), (x+0.02, 0), GLACIER, 0.018); line((x+cw-0.02, y), (x+cw-0.02, 0), GLACIER, 0.018)
            if pr.get("back") == "left": line((x+0.01, y), (x+0.01, y-0.28), GLACIER, 0.018)
            if pr.get("back") == "right": line((x+cw-0.01, y), (x+cw-0.01, y-0.28), GLACIER, 0.018)
    p = interp(m["frames"], t); j = fk(p)
    for pr in m.get("props", []):
        if pr["type"] == "door":
            dr.rectangle([P((pr["x"], -1.0))[0], P((pr["x"], -1.0))[1], P((pr["x"] + 0.05, 0))[0], P((pr["x"], 0))[1]], outline=GLACIER, width=2)
        if pr["type"] == "strap":
            for h in pr.get("to", []):
                dr.line([P((pr["x"], pr["y"])), P(j[h])], fill=(180, 150, 110), width=4)
    focus = set(m.get("focus", []))
    front = m.get("front", False)
    def limb(side, alpha_far):
        col_arm = BEACON if ("a"+side) in focus else INK
        col_leg = BEACON if ("l"+side) in focus else INK
        if not front and side == "F":
            col_arm = tuple(int(c*0.35+238*0.65) for c in col_arm); col_leg = tuple(int(c*0.35+238*0.65) for c in col_leg)
        line(j["hip"], j["k"+side], col_leg, 0.05); line(j["k"+side], j["an"+side], col_leg, 0.045); line(j["an"+side], j["to"+side], col_leg, 0.035)
        line(j["sh"], j["e"+side], col_arm, 0.042); line(j["e"+side], j["h"+side], col_arm, 0.038)
        if side in m.get("db", []):
            hc = P(j["h"+side]); r = 0.04*s
            dr.ellipse([hc[0]-r, hc[1]-r, hc[0]+r, hc[1]+r], fill=GLACIER, outline=INK, width=2)
    limb("F", True)
    tc = BEACON if "torso" in focus else INK
    line(j["hip"], j["neck"], tc, 0.065)
    hc = P(j["head"]); r = L["head"]*s
    dr.ellipse([hc[0]-r, hc[1]-r, hc[0]+r, hc[1]+r], fill=INK)
    limb("N", False)
    return img

def sheet(moves, out, cols=4):
    names = list(moves.keys()); cell = 220
    rows = math.ceil(len(names)/cols)
    img = Image.new("RGB", (cols*cell*3, rows*(cell+18)), (255,255,255))
    dr = ImageDraw.Draw(img)
    for i, n in enumerate(names):
        m = moves[n]; r, c = divmod(i, cols)
        ts = [0, m.get("turn", 0.5)/2, m.get("turn", 0.5)] if len(m["frames"]) > 1 else [0]
        for k, t in enumerate(ts):
            img.paste(draw(m, t, cell), (c*cell*3 + k*cell, r*(cell+18)+18))
        dr.text((c*cell*3+4, r*(cell+18)+2), n, fill=(0,0,0))
    img.save(out)
