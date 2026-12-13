# rune

An open, rebuildable SMS/MMS messenger, built from AOSP sources, with a first-class seam for plugging an AI agent in as a contact. No Google code, no decompiled APKs, no patching of somebody else's app.

## What is true today

- **It builds, and CI proves it on every push.** `./gradlew :app:assembleDebug` produces the APK; GitHub Actions runs the same command plus the unit tests on a clean machine. Latest run on `main` is green.
- **It installs next to Google Messages.** `applicationId dev.raygen.rune`, so no signature clash, no uninstall of the stock app.
- **SMS and MMS work through the real radio**, using AOSP's own send and receive paths. It reads the same system SMS database the stock app reads, so existing history is shared.
- **The agent seam is in.** One conversation, titled `b`, whose messages go over a WebSocket to a relay instead of the radio, and whose replies come back as ordinary received messages. See [docs/architecture.md](docs/architecture.md).
- **The relay works.** `relay/` was tested end to end with a fake phone and a sample brain: frame in, answer out. [relay/README.md](relay/README.md) has the protocol.

## What is not true yet

- **No RCS. At all.** AOSP's Messaging app contains zero RCS code; there is nothing to enable. Rune will never do RCS to any number. Contacts who only speak RCS still get plain SMS from Rune, if their carrier still carries it.
- **Nobody has run this on a phone.** The APK builds and its manifest is verified with `aapt2 dump badging`; the socket, the foreground service, boot restart and notifications are untested at runtime. This README will not pretend otherwise.
- **No attachments to the agent thread.** Text only. Sending a photo to `b` fails visibly rather than going out over MMS.

## Build

Needs JDK 17 and the Android SDK with platform 35 and build-tools 35.0.0.

```sh
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME
./gradlew :app:assembleDebug
# app/build/outputs/apk/debug/app-debug.apk, ~22 MB
```

About 2m30s on 2 cores from an empty cache. The build wants ~1.5 GB of heap (`gradle.properties` sets `-Xmx1536m`); do not raise it on a small machine.

Unit tests: `./gradlew :app:testDebugUnitTest` (5 tests, all logic-only, no Android needed).

## What is in here

| path | what it is |
| --- | --- |
| `app/` | AOSP `packages/apps/Messaging` (`com.android.messaging`), converted from Soong to Gradle |
| `app/.../agent/` | Rune's agent seam: addressing, config, relay socket, bridge, service, settings |
| `libs/chips`, `libs/photoviewer`, `libs/colorpicker`, `libs/vcard`, `libs/common` | the AOSP support libraries the app imports, vendored unmodified |
| `libs/rastermill` | Rune-written pure-Java GIF/APNG decoder, replacing AOSP's JNI one |
| `libs/shims` | Rune-written stand-in for the platform-internal `VisibleForTesting` annotation |
| `relay/` | the WebSocket relay and a sample brain |
| `docs/` | install expectations, and how the seam is wired |

Provenance and what is not AOSP: [NOTICE](NOTICE). Installing, permissions, uninstalling: [docs/install.md](docs/install.md). The seam: [docs/architecture.md](docs/architecture.md).

## License

Apache License 2.0. See [LICENSE](LICENSE). Not affiliated with Google. Android is a trademark of Google LLC.
