# Exercise animations

`author.py` defines every exercise animation as keyframed poses on a simple jointed figure (side view, facing right, floor at y = 0). Run `python3 author.py` to regenerate `app/src/main/assets/moves.json` and a `sheet.png` contact sheet for checking poses. Requires Pillow.

Run `python3 check.py` after changing poses. It steps through every animation and fails if an elbow, knee, hip, shoulder or ankle bends the wrong way or past its natural range. CI runs it on every push.
