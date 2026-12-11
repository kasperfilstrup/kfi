# Publishing KFi - Shuffle Fitness on Google Play (private, for yourself)

Goal: get the app onto your Pixel through the Play Store (works with Advanced Protection) without making it public.
The plan is an **Internal testing** release with you as the only tester. That needs no public review and no waiting period.

> Written from memory of Play Console, not checked against Google's current docs. Console wording and rules change; where a step says "(check)", read what the console asks for.

## 0. Before you start
- [ ] Developer account identity verified (in progress).
- [ ] Privacy policy online. In this repo: Settings → Pages → Source: `main` branch, folder `/ (root)`.
  The URL will be `https://kasperfilstrup.github.io/kfi/docs/privacy.html`. Open it in a browser to check it loads.
- [ ] The bundle: `dist/KFi-Shuffle-Fitness-0.1.0.aab` (build with `./gradlew :app:bundleRelease`, output in `app/build/outputs/bundle/release/`).
- [ ] The `keystore/` folder is backed up somewhere outside this repo. It is your **upload key**.

## 1. Create the app
Play Console → **Create app**
| Field | Answer |
|---|---|
| App name (*Navn på app*) | `KFi - Shuffle Fitness` |
| Package name (*Pakkenavn*) | `app.shufflefit`, then click *Se tilgængelighed* / *Check availability*. It must match `applicationId` in `app/build.gradle.kts`, and it is permanent. If it is taken, pick another (e.g. `dk.kfi.shufflefit`), change `applicationId` in `app/build.gradle.kts` to match, and rebuild the bundle before uploading |
| Default language | English (United States), or your choice |
| App or game | App |
| Free or paid | Free (this cannot be changed to paid later) |
| Declarations (*Erklæringer*) | Tick developer program policies and US export laws, and accept the Play App Signing terms |

## 2. "Set up your app" tasks (Dashboard / Policy and programs → App content)
Answer these truthfully; the values below match what the app does.

| Task | Answer |
|---|---|
| Privacy policy | The Pages URL from step 0 |
| App access | All functionality is available without special access (no login) |
| Ads | No, the app does not contain ads |
| Content rating | Start the questionnaire. Email: use an address you are happy to have on file. Category: "Utility, productivity, communication or other" (check). Answer **No** to violence, sexual content, language, drugs, gambling, user-generated content and sharing of location. Expected rating: Everyone / PEGI 3 |
| Target audience | **18 and over** (keeps the app out of the Families policy) |
| Data safety | "Does your app collect or share any of the required user data types?" → **No**. Then confirm the privacy policy URL. All data stays on the device and the app has no Internet permission. (The optional backup folder is written by the user, through the system folder picker, so it is not collection or sharing by the developer) |
| Government app | No |
| Financial features | None |
| Health apps (check) | If asked, choose the fitness/activity category. The app does not use Health Connect and reads no health data |
| News app / COVID-19 | No |
| Advertising ID | The app does not use it (if asked, choose No) |

### Foreground service declaration
The app uses `FOREGROUND_SERVICE_SPECIAL_USE` (service type `specialUse`, subtype `workout_timer`) for the workout timer. Play asks you to describe it, and may ask for a short video (check).

Suggested text:

> The app runs a user-started interval workout timer. While a workout is running it must keep counting and play short start/end sounds, a 3-2-1 countdown and spoken exercise cues even when the screen is off or the app is in the background, so the user does not have to look at the phone. A persistent notification shows the current step with Pause and End buttons. The service starts only when the user taps Start and stops when the workout ends or the user taps End. It does not run in the background otherwise.

If a video is required, record the phone screen for about 30 seconds: build a short session → Start → press Home / lock the screen → pull down the notification showing the running workout → tap End. Upload it as an unlisted YouTube link or a file, whichever the form accepts.

## 3. Store listing (Grow users → Store presence → Main store listing)
Required even for internal testing (check; you can keep it minimal). Use a contact email you are comfortable showing publicly; do not use your work address.

- **Short description (max 80):** `Shuffled home workouts with stick-figure guides and back-friendly stretching.`
- **Full description:**
  ```
  A simple workout timer for home training. No videos, just clear animated stick figures.

  - Set how long you want to train today; the app shuffles exercises to fit
  - Warm-up, main workout, and a closing stretch for back and hip
  - Adjustable work, rest and water-break times
  - The rest screen shows what is coming next
  - Start and end sounds, a 3-2-1 countdown, spoken cues and vibration
  - A "how's your back today" check-in that makes the session gentler on stiff or sore days
  - Mostly bodyweight, plus optional dumbbells, kettlebell, sandbag and a back-extension bench
  - A list of equipment to have ready before you start
  - No accounts, no ads, no data collected

  Not medical advice. Talk to a physiotherapist or doctor before exercising with a medical condition.
  ```
- **App category:** Health & Fitness. **Tags:** optional.
- **Graphics** (ready in `store/`):
  - App icon: `store/icon-512.png` (512 × 512 PNG; source `icon-512.svg`).
  - Phone screenshots: `store/screenshot-1-plan.png` and `store/screenshot-2-workout.png` (1080 × 2160, exactly 2:1, the tallest Play allows). To retake them, run `adb shell wm size 1080x2160`, capture with `adb exec-out screencap -p`, then `adb shell wm size reset`.
  - Feature graphic (1024 × 500 PNG or JPG): not made yet; Play asks for it on the store listing (check whether internal testing requires it).

## 4. Create the internal testing release
1. **Testing → Internal testing → Testers** tab → Create email list (any name) → add the Google account you use on the Pixel → Save.
2. **Releases** tab → **Create new release**.
3. When asked about **Play App Signing**, accept it. Play keeps the real app-signing key; your keystore becomes the upload key.
4. Upload `KFi-Shuffle-Fitness-0.1.0.aab`.
5. Release name: `0.1.0`. Release notes: `First version.`
6. **Next → Save → Go to overview → Send changes for review / Start rollout to Internal testing.**
   If Play refuses, it lists the missing tasks from step 2 or 3; finish those and retry.
7. Back on **Testers** tab, copy the **"Copy link"** (join on the web) address. On the Pixel, signed in with the tester account, open that link → **Become a tester** → **Download it on Google Play**.
   Internal releases are usually available within minutes, sometimes an hour or two.

Advanced Protection allows installs from Google Play, so nothing needs turning off.

## 5. Updating later
1. In `app/build.gradle.kts` raise `versionCode` (must grow every upload: 2, 3, …) and update `versionName`.
2. `./gradlew :app:bundleRelease`
3. Internal testing → Create new release → upload the new `.aab`.
4. Updates arrive on the phone through Play like any other app.

## 6. Good to know
- **Package name** `app.shufflefit` is permanent once uploaded.
- **Lost keystore:** you can ask Play to reset the upload key (it involves a support request), so it is recoverable, but back it up anyway.
- **Going public later:** a new personal developer account normally must first run a **closed test with about 12 testers for 14 days** before it can apply for Production (check the current numbers). Not needed for internal testing.
- **Internal testing limits:** up to 100 testers, no store page visible to the public, builds expire after a long inactivity (check).
