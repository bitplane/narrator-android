# Narrator

The Amiga's speech synthesiser as an Android text-to-speech engine,
`net.bitplane.android.narrator`.

The engine is a Kotlin port of `speechcore`, the C that AROS's
`translator.library`, `narrator.device` and `speech.device` share. That in turn
is a port of [narrator-ts](https://github.com/bitplane/narrator-ts), which was
checked sample for sample against the real 68k binaries.

The voice is data, not code: `app/src/main/assets/speech.iff` is narrator-ts's
free voice and NRL translator rules, exported with `npm run export:aros`, the
same file AROS reads from `DEVS:Speech/speech.iff`. Commodore's tables aren't
distributed.

- `app/` - the app. The engine is `speech/`, which has no Android dependencies.
- `tools/oracle/` - the C reference, built for this machine.
- `tools/make-golden.sh` - regenerates the files the tests diff the port against.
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

`tools/remote-build.sh <tasks>` runs Gradle on another machine.
