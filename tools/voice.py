"""Builds the studio voice pack with Google Cloud Text-to-Speech.

Reads app/build/voice/lines.json (written by VoiceLinesTest), synthesizes any line that
doesn't have a clip yet, removes clips no longer used, and writes them to
app/src/main/assets/voice/<key>.mp3. Re-running only generates what changed.

Auth: GOOGLE_TTS_API_KEY (an API key restricted to the Text-to-Speech API).
"""
import base64, json, os, sys, time, urllib.error, urllib.request

LINES = sys.argv[1] if len(sys.argv) > 1 else "app/build/voice/lines.json"
OUT = "app/src/main/assets/voice"
VOICE = os.environ.get("VOICE") or "en-US-Chirp3-HD-Charon"
KEY = os.environ.get("GOOGLE_TTS_API_KEY", "").strip()
if not KEY:
    sys.exit("GOOGLE_TTS_API_KEY secret is not set. See the README's voice section.")

lines = json.load(open(LINES))
os.makedirs(OUT, exist_ok=True)
manifest_path = os.path.join(OUT, "manifest.json")
manifest = json.load(open(manifest_path)) if os.path.exists(manifest_path) else {}
if manifest.get("voice") != VOICE:
    for f in os.listdir(OUT):
        if f.endswith(".mp3"):
            os.remove(os.path.join(OUT, f))

def synth(text):
    body = json.dumps({
        "input": {"text": text},
        "voice": {"languageCode": VOICE[:5], "name": VOICE},
        "audioConfig": {"audioEncoding": "MP3", "sampleRateHertz": 24000},
    }).encode()
    url = "https://texttospeech.googleapis.com/v1/text:synthesize?key=" + KEY
    for attempt in range(6):
        req = urllib.request.Request(url, data=body, headers={"Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return base64.b64decode(json.load(r)["audioContent"])
        except urllib.error.HTTPError as e:
            msg = e.read().decode(errors="replace")[:400]
            if e.code in (429, 500, 503) and attempt < 5:
                time.sleep(2 ** attempt)
                continue
            sys.exit(f"Text-to-Speech failed ({e.code}) on {text!r}: {msg}")

made = 0
wanted = set()
for line in lines:
    name = line["key"] + ".mp3"
    wanted.add(name)
    path = os.path.join(OUT, name)
    if os.path.exists(path):
        continue
    open(path, "wb").write(synth(line["text"]))
    made += 1
    time.sleep(0.15)

removed = 0
for f in os.listdir(OUT):
    if f.endswith(".mp3") and f not in wanted:
        os.remove(os.path.join(OUT, f))
        removed += 1

json.dump({"voice": VOICE, "lines": len(wanted)}, open(manifest_path, "w"), indent=1)
print(f"voice {VOICE}: {made} new clips, {removed} removed, {len(wanted)} total")
