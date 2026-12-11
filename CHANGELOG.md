# Changelog

Versions are named `versionName (versionCode)`. 0.1.3 and 0.1.4 were never uploaded to Play; their changes shipped in 0.1.5. 0.1.5 was uploaded to Internal testing.

## 0.1.6 (7)
- Link to the privacy policy in Settings → About, as Google Play requires.
- Fuller health disclaimer in the app: not a medical device, and talk to a doctor or physiotherapist before exercising.
- Privacy policy names the developer and states how long data is kept.

## 0.1.5 (6)
- Progress tab (replaces History): totals, last 12 weeks, monthly back trend, variety. The streak is replaced by "weeks active".
- History is stored in its own file with no 500-session cap. Existing history moves over automatically.
- Optional backup to a folder you choose, as plain JSON, with automatic updates, restore on a new phone, and a versioned format (see `docs/BACKUP_FORMAT.md`).
- Logs the daily back check-in and skipped exercises for future stats.
- Privacy policy updated for the stored data, the optional backup folder and Android's own device backup.

## 0.1.4 (5)
- Favourites are saved after a workout, from the finish screen or any History entry, instead of from the preview.

## 0.1.3 (4)
- "How did your back feel?" after workouts (optional), editable later. Suggests hiding exercises that appear in most sore sessions.
- Repeat last workout and saved favourites on the Plan tab.
- Resume an unfinished workout after the app or phone was killed.
- Skip exercise and "Never show again" during a workout, with Undo.
- Spoken announcements always use an English voice.

## 0.1.2 (3)
- Themed (monochrome) launcher icon layer.

## 0.1.1 (2)
- Launcher label shortened to "ShuffleFit"; icon scaled into the adaptive-icon safe zone so it is no longer cropped.

## 0.1.0 (1)
- First release: shuffled full-body and core workouts with stick-figure animations, configurable durations and intervals, water breaks, sounds and spoken cues,
  flexibility work at the end, equipment list (mat, dumbbells, kettlebell, sandbag, back-extension bench), daily back check-in, and a library of exercises.
