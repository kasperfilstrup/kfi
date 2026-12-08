# KFi - Shuffle Fitness

A simple personal workout timer for Android (Kotlin + Jetpack Compose). No video: exercises are shown as animated stick figures drawn in code.

- Shuffled sessions of a configurable length: warm-up, main workout, and a closing stretch for back and hip
- Configurable work, rest and hydration breaks; the rest screen shows the next exercise
- Start / end sounds and a 3-2-1 countdown, spoken cues, vibration
- Daily back check-in (good / stiff / flare) that adapts the session
- 60 exercises, mostly bodyweight, plus optional dumbbells, kettlebell, sandbag and a 45° back-extension bench

## Layout
- `app/` – the Android app (`app.shufflefit`)
- `tools/exercises.mjs` – authoring script that generates `app/src/main/assets/exercises.json`
- `tools/make_sounds.py` – synthesizes the cue sounds in `app/src/main/res/raw`
- `preview/` – browser contact sheet of the animations (`python3 -m http.server`, open `preview/`)
- `docs/privacy.html` – privacy policy for the Play Store listing; `docs/PLAY_STORE.md` – step-by-step Play Console guide

## Build
Needs JDK 17 and the Android SDK (set `sdk.dir` in `local.properties`).

```bash
./gradlew :app:assembleRelease   # APK
./gradlew :app:bundleRelease     # AAB for Google Play
```

Release signing reads `keystore.properties` (see `keystore.properties.example`). The keystore and its passwords are never committed.

Not medical advice. Talk to a physiotherapist before exercising with a medical condition.
