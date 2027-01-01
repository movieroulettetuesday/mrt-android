# Android Usability Suite

Automated pre-release usability checks for Movie Roulette Tuesday Android.

## 1. One-Command Box Rerun (Robolectric, no KVM required)

```bash
JAVA_HOME=/opt/jdk17 ANDROID_HOME=/opt/android-sdk ./gradlew :app:testDebugUnitTest \
  --tests "com.movieroulettetuesday.app.usability.*" \
  -Pmrt.usability.screenshots=/tmp/mrt-usability-shots
```

- Runs in parallel across Gradle test forks (`maxParallelForks` in `app/build.gradle.kts`).
- Captures `*-robolectric.png` screenshots directly inside the test run when `-Pmrt.usability.screenshots` is set.
- Every test method in `UsabilitySuiteTest` maps 1:1 to a checklist row (Wheel A & 2-word full-size labels, dark mode & share cards, Movies & Detail, Episodes & Full Player speed selector, Stats overhaul & share card, Suggest a Movie & Write to the Show sheets, Settings, Shortcuts/Tile/Deep links performing actions, Holiday themes, 2.0x font scale, landscape rotation, tablet w840dp split-pane, and offline bundled fallback).

## 2. Emulator / Tablet Rerun (Build Once, Run Sharded)

Build the app and test APKs once, install once, and run sharded:

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# Shard 0 and Shard 1 (run sequentially on one device or in parallel across emulator + tablet)
adb shell am instrument -w -e class com.movieroulettetuesday.app.usability.UsabilityInstrumentedTest \
  -e numShards 2 -e shardIndex 0 com.movieroulettetuesday.app.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.movieroulettetuesday.app.usability.UsabilityInstrumentedTest \
  -e numShards 2 -e shardIndex 1 com.movieroulettetuesday.app.test/androidx.test.runner.AndroidJUnitRunner

# Pull screenshots captured inside the test run
adb pull /sdcard/Android/data/com.movieroulettetuesday.app/files/usability-screenshots ./usability-screenshots
```

## 3. Rows That Stay Manual (Physical Device / Emulator)

- **Audio output & media focus:** real speaker/Bluetooth playback, audio ducking, noisy-output pause, and wheel spin / ball-drop sound volume.
- **Live TalkBack gesture sweep:** swiping through every screen with Android TalkBack enabled to verify focus order and spoken announcements.
- **Launcher & Home-Screen integration:** long-pressing the launcher icon for static/dynamic shortcuts, adding the Quick Settings Spin tile from the shade, and placing/resizing the Spin of the Day widget on the launcher.
- **Real airplane mode & background WorkManager notifications:** toggling system radios and verifying new-episode / Where to Watch notifications arrive.
