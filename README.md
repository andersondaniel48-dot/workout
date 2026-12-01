# Switchback

A personal Android training app: strength sessions under five minutes, short enough to fit between meetings and slow enough that you won't sweat. Built for upper body, arms and core, with ski legs ramping up before the trip.

## How the training works

- **Sessions.** Two or three a day on weekdays, one on Saturday, none on Sunday (all adjustable). Each session is three exercises, usually twice through, capped at 4 min 45 s.
- **Rotation.** Push + core, pull + arms, and ski legs. The mix shifts with the calendar:
  - *Base camp* (more than five weeks out): every third session is legs.
  - *Build* (three to five weeks out): every other session is legs.
  - *Ski block* (one to three weeks out): half of all sessions are legs, with long holds in low positions.
  - *Taper* (the final week): doses drop 20% so your legs are fresh.
- **Ladders.** Each exercise has a ladder of standard variations, for example knee push-up → push-up → slow push-up → decline push-up, and dead hang → scapular pull-up → negative pull-up → chin-up → pull-up. After each session you rate every move *easy* (green circle), *solid* (blue square) or *brutal* (black diamond). Easy moves you up two steps, solid one, brutal two steps back. A step is one rep, or five seconds on a hold. Reaching the top of a variation's range unlocks the next one. The **Your path** screen in the app shows every ladder, where you are on it, and how many ratings until the next unlock.
- **Form demos.** Every exercise has an animated demo (tap any exercise in today's session, on the path screen, or in settings) and plays in the workout player in time with your reps. The animations are defined in `tools/art/author.py`.
- **Load dial.** Ease off (−20%), steady, or push me (+15%, plus a third round when it still fits). The app suggests easing off after three misses in a week and pushing harder after six easy sessions in a row. A Friday/Saturday check-in adjusts next week.
- **Not skipping.** Reminders come in three stages: on time, a follow-up 20 minutes later, and a last call at 50. Skipping needs a reason and a press-and-hold, and most reasons offer a 60-second version that still keeps your chain. "Sick or away" pauses the day without breaking the chain.

## Install on your phone

1. Open the [latest release](../../releases/latest) on your phone and download the `.apk`.
2. Allow your browser to install apps when Android asks, then install.
3. In Switchback's settings, tap **Allow app updates** the first time an update is ready. After that, updates install themselves.

## One-time setup

### Signing secrets (required for releases and auto-updates)

Every release must be signed with the same key, or Android refuses the update. Add these in **GitHub → Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | The base64 keystore text from the setup file Claude gave you |
| `KEYSTORE_PASSWORD` | From the setup file |
| `KEY_ALIAS` | `switchback` |
| `KEY_PASSWORD` | Same as `KEYSTORE_PASSWORD` |

Then run **Actions → Build and release → Run workflow**. Without these secrets, the workflow still builds a test APK (as a workflow artifact) but doesn't publish a release.

### Google sign-in and cloud backup (optional)

1. Create a project at [console.firebase.google.com](https://console.firebase.google.com).
2. Add an Android app with package name `dev.anderson.switchback` and this SHA-1 certificate fingerprint:
   `2D:C1:07:B3:7B:B6:A4:2F:78:85:25:6B:77:58:84:2E:A0:5B:51:D5`
3. **Authentication → Sign-in method → Google → Enable.**
4. **Firestore Database → Create database** (production mode), then paste `firestore.rules` from this repo into the Rules tab and publish.
5. Download `google-services.json` and add its full contents as the `GOOGLE_SERVICES_JSON` secret.
6. Re-run the workflow. Sign in from Settings → Account.

### Instant update pushes (optional)

Without this, the app checks for a new release when you open it and once a day. With it, a new release reaches the phone within a minute.

1. Firebase console → **Project settings → Service accounts → Generate new private key**.
2. Add the whole JSON file as the `FIREBASE_SERVICE_ACCOUNT` secret.

## Battery

Reminders are exact on-device alarms. The app arms one alarm for the next reminder, the phone sleeps until then, and nothing polls in between. Update notices arrive as Firebase pushes (if set up), with a once-a-day fallback check that runs only when the phone has a network connection.

## Building locally

Android Studio Ladybug or newer, JDK 17. `./gradlew assembleDebug`.

Fonts: Big Shoulders Display and Atkinson Hyperlegible, both under the SIL Open Font License.

## Voice coach

Turn it on in Settings → Reminders → Voice coach, or with the **Voice** chip on the workout screen. It names each exercise, reads a form tip in the first round, counts you in, counts reps, calls side switches and wraps up. Music ducks while it talks.

Out of the box it uses the phone's own text-to-speech voice. For the studio-quality voice, build the voice pack once:

1. In the [Google Cloud console](https://console.cloud.google.com), pick the same project Firebase created and turn on billing (Billing → Link a billing account). Text-to-Speech has a free monthly allowance; this pack is about 20,000 characters.
2. **APIs & Services → Library → Cloud Text-to-Speech API → Enable.**
3. **APIs & Services → Credentials → Create credentials → API key.** Edit the key, and under API restrictions choose *Restrict key* → *Cloud Text-to-Speech API*. Save.
4. Add the key as a GitHub secret named `GOOGLE_TTS_API_KEY`.
5. **Actions → Generate voice → Run workflow.** It synthesizes every line, commits the clips to `app/src/main/assets/voice`, and publishes a release. To try a different voice, enter another Chirp 3 HD voice name (for example `en-US-Chirp3-HD-Orus` or `en-US-Chirp3-HD-Aoede`).

Re-run the workflow whenever exercises change; it only generates new or changed lines.
