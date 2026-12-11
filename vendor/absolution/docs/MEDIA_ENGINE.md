# Media engine: everything you see or send that isn't text (draft)

**Status: plan only, nothing built yet.**

**Owner decisions (3 Dec):**
1. **Remove location from photos by default: yes.**
2. **Videos play only when tapped.** No auto-play anywhere, not even muted in feeds. A still frame with a ▶ button shows until you tap.
3. **Data saver:** everything works normally by default. **Only when Data Saver is on** (Android's Data Saver or the app's own toggle):
   - HD video is off;
   - GIF tiles in grids show still frames until tapped;
   - videos and large images aren't pre-loaded.
Media is engine 8 of 16 (`docs/ENGINES.md`). It covers 15 files and about 8,000 lines today. Memes and GIFs are covered in detail in `docs/MEME_GIF_PLAN.md`; this file covers the whole engine.

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| Image loading | **Two separate image pipelines.** Chat has its own tuned Coil loader (`ChatImages`). The other **~20 files (38 image views)** use Coil's default loader. | Two memory caches and two disk caches hold the same pictures. GIFs only animate where the chat loader is used. Nobody limits the total size. |
| Memes and GIFs | Reddit-only feed, and the app sends a different picture than it shows | Blank bubbles and "reached the end" after 5 memes (fixed by `MEME_GIF_PLAN.md`). |
| Video | Android's basic `VideoView` (in the Pinterest preview), no caching | Slow starts, no streaming quality switching, and videos re-download every time. |
| YouTube | WebView player (YouTube tab, mini player, `youtube-nocookie` embeds in previews) | Works, but each place sets up its own WebView. 15 files create WebViews, and the clip/blur/alpha crash rule has to be remembered by hand. |
| Image search | Google Images in a WebView, plus anime characters through Jikan and AniList | Each sheet does its own networking and caching. |
| Viewer | The Pinterest-style preview is one 2,221-line file. Chat, memories and the MAGIN-X panel each open pictures differently. | Pinch-zoom, swipe, save and share behave differently everywhere. |
| Photos you send | Some paths re-encode photos (`BitmapStudioUtils`), others don't. No code explicitly removes location data (no `ExifInterface` use). | Location removal happens only by accident on some paths, so it isn't guaranteed (a privacy risk). Size and quality also vary by path. |

## The design
```
Media  (engine, managed by Absolution)
├─ Library      memes · GIFs · stickers · image search · anime search · our Supabase library
├─ Images       ONE loader · shared caches with quotas · sizes · placeholders · "send what you saw"
├─ Video        ONE player (Media3/ExoPlayer) · cache · PiP · mini player · fullscreen · aspect
├─ YouTube      ONE WebView host (safe by design) · player · embeds · pause when hidden
├─ Viewer       ONE full-screen viewer for photos/GIFs/videos everywhere
├─ Capture      camera (lens) · photo picker · crop/rotate/filters · compress · remove location
├─ Share        share in (from other apps) · share out · save to gallery
└─ Safety       allowed servers · size limits · content filter · media checks
```

### 1. Library: one search box for everything visual
- **Sources:**
  - Memes and GIFs: KLIPY first, then GIPHY, then Imgflip, Openverse and Wikimedia, plus "Hot in Absolution" from our library.
  - **Stickers:** from KLIPY and GIPHY.
  - **Image search:** Google Images.
  - **Anime characters:** Jikan and AniList.
- **One picker, tabs on top:** GIFs · Memes · Stickers · Images · Anime. It's used in chat, the MAGIN-X panel, memories and boards.
- **Search order and caching** go through Core Net (30-minute cache, budgets, automatic backups), as in `MEME_GIF_PLAN.md`.
- **Recents and favourites:** star any GIF or meme for quick reuse. Favourites sync with your account.
- **Attribution:** "Search KLIPY" / "Powered by GIPHY", as each service requires.

### 2. Images: one pipeline for the whole app
- **One shared loader** (Coil, already in the app) for every picture, with:
  - GIF support everywhere, so GIFs move everywhere, not just in chat.
  - Video thumbnail frames.
  - Shared memory and disk caches, with the size set by the Storage engine (for example 200 MB) and cleaned by Optimise.
- **Right size for each spot:** small thumbnails in grids and full size only in the viewer. Lists scroll smoothly and use far less data.
- **Placeholders:** a soft colour preview fades into the real image.
- **"Send what you saw":** what's sent is exactly what was displayed (the core meme fix). MAGIN-X reads the same image from the cache.
- **Low-memory handling:** when Android warns that memory is low, the memory cache is cleared first.

### 3. Video: a real player
- **Replace `VideoView`** with **Media3 ExoPlayer**, Google's modern player:
  - It **caches** videos, so a replay starts instantly with no re-download.
  - It switches quality with your connection.
  - It handles more formats.
- **At most 2 players at once,** shared and reused, so memory stays low.
- **Kept:** picture-in-picture, the floating mini player, fullscreen with automatic landscape for wide videos, and the existing aspect-ratio detection.
- **Videos only play when tapped** (owner decision): a still frame with ▶ until you tap. They pause when scrolled away.

### 4. YouTube: one safe player host
- **One WebView host** for every YouTube use: the tab, the mini player, embeds in previews and memories.
- **Safe by design:** the host sits on AbsoluteMagin's "WebView" layer, so the clip, blur and alpha effects that crashed it can't be applied. The rule becomes impossible to break.
- **Pauses** when hidden and releases memory when you leave (the AbsoluteMagin lifecycle tells it).
- **Kept:** Watch tab, YouTube Sync (with the Identity engine), playlists, star/save to memory, and pausing the music while a video plays (with the Sound engine).

### 5. Viewer: one full-screen viewer everywhere
- Photos, GIFs and videos open in **the same viewer** from chat, memories, boards, the MAGIN-X panel and search.
- **Gestures:** pinch to zoom, double-tap to zoom, swipe left and right between items, swipe down to close.
- **Actions bar:** Save to gallery · Share · Save to memory · Send to chat · Ask MAGIN-X about it.
- **The Pinterest-style detail page** (hero picture, creator row, Save pill, "More to explore") is rebuilt from AbsoluteMagin Kit parts on top of this viewer. That's about 2,200 lines down to a few hundred.

### 6. Capture: camera, picker and quick edits
- **Camera:** the "lens" button (MAGIN-X composer, chat ＋) opens the camera. MAGIN-X can read the photo.
- **Photo picker:** Android's system picker, so no storage permission is needed.
- **Quick edits:** crop, rotate, filters, text and stickers (from today's `BitmapStudioUtils` and `ArtistStudioOverlays`).
- **Before sending:**
  - Resize big photos (max 2048 px, about 80% quality). They send about 5× faster and still look sharp.
  - **Remove location and camera details from photos** (EXIF), on by default.
- **Upload** through the Storage engine's queue (progress, retry, pause on mobile data).

### 7. Share
- **Share into Absolution** from any app (photos, videos, links, text). This already exists and moves here.
- **Share out:** any picture, GIF or video goes to other apps.
- **Save to gallery:** into an "Absolution" album.

### 8. Safety
- **Allowed media servers only:** Supabase storage, KLIPY, GIPHY, Imgflip, Wikimedia, Openverse, YouTube and the user's own uploads.
- **Size limits per type,** plus a strict content filter on every GIF and meme source.
- **Media checks:** the existing `MediaSanitizer` checks are shared with Chat.
- **Data saver** (owner decision): only when Data Saver is on, HD is off, GIF tiles are still frames until tapped, and nothing heavy is pre-loaded. Otherwise everything is normal.

## Files
| Part | Today | Becomes |
|---|---|---|
| Library | `data/MemeFeed.kt`, `ui/chat/MemePickerSheet.kt`, `GoogleImageSearchSheet.kt`, `AnimeCharacterSearchSheet.kt` (995 lines), `util/WebSearchUtils.kt` | `media/library/*` (sources: Klipy, Giphy, Imgflip, Openverse, Wikimedia, Library, GoogleImages, Anime) + one picker Block |
| Images | `ui/chat/ChatImages.kt` + Coil's default loader | `media/images/MediaImages.kt` (the single loader) |
| Video | `VideoView` in `PinterestPreviewDialog`, `FullscreenVideoDialog`, `FloatingMiniPlayer`, `util/VideoAspect.kt` | `media/video/*` (Media3 player pool) |
| YouTube | `ui/screens/YouTubeScreen.kt`, `util/WebViewSafety.kt`, the embeds | `media/youtube/*` (one WebView host) |
| Viewer | `PinterestPreviewDialog.kt` (2,221 lines) | `media/viewer/*` + Kit Blocks |
| Capture and edit | `util/BitmapStudioUtils.kt`, `ArtistStudioOverlays.kt`, `util/MediaPersistence.kt` | `media/capture/*` |

## Order
1. **Library and Images:** the meme/GIF overhaul plus the single image loader. This goes in the first release, with the chat privacy fix.
2. **Capture:** compression and location removal (a privacy fix, so early).
3. **Viewer:** one viewer everywhere, with the Pinterest page rebuilt on the Kit.
4. **Video:** the Media3 player.
5. **YouTube:** the single safe host.

## Checks
- **Unit tests:**
  - Source fallback order; sending exactly what was shown.
  - Cache size limits; thumbnail size choice.
  - EXIF stripping (location removed); compression size targets.
  - The allowed-server list.
- **Daily cloud check:** calls KLIPY, GIPHY, Imgflip, Openverse and Wikimedia once each and fails loudly if one breaks.
