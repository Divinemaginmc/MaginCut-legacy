<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- SPDX-FileCopyrightText: 2026 Jareer Abdullah -->

# MaginCut for Android (Kotlin + Jetpack Compose, based on Concat)

The native phone app is built from Concat's Rust media engine
(`src/crates/concat-mobile`) and the editor's JSON API (`concat-api`). The
Compose app sends API calls through `EngineBridge` and attaches Concat's
`Preview` to a native surface. It keeps Concat's project and media model,
with MaginCut's charcoal, neon cyan, violet and magenta visual identity and
a bundled 9:16 demo reel.

## Engine or in-memory development stand-in

Everything in `app/src/main` talks to `engine.EngineBridge`:

- `FakeEngineBridge` is a development-only stand-in. It handles a subset of
  requests in memory and paints a placeholder preview. It does **not** render
  exports; export is refused rather than showing simulated progress or
  copying a source file. The project screen identifies this build.
- `NativeEngineBridge` (`app/src/native/java`) wraps the generated
  `uniffi.concat_mobile.EditorApi`, `Preview`, and `ApiEvents` bindings.

`app/build.gradle.kts` adds `src/native/java` to the main source set only
when `app/src/main/java/uniffi` exists. `build-rust.sh` generates that
folder and the native libraries; CI's `android-native` job does the same.
`EngineFactory` loads `NativeEngineBridge` by name, so `src/main` never
refers to generated types. As a result:

| `app/src/main/java/uniffi` | What builds | What runs |
|---|---|---|
| absent | the fake bridge only | in-memory editing and placeholder preview; no export |
| present (+ `jniLibs`) | both | the native Concat engine; the fake is never used as an export fallback |

`BuildConfig.ENGINE_BINDINGS` records which case a build was made in. A
release build requires the bindings; if the native library cannot load, the
app shows the engine failure instead of silently falling back.

## Building

Requirements: JDK 17, Android SDK 35, and NDK `28.2.13676358`.

```sh
# Fast debug build without the engine; for Compose/UI development only.
./gradlew :app:assembleDebug

# Real media preview and rendering: build the native engine first.
./build-rust.sh release
./gradlew :app:assembleDebug
```

On Windows, set `JAVA_HOME` to Android Studio's `jbr` and point
`local.properties` at the SDK (`sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk`).

The visible app name is MaginCut. Its application id remains
`app.concat.editor`, Concat's existing package id, so signed builds can
install as updates without orphaning the current installation. New projects
and exports use MaginCut-named folders; previously saved projects remain in
the engine's recents. Version codes continue the previous numbering (see
`app/build.gradle.kts`).

```sh
# An x86_64 emulator build and CI's native export check (Smoke.kt):
./build-rust.sh release x86_64-linux-android
./gradlew :app:assembleRelease -Pabis=x86_64 -Psmoke=true
../scripts/ci/smoke-android.sh --export ../src/crates/concat-media/fixtures/picture-starts-late.mov \
  app/build/outputs/apk/release/app-release.apk
```

For a MaginCut-only test prerelease on a feature branch, dispatch the
`mobile.yml` workflow for that ref with `publish_release=true`. It publishes
a versioned arm64 APK to GitHub Releases only after the Android 11 and 15
emulator checks pass. The APK uses the repository's signing key when it is
configured; otherwise it keeps a run-specific debug signature. Download the
APK from the release's Assets and open it on the phone, allowing your browser
or file manager to install unknown apps if Android asks. If the signature
does not match an existing install, back up projects before uninstalling:
Android removes the app's private project files when it is uninstalled.

## Demo and editing UI

The projects screen has a one-tap demo entry when the native engine is
available; the in-memory build keeps it disabled. On first use, the app copies
three bundled short H.264 clips into the project folder, imports them through
Concat's media API (so source durations come from metadata), and lays them
sequentially on a 1080×1920, 30 fps timeline. Later uses reopen the saved demo
project instead of making duplicates. The files live under
`app/src/main/assets/magin-demo/`.

The Compose editor includes native media picking, a timeline with trim/move/
scrub/zoom interactions, split/delete/duplicate/speed tools, undo/redo,
playback transport, and an export sheet. Real preview and export require the
native Concat engine; no placeholder export is presented as a finished file.

## Design

The home screen is a neon-accented project studio with a branded M mark,
create flow, demo entry and recent-project cards. The editor keeps the preview
above its zoomable timeline and tools along the bottom. MaginCut uses layered
charcoal surfaces, cyan (`#27E7FF`), violet (`#9B6BFF`) and magenta
(`#EF55F5`), Inter, tabular timecodes and touch-first controls.

- `ui/theme/Theme.kt`: colour, type, spacing, radii, editor measurements,
  and motion tokens.
- `ui/components/MaginCutMark.kt`: the Compose wordmark mark used in the app;
  `res/drawable/ic_magin_launcher.xml` is its launcher-safe vector counterpart.
- `ui/icons/MaginCutIcons.kt`: hand-drawn home/create glyphs. The broader
  `ui/icons/ConcatIcons.kt` is generated, never edited: Concat's editor glyphs
  from `src/crates/concat/ui/icons.slint` as `ImageVector`s. After a change to
  `icons.slint`, run `python android-native/scripts/icons_from_slint.py`.
- The timeline filmstrips and waveforms come from `media.filmstrip` and
  `media.peaks` through `media/MediaCache.kt`, an in-memory LRU cache.
- Project cards read the frame and length the editor leaves in each project
  folder (`.concat-thumb.png`, `.concat-card.json`).
