# Absolution

A native YouTube-inspired dark memory vault built with Jetpack Compose, Material 3, Firebase Firestore, Google Sign-In, and Firebase AI Logic, plus an Arcade of curated, WebView-compatible HTML5 games.

## Arcade

The Arcade (`ui/components/ArcadeDialog.kt`, data in `data/GamePixFeed.kt`) streams the **GamePix**
catalog (16,000+ HTML5 games) straight from the public JSON feed:

```
https://feeds.gamepix.com/v2/json?order=quality&page=1&pagination=96&sid=1
```

- Games are read from `data.items` (or the top-level `items` the v2 JSON Feed currently returns).
  Fields used: `id`, `title`, `description`, `category`, `banner_image` (card thumbnail),
  `image` (fallback icon), `url` (embed URL) and `orientation`.
- **Load More Games** at the bottom of the grid follows `next_url`, so every page (1 → 177) can be
  browsed. Only `https://feeds.gamepix.com/...` URLs are ever requested.
- Category chips are built from the loaded games. The first page is cached, so the Arcade opens
  instantly (and offline) next time; the refresh button reloads page 1.

### Player

Tapping a card opens the game's embed `url` in a full-screen, responsive player with **Exit Game**
in the top-left (next to a compact **Play Fullscreen in New Tab** button). The embed URL is GamePix's
own iframe page, so it is loaded as the player's page and fills 100% of the screen — exactly what
Chrome does — rather than nested inside a second iframe, which is what made games load forever.
It also:

- waits until the player has its final full-screen size before loading (no squashed / clipped games
  or wrong "rotate your device" screens), and re-sends `resize` / `orientationchange` on rotation;
- uses the WebView's real Chrome version as the user agent;
- draws under the camera cutout, shows a loading cover (thumbnail, progress %, slow-load hint,
  "best played in portrait/landscape" hint) and a retry screen if the game can't load;
- keeps the game running when the phone is rotated (`MainActivity` handles orientation changes).

## Video mini player & Picture-in-Picture

- YouTube players (detail view and floating mini player) render the video at its true proportions
  (the old 135% zoom-crop is gone).
- The floating mini player can be dragged, resized (pinch, the corner grip, or double-tap to toggle
  small/large) and remembers its size.
- Leaving the app while the mini player is active (Home / recents), or tapping its PiP button, opens
  Android's system **Picture-in-Picture** window (resizable, plays outside the app). Closing the PiP
  window or backgrounding the app without PiP pauses the video.

## Theme

The dark "Neon Anime" theme (enum `ICHIGO_NEON`) uses an indigo night palette with cyan, magenta
and violet neon accents and the bundled `drawable-nodpi/bg_neon_anime.jpg` wallpaper
(Settings → Canvas Backdrop → Neon Anime Wallpaper).

## Building an Installable APK on GitHub

This repository includes `.github/workflows/build-apk.yml`, which automatically runs on every push to `main` (or via **Actions -> Build & Release Absolute Magin APK -> Run workflow**):

1. Decodes `debug.keystore.base64` (or `DEBUG_KEYSTORE_BASE64` secret) into `debug.keystore` so the APK is signed properly.
2. Runs `:app:testDebugUnitTest` and `:app:assembleOptimized` (a non-debuggable build type with debug signing; much smoother than a debuggable APK) using Gradle `9.3.1` and JDK `21`.
3. Aligns to 16KB pages and signs with `apksigner` (v1 + v2 + v3).
4. Publishes the ready-to-install `.apk` directly under **Releases** (avoiding GitHub Actions' `artifact.zip` wrapper).

### How to Install on Android
1. Push this project to your GitHub repository (e.g., `jevibeapexer/Manux`).
2. Wait for the **Build & Release Absolute Magin APK** workflow under the **Actions** tab to finish with a green checkmark.
3. Open your repository's **Releases** page and download `Absolution-build-<N>.apk` directly onto your Android device to install.

> **Note:**
> - If the release step reports a permission error, enable **Settings -> Actions -> General -> Workflow permissions -> Read and write permissions** in your GitHub repository.
> - Because AI Studio omits credential files (`app/google-services.json` and `debug.keystore.base64`) when pushing to GitHub, add `GOOGLE_SERVICES_JSON` (and optionally `DEBUG_KEYSTORE_BASE64`) under **Settings -> Secrets and variables -> Actions** if you want full Google Sign-In, Firestore, and Gemini AI active in the GitHub-built APK.
