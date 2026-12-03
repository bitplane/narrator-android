# narrator.device

The Amiga's speech synthesiser as an Android text-to-speech engine,
`net.bitplane.android.narrator`.

The engine is a Kotlin port of `speechcore`, the C that AROS's
`translator.library`, `narrator.device` and `speech.device` share. That in turn
is a port of [narrator-ts](https://github.com/bitplane/narrator-ts), which was
checked sample for sample against the real 68k binaries.

The voice is data, not code: `app/src/main/assets/speech.iff` is narrator-ts's
free voice and NRL translator rules, exported from narrator-ts 0.3.0 with
`npm run export:aros`, the same file AROS reads from `DEVS:Speech/speech.iff`.
Commodore's tables aren't distributed.

- `app/` - the app. The engine is `speech/`, which has no Android dependencies.
- `tools/oracle/` - the C reference, built for this machine.
- `tools/make-golden.sh` - regenerates the files the tests diff the port against.
- `tools/icon.py` - draws the launcher icon from the narrator saying "Narrator".
- `tools/play-graphics.py` - draws the Play Store icon and feature graphic from the launcher icon.
- `scratchpad/` - scratch space. Not committed.

## Testing

The Kotlin must match the C exactly: translator output byte for byte, each
synth stage's state, and the PCM. `tools/make-golden.sh` runs the C over
narrator-ts's corpus and writes `app/src/test/resources/golden/`; the unit
tests compare against that.

```sh
tools/make-golden.sh               # needs an AROS checkout and narrator-ts
./gradlew testDebugUnitTest
```

`app/src/androidTest` drives the engine through Android's own `TextToSpeech`
client, bound by package name so the device's default engine is left alone,
and leaves a WAV per test in the app's external files directory:

```sh
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w net.bitplane.android.narrator.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Android/data/net.bitplane.android.narrator/files/
```

`tools/remote-build.sh <tasks>` runs Gradle on another machine.

Releases are built and signed by CI from a version tag: see `RELEASING.md`.
