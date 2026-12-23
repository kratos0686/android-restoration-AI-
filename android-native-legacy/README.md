<div align="center">
<img width="1200" height="475" alt="GHBanner" src="https://ai.google.dev/static/site-assets/images/share-ais-513315318.png" />
</div>

# Run and deploy your AI Studio app

This contains everything you need to run your app locally.

View your app in AI Studio: https://ai.studio/apps/3feb4f6d-705c-45a1-839c-2d7dad33aa44

## Run Locally

**Prerequisites:**  [Android Studio](https://developer.android.com/studio)


1. Open Android Studio
2. Select **Open** and choose the directory containing this project
3. Allow Android Studio to fix any incompatibilities as it imports the project.
4. Create a file named `.env` in the project directory and set `GEMINI_API_KEY` in that file to your Gemini API key (see `.env.example` for an example). The key is only built into debug builds; release builds use the offline report generator.
5. Run the app on an emulator or physical device

Debug builds start with demo jobs and simulated telemetry. Build with `-PdemoMode=false` to start empty (release builds are empty by default).

Release signing: set `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` (and optionally `KEY_ALIAS`, default `upload`) in the environment.

## Build the debug APK from the command line

Needs a JDK 17+ and the Android SDK (installing Android Studio once gives you both).

```bash
# once: tell Gradle where the SDK is (Android Studio's default location on Linux)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

# tests + debug APK
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The APK lands at `app/build/outputs/apk/debug/app-debug.apk`. Install it with
`adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Photos, meter scan and sync

- **Photos:** open a room on a job, expand **Photos**, tap **Take photo**. Photos are shrunk to 2048 px / 2 MB and kept on the phone.
- **Scan meter:** in **Add reading** or **Moisture reading**, tap **Scan meter** and photograph the meter display. The numbers are filled in for you to check; nothing saves until you tap Save. Reading happens on the phone (ML Kit) and works offline.
- **Sync:** off until a backend address is set. Build with `-PapiBaseUrl=https://your-server/api/` (or `API_BASE_URL=` in `.env`), then tap the cloud line under a job's title to link it to its web project id. Every save is queued and sent when there is a network. See `docs/android-sync-status.md` for what is still stubbed.
