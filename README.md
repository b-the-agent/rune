# rune

An open, rebuildable SMS/MMS messenger, built from AOSP sources, with a first-class seam for plugging an AI agent in as a contact. No Google code, no decompiled APKs, no patching of somebody else's app.

## What is true today

- **It builds.** `./gradlew :app:assembleDebug` produces a 19 MB APK, reproducibly, from a fresh clone with an empty Gradle home. Verified sha256: `235e2ceef72fb064b2ac581adde1c4c57c75c51aece2b6eb63004f59e0e739ed`.
- **It installs next to Google Messages.** `applicationId dev.raygen.rune`, so no signature clash, no uninstall of the stock app.
- **SMS and MMS work through the real radio**, using AOSP's own send and receive paths. It reads the same system SMS database the stock app reads, so existing history is shared.
- **The relay works.** `relay/` was tested end to end with a fake phone and a sample brain: frame in, answer out.

## What is not true yet

- **No RCS. At all.** AOSP's Messaging app contains zero RCS code; there is nothing to enable. Rune will never do RCS to any number. Any contact that only speaks RCS (a Google Messages user who has RCS on) still gets plain SMS from Rune, if their carrier still carries it.
- **The agent seam is on a branch** (`agent-seam`), not on `main`.
- **Nobody has run this on a phone.** The APK is verified to build and its manifest is verified by `aapt2 dump badging`. That is not the same as verified to run, and this README will not pretend otherwise.

## Build

Needs JDK 17 and the Android SDK with platform 35 and build-tools 35.0.0.

```sh
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME
./gradlew :app:assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

2m30s on 2 cores with a warm cache. The build wants ~1.5 GB of heap (`gradle.properties` sets `-Xmx1536m`); do not raise it on a small machine.

CI runs the same command on every push and pull request (`.github/workflows/build.yml`).

## What is in here

| path | what it is |
| --- | --- |
| `app/` | AOSP `packages/apps/Messaging` (`com.android.messaging`), converted from Soong to Gradle |
| `libs/chips`, `libs/photoviewer`, `libs/colorpicker`, `libs/vcard`, `libs/common` | the AOSP support libraries the app imports, vendored unmodified |
| `libs/rastermill` | Rune-written pure-Java GIF/APNG decoder, replacing AOSP's JNI one |
| `libs/shims` | Rune-written stand-in for the platform-internal `VisibleForTesting` annotation |
| `relay/` | the WebSocket relay and a sample brain |

Provenance and what is not AOSP: see [NOTICE](NOTICE). Install and uninstall expectations: see [docs/install.md](docs/install.md).

## License

Apache License 2.0. See [LICENSE](LICENSE). Not affiliated with Google. Android is a trademark of Google LLC.
