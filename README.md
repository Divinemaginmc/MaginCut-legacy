# MaginCut

MaginCut is a native Android video editor built on the Concat editor and its Rust media engine. The phone UI is Kotlin and Jetpack Compose; the editor, timeline, and project model use Concat's JSON API and native preview/export engine.

The Android app is under [`android-native/`](android-native/). It opens directly into a portrait-first workflow, includes a bundled three-clip 9:16 demo, and supports media picking, timeline edits, playback, undo/redo, and export when the native engine is present.

## Build Android

Requirements: JDK 17, Android SDK 35, and the Android NDK version declared in `android-native/app/build.gradle.kts`.

```sh
cd android-native
./gradlew :app:assembleDebug
```

That debug build can compile without the Rust bindings, but it uses an in-memory development engine: the preview is a placeholder, demo playback and simulated AI/filter tools are unavailable, and export is intentionally refused. For real media preview and export, build the Concat mobile engine and then the app:

```sh
cd android-native
./build-rust.sh release
./gradlew :app:assembleDebug
```

The release variant refuses to build without the native engine. See [`android-native/README.md`](android-native/README.md) for engine, emulator, and signing details. This checkout does not include a prebuilt APK.

## Product direction

The interface uses charcoal surfaces with neon cyan, violet and magenta accents, a 9:16 preview with safe-zone guides, tabular timecodes, and touch-first timeline controls. The home studio has a custom MaginCut mark, quick-start actions and recent-project cards. The bundled demo media is included as three short H.264 clips.

## License & attribution

MaginCut is based on Concat and retains its AGPL-3.0-or-later notices and attribution. See the source headers and license files for details.
