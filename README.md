# Ironlog – Android app

The Ironlog gym tracker as a proper app: its own gold dumbbell icon in your app list (works with any launcher, including Fogtone), full screen, and **works with no internet** because the whole app is built in.

## Getting the APK
1. Open the **Actions** tab. **Build APK** runs on every push (or press *Run workflow*).
2. When it finishes (about 3–5 min), open the run and download **Ironlog-apk** under *Artifacts*. Unzip it to get `app-release.apk`.
3. Copy it to your phone and tap it. Allow "Install unknown apps" when asked.

Every build is signed with the same key (`app/ironlog.keystore`), so new versions install over the old one and keep your workouts.

## Moving your workouts in
The app keeps its own storage. In your current Ironlog (browser or Claude link): ⚙ → **Back up** → Copy. In the app: ⚙ → **Restore** → paste.

## Updating the gym app
The web app lives in `app/src/main/assets/index.html`. Replace it and push; GitHub builds a new APK.
