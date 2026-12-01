import math, json
L = dict(torso=0.30, sh_at=0.27, neck=0.075, head=0.058, ua=0.155, fa=0.15, th=0.24, sh=0.23, ft=0.075)

def d(a):
    r = math.radians(a); return (math.cos(r), math.sin(r))
def add(p, a, l):
    v = d(a); return (p[0] + v[0]*l, p[1] + v[1]*l)
def ang(p, q):
    return math.degrees(math.atan2(q[1]-p[1], q[0]-p[0]))
def dist(p, q):
    return math.hypot(q[0]-p[0], q[1]-p[1])

def two_bone(root, target, l1, l2, bend):
    dd = dist(root, target)
    dd = max(abs(l1-l2)+1e-4, min(l1+l2-1e-4, dd))
    base = math.atan2(target[1]-root[1], target[0]-root[0])
    c = (l1*l1 + dd*dd - l2*l2) / (2*l1*dd)
    a1 = base + bend*math.acos(max(-1, min(1, c)))
    j = (root[0]+math.cos(a1)*l1, root[1]+math.sin(a1)*l1)
    a2 = math.atan2(target[1]-j[1], target[0]-j[0])
    return [round(math.degrees(a1), 2), round(math.degrees(a2), 2)]

def fk(p):
    hip = tuple(p["hip"])
    sh = add(hip, p["torso"], L["sh_at"])
    neck = add(hip, p["torso"], L["torso"])
    head = add(neck, p.get("head", p["torso"]), L["neck"])
    out = dict(hip=hip, sh=sh, neck=neck, head=head)
    for side in "NF":
        u, f = p["a"+side]
        e = add(sh, u, L["ua"]); h = add(e, f, L["fa"])
        out["e"+side] = e; out["h"+side] = h
        t, s, ft = p["l"+side]
        k = add(hip, t, L["th"]); an = add(k, s, L["sh"]); to = add(an, ft, L["ft"])
        out["k"+side] = k; out["an"+side] = an; out["to"+side] = to
    return out

def shoulder_of(hip, torso):
    return add(hip, torso, L["sh_at"])

def arm_to(hip, torso, target, bend):
    return two_bone(shoulder_of(hip, torso), target, L["ua"], L["fa"], bend)

def leg_to(hip, ankle, bend, foot):
    t, s = two_bone(hip, ankle, L["th"], L["sh"], bend)
    return [t, s, foot]

def pose(t, hip, torso, aN, aF=None, lN=None, lF=None, head=None):
    p = {"t": t, "hip": [round(hip[0], 4), round(hip[1], 4)], "torso": round(torso, 2),
         "aN": aN, "aF": aF if aF is not None else aN,
         "lN": lN, "lF": lF if lF is not None else lN}
    if head is not None: p["head"] = round(head, 2)
    return p
