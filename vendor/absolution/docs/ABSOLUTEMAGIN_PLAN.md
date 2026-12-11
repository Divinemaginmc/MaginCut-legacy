# AbsoluteMagin: the engine rebuild (plan for approval)

Scope (your choice): **rebuild the structure, keep every feature**, and make it better so it fits the engines smoothly.
Nothing is pushed until you say **Go**.

---

## 0. Visual language: built from your 4 references

The whole app is designed from these references, not generic glassmorphism:

| Reference | What we take from it |
|---|---|
| **Magenta game hero** (pink anime site) | Huge **italic ultra-bold display type** behind a character, angular **cut-corner panels** with notch triangles, blade/shuriken ornaments, `LVL-20` tags, a `[ DANGER ]` box with **hazard stripes**, everything tinted in one hot colour. |
| **Dark neon art app** (NFT screens) | Dark graphite UI, **full-bleed anime character art** as card and hero backgrounds, neon green + violet accents, rounded dark cards, wide **pill buttons**, countdown chips (`3h : 20m : 58s`), "Trending / Hot Now" rows, profile header with a collection grid. |
| **Anime stories** (electric blue) | **Chunky blocky headlines** ("CHOOSE YOUR SIDE"), **HUD grid lines**, crosshairs and corner brackets, mint label boxes, sticker accents (hearts, flowers), bold one-colour fields. |
| **Glass coin + 3D letters** (first batch) | Liquid glass kept for the **logo, the floating tab bar and the MAGIN-X orb** only, so glass stays a premium accent instead of covering everything. |

**Design tokens (Theme engine):**
- **Deluxe palettes:** one tap switches the whole app; each is a full colour scheme plus art tint.
  - **Hot Magenta** (default): `#FF1F8F` primary, `#B0125B` panels, `#5C0A2E` deep background, white type.
  - **Neon Night:** `#0F1115` graphite, `#39FF88` neon green, `#A15CFF` violet.
  - **Electric Blue:** `#2A2BFF` field, `#58FFD0` mint, `#FF6AD5` pink.
- **Type** (OFL fonts from the google/fonts GitHub repo, bundled):
  - **Archivo Black Italic / Expanded** for giant hero words.
  - **Bungee** for blocky story headlines.
  - **Chakra Petch** for HUD labels and tags.
  - **Inter** for body text.
- **Shapes:**
  - `CutCornerShape` panels (chamfer 10–14 dp) with a notch triangle on one edge.
  - `[ ]` HUD brackets, hazard-stripe bars, thin grid overlays.
  - Blade glyph ornaments drawn as vectors, not images.
- **Art:**
  - Original anime character art in the reference style, generated for Absolution: the Player Twin, MAGIN-X as a character, and Herobrine/E303 in anime form.
  - Used as hero backgrounds, card art and welcome scenes. No copyrighted characters.
- **Motion:**
  - Text-engine effects tied to the look: italic slam-in, glitch scan, hazard-stripe scroll, bracket lock-on.
  - Transitions include a **magenta blade wipe** and a **HUD grid sweep**.

---

## 1. Release naming

`Absolution v-MAJOR:MINOR · DATE`, for example **Absolution v-2:0 · 29 Nov 2026**

| Change | Rule | Example |
|---|---|---|
| Big update that transforms the app | MAJOR + 1, MINOR back to 0 | v-2:0 → v-3:0 |
| Normal feature or improvement | MINOR + 1 | v-2:0 → v-2:1 → v-2:2 |
| Every build | date stamped automatically | · 29 Nov 2026 |

- This rebuild is the first big transform, so it ships as **v-2:0**. The current app counts as v-1.
- The version lives in one file, `/version.properties` (`major=2`, `minor=0`), read by gradle, CI and the app (`engine/MaginVersion.kt`). It's shown on the welcome screen, in Settings → About and in the GitHub release name.
- Android still needs an internal number that only goes up: it stays the CI run number, which never goes backwards, so every build installs over the last. The visible name is `MAJOR.MINOR.build` (for example `2.0.144`).
- Each engine also carries its own `v-x:y`, so the AbsoluteMagin panel can show what changed where.

---

## 2. The engine tree

```
AbsoluteMagin  (root: boots, owns and upgrades every engine)
├── MAGIN-X        AI engine: every AI task
├── Storage        uploads, files, caches, cleanup, saving
├── Theme          visuals, app composition, UI transitions, Deluxe Liquid Glass
├── Animation      heavy animation rendering, frame budget, quality tiers
├── Text           text and text effects
└── + slots        plug-in engines for later upgrades (Voice and Cinema ship as the first two)
```

### AbsoluteMagin (root), `engine/AbsoluteMagin.kt`
- Common `Engine` contract: `id`, `name`, `version`, `dependsOn`, `start()`, `stop()`, `onTrim(level)`, `health: StateFlow`.
- Boot order comes from `dependsOn`:
  - Storage → Theme → Animation → Text → MAGIN-X → plug-ins.
  - Only Theme and Text block the first frame. Everything else starts after the first frame so launch stays fast.
- **Upgrade system:** `AbsoluteMagin.install(engine)` registers a new engine at runtime, with no rewrite of the app. Installing one is a MAJOR bump; upgrading one is a MINOR bump.
- **Memory pressure:** `onTrimMemory` is forwarded to every engine, which drops caches. MAGIN-X unloads on-device models, Animation drops a quality tier, and Storage clears image caches.
- **AbsoluteMagin panel** (Settings → Engines):
  - Glass cards, one per engine, each with version, status, memory and a live FPS graph.
  - Per-engine toggles and an "Experimental" section.

### MAGIN-X (AI engine), `engine/maginx/`
- One front door for all AI work: `MaginX.run(task)`.
- What it wraps today: `AiTaskRouter`, `MaginChatAgent`, `MobBrainRouter`, the Gemini Nano / offline / online cores, vision, memory, and the Groq and NVIDIA budgets.
- **One queue with priorities:** user chat > cutscene lines > mob banter > background. This keeps Groq inside its free limit and uses all of it.
- Results are cached on disk, with a shared timeout and fallback policy.
- **Redesign** (the pending #142 item 5): a liquid-glass MAGIN-X panel in Google colours (the glass-coin reference), with a thinking orb, streamed answers and a tool chip row.

### Storage engine, `engine/storage/`
- Uploads: one upload queue (images, voice, files) with retry, progress, and pause on mobile data.
- Storage manager:
  - Shows space used by category: media, AI models, voice cache, cutscene and line caches, chats.
  - Has a one-tap **Optimise** button: dedupe, recompress, clear stale caches.
  - Auto-cleanup over a cap you set.
- Saving: one save API over Room/DataStore/files; Supabase vault sync stays as it is.

### Theme engine, `engine/theme/`
- Owns colour schemes, type, shapes, glass materials, wallpapers and **all screen transitions**.
- Themes: **Deluxe Edition Liquid Glass** (new default for everyone), plus the existing YouTube Dark, CapCut Light and Neon Anime looks.
- App composition: one `AbsShell` that lays out tabs, sheets and overlays, so every screen gets the same glass chrome and transitions.

### Animation engine, `engine/anim/`
- One frame clock for the whole app (no per-widget infinite loops), so idle screens cost almost nothing.
- **Quality tiers** (Ultra / High / Balanced / Battery):
  - Chosen automatically from the device (refresh rate, RAM, GPU class) and from measured frame time.
  - Drops a tier on its own if frames run late, and you can override it.
- Toolkit: springs, keyframes, particles, AGSL shaders (Android 13+) with cheaper fallbacks on older phones.
- Real-time 3D logo: the Absolution emblem drawn live (glass rim, liquid A, shuriken star). It is sharp at any resolution, which is better than a 4K bitmap.

### Text engine, `engine/text/`
- Typography plus a library of effects:
  - Typewriter, Scramble/decode, Glitch, Neon flicker, Liquid fill.
  - Gradient shimmer, Wave, Kinetic pop, Blur-in, Chrome sweep, Kanji reveal.
- Each effect is one composable: `AbsText("ABSOLUTION", effect = Liquid)`.
- Effects animate on the shared clock and stop when off screen.

### Plug-in engines (first users of the upgrade system)
- **Voice:** Groq TTS, voice cast, queue and lip-sync.
- **Cinema:** cutscenes, Siege bridge, film.

---

## 3. Transition Studio (editor like video-editing software)

> **Status: built in phase 3.** Live moments: Tab switch, Open chat, Back. Library: 16 effects + Cut. Curve editor (Bézier handles) and spring mode, preview monitor with timeline/scrub/loop/slow-mo, 6 built-in presets + up to 8 of your own, reverse playback. Cube and Page turn sit behind Experimental. Not yet wired: sheets, dialogs, Welcome → Home (phase 4), cutscene in/out, theme change. Shader (AGSL) effects and list-item stagger come later.

Settings → Theme → **Transition Studio**:

- **Moments:** Tab switch, Open chat, Back, Open sheet, Dialog, Welcome → Home, Cutscene in/out, Theme change.
- **Transition library** (~16):
  - Cross dissolve, Liquid morph, Glass swipe, Push, Slide over, Zoom blur, Iris.
  - Shuriken wipe, Ink bleed, Glitch cut, Dip to black, Dip to colour, Light leak.
  - Shared-element morph, Page curl, Cube.
- **Parameters** for each moment:
  - Duration (100–1200 ms), **easing curve editor** (Bézier handles plus spring mode with stiffness and bounce).
  - Direction, intensity, blur, overshoot, stagger for list items, colour (for dips).
- **Preview monitor:**
  - Plays a mini A → B clip of real app screens on a timeline with a playhead, keyframe ticks and loop.
  - Includes a **slow-mo** toggle.
- **Presets:** Deluxe (default), Cinematic, Snappy, Smooth, Minimal, plus your own saved presets.
- **Respect system:** follows Android "Remove animations", and drops to cheap versions on the Battery tier.

How it works:
- Built on Compose `AnimatedContent` with custom `ContentTransform`, `graphicsLayer` and AGSL shaders.
- Glass-blur effects use `RenderEffect` on Android 12+; older phones (minSdk 24) get a tinted-glass fallback.

---

## 4. New welcome screen (video-editor style)

A 6–8 s intro made to look like an editing timeline:
1. A dark editor UI fades up: preview monitor, timeline tracks below, playhead at 00:00.
2. The playhead runs. Clips (the Logo, MAGIN-X, Siege and Memory clips) slide onto tracks, and each one "renders" into the monitor.
3. The 3D logo assembles in glass. The **ABSOLUTION** title plays a Text-engine liquid-chrome effect; the version and date are stamped underneath.
4. "Get started" (first launch) or auto-continue (later launches), then the Deluxe transition into Home.
- Tap anywhere to skip. It replaces `NeonInkWelcomeOverlay` and keeps the same on/off setting.

---

## 5. Speed: 60–120 Hz, light on memory, CPU and GPU

Honest note: 120 Hz only happens on phones whose screen supports it. On others the target is a locked 60.

| Area | Change |
|---|---|
| Refresh rate | Ask the window for the highest refresh mode (`preferredDisplayModeId`, plus `setFrameRate` on Android 11+), with a 60/90/120/Auto setting. |
| Build | Baseline profile (`profileinstaller`) for startup and tab switches. Turn on R8 shrinking in the optimized build, with keep rules; this needs testing because of Moshi and Firebase reflection. |
| Recomposition | Stable state classes, `derivedStateOf`, keys on lists, deferred `graphicsLayer` reads. Remove infinite animations that run off screen. |
| Mob/Siege WebView | Pause its render loop when hidden, cap it to the display rate, cut the pixel ratio on lower tiers (cutscenes already do this). |
| Images | One shared image cache sized from RAM, downsampled decode, wallpaper blur done once and cached. |
| Startup | Lazy engine boot after the first frame; heavy AI and voice warm-up deferred. |
| Measuring | An Experimental **performance HUD** (FPS, frame time, jank %, memory), so you can see the result on your phone. I can't measure a real device from here. |

---

## 6. Logo

- **Chosen:** `branding/absolution-logo-3d.png` (glass coin, liquid crimson-violet A, shuriken star, chrome wordmark).
- **Uses:**
  - **Launcher icon:** an adaptive icon with the emblem on black, all densities.
  - **Splash screen, welcome screen, About**, and the real-time version described above.
- **About "4K":** the generated master is 1536 px. For a true 4K master I'll rebuild the emblem as a vector or real-time render, so it's sharp at any size. A plain upscale would only stretch pixels.

---

## 7. Experimental settings

Settings → **Experimental**: new or unfinished features land here first, off by default, each tagged with the version it arrived in. Planned first items:
- Performance HUD.
- AGSL shader transitions on older GPUs.
- Cube and page-curl transitions.
- New lip-sync mode.
- Engine debug panel.

---

## 8. Leftover items folded in

| Item | Where it goes |
|---|---|
| Lip-sync | Voice engine: visemes from the speech audio level and timing drive the jaw and mouth shapes. It goes in Experimental until it's tuned. |
| Unreliable mob harness test | Find the cause of the sleep and flick failures, then fix the code or make the tests seed-stable, with data shown. |
| Weak cutscene shots | Reframe: tiny actors in wide shots, pale Creeper flash, dark Dragon beam, empty Golem frames, camera inside scenery. |
| MAGIN-X Google-style redesign | MAGIN-X engine panel, liquid glass (section 2). |

---

## 9. Build phases

Each phase compiles, passes tests and is checked before the next one.

1. **Core:** ✅ built. AbsoluteMagin root, Engine contract, versioning, CI naming, engine panel, Experimental section.
2. **Theme and Animation:** ✅ built. Deluxe Edition theme across the whole app (3 palettes, drawn backdrop, hero type), refresh-rate request, quality tiers with auto step-down, 3D stage and cutscenes follow the tier. `AbsShell` moves into phase 3 (it carries the transitions). Moving the app's 74 existing endless animations onto the shared clock is in phase 6.
3. **Transition Studio:** ✅ built. 17 transitions, curve and spring editor, preview monitor, 6 presets, per-route overrides, wired into the home tabs and the chat inbox. `AbsShell` was not built; transitions hook into the existing screens instead.
4. **Text engine, welcome screen and Absolution Director:** ✅ built.
   - Text effects (4 intros, 5 loops) in `AbsText`.
   - Editor-timeline welcome intro (~7 s): emblem punch-in, flash, light sweep, title, greeting, typed advice, final cut.
   - **Absolution Director:** owner-only admin editor. It can move, scale, rotate, hide, tint, blur, layer and animate any tagged element (11 enter effects, 8 idle loops), and change per-element text effects. It also has undo/redo, a layers list, snapping, and Motion Lab (whole-app speed, idle loops, text effects, 3D stage fps cap). Welcome-intro settings and pack export/import are included, and the owner can publish the design to every user through Supabase.
   - Moved to phase 7: the launcher icon refresh and an animated in-app logo.
5. **More of the app is editable (v-2:1):** ✅ built.
   - **57 element groups are now editable (44 new)** across Home, Chats, the chat thread, Memories, Add, Reminders, YouTube, Account, Spaces and People. Repeated elements form one group: every memory card, every bubble of mine, every bubble of theirs, every MAGIN bubble and every conversation row. Editing one edits them all. The editor outlines the whole group and shows "×N".
   - **Theme tab:** re-colours the whole app (primary, accent, accent 2, background) with neon swatches and a hue / saturation / brightness picker. It is published to everyone with the pack, sits on top of the user's chosen palette, and can be reset per colour.
   - **New per-element controls:** neon glow (strength and colour), mirror and flip, touch feedback (Squish / Pop / Tilt / Sink, with a springy release) and text size (50–250 %).
   - **Layers** lists groups, plus edits made on other screens, with a one-tap reset.
   - Older packs still load. 6 new unit tests (44 in total).
   - **CapCut-style Director (timeline editor):** replaces the floating overlay.
     - Top bar: close, LIVE menu (use the app, preview the welcome intro, revert, reset all) and PUBLISH (with a release note).
     - The live app is the preview, with tap, drag, pinch and twist.
     - Transport: timecode, play/pause, keyframe toggle, undo/redo, zoom 1×/2×/4×, collapse.
     - Timeline tracks:
       - **Screen:** the tab-switch transition; trim it to change its length, tap to open the Transition Studio.
       - **One track per element on screen:** drag the IN clip to move it, drag its edges to trim; idle loops show as hatched; keyframes show as diamonds.
       - **Sound.**
       - **+ Add element**, which opens Layers.
     - Tool bar: Edit, Animation (IN / LOOP / TOUCH / KEYFRAMES), Text, Effects, Sound, Layers, Theme, Transitions.
   - **Keyframes:** per-element motion over time (position, scale, rotation, opacity), with smooth easing between keys. Once an element has keys, dragging it on the preview edits the key at the playhead.
   - **Sound cues:** each element can play one of the 16 app sounds when its IN animation starts. Cues respect the user's sound setting and play once per group.
   - In the app, each element runs its own timeline clock, so it plays exactly what the editor shows.
   - **Sync YouTube page:** a native sign-in in the style of the app's own Google sign-in.
     - Steps: Google account (Credential Manager), YouTube read-only access (native consent), then the in-app player (silent web login).
     - Shows your playlists once connected. Google's web form is still available as a fallback.
   - **Fixes:**
     - The YouTube tab crashed on #147: tab transitions around the WebView are now WebView-safe.
     - The Director tile is always visible and asks for the passphrase.
     - Native crashes and ANRs are now reported (Android 11+).
   - 10 more unit tests (54 in total).
6. **MAGIN-X and Storage:** AI front door, priority queue, glass MAGIN-X panel, storage manager and Optimise button.
7. **Performance pass:** baseline profile, R8, WebView pausing, image cache, performance HUD.
8. **Leftovers:** lip-sync, cutscene reframes, harness test fix, launcher icon, live logo.

Phases 1–4 are the visible core of v-2:0. Phase 5 is v-2:1. Later phases ship as v-2:2 and so on.

---

## 10. Risks, stated up front

- This is a large rework of a ~74k-line app. I can't run the app on a device here; CI compiles and unit-tests it, and the HUD lets you check smoothness yourself.
- R8 shrinking can break reflection-based libraries. It stays behind a test build until it's proven.
- Glass blur is real only on Android 12+. Older phones get a good-looking fallback, not true blur.
