import math, json, sys
import os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from rig import *

M = {}
STAND_HIP = (0.0, -0.50)
ARMS_DOWN = [92, 90]
LEGS_STAND = [90, 90, 0]

def standing(t, hip=STAND_HIP, torso=-90, aN=ARMS_DOWN, aF=None, lN=LEGS_STAND, lF=None, head=None):
    return pose(t, hip, torso, aN, aF, lN, lF, head)

# ---------- push family ----------
ELB = 1  # elbow bend direction for floor presses (tuned visually)
def pushup(t, hs, ankle=(0.0, -0.07), hand_x=None, foot=80):
    reach = L["sh"] + L["th"] + L["sh_at"]
    dy = (ankle[1]) - (-hs)
    th = -math.degrees(math.asin(min(0.99, dy / reach)))
    th = math.degrees(math.atan2(-hs - ankle[1], math.sqrt(max(1e-6, reach**2 - (hs + ankle[1])**2))))
    hip = add(ankle, th, L["sh"] + L["th"])
    sh = shoulder_of(hip, th)
    hx = hand_x if hand_x is not None else sh[0]
    arm = arm_to(hip, th, (hx, -0.015), ELB)
    leg = [round(th + 180, 2), round(th + 180, 2), foot]
    return pose(t, hip, th, arm, None, leg, None, head=th - 4)

top = pushup(0, 0.31)
hx = shoulder_of(top["hip"], top["torso"])[0]
M["push"] = dict(order="down", turn=0.6, focus=["aN", "aF", "chest"],
                 frames=[pushup(0, 0.31, hand_x=hx), pushup(0.6, 0.15, hand_x=hx), pushup(1, 0.31, hand_x=hx)])

def knee_push(t, hs, hand_x=None):
    knee = (0.0, -0.035)
    reach = L["th"] + L["sh_at"]
    th = math.degrees(math.atan2(-hs - knee[1], math.sqrt(max(1e-6, reach**2 - (hs + knee[1])**2))))
    hip = add(knee, th, L["th"])
    sh = shoulder_of(hip, th)
    hx2 = hand_x if hand_x is not None else sh[0]
    arm = arm_to(hip, th, (hx2, -0.015), ELB)
    leg = [round(th + 180, 2), 186, 168]
    return pose(t, hip, th, arm, None, leg, None, head=th - 4)
kt = knee_push(0, 0.31); khx = shoulder_of(kt["hip"], kt["torso"])[0]
M["push_knee"] = dict(order="down", turn=0.6, focus=["aN", "aF", "chest"],
                      frames=[knee_push(0, 0.31, khx), knee_push(0.6, 0.15, khx), knee_push(1, 0.31, khx)])

# decline: feet on a chair
CH_Y = -0.26
dt = pushup(0, 0.31, ankle=(0.0, CH_Y - 0.03), foot=60); dhx = shoulder_of(dt["hip"], dt["torso"])[0]
M["push_decline"] = dict(order="down", turn=0.6, focus=["aN", "aF", "chest"],
                         props=[dict(type="chair", x=-0.22, y=CH_Y, w=0.26, back="left")],
                         frames=[pushup(0, 0.31, (0.0, CH_Y - 0.03), dhx, 60), pushup(0.6, 0.12, (0.0, CH_Y - 0.03), dhx, 60), pushup(1, 0.31, (0.0, CH_Y - 0.03), dhx, 60)])

# pike push-up: hips high, inverted V
def pike(t, depth, hand_x=None):
    ankle = (0.06, -0.06)
    hip = (0.30, -0.46 + 0.03 * depth)
    sh_y = -0.30 + 0.10 * depth
    tor = math.degrees(math.asin(max(-1, min(1, (sh_y - hip[1]) / L["sh_at"]))))
    sh = shoulder_of(hip, tor)
    hx2 = hand_x if hand_x is not None else sh[0] + 0.03
    arm = arm_to(hip, tor, (hx2, -0.015), 1)
    leg = leg_to(hip, ankle, -1, 75)
    return pose(t, hip, tor, arm, None, leg, None, head=tor + 20)
_pk = pike(0, 0)
PIKE_HX = shoulder_of(_pk["hip"], _pk["torso"])[0] + 0.03
M["pike"] = dict(order="down", turn=0.6, focus=["aN", "aF"],
                 frames=[pike(0, 0, PIKE_HX), pike(0.6, 1, PIKE_HX), pike(1, 0, PIKE_HX)])

# ---------- pull family ----------
BAR_Y = -1.27
BAR = dict(type="bar", x0=-0.22, x1=0.28, y=BAR_Y)
def hang(t, lift=0.0, knee=0.0, legs=None, torso=-88, bend_arms=0.0, chin=False):
    hand = (0.04, BAR_Y + 0.01)
    if chin:
        neck_target = (hand[0] - 0.08, BAR_Y + 0.02)
        hip = add(neck_target, torso + 180, L["torso"])
    else:
        reach = L["ua"] + L["fa"] - 0.005 - bend_arms
        sh = (hand[0] - 0.02, hand[1] + reach - lift)
        hip = add(sh, torso + 180, L["sh_at"])
    arm = arm_to(hip, torso, hand, 1)
    lN = legs if legs else [96, 100 + knee, 20]
    return pose(t, hip, torso, arm, None, lN, None, head=torso - 6)
M["hang"] = dict(order="down", turn=0.5, focus=["aN", "aF"], props=[BAR], frames=[hang(0)])
M["scap"] = dict(order="up", turn=0.35, focus=["torso"], props=[BAR],
                 frames=[hang(0), hang(0.35, lift=0.06), hang(1)])
M["pullup"] = dict(order="up", turn=0.4, focus=["aN", "aF"], props=[BAR],
                   frames=[hang(0), hang(0.4, chin=True, torso=-78), hang(1)])
M["negative"] = dict(order="down", turn=0.8, focus=["aN", "aF"], props=[BAR],
                     frames=[hang(0, chin=True, torso=-78), hang(0.8), hang(1, chin=True, torso=-78)])
M["knee_raise"] = dict(order="up", turn=0.4, focus=["lN", "lF", "torso"], props=[BAR],
                       frames=[hang(0), hang(0.4, legs=[-5, 85, 10], torso=-86), hang(1)])
M["leg_raise"] = dict(order="up", turn=0.4, focus=["lN", "lF", "torso"], props=[BAR],
                      frames=[hang(0), hang(0.4, legs=[2, 0, -60], torso=-82), hang(1)])

# ---------- row ----------
def row(t, up):
    hip = (0.0, -0.46)
    tor = -18
    chair = (0.34, CH_Y)
    aF = arm_to(hip, tor, (0.40, CH_Y - 0.02), 1)
    if up:
        aN = [-158, 92]
    else:
        aN = [96, 92]
    lN = leg_to(hip, (0.12, -0.03), -1, 0)
    lF = leg_to(hip, (-0.22, -0.03), -1, 0)
    return pose(t, hip, tor, aN, aF, lN, lF, head=tor + 10)
M["row"] = dict(order="up", turn=0.35, focus=["aN"], db=["N"],
                props=[dict(type="chair", x=0.28, y=CH_Y, w=0.30, back="right")],
                frames=[row(0, False), row(0.35, True), row(1, False)])

# ---------- arms ----------
def curl(t, f):
    return standing(t, aN=[94, f], aF=[94, 92])
# Alternating curls: the clip covers two reps, near arm then far arm ("alt": each half is one rep).
def curl2(t, n, f):
    return standing(t, aN=[94, n], aF=[94, f])
M["curl"] = dict(order="up", turn=0.35, alt=True, focus=["aN", "aF"], db=["N", "F"],
                 frames=[curl2(0, 92, 92), curl2(0.175, -58, 92), curl2(0.5, 92, 92), curl2(0.675, 92, -58), curl2(1, 92, 92)])
# Both arms together (slow curls).
M["curl_both"] = dict(order="up", turn=0.35, focus=["aN", "aF"], db=["N", "F"],
                      frames=[curl2(0, 92, 92), curl2(0.35, -58, -58), curl2(1, 92, 92)])

def dip(t, low):
    chair_x = -0.42
    hand = (-0.17, CH_Y - 0.02)
    hip = (-0.08, -0.16 if low else -0.31)
    tor = -88
    aN = arm_to(hip, tor, hand, 1)
    lN = leg_to(hip, (0.32, -0.03), -1, 0)
    return pose(t, hip, tor, aN, None, lN, None, head=-82)
M["dip"] = dict(order="down", turn=0.6, focus=["aN", "aF"],
                props=[dict(type="chair", x=-0.42, y=CH_Y, w=0.28, back="left")],
                frames=[dip(0, False), dip(0.6, True), dip(1, False)])

def overhead(t, low):
    return standing(t, aN=[-84, 128 if low else -86], aF=[-84, 128 if low else -86])
M["overhead_ext"] = dict(order="down", turn=0.6, focus=["aN", "aF"], db=["N"],
                         frames=[overhead(0, False), overhead(0.6, True), overhead(1, False)])

def seated(t, aN, aF=None):
    hip = (0.0, CH_Y - 0.05)
    lN = [2, 90, 0]
    return pose(t, hip, -90, aN, aF, lN, None, head=-90)
SEAT = dict(type="chair", x=-0.12, y=CH_Y, w=0.30, back="left")
def press_arm(hip, tor, k):
    """Hand rises straight up over the shoulder; the elbow stays in front of it."""
    sh = shoulder_of(hip, tor)
    rise = (L["ua"] + L["fa"] - 0.01) * k
    target = (sh[0] + 0.03, sh[1] - 0.005 - rise)
    if k < 0.05:
        return [75, -80]
    return arm_to(hip, tor, target, 1)

SEAT_HIP = (0.0, CH_Y - 0.05)
def press_frames(make, hip):
    ks = [(0, 0), (0.12, 0.35), (0.24, 0.75), (0.35, 1.0), (0.55, 0.7), (0.78, 0.3), (1, 0)]
    return [make(t, press_arm(hip, -90, k)) for t, k in ks]
M["seated_press"] = dict(order="up", turn=0.35, focus=["aN"], db=["N"], props=[SEAT],
                         frames=press_frames(lambda t, a: seated(t, a, [75, -80]), SEAT_HIP))
M["standing_press"] = dict(order="up", turn=0.35, focus=["aN"], db=["N"],
                           frames=press_frames(lambda t, a: standing(t, aN=a, aF=[75, -80]), STAND_HIP))

# ---------- core ----------
def supine(t, hipy=-0.06, tor=0, aN=None, aF=None, lN=None, lF=None, head=None):
    return pose(t, (0.0, hipy), tor, aN or [-90, -90], aF, lN or [-90, 180, -90], lF, head=head if head is not None else tor)
DB_START = dict(aN=[-88, -88], aF=[-88, -88], lN=[-90, 180, -90], lF=[-90, 180, -90])
M["dead_bug"] = dict(order="down", turn=0.5, alt=True, focus=["lN", "aF", "lF", "aN"], front=True,
                     frames=[supine(0, **DB_START),
                             supine(0.25, aN=[-88, -88], aF=[-10, -8], lN=[176, 178, -90], lF=[-90, 180, -90]),
                             supine(0.5, **DB_START),
                             supine(0.75, aN=[-10, -8], aF=[-88, -88], lN=[-90, 180, -90], lF=[176, 178, -90]),
                             supine(1, **DB_START)])

def forearm_plank(t, sag=0.0):
    elbow = (0.0, -0.02)
    sh = (elbow[0], elbow[1] - L["ua"])
    th = math.degrees(math.atan2(0.0, 1.0))
    tor = 188 - 180 - 2 + sag
    tor = 180 + 8
    tor = -8 + sag
    hip = add(sh, tor + 180, L["sh_at"])
    leg = [round(tor + 180, 2), round(tor + 180, 2), 80]
    return pose(t, hip, tor, [90, 0], None, leg, None, head=tor - 4)
M["plank"] = dict(order="down", turn=0.5, focus=["torso"], frames=[forearm_plank(0)])

M["hollow"] = dict(order="down", turn=0.5, focus=["torso", "lN", "lF"],
                   frames=[supine(0, hipy=-0.08, tor=-14, aN=[-22, -18], aF=[-22, -18], lN=[194, 194, 206], head=-20)])

def all_fours(t, ext, other=False):
    hip = (0.0, -0.40)
    tor = -2
    hand = (0.27, -0.015)
    knee = (0.0, -0.02)
    aN = arm_to(hip, tor, hand, 1)
    lN = leg_to(hip, (-0.23, -0.03), -1, 0)
    lN = [90, 180, -90]
    aF = aN
    lF = lN
    if ext and not other:
        lN = [178, 180, 120]
        aF = [-6, -6]
    if ext and other:
        lF = [178, 180, 120]
        aN = [-6, -6]
    return pose(t, hip, tor, aN, aF, lN, lF, head=tor - 4)
M["bird_dog"] = dict(order="up", turn=0.4, alt=True, focus=["lN", "aF", "lF", "aN"], front=True,
                     frames=[all_fours(0, False), all_fours(0.2, True), all_fours(0.5, False), all_fours(0.7, True, True), all_fours(1, False)])

def side_plank(t, knees):
    elbow = (0.0, -0.02)
    sh = (0.0, -0.02 - L["ua"])
    tor = -20 if knees else -14
    hip = add(sh, tor + 180, L["sh_at"])
    if knees:
        lN = [tor + 180, 195, 180]
    else:
        lN = [tor + 180, tor + 180, tor + 90]
    return pose(t, hip, tor, [90, 0], [-90, -90], lN, lN, head=tor)
M["side_plank_knee"] = dict(order="down", turn=0.5, focus=["torso"], front=True, frames=[side_plank(0, True)])
M["side_plank"] = dict(order="down", turn=0.5, focus=["torso"], front=True, frames=[side_plank(0, False)])

# ---------- legs ----------
WALL = dict(type="wall", x=-0.30)
def wall_sit(t):
    knee = (0.0, -0.26)
    hip = (knee[0] - L["th"], knee[1])
    return pose(t, hip, -90, [80, 10], None, [0, 90, 0], None, head=-90)
M["wall_sit"] = dict(order="down", turn=0.5, focus=["lN", "lF"], props=[dict(type="wall", x=-0.30)], frames=[wall_sit(0)])
M["wall_sit"]["props"] = [dict(type="wall", x=-0.24 - 0.095)]

def squat(t, depth, goblet=True):
    ankle = (0.0, -0.03)
    hip = (-0.02 - 0.20 * depth, -0.50 + 0.27 * depth)
    tor = -90 + 30 * depth
    lN = leg_to(hip, ankle, -1, 0)
    arms = [68, -80] if goblet else ARMS_DOWN
    return pose(t, hip, tor, arms, None, lN, None, head=-90 + 12 * depth)
M["goblet_squat"] = dict(order="down", turn=0.6, focus=["lN", "lF"], db=["N"],
                         frames=[squat(0, 0), squat(0.6, 1), squat(1, 0)])

def split(t, depth, back_ankle=(-0.30, -0.08), back_foot=62, front=(0.21, -0.03), hip_x=-0.03, top_y=-0.44):
    hip = (hip_x, top_y + (-0.255 - top_y) * depth)
    lN = leg_to(hip, front, -1, 0)
    lF = leg_to(hip, back_ankle, -1, back_foot)
    return pose(t, hip, -88, ARMS_DOWN, None, lN, lF, head=-88)
M["split_squat"] = dict(order="down", turn=0.6, focus=["lN"],
                        frames=[split(0, 0), split(0.6, 1), split(1, 0)])
BCH = dict(type="chair", x=-0.62, y=CH_Y, w=0.28, back="left")
M["bulgarian"] = dict(order="down", turn=0.6, focus=["lN"], props=[BCH],
                      frames=[split(0, 0, (-0.40, CH_Y - 0.03), 175, (0.17, -0.03), -0.07, -0.43), split(0.6, 1, (-0.40, CH_Y - 0.03), 175, (0.17, -0.03), -0.07, -0.43), split(1, 0, (-0.40, CH_Y - 0.03), 175, (0.17, -0.03), -0.07, -0.43)])

def lateral(t, depth, goblet=False, left=False):
    l_ankle = (-0.34, -0.03); r_ankle = (0.34, -0.03)
    sx = -1 if left else 1
    hip = (0.0 + 0.22 * depth * sx, -0.44 + 0.16 * depth)
    lN = leg_to(hip, r_ankle, 1, -10)
    lF = leg_to(hip, l_ankle, -1, 190)
    # Front-on: hands together in front of the chest (holding the weight for the goblet version).
    tor = -90 + 6 * depth * sx
    aN = [tor + 150, tor + 301]
    aF = [tor + 210, tor + 59]
    return pose(t, hip, tor, aN, aF, lN, lF, head=-90)
M["lateral_lunge"] = dict(order="down", turn=0.6, alt=True, focus=["lN", "lF"], front=True,
                          frames=[lateral(0, 0), lateral(0.3, 1), lateral(0.5, 0), lateral(0.8, 1, left=True), lateral(1, 0)])

M["lateral_lunge_db"] = dict(order="down", turn=0.6, alt=True, focus=["lN", "lF"], front=True, db=["N"],
                             frames=[lateral(0, 0, True), lateral(0.3, 1, True), lateral(0.5, 0, True), lateral(0.8, 1, True, True), lateral(1, 0, True)])

def balance(t, sway):
    hip = (0.0, -0.49)
    lN = leg_to(hip, (0.0, -0.03), -1, 0)
    return pose(t, hip, -84 + sway, [20, 10], [20, 10], lN, [130, 160, 108], head=-84)
M["balance"] = dict(order="down", turn=0.5, focus=["lN"], frames=[balance(0, 0)])

def rdl(t, depth):
    ankle = (0.0, -0.03)
    hip = (-0.05 * depth, -0.49 + 0.02 * depth)
    lN = leg_to(hip, ankle, -1, 0)
    tor = -90 + 80 * depth
    lF = [100 + 78 * depth, 112 + 66 * depth, 52 + 66 * depth]
    return pose(t, hip, tor, [90, 90], [90, 90], lN, lF, head=tor - 8)
M["sl_rdl"] = dict(order="down", turn=0.6, focus=["lN", "torso"], db=["N"],
                   frames=[rdl(0, 0), rdl(0.6, 1), rdl(1, 0)])

# ---------- travel (no bar, no dumbbells) ----------
DOOR_X = 0.34
HANDLE = (DOOR_X - 0.02, -0.74)
def towel_row(t, lean):
    ankle = (0.30, -0.06)
    th = -90 - lean
    reach = L["sh"] + L["th"] + L["sh_at"]
    sh = add(ankle, th, reach)
    hip = add(ankle, th, L["sh"] + L["th"])
    hand = (HANDLE[0] - 0.05, HANDLE[1] + 0.01)
    arm = arm_to(hip, th, hand, 1)
    leg = [round(th + 180, 2), round(th + 180, 2), 0]
    return pose(t, hip, th, arm, None, leg, None, head=th + 4)
DOOR = dict(type="door", x=DOOR_X, y=HANDLE[1])
STRAP = dict(type="strap", x=HANDLE[0], y=HANDLE[1], to=["hN"])
M["towel_row"] = dict(order="up", turn=0.4, focus=["aN", "aF", "chest"], props=[DOOR, STRAP],
                      frames=[towel_row(0, 30), towel_row(0.4, 12), towel_row(1, 30)])

def prone(t, lift):
    hip = (0.0, -0.07)
    tor = -10 * lift
    a = -2 - 20 * lift
    return pose(t, hip, tor, [a, a], [a, a], [180, 180, 168], None, head=tor - 6 * lift)
M["y_raise"] = dict(order="up", turn=0.4, focus=["aN", "aF", "chest"],
                    frames=[prone(0, 0), prone(0.4, 1), prone(1, 0)])

def towel_curl(t):
    p = standing(t, aN=[94, -2], aF=[92, 90])
    return p
M["towel_curl"] = dict(order="up", turn=0.5, focus=["aN"],
                       props=[dict(type="strap", x=0.07, y=-0.005, to=["hN"])], frames=[towel_curl(0)])

TCH = dict(type="chair", x=0.40, y=CH_Y, w=0.30, back=None)
def incline_pike(t, depth, hand_x=0.56):
    hip = (0.22, -0.52)
    sh_y = -0.55 + 0.12 * depth
    tor = math.degrees(math.asin(max(-1, min(1, (sh_y - hip[1]) / L["sh_at"]))))
    arm = arm_to(hip, tor, (hand_x, CH_Y - 0.02), 1)
    leg = leg_to(hip, (0.17, -0.06), -1, 75)
    return pose(t, hip, tor, arm, None, leg, None, head=tor + 15)
M["incline_pike"] = dict(order="down", turn=0.6, focus=["aN", "aF"], props=[TCH],
                         frames=[incline_pike(0, 0), incline_pike(0.6, 1), incline_pike(1, 0)])

def leg_lift(t, up):
    th = -88 if up else 192
    return supine(t, hipy=-0.06, tor=0, aN=[178, 178], aF=[178, 178], lN=[th, th, th + 15], head=-4)
M["lying_leg_raise"] = dict(order="up", turn=0.4, focus=["lN", "lF", "torso"],
                            frames=[leg_lift(0, False), leg_lift(0.4, True), leg_lift(1, False)])

def air_squat(t, depth):
    p = squat(t, depth, goblet=False)
    p["aN"] = [round(92 - 92 * depth, 2), round(90 - 92 * depth, 2)]
    p["aF"] = p["aN"]
    return p
M["air_squat"] = dict(order="down", turn=0.6, focus=["lN", "lF"],
                      frames=[air_squat(0, 0), air_squat(0.6, 1), air_squat(1, 0)])

M["sl_rdl_bw"] = dict(M["sl_rdl"], db=[])

# ---------- demo clip extras: which joint to trace, alignment and angle guides ----------
EXTRA = {
    "push": dict(trace="sh", guides=[dict(type="line", a="anN", b="neck")]),
    "push_knee": dict(trace="sh", guides=[dict(type="line", a="kN", b="neck")]),
    "push_decline": dict(trace="sh", guides=[dict(type="line", a="anN", b="neck")]),
    "pike": dict(trace="head", guides=[]),
    "hang": dict(trace=None, guides=[dict(type="line", a="hN", b="anN")]),
    "scap": dict(trace="neck", guides=[]),
    "negative": dict(trace="head", guides=[]),
    "pullup": dict(trace="head", guides=[]),
    "knee_raise": dict(trace="kN", guides=[]),
    "leg_raise": dict(trace="anN", guides=[]),
    "row": dict(trace="hN", guides=[dict(type="line", a="hip", b="neck")]),
    "curl": dict(trace=None, guides=[]),
    "curl_both": dict(trace="hN", guides=[]),
    "dip": dict(trace="sh", guides=[]),
    "overhead_ext": dict(trace="hN", guides=[]),
    "seated_press": dict(trace="hN", guides=[]),
    "standing_press": dict(trace="hN", guides=[dict(type="line", a="anN", b="neck")]),
    "dead_bug": dict(trace=None, guides=[dict(type="line", a="hip", b="neck")]),
    "plank": dict(trace=None, guides=[dict(type="line", a="anN", b="neck")]),
    "hollow": dict(trace=None, guides=[]),
    "bird_dog": dict(trace=None, guides=[dict(type="line", a="hip", b="neck")]),
    "side_plank_knee": dict(trace=None, guides=[dict(type="line", a="kN", b="neck")]),
    "side_plank": dict(trace=None, guides=[dict(type="line", a="anN", b="neck")]),
    "wall_sit": dict(trace=None, guides=[dict(type="angle", at="kN", a="hip", b="anN")]),
    "goblet_squat": dict(trace="hip", guides=[dict(type="angle", at="kN", a="hip", b="anN")]),
    "split_squat": dict(trace="hip", guides=[dict(type="angle", at="kN", a="hip", b="anN")]),
    "bulgarian": dict(trace="hip", guides=[dict(type="angle", at="kN", a="hip", b="anN")]),
    "lateral_lunge": dict(trace="hip", guides=[dict(type="angle", at="kN", a="hip", b="anN")]),
    "lateral_lunge_db": dict(trace="hip", guides=[dict(type="angle", at="kN", a="hip", b="anN")]),
    "balance": dict(trace=None, guides=[]),
    "sl_rdl": dict(trace="hN", guides=[dict(type="line", a="anF", b="neck")]),
    "towel_row": dict(trace="sh", guides=[dict(type="line", a="anN", b="neck")]),
    "y_raise": dict(trace="hN", guides=[]),
    "towel_curl": dict(trace=None, guides=[dict(type="angle", at="eN", a="sh", b="hN")]),
    "incline_pike": dict(trace="head", guides=[]),
    "lying_leg_raise": dict(trace="anN", guides=[dict(type="line", a="hip", b="neck")]),
    "air_squat": dict(trace="hip", guides=[dict(type="angle", at="kN", a="hip", b="anN")]),
    "sl_rdl_bw": dict(trace="neck", guides=[dict(type="line", a="anF", b="neck")]),
}
for k, v in EXTRA.items():
    M[k].update(v)

# Every (animation, tempo) pair used by the app's exercise catalog. Holds use None.
CLIPS = [
    ("push_knee", 3), ("push", 3), ("push", 5), ("push_decline", 3),
    ("hang", None), ("scap", 3), ("negative", 7), ("pullup", 3),
    ("row", 3), ("row", 5),
    ("curl", 3), ("curl_both", 5),
    ("dip", 3), ("overhead_ext", 3),
    ("seated_press", 3), ("standing_press", 3), ("pike", 3),
    ("dead_bug", 3), ("plank", None), ("hollow", None), ("knee_raise", 3), ("leg_raise", 3),
    ("bird_dog", 4), ("side_plank_knee", None), ("side_plank", None),
    ("wall_sit", None), ("goblet_squat", 4), ("split_squat", 4), ("bulgarian", 4),
    ("lateral_lunge", 3), ("balance", None), ("lateral_lunge_db", 3), ("sl_rdl", 4),
    # travel substitutes
    ("towel_row", 3), ("towel_row", 5), ("y_raise", 3), ("towel_curl", None), ("incline_pike", 3),
    ("lying_leg_raise", 3), ("air_squat", 4), ("sl_rdl_bw", 4),
]
def clip_id(art, tempo):
    return art.replace("_", "-") + ("-hold" if tempo is None else f"-t{tempo}")

if __name__ == "__main__":
    json.dump({"moves": M}, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "moves-preview.json"), "w"), indent=1)
    here = os.path.dirname(os.path.abspath(__file__))
    json.dump({"moves": M}, open(os.path.join(here, "../../app/src/main/assets/moves.json"), "w"), separators=(",", ":"))
    json.dump({"moves": M}, open(os.path.join(here, "../../demos/src/data/moves.json"), "w"), separators=(",", ":"))
    json.dump([dict(id=clip_id(a, t), art=a, tempo=t, alt=bool(M[a].get("alt"))) for a, t in CLIPS], open(os.path.join(here, "../../demos/src/data/clips.json"), "w"), indent=1)
    from render import sheet
    sheet(M, os.path.join(os.path.dirname(os.path.abspath(__file__)), "sheet.png"), cols=3)
    print(len(M), "moves")
