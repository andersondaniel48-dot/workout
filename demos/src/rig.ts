import movesFile from "./data/moves.json";

export type Frame = {
  t: number;
  hip: number[];
  torso: number;
  head?: number;
  aN: number[];
  aF: number[];
  lN: number[];
  lF: number[];
};

export type Prop = {
  type: "bar" | "chair" | "wall" | "door" | "strap";
  to?: string[];
  x0?: number;
  x1?: number;
  y?: number;
  x?: number;
  w?: number;
  back?: "left" | "right" | null;
};

export type Guide =
  | { type: "line"; a: string; b: string }
  | { type: "angle"; at: string; a: string; b: string };

export type Move = {
  order: "up" | "down";
  /** Two reps per clip, one per side; each half of the keyframes is one rep. */
  alt?: boolean;
  turn: number;
  front?: boolean;
  focus?: string[];
  props?: Prop[];
  db?: string[];
  frames: Frame[];
  trace?: string | null;
  guides?: Guide[];
};

export const MOVES = (movesFile as unknown as { moves: Record<string, Move> }).moves;

export type P = { x: number; y: number };
export type Joints = Record<string, P>;

export const LEN = {
  torso: 0.3,
  shoulderAt: 0.27,
  neck: 0.075,
  head: 0.058,
  upperArm: 0.155,
  forearm: 0.15,
  thigh: 0.24,
  shin: 0.23,
  foot: 0.075,
};

const dir = (deg: number): P => {
  const r = (deg * Math.PI) / 180;
  return { x: Math.cos(r), y: Math.sin(r) };
};
const add = (p: P, deg: number, l: number): P => {
  const d = dir(deg);
  return { x: p.x + d.x * l, y: p.y + d.y * l };
};

export const fk = (f: Frame): Joints => {
  const hip = { x: f.hip[0], y: f.hip[1] };
  const sh = add(hip, f.torso, LEN.shoulderAt);
  const neck = add(hip, f.torso, LEN.torso);
  const head = add(neck, f.head ?? f.torso, LEN.neck);
  const j: Joints = { hip, sh, neck, head };
  for (const side of ["N", "F"] as const) {
    const arm = side === "N" ? f.aN : f.aF;
    const leg = side === "N" ? f.lN : f.lF;
    const e = add(sh, arm[0], LEN.upperArm);
    const h = add(e, arm[1], LEN.forearm);
    const k = add(hip, leg[0], LEN.thigh);
    const an = add(k, leg[1], LEN.shin);
    const to = add(an, leg[2], LEN.foot);
    Object.assign(j, { ["e" + side]: e, ["h" + side]: h, ["k" + side]: k, ["an" + side]: an, ["to" + side]: to });
  }
  return j;
};

const lerpAngle = (a: number, b: number, t: number) => {
  const d = ((((b - a + 540) % 360) + 360) % 360) - 180;
  return a + d * t;
};
const easeInOut = (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);

export const poseAt = (m: Move, t: number): Frame => {
  const fr = m.frames;
  if (fr.length === 1) return fr[0];
  const tt = Math.min(1, Math.max(0, t));
  for (let i = 0; i < fr.length - 1; i++) {
    const a = fr[i];
    const b = fr[i + 1];
    if (tt >= a.t && tt <= b.t) {
      const u = b.t === a.t ? 0 : easeInOut((tt - a.t) / (b.t - a.t));
      const l = (x: number[], y: number[]) => x.map((v, k) => lerpAngle(v, y[k], u));
      return {
        t: tt,
        hip: [a.hip[0] + (b.hip[0] - a.hip[0]) * u, a.hip[1] + (b.hip[1] - a.hip[1]) * u],
        torso: lerpAngle(a.torso, b.torso, u),
        head: lerpAngle(a.head ?? a.torso, b.head ?? b.torso, u),
        aN: l(a.aN, b.aN),
        aF: l(a.aF, b.aF),
        lN: l(a.lN, b.lN),
        lF: l(a.lF, b.lF),
      };
    }
  }
  return fr[fr.length - 1];
};

/** Share of one rep spent driving (lifting). Must match Art.repTime in the Android app. */
export const driveShare = (tempo: number) => Math.min(0.5, Math.max(0.2, 1 / tempo));

/** Where in the clip the movement turns around, given the tempo. */
export const clipTurn = (m: Move, tempo: number) => {
  const d = driveShare(tempo);
  return m.order === "up" ? d : 1 - d;
};

/** Clip progress (0..1) to the move's own keyframe time. */
const oneRep = (m: Move, u: number, tempo: number) => {
  const first = clipTurn(m, tempo);
  return u < first ? (u / first) * m.turn : m.turn + ((u - first) / (1 - first)) * (1 - m.turn);
};

export const moveTime = (m: Move, u: number, tempo: number) => {
  if (!m.alt) return oneRep(m, u, tempo);
  // Alternating: first half of the clip is one side's rep, second half the other's.
  const half = u < 0.5 ? 0 : 1;
  const local = half === 0 ? u * 2 : (u - 0.5) * 2;
  return half * 0.5 + 0.5 * oneRep({ ...m, turn: m.turn }, local, tempo) ;
};

export const bounds = (m: Move) => {
  let x0 = Infinity;
  let y0 = Infinity;
  let x1 = -Infinity;
  let y1 = 0;
  const take = (p: P) => {
    x0 = Math.min(x0, p.x);
    x1 = Math.max(x1, p.x);
    y0 = Math.min(y0, p.y);
    y1 = Math.max(y1, p.y);
  };
  m.frames.forEach((f) => Object.values(fk(f)).forEach(take));
  (m.props ?? []).forEach((p) => {
    if (p.type === "bar") {
      take({ x: p.x0!, y: p.y! });
      take({ x: p.x1!, y: p.y! });
    }
    if (p.type === "chair") {
      take({ x: p.x!, y: p.y! - (p.back ? 0.28 : 0) });
      take({ x: p.x! + p.w!, y: 0 });
    }
    if (p.type === "wall") {
      take({ x: p.x!, y: -0.8 });
    }
    if (p.type === "door") {
      take({ x: p.x! + 0.06, y: -0.9 });
      take({ x: p.x!, y: 0 });
    }
  });
  const pad = LEN.head + 0.05;
  return { x0: x0 - pad, y0: y0 - pad, x1: x1 + pad, y1 };
};
