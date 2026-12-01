# Exercise demo clips

Remotion project that renders every exercise demo in the app as a looping MP4.

- Poses come from `src/data/moves.json`, written by `tools/art/author.py` (edit poses there, then run it).
- `src/data/clips.json` lists every clip the app needs. Rep clips are exactly one rep long at the exercise's tempo, so the app restarts them on each rep to stay in sync.
- `npx remotion studio` to preview.
- `node scripts/render.mjs stills [ids]` renders check frames to `out/stills`.
- `node scripts/render.mjs videos [ids]` renders MP4s into `app/src/main/assets/demos`. Set `REMOTION_CHROME` to use a local Chrome.
