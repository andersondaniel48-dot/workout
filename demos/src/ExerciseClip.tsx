import React from "react";
import { AbsoluteFill, staticFile, useCurrentFrame, useVideoConfig } from "remotion";
import { loadFont } from "@remotion/fonts";
import clips from "./data/clips.json";
import { bounds, clipTurn, fk, Joints, LEN, MOVES, Move, moveTime, P, poseAt } from "./rig";

loadFont({ family: "Big Shoulders", url: staticFile("fonts/bigshoulders_extrabold.ttf"), weight: "800" });

export type Clip = { id: string; art: string; tempo: number | null; alt?: boolean };
export const CLIPS = clips as Clip[];

const SIZE = 720;
const FLOOR_Y = 604;
const MARGIN = 44;
const R = 1.28;

const C = {
  night: "#0E1E2C",
  deep: "#091521",
  glow: "#1C3D59",
  glacier: "#4F84B0",
  glacierLight: "#8DB7DA",
  snow: "#EEF3F4",
  beacon: "#FF5B1F",
};

const capsule = (a: P, b: P, r1: number, r2: number) => {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  const L = Math.hypot(dx, dy) || 1e-6;
  const nx = -dy / L;
  const ny = dx / L;
  return [
    `M ${a.x + nx * r1} ${a.y + ny * r1}`,
    `L ${b.x + nx * r2} ${b.y + ny * r2}`,
    `A ${r2} ${r2} 0 0 0 ${b.x - nx * r2} ${b.y - ny * r2}`,
    `L ${a.x - nx * r1} ${a.y - ny * r1}`,
    `A ${r1} ${r1} 0 0 0 ${a.x + nx * r1} ${a.y + ny * r1}`,
    "Z",
  ].join(" ");
};

const contour = (cx: number, cy: number, r: number, k: number) => {
  const pts: string[] = [];
  for (let i = 0; i <= 120; i++) {
    const th = (i / 120) * Math.PI * 2;
    const d = 0.1 * Math.sin(2 * th + 0.7) + 0.06 * Math.sin(3 * th + 2.1) + 0.035 * Math.sin(5 * th + 0.3 + k);
    const rr = r * (1 + d);
    pts.push(`${i === 0 ? "M" : "L"} ${cx + rr * Math.cos(th)} ${cy + rr * Math.sin(th) * 0.62}`);
  }
  return pts.join(" ") + " Z";
};

type Part = { key: string; a: string; b: string; r1: number; r2: number };
const legParts = (s: string): Part[] => [
  { key: "l" + s, a: "hip", b: "k" + s, r1: 0.05, r2: 0.037 },
  { key: "l" + s, a: "k" + s, b: "an" + s, r1: 0.036, r2: 0.025 },
  { key: "l" + s, a: "an" + s, b: "to" + s, r1: 0.024, r2: 0.016 },
];
const armParts = (s: string): Part[] => [
  { key: "a" + s, a: "sh", b: "e" + s, r1: 0.034, r2: 0.027 },
  { key: "a" + s, a: "e" + s, b: "h" + s, r1: 0.026, r2: 0.02 },
];

export const ExerciseClip: React.FC<{ clipId: string }> = ({ clipId }) => {
  const frame = useCurrentFrame();
  const { durationInFrames } = useVideoConfig();
  const clip = CLIPS.find((c) => c.id === clipId) ?? CLIPS[0];
  const m: Move = MOVES[clip.art];
  const u = frame / durationInFrames;
  // Within-rep progress: alternating clips hold two reps.
  const ur = clip.alt ? (u * 2) % 1 : u;
  const hold = clip.tempo === null;
  const tempo = clip.tempo ?? 4;
  const turnU = hold ? 0.5 : clipTurn(m, tempo);
  const pose = poseAt(m, hold ? 0 : moveTime(m, u, tempo));
  const jw = fk(pose);

  // World to screen.
  const b = bounds(m);
  const w = b.x1 - b.x0;
  const h = b.y1 - b.y0;
  const s = Math.min((SIZE - 2 * MARGIN) / w, (FLOOR_Y - MARGIN) / h);
  const ox = SIZE / 2 - ((b.x0 + b.x1) / 2) * s;
  const S = (p: P): P => ({ x: p.x * s + ox, y: p.y * s + FLOOR_Y });
  const j: Joints = Object.fromEntries(Object.entries(jw).map(([k, v]) => [k, S(v)]));
  j.mid = { x: (j.hip.x + j.sh.x) / 2, y: (j.hip.y + j.sh.y) / 2 };

  // Effort: strongest around the turnaround and while driving.
  const gauss = (x: number, c: number, sd: number) => Math.exp(-((x - c) ** 2) / (2 * sd * sd));
  const inDrive = m.order === "up" ? ur < turnU : ur >= turnU;
  const effort = hold
    ? 0.72 + 0.28 * Math.sin(u * Math.PI * 4)
    : Math.min(1, 0.35 + 0.65 * Math.max(gauss(ur, turnU, 0.12), inDrive ? 0.75 : 0));

  const focus = new Set(m.focus ?? []);
  const front = !!m.front;
  const breath = Math.sin(u * Math.PI * 2);

  // Side views: nudge the far arm back a touch, like a three-quarter view, so it isn't hidden behind the body.
  const farShift = front ? 0 : -0.06 * s;
  const at = (jj: Joints, k: string, p: Part) => {
    const isFarArm = !front && p.key === "aF";
    return isFarArm && k !== "sh" ? { x: jj[k].x + farShift, y: jj[k].y } : isFarArm ? { x: jj[k].x + farShift * 0.6, y: jj[k].y } : jj[k];
  };
  const part = (p: Part, side: "N" | "F", jj: Joints, ghost: boolean) => {
    const d = capsule(at(jj, p.a, p), at(jj, p.b, p), p.r1 * s * R, p.r2 * s * R);
    if (ghost) {
      return <path key={`g${p.a}${p.b}`} d={d} fill="none" stroke={C.glacierLight} strokeWidth={1.5} />;
    }
    const far = side === "F" && !front;
    const isFocus = focus.has(p.key) || (p.key === "chest" || p.key === "core" ? focus.has("torso") : false);
    return (
      <g key={`${p.a}${p.b}`}>
        <path d={d} fill={far ? "url(#far)" : "url(#near)"} stroke={C.night} strokeWidth={5} paintOrder="stroke" strokeLinejoin="round" />
        {isFocus ? (
          <>
            <path d={d} fill="url(#muscle)" opacity={(0.35 + 0.65 * effort) * (far ? 0.6 : 1)} />
            <path d={d} fill={C.beacon} opacity={effort * (far ? 0.35 : 0.6)} filter="url(#glow)" />
          </>
        ) : null}
      </g>
    );
  };

  const torsoParts: Part[] = [
    { key: "core", a: "hip", b: "mid", r1: 0.058, r2: 0.062 },
    { key: "chest", a: "mid", b: "sh", r1: 0.064, r2: 0.07 },
    { key: "chest", a: "sh", b: "neck", r1: 0.05, r2: 0.026 },
  ];

  const figure = (ghost: boolean, jj: Joints) => {
    const draw = (p: Part, side: "N" | "F") => part(p, side, jj, ghost);
    const dumbbell = (side: string) => {
      if (ghost || !(m.db ?? []).includes(side)) return null;
      const c = side === "F" && !front ? { x: jj["hF"].x + farShift, y: jj["hF"].y } : jj["h" + side];
      const r = 0.05 * s;
      return (
        <g key={"db" + side}>
          <circle cx={c.x} cy={c.y} r={r * 1.08} fill="#06101A" opacity={0.5} />
          <circle cx={c.x} cy={c.y} r={r} fill="url(#steel)" />
          <circle cx={c.x} cy={c.y} r={r * 0.78} fill="none" stroke={C.glacierLight} strokeOpacity={0.45} strokeWidth={1.5} />
          <circle cx={c.x} cy={c.y} r={r * 0.28} fill={C.snow} opacity={0.85} />
        </g>
      );
    };
    const head = jj.head;
    return (
      <g opacity={ghost ? 0.16 : 1}>
        {legParts("F").map((p) => draw(p, "F"))}
        {armParts("F").map((p) => draw(p, "F"))}
        {dumbbell("F")}
        {torsoParts.map((p) => draw(p, "N"))}
        {ghost ? (
          <circle cx={head.x} cy={head.y} r={LEN.head * s} fill="none" stroke={C.glacierLight} strokeWidth={1.5} />
        ) : (
          <circle cx={head.x} cy={head.y} r={LEN.head * s * 1.1} fill="url(#head)" stroke={C.night} strokeWidth={5} paintOrder="stroke" />
        )}
        {legParts("N").map((p) => draw(p, "N"))}
        {armParts("N").map((p) => draw(p, "N"))}
        {dumbbell("N")}
      </g>
    );
  };

  // Motion path of the tracked joint, split into the controlled part and the drive.
  const trace = m.trace && !hold ? m.trace : null;
  const samples = 96;
  const tracePts: { u: number; p: P }[] = [];
  if (trace) {
    for (let i = 0; i <= samples; i++) {
      const uu = i / samples;
      tracePts.push({ u: uu, p: S(fk(poseAt(m, moveTime(m, uu, tempo)))[trace]) });
    }
  }
  const toPath = (pts: P[]) => pts.map((p, i) => `${i === 0 ? "M" : "L"} ${p.x} ${p.y}`).join(" ");
  const phaseStart = u < turnU ? 0 : turnU;
  const trail = tracePts.filter((q) => q.u >= phaseStart && q.u <= u).map((q) => q.p);
  const curTrace = trace ? j[trace] : null;
  const ahead = trace ? S(fk(poseAt(m, moveTime(m, Math.min(1, u + 0.02), tempo)))[trace]) : null;
  const arrowAngle = curTrace && ahead ? Math.atan2(ahead.y - curTrace.y, ahead.x - curTrace.x) : 0;
  const moving = curTrace && ahead ? Math.hypot(ahead.x - curTrace.x, ahead.y - curTrace.y) > 0.6 : false;

  // Contact shadow under whatever touches the floor.
  const contacts = Object.values(jw).filter((p) => p.y > -0.06);
  const cx0 = contacts.length ? Math.min(...contacts.map((p) => p.x)) : jw.hip.x - 0.1;
  const cx1 = contacts.length ? Math.max(...contacts.map((p) => p.x)) : jw.hip.x + 0.1;

  // In the second half of an alternating clip the other side is working, so measure that side.
  const swapSide = (k: string) => (clip.alt && u >= 0.5 ? k.replace(/N$/, "§").replace(/F$/, "N").replace("§", "F") : k);
  const guideEls = (m.guides ?? []).map((g0, i) => {
    const g = g0.type === "line" ? { ...g0, a: swapSide(g0.a), b: swapSide(g0.b) } : { ...g0, at: swapSide(g0.at), a: swapSide(g0.a), b: swapSide(g0.b) };
    if (g.type === "line") {
      const a = j[g.a];
      const bb = j[g.b];
      const dx = bb.x - a.x;
      const dy = bb.y - a.y;
      return (
        <line
          key={"gl" + i}
          x1={a.x - dx * 0.12}
          y1={a.y - dy * 0.12}
          x2={bb.x + dx * 0.12}
          y2={bb.y + dy * 0.12}
          stroke={C.snow}
          strokeOpacity={0.32}
          strokeWidth={2}
          strokeDasharray="10 9"
          strokeLinecap="round"
        />
      );
    }
    const at = j[g.at];
    const a1 = Math.atan2(j[g.a].y - at.y, j[g.a].x - at.x);
    const a2 = Math.atan2(j[g.b].y - at.y, j[g.b].x - at.x);
    let diff = a2 - a1;
    while (diff > Math.PI) diff -= 2 * Math.PI;
    while (diff < -Math.PI) diff += 2 * Math.PI;
    const deg = Math.round(Math.abs((diff * 180) / Math.PI) / 5) * 5;
    const show = hold ? 1 : Math.max(0, Math.min(1, gauss(ur, turnU, 0.09) * 1.6));
    if (show < 0.02) return null;
    const r = 0.095 * s;
    const p1 = { x: at.x + r * Math.cos(a1), y: at.y + r * Math.sin(a1) };
    const p2 = { x: at.x + r * Math.cos(a1 + diff), y: at.y + r * Math.sin(a1 + diff) };
    const mid = a1 + diff / 2;
    const lr = r + 30;
    return (
      <g key={"ga" + i} opacity={show}>
        <path
          d={`M ${p1.x} ${p1.y} A ${r} ${r} 0 0 ${diff > 0 ? 1 : 0} ${p2.x} ${p2.y}`}
          fill="none"
          stroke={C.beacon}
          strokeWidth={3}
          strokeLinecap="round"
        />
        <text
          x={at.x + lr * Math.cos(mid + Math.PI)}
          y={at.y + lr * Math.sin(mid + Math.PI) + 10}
          fill={C.snow}
          fontFamily="Big Shoulders"
          fontWeight={800}
          fontSize={30}
          textAnchor="middle"
        >
          {deg}°
        </text>
      </g>
    );
  });

  const props = (m.props ?? []).map((p, i) => {
    if (p.type === "bar") {
      const a = S({ x: p.x0!, y: p.y! });
      const bb = S({ x: p.x1!, y: p.y! });
      return (
        <g key={"p" + i}>
          <line x1={a.x} y1={0} x2={a.x} y2={a.y + 14} stroke={C.glacier} strokeOpacity={0.35} strokeWidth={10} />
          <line x1={bb.x} y1={0} x2={bb.x} y2={bb.y + 14} stroke={C.glacier} strokeOpacity={0.35} strokeWidth={10} />
          <path d={capsule(a, bb, 0.013 * s, 0.013 * s)} fill="url(#steelBar)" />
        </g>
      );
    }
    if (p.type === "strap") {
      const a = S({ x: p.x!, y: p.y! });
      return (
        <g key={"p" + i}>
          {(p.to ?? []).map((h) => (
            <line key={h} x1={a.x} y1={a.y} x2={j[h].x} y2={j[h].y} stroke="#E9D8B8" strokeWidth={0.016 * s} strokeLinecap="round" />
          ))}
          <circle cx={a.x} cy={a.y} r={0.012 * s} fill="#C8B48E" />
        </g>
      );
    }
    if (p.type === "door") {
      const x = S({ x: p.x!, y: 0 }).x;
      const handle = S({ x: p.x! - 0.015, y: p.y! });
      return (
        <g key={"p" + i}>
          <rect x={x} y={0} width={0.07 * s} height={FLOOR_Y} fill="#16344D" />
          <line x1={x} y1={0} x2={x} y2={FLOOR_Y} stroke={C.glacierLight} strokeWidth={3} />
          <rect x={handle.x - 0.01 * s} y={handle.y - 0.012 * s} width={0.03 * s} height={0.024 * s} rx={4} fill="url(#steelBar)" />
        </g>
      );
    }
    if (p.type === "wall") {
      const x = S({ x: p.x!, y: 0 }).x;
      return (
        <g key={"p" + i}>
          <rect x={0} y={0} width={x} height={FLOOR_Y} fill="#16344D" />
          {Array.from({ length: 16 }).map((_, k) => (
            <line key={"h" + k} x1={x - 40} y1={k * 40 + 20} x2={x} y2={k * 40 - 20} stroke={C.glacier} strokeOpacity={0.25} strokeWidth={2} />
          ))}
          <line x1={x} y1={0} x2={x} y2={FLOOR_Y} stroke={C.glacierLight} strokeWidth={4} />
        </g>
      );
    }
    const seat = S({ x: p.x!, y: p.y! });
    const seatEnd = S({ x: p.x! + p.w!, y: p.y! });
    const th = 0.032 * s;
    const leg = (x: number, far: boolean) => (
      <rect x={x - 0.009 * s} y={seat.y} width={0.018 * s} height={FLOOR_Y - seat.y} rx={3} fill={far ? "#1F3E58" : "#2E5778"} />
    );
    const backX = p.back === "left" ? seat.x + 0.012 * s : p.back === "right" ? seatEnd.x - 0.012 * s : null;
    return (
      <g key={"p" + i}>
        {leg(seat.x + 0.035 * s, true)}
        {leg(seatEnd.x - 0.035 * s, true)}
        {leg(seat.x + 0.015 * s, false)}
        {leg(seatEnd.x - 0.015 * s, false)}
        {backX !== null ? (
          <>
            <rect x={backX - 0.01 * s} y={seat.y - 0.3 * s} width={0.02 * s} height={0.3 * s} rx={3} fill="#2E5778" />
            <rect x={backX - 0.022 * s} y={seat.y - 0.3 * s} width={0.044 * s} height={0.1 * s} rx={5} fill="#3A6A90" />
          </>
        ) : null}
        <rect x={seat.x} y={seat.y - th / 2} width={seatEnd.x - seat.x} height={th} rx={th / 2} fill="url(#seat)" />
      </g>
    );
  });


  return (
    <AbsoluteFill style={{ backgroundColor: C.night }}>
      <svg width={SIZE} height={SIZE} viewBox={`0 0 ${SIZE} ${SIZE}`}>
        <defs>
          <radialGradient id="bgGlow" cx="50%" cy="46%" r="60%">
            <stop offset="0%" stopColor={C.glow} />
            <stop offset="100%" stopColor={C.night} stopOpacity={0} />
          </radialGradient>
          <radialGradient id="vignette" cx="50%" cy="50%" r="72%">
            <stop offset="70%" stopColor={C.deep} stopOpacity={0} />
            <stop offset="100%" stopColor={C.deep} stopOpacity={0.85} />
          </radialGradient>
          <linearGradient id="near" x1="0" y1="0" x2={SIZE} y2={SIZE} gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#FBFDFE" />
            <stop offset="100%" stopColor="#AFC4D4" />
          </linearGradient>
          <linearGradient id="far" x1="0" y1="0" x2={SIZE} y2={SIZE} gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#6F8BA3" />
            <stop offset="100%" stopColor="#3A5166" />
          </linearGradient>
          <linearGradient id="muscle" x1="0" y1="0" x2={SIZE} y2={SIZE} gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#FF8A4C" />
            <stop offset="100%" stopColor="#F2400E" />
          </linearGradient>
          <radialGradient id="head" cx="38%" cy="34%" r="70%">
            <stop offset="0%" stopColor="#FFFFFF" />
            <stop offset="100%" stopColor="#B4C7D6" />
          </radialGradient>
          <radialGradient id="steel" cx="35%" cy="30%" r="75%">
            <stop offset="0%" stopColor="#6E8BA3" />
            <stop offset="100%" stopColor="#1A2C3C" />
          </radialGradient>
          <linearGradient id="steelBar" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#E6EEF2" />
            <stop offset="100%" stopColor="#6E8BA3" />
          </linearGradient>
          <linearGradient id="seat" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#5C93C0" />
            <stop offset="100%" stopColor="#2E5778" />
          </linearGradient>
          <linearGradient id="floor" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stopColor={C.glacier} stopOpacity={0} />
            <stop offset="20%" stopColor={C.glacier} stopOpacity={0.9} />
            <stop offset="80%" stopColor={C.glacier} stopOpacity={0.9} />
            <stop offset="100%" stopColor={C.glacier} stopOpacity={0} />
          </linearGradient>
          <filter id="glow" x="-50%" y="-50%" width="200%" height="200%">
            <feGaussianBlur stdDeviation="9" />
          </filter>
          <filter id="soft" x="-50%" y="-50%" width="200%" height="200%">
            <feGaussianBlur stdDeviation="6" />
          </filter>
        </defs>

        <rect width={SIZE} height={SIZE} fill="url(#bgGlow)" />
        <g style={{ rotate: `${2.5 * breath}deg`, transformOrigin: "360px 320px" }}>
          {Array.from({ length: 11 }).map((_, i) => (
            <path
              key={"c" + i}
              d={contour(360, 320, 60 + i * 52, i * 0.4)}
              fill="none"
              stroke={C.glacier}
              strokeOpacity={i % 3 === 0 ? 0.16 : 0.08}
              strokeWidth={i % 3 === 0 ? 2 : 1.2}
            />
          ))}
        </g>

        {props.filter((_, i) => (m.props ?? [])[i].type === "wall")}

        {/* Floor */}
        <rect x={0} y={FLOOR_Y} width={SIZE} height={SIZE - FLOOR_Y} fill={C.deep} opacity={0.55} />
        <line x1={0} y1={FLOOR_Y} x2={SIZE} y2={FLOOR_Y} stroke="url(#floor)" strokeWidth={3} />
        {[1, 2, 3].map((i) => (
          <line
            key={"f" + i}
            x1={60 + i * 50}
            y1={FLOOR_Y + i * 16}
            x2={SIZE - 60 - i * 50}
            y2={FLOOR_Y + i * 16}
            stroke={C.glacier}
            strokeOpacity={0.22 / i}
            strokeWidth={1.5}
          />
        ))}
        <ellipse
          cx={((cx0 + cx1) / 2) * s + ox}
          cy={FLOOR_Y + 4}
          rx={((cx1 - cx0) / 2) * s + 34}
          ry={9}
          fill="#000"
          opacity={0.45}
          filter="url(#soft)"
        />

        {props.filter((_, i) => !["wall", "strap"].includes((m.props ?? [])[i].type))}

        {trace ? (
          <path d={toPath(tracePts.map((q) => q.p))} fill="none" stroke={C.glacierLight} strokeOpacity={0.22} strokeWidth={3} strokeDasharray="2 9" strokeLinecap="round" />
        ) : null}


        {guideEls.filter((_, i) => (m.guides ?? [])[i].type === "line")}

        {figure(false, j)}

        {props.filter((_, i) => (m.props ?? [])[i].type === "strap")}

        {trace && trail.length > 1 ? (
          <path
            d={toPath(trail)}
            fill="none"
            stroke={inDrive ? C.beacon : C.glacierLight}
            strokeWidth={5}
            strokeLinecap="round"
            strokeDasharray={inDrive ? undefined : "1 11"}
            opacity={0.95}
          />
        ) : null}
        {curTrace ? (
          <g>
            <circle cx={curTrace.x} cy={curTrace.y} r={13} fill={inDrive ? C.beacon : C.glacierLight} opacity={0.35} filter="url(#soft)" />
            <circle cx={curTrace.x} cy={curTrace.y} r={6} fill={inDrive ? C.beacon : C.snow} />
            {moving ? (
              <path
                d="M 0 -9 L 14 0 L 0 9 Z"
                fill={inDrive ? C.beacon : C.snow}
                style={{ translate: `${curTrace.x + 16 * Math.cos(arrowAngle)}px ${curTrace.y + 16 * Math.sin(arrowAngle)}px`, rotate: `${(arrowAngle * 180) / Math.PI}deg` }}
              />
            ) : null}
          </g>
        ) : null}

        {guideEls.filter((_, i) => (m.guides ?? [])[i].type === "angle")}

        <rect width={SIZE} height={SIZE} fill="url(#vignette)" />
      </svg>
    </AbsoluteFill>
  );
};
