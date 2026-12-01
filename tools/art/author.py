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
M["push"] = dict(order="down", turn=0.6, focus=["aN", "aF", "torso"],
                 frames=[pushup(0, 0.31, hand_x=hx), pushup(0.6, 0.11, hand_x=hx), pushup(1, 0.31, hand_x=hx)])

def knee_push(t, hs, hand_x=None):
    knee = (0.0, -0.035)
    reach = L["th"] + L["sh_at"]
    th = math.degrees(math.atan2(-hs - knee[1], math.sqrt(max(1e-6, reach**2 - (hs + knee[1])**2))))
    hip = add(knee, th, L["th"])
    sh = shoulder_of(hip, th)
    hx2 = hand_x if hand_x is not None else sh[0]
    arm = arm_to(hip, th, (hx2, -0.015), ELB)
    leg = [round(th + 180, 2), 186, -100]
    return pose(t, hip, th, arm, None, leg, None, head=th - 4)
kt = knee_push(0, 0.31); khx = shoulder_of(kt["hip"], kt["torso"])[0]
M["push_knee"] = dict(order="down", turn=0.6, focus=["aN", "aF", "torso"],
                      frames=[knee_push(0, 0.31, khx), knee_push(0.6, 0.11, khx), knee_push(1, 0.31, khx)])

# decline: feet on a chair
CH_Y = -0.26
dt = pushup(0, 0.31, ankle=(0.0, CH_Y - 0.03), foot=60); dhx = shoulder_of(dt["hip"], dt["torso"])[0]
M["push_decline"] = dict(order="down", turn=0.6, focus=["aN", "aF", "torso"],
                         props=[dict(type="chair", x=-0.22, y=CH_Y, w=0.26, back="left")],
                         frames=[pushup(0, 0.31, (0.0, CH_Y - 0.03), dhx, 60), pushup(0.6, 0.12, (0.0, CH_Y - 0.03), dhx, 60), pushup(1, 0.31, (0.0, CH_Y - 0.03), dhx, 60)])

# pike push-up: hips high, inverted V
def pike(t, depth):
    ankle = (0.0, -0.06)
    hip = (0.30, -0.62 + depth * 0.5)
    leg = leg_to(hip, ankle, -1, 75)
    th = -45 + depth * 18
    hand = (0.62, -0.015)
    arm = arm_to(hip, 180 + th if False else th + 0, hand, ELB)
    tor = 40 + depth * 12
    arm = arm_to(hip, tor, hand, -ELB)
    return pose(t, hip, tor, arm, None, leg, None, head=tor + 15)
M["pike"] = dict(order="down", turn=0.6, focus=["aN", "aF"],
                 frames=[pike(0, 0), pike(0.6, 0.32), pike(1, 0)])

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
M["curl"] = dict(order="up", turn=0.35, focus=["aN"], db=["N"], frames=[curl(0, 92), curl(0.35, -88), curl(1, 92)])

def dip(t, low):
    chair_x = -0.42
    hand = (-0.17, CH_Y - 0.02)
    hip = (-0.08, -0.16 if low else -0.31)
    tor = -88
    aN = arm_to(hip, tor, hand, -1)
    lN = leg_to(hip, (0.32, -0.03), -1, 0)
    return pose(t, hip, tor, aN, None, lN, None, head=-82)
M["dip"] = dict(order="down", turn=0.6, focus=["aN", "aF"],
                props=[dict(type="chair", x=-0.42, y=CH_Y, w=0.28, back="left")],
                frames=[dip(0, False), dip(0.6, True), dip(1, False)])

def overhead(t, low):
    return standing(t, aN=[-100, 108 if low else -94], aF=[-100, 108 if low else -94])
M["overhead_ext"] = dict(order="down", turn=0.6, focus=["aN", "aF"], db=["N"],
                         frames=[overhead(0, False), overhead(0.6, True), overhead(1, False)])

def seated(t, aN, aF=None):
    hip = (0.0, CH_Y - 0.05)
    lN = [2, 90, 0]
    return pose(t, hip, -90, aN, aF, lN, None, head=-90)
SEAT = dict(type="chair", x=-0.12, y=CH_Y, w=0.30, back="left")
M["seated_press"] = dict(order="up", turn=0.35, focus=["aN"], db=["N"], props=[SEAT],
                         frames=[seated(0, [118, -100], [118, -100]), seated(0.35, [-92, -90], [118, -100]), seated(1, [118, -100], [118, -100])])
M["standing_press"] = dict(order="up", turn=0.35, focus=["aN"], db=["N"],
                           frames=[standing(0, aN=[118, -100], aF=[118, -100]), standing(0.35, aN=[-92, -90], aF=[118, -100]), standing(1, aN=[118, -100], aF=[118, -100])])

# ---------- core ----------
def supine(t, hipy=-0.06, tor=0, aN=None, aF=None, lN=None, lF=None, head=None):
    return pose(t, (0.0, hipy), tor, aN or [-90, -90], aF, lN or [-90, 180, -90], lF, head=head if head is not None else tor)
M["dead_bug"] = dict(order="down", turn=0.5, focus=["lN", "aF"], front=True,
                     frames=[supine(0, aN=[-88, -88], aF=[-88, -88], lN=[-90, 180, -90], lF=[-90, 180, -90]),
                             supine(0.5, aN=[-88, -88], aF=[-10, -8], lN=[176, 178, -90], lF=[-90, 180, -90]),
                             supine(1, aN=[-88, -88], aF=[-88, -88], lN=[-90, 180, -90], lF=[-90, 180, -90])])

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
                   frames=[supine(0, hipy=-0.08, tor=-14, aN=[-22, -18], aF=[-22, -18], lN=[194, 194, 175], head=-20)])

def all_fours(t, ext):
    hip = (0.0, -0.40)
    tor = -2
    hand = (0.27, -0.015)
    knee = (0.0, -0.02)
    aN = arm_to(hip, tor, hand, 1)
    lN = leg_to(hip, (-0.23, -0.03), -1, 0)
    lN = [90, 180, -90]
    aF = aN
    lF = lN
    if ext:
        lN = [178, 180, 120]
        aF = [-6, -6]
    return pose(t, hip, tor, aN, aF, lN, lF, head=tor - 4)
M["bird_dog"] = dict(order="up", turn=0.4, focus=["lN", "aF"], front=True,
                     frames=[all_fours(0, False), all_fours(0.4, True), all_fours(1, False)])

def side_plank(t, knees):
    elbow = (0.0, -0.02)
    sh = (0.0, -0.02 - L["ua"])
    tor = -20 if knees else -14
    hip = add(sh, tor + 180, L["sh_at"])
    if knees:
        lN = [tor + 180, 110, 180]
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
M["wall_sit"]["props"] = [dict(type="wall", x=-0.24 - 0.05)]

def squat(t, depth, goblet=True):
    ankle = (0.0, -0.03)
    hip = (-0.02 - 0.20 * depth, -0.50 + 0.27 * depth)
    tor = -90 + 30 * depth
    lN = leg_to(hip, ankle, -1, 0)
    arms = [72, -110] if goblet else ARMS_DOWN
    return pose(t, hip, tor, arms, None, lN, None, head=-90 + 12 * depth)
M["goblet_squat"] = dict(order="down", turn=0.6, focus=["lN", "lF"], db=["N"],
                         frames=[squat(0, 0), squat(0.6, 1), squat(1, 0)])

def split(t, depth, back_ankle=(-0.30, -0.08), back_foot=200, chair=False):
    front = (0.26, -0.03)
    hip = (-0.03, -0.49 + 0.20 * depth)
    lN = leg_to(hip, front, -1, 0)
    lF = leg_to(hip, back_ankle, -1, back_foot)
    return pose(t, hip, -88, ARMS_DOWN, None, lN, lF, head=-88)
M["split_squat"] = dict(order="down", turn=0.6, focus=["lN"],
                        frames=[split(0, 0), split(0.6, 1), split(1, 0)])
BCH = dict(type="chair", x=-0.62, y=CH_Y, w=0.28, back="left")
M["bulgarian"] = dict(order="down", turn=0.6, focus=["lN"], props=[BCH],
                      frames=[split(0, 0, (-0.40, CH_Y - 0.03), 175), split(0.6, 1.05, (-0.40, CH_Y - 0.03), 175), split(1, 0, (-0.40, CH_Y - 0.03), 175)])

def lateral(t, depth, goblet=False):
    l_ankle = (-0.34, -0.03); r_ankle = (0.34, -0.03)
    hip = (0.0 + 0.22 * depth, -0.44 + 0.16 * depth)
    lN = leg_to(hip, r_ankle, 1, -10)
    lF = leg_to(hip, l_ankle, -1, 190)
    arms = [72, -110] if goblet else [80, -60]
    return pose(t, hip, -90 + 6 * depth, arms, [100, 120] if not goblet else arms, lN, lF, head=-90)
M["lateral_lunge"] = dict(order="down", turn=0.6, focus=["lN", "lF"], front=True,
                          frames=[lateral(0, 0), lateral(0.6, 1), lateral(1, 0)])

M["lateral_lunge_db"] = dict(order="down", turn=0.6, focus=["lN", "lF"], front=True, db=["N"],
                             frames=[lateral(0, 0, True), lateral(0.6, 1, True), lateral(1, 0, True)])

def balance(t, sway):
    hip = (0.0, -0.49)
    lN = leg_to(hip, (0.0, -0.03), -1, 0)
    return pose(t, hip, -84 + sway, [20, 10], [20, 10], lN, [130, 160, 170], head=-84)
M["balance"] = dict(order="down", turn=0.5, focus=["lN"], frames=[balance(0, 0)])

def rdl(t, depth):
    ankle = (0.0, -0.03)
    hip = (-0.05 * depth, -0.49 + 0.02 * depth)
    lN = leg_to(hip, ankle, -1, 0)
    tor = -90 + 80 * depth
    lF = [100 + 78 * depth, 112 + 66 * depth, 150 + 30 * depth]
    return pose(t, hip, tor, [90, 90], [90, 90], lN, lF, head=tor - 8)
M["sl_rdl"] = dict(order="down", turn=0.6, focus=["lN", "torso"], db=["N"],
                   frames=[rdl(0, 0), rdl(0.6, 1), rdl(1, 0)])

if __name__ == "__main__":
    json.dump({"moves": M}, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "moves-preview.json"), "w"), indent=1)
    json.dump({"moves": M}, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/assets/moves.json"), "w"), separators=(",", ":"))
    from render import sheet
    sheet(M, os.path.join(os.path.dirname(os.path.abspath(__file__)), "sheet.png"), cols=3)
    print(len(M), "moves")
