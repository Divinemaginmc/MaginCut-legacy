# Cinema engine: cutscenes, camera, lip-sync scenes, recap reels, trailer (draft)

**Status: mostly a plan. Built so far: §4 line banks (v-2:4: 880 lines, 40 per kind, loaded by `engine/cinema/LineBank.kt`).** The rest is not built yet.
Cinema is engine 15 of 16 (`docs/ENGINES.md`). Today it is 7 Kotlin files and about 1,500 lines:
- `ui/cinema/*`: CutsceneDirector, CutsceneRuntime, CutsceneLines, FilmPlayer, Trailer;
- `ui/chat/MaginCinema.kt`: the 2D pixel dragon;
- `engine/plugins/PluginEngines.kt`;
- plus `assets/cinema/cutscene.js` (1,248 lines), `assets/trailer/trailer.js` (1,424 lines) and the bundled trailer film.

The earlier plan is `docs/CUTSCENE_PLAN.md`.

**Owner rules (kept):**
- Cutscenes are **real-time 3D in the app, never video files**. Light and smooth, with "crispy hot" animation.
- "Lipstick" means **lip-sync**.
- **Big moments plus many mob cutscenes.**
- Groq is used up to its free limit.
- **New cast names** from the World engine: Vael, Razz, Nyxara, Rattles, Thrum, Ferro, Slick, Ruckus, Barto, Lumi.

## Owner decisions (3 Dec)
- **Film out of the APK: YES, in v-2:2.** It downloads on first launch over Wi-Fi; the real-time trailer plays until then. CI stops bundling `absolution_film.mp4`.
- **Line banks: YES, written now.**
  - First batch: `app/src/main/assets/cinema/lines/bank_v1.json`, 420 lines (22 voiced kinds, 35 beats, 12 lines each), with the new cast names and MAGIN-X's strange-advice sensei voice.
  - Checked by `tools/cinema/check_bank.py`: no old names, short subtitle-length lines, known placeholders `{name}` `{villain}` `{partner}`.
  - Target: about 40 lines per beat. A line whose placeholder has no value is skipped.
  - Not wired into `CutsceneLines.kt` yet; that happens in the build.
- **Recap Reels: YES, with an "Absolution" watermark and an end card** (MVP name, Aura gained, version).

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Cutscenes** | **23 kinds built** (ambush, killSkeleton, killDragon, beatTwin, twinDown, ultimate, mvp, defeat, rally, transform, doubleTeam, ghost, escape, stagger + mob micro-cuts), named sets, chat dissolve, letterbox, **word-by-word subtitles**, Off/Big/Max setting, keyboard rule, Social EQ freeze | Good base. **Shots are basic:** a few fixed camera moves, no shot variety per kind, flat lighting, no colour grade. That's the "cutscene shots" item still unfinished from before. |
| **Lip-sync in cutscenes** | Loudness-only jaw (same as the World stage) | Mouths flap. Waiting on Voice lip-sync v2. |
| **Scripts** | One Groq script per cutscene + the `CutsceneLines` bank (99 lines) | **Groq free drops to 100 requests a day on 14 Dec,** shared with MAGIN-X and voices. Cutscene scripts will mostly fall back to a small bank, so lines repeat. |
| **Own 3D copy** | `cutscene.js` runs inside the chat mobs web view (good). The trailer has its own web view and three.js | Part of the World "one shared stage" fix. |
| **⚠ Trailer film** | `absolution_film.mp4` is **76 MB, bundled inside the APK** by CI | **The APK is about 76 MB bigger** for a film most people watch once. Downloads and updates are slower and use users' data on every update. |
| **2D pixel dragon** | `MaginCinema.kt` draws a pixel-art dragon in Compose | Still says "Ender Dragon" (becomes Nyxara). |
| **Sharing** | None | You can't share a great battle moment. |

## The design
```
Cinema  (engine, managed by Absolution)
├─ Cutscenes   the 23 kinds (kept) + more variety: 3–5 shot variants each
├─ Camera      shot library: establishing, over-shoulder, close-up, crash zoom, orbit, dolly, slow-mo
├─ Look        per-set colour grade, rim light, depth haze, film grain, letterbox, impact frames
├─ Scripts     big line banks per character × moment, Groq only for big moments (budgeted)
├─ Lip-sync    Voice lip-sync v2 in every close-up + word-by-word subtitles (kept)
├─ Reels       auto 15–30 s battle recap → share as video (export only; in-app stays real-time)
├─ Studio      cutscenes as timeline data → editable in the Director (CapCut-style editor)
└─ Trailer     film streamed/downloaded on first launch (not in the APK) + real-time fallback
```

### 1. Cutscenes: more variety from the same 23
- **Each kind gets 3–5 shot variants.** For example, *killSkeleton*: Razz's teleport slash from behind; a slow-mo duel; a chase through the set; a fake-out where Rattles almost escapes.
- **The variant is picked by seed**, with no repeats for a while. So with the 8 sets, the cast and variants, cutscenes rarely look the same.
- **Rules kept:**
  - Off/Big/Max, with Big as the default;
  - the gap timers;
  - never steal the screen while typing;
  - freeze on sad or serious moments;
  - skip;
  - room sync, now with **signed** cues like Siege.

### 2. Camera: a real shot library
- **Shots:** establishing wide, over-the-shoulder, close-up, extreme close-up (eyes), low hero angle, crash zoom, orbit, dolly-in, whip pan, handheld shake, and **slow-mo with speed ramp** (fast → slow at impact → fast).
- **Shot grammar:**
  - each cutscene is written as a list of shots with beats (setup → clash → impact → reaction);
  - the timing stretches to fit the spoken line, which already works;
  - plus **impact frames**: a 1–2 frame flash or inverted colours on big hits.
- **Phonk aura drops** (Sound) can land on the impact beat.

### 3. Look: the "crispy hot" finish
- **A colour grade per set:** cold blue for Vael's storm, red-black for Razz, violet nebula for Nyxara's island.
- **Lighting:** rim light on the characters, depth haze, light film grain, and bloom on energy effects.
- **Governor-aware:** grade and grain are cheap (on tier B and up), bloom only on S and A. Tier C keeps the shots but drops the post effects, so it stays smooth.

### 4. Scripts: lines that don't run out
- **Big line banks:**
  - about **40 lines per character per moment type**, rewritten in each character's new personality;
  - written once with Groq/other free brains while the free capacity lasts, checked, and shipped in the app;
  - updatable without an app release (Engine Packs).
- **Live Groq scripts only for big moments** (ambush, kills, MVP, defeat), when the daily budget allows. Everything else uses the banks, so there are no waits and no repeats.
- **Fill-in-the-blank lines** use the actual message, name and damage ("{name}, that 87-damage roast? Cute."), so banked lines still feel live.

### 5. Lip-sync
- **Every close-up uses Voice lip-sync v2:** 8 mouth shapes from the words and the sound.
- **Subtitles (kept):** word-by-word, now with the speaker's colour and name plate.

### 6. Recap Reels: share the battle
- **After a battle:** a **15–30 second highlight reel** (the best 3–5 moments: the ambush, the biggest hit, the kill, the MVP), built automatically from the battle log.
- **Watched in the app in real time.** Tap **Share** and it's recorded once into a video file (MP4, 9:16) for WhatsApp, TikTok and so on.
  - It's only the exported copy for sharing; the app itself never plays cutscenes from video (owner rule).
  - It's recorded on the phone (the stage's canvas → video encoder), so there's no server and it's free.
- **Branded end card** ("Absolution v-2:x"), with the MVP's name and the Aura gained.

### 7. Studio: cutscenes in the Director
- **Cutscenes become timeline data:** shots, cast, lines, timing, effects and music cue.
- **The owner can open any cutscene** in the Director's **CapCut-style timeline** (`engine/studio/TimelineEditor.kt`), change shots, swap lines or create new cutscenes, and publish to everyone (Engine Packs). No app update needed.

### 8. Trailer
- **Out of the APK:**
  - The 76 MB film is **downloaded on first launch** in the background on Wi-Fi (Storage downloader), or streamed from GitHub Releases.
  - Until it's ready, the **real-time 3D trailer** plays (it already exists as the fallback).
  - The APK gets **about 76 MB smaller**.
- **Compression skill:** the film is re-encoded to HEVC "looks identical" (Storage), to roughly 35–45 MB.
- **Replay** from the Messages header (kept).

## Files
| Part | Today | Becomes |
|---|---|---|
| Cutscene rules | `ui/cinema/CutsceneDirector.kt`, `CutsceneRuntime.kt` | `cinema/director/*` (kept; signed cues) |
| 3D cutscenes | `assets/cinema/cutscene.js` | `assets/world/cinema/` modules: shots library, grades, variants (on the shared stage) |
| Lines | `ui/cinema/CutsceneLines.kt` (99 lines) | `cinema/lines/*` + big banks (about 40 × character × moment) in Engine Packs |
| Reels | — | `cinema/reels/*` (battle log → highlight timeline → canvas recording → MP4 via Media3) |
| Studio | `engine/studio/TimelineEditor.kt` (Director) | Cutscene timeline format shared with the Director |
| Trailer | `ui/cinema/Trailer.kt`, `FilmPlayer.kt` (VideoView), CI bundles the film into `res/raw` | Downloaded film on the Media3 player (Media engine) + real-time fallback; **CI stops bundling the film** |
| Pixel dragon | `ui/chat/MaginCinema.kt` | Renamed to Nyxara, kept |

## Order
1. **Take the 76 MB film out of the APK** (download on first launch + real-time fallback). A quick, big win that could join v-2:2.
2. **Camera shot library + shot variants** for the big moments (ambush, kills, beatTwin, MVP, defeat).
3. **Look pass** (grades, rim light, impact frames) on the Governor.
4. **Big line banks with the new names** (written while Groq still has 1,000/day, so **before 14 Dec**).
5. **Lip-sync v2 in close-ups** (after Voice).
6. **Recap Reels + share.**
7. **Cutscenes in the Director timeline.**

## Checks
- **Unit tests:**
  - The variant picker doesn't repeat within N; shot timing stretches to the voice length.
  - Bank fill-in replaces every placeholder; Groq is only called for big moments within budget.
  - The reel picks the top moments from a battle log.
- **Live tests:**
  - Fresh install: the APK is about 76 MB smaller, the real-time trailer plays, and the film plays after downloading.
  - Ten ambushes in a row: you see at least 4 different shot variants.
  - Tier C phone: cutscenes stay smooth without post effects.
  - Share a reel: the MP4 plays in WhatsApp.
