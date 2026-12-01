// Usage:
//   node scripts/render.mjs stills [ids...]   -> out/stills/<id>-<n>.png at several points in the rep
//   node scripts/render.mjs videos [ids...]   -> ../app/src/main/assets/demos/<id>.mp4
import { bundle } from "@remotion/bundler";
import { renderMedia, renderStill, selectComposition } from "@remotion/renderer";
import { mkdirSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.join(here, "..");
const mode = process.argv[2] ?? "stills";
const only = process.argv.slice(3);
const clips = (await import(path.join(root, "src/data/clips.json"), { with: { type: "json" } })).default;
const browserExecutable = process.env.REMOTION_CHROME ?? undefined;

const serveUrl = await bundle({ entryPoint: path.join(root, "src/index.ts") });
const ids = clips.map((c) => c.id).filter((id) => only.length === 0 || only.includes(id));

for (const id of ids) {
  const composition = await selectComposition({ serveUrl, id, inputProps: { clipId: id }, browserExecutable });
  if (mode === "stills") {
    mkdirSync(path.join(root, "out/stills"), { recursive: true });
    const d = composition.durationInFrames;
    for (const [i, f] of [0, Math.round(d * 0.35), Math.round(d * 0.6), Math.round(d * 0.82)].entries()) {
      await renderStill({ serveUrl, composition, frame: f, output: path.join(root, `out/stills/${id}-${i}.png`), inputProps: { clipId: id }, browserExecutable });
    }
  } else {
    const outDir = path.join(root, "../app/src/main/assets/demos");
    mkdirSync(outDir, { recursive: true });
    await renderMedia({
      serveUrl,
      composition,
      codec: "h264",
      crf: 28,
      x264Preset: "veryfast",
      pixelFormat: "yuv420p",
      scale: 0.75,
      outputLocation: path.join(outDir, `${id}.mp4`),
      inputProps: { clipId: id },
      browserExecutable,
    });
  }
  console.log("done", id);
}
