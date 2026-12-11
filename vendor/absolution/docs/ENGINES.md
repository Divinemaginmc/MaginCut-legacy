# Absolution engines: full catalogue (draft)

**Status: plan only, nothing built yet.**

## The rule
**Absolution** is the main engine and manages everything. No app code runs outside an engine.

The whole tree is mapped against the code as it is today:
- Every one of the **209 Kotlin files (~81,000 lines)** is assigned to an engine below.
- **Nothing is left unassigned.**
- The mapping script is `tools/engine_map.py` (run it to re-check coverage); `docs/LANDMARKS.md` will point to each engine's entry file.

```
Absolution ─ the main engine (boots, supervises, upgrades, routes every action)
├─ 1  Core            kernel services nobody may bypass
├─ 2  Ops             telemetry, crashes, owner console, updater
├─ 3  Settings        every setting of every engine, one registry
├─ 4  Identity        sign-in, accounts, owner access
├─ 5  AbsoluteMagin   the UI engine: manager of every screen and activity
│     ├─ Navigator · Layers · Surfaces · Feedback · Onboarding
│     └─ Theme · Transition · Animation · Text · Studio (Director)
├─ 6  MAGIN-X         all AI
├─ 7  Chat            messaging, Absolutions servers, mesh
├─ 8  Media           memes, GIFs, images, video, YouTube
├─ 9  Memory          the Recall vault: memories, boards, spaces
├─ 10 Planner         reminders, goals, timers, alarms
├─ 11 Storage         space, caches, uploads, backup
├─ 12 Voice           text-to-speech, mob voices, lip-sync
├─ 13 Sound           music, ambient mixer, sound effects
├─ 14 World           mobs, Siege, HUDs, AR battle
├─ 15 Cinema          cutscenes, film, trailer
└─ 16 Arcade & Social games, lounge, XP and ranks, share cards
```

**The big shared file:** `ui/RecallViewModel.kt` (2,833 lines) is split up. Each part moves into the engine it belongs to: Memory, MAGIN-X, Media, Planner and Sound.

---

## 1. Core: the kernel (12 files, ~1.5k lines)
**Full design:** `docs/CORE_ENGINE.md`.

**Role:** the services every other engine must go through.
- **Scheduler:** 4 priority lanes (frame, user, background, idle). It replaces the 53 separate background jobs.
- **Net:** the only door to the internet:
  - timeouts, retries, caching and an offline queue;
  - the list of allowed servers;
  - per-API budgets (Groq, NVIDIA, KLIPY, GIPHY).
  - The 24 files that call the internet directly today all move onto it.
- **Store:** one way to save and read data, with a quota per engine.
- **Clock:** one frame clock for all animations.
- **Guard:** permissions, kill switches, and which engine may use what.
- **Device:** network state, orientation, picture-in-picture, notifications, haptics.
- **Black box:** a record of the last 300 actions and events, attached to every crash report.
- **Absolution itself:** boot order, health watchdog, circuit breaker and `dispatch(action)`.
- **Today:** `MainActivity`, `engine/AbsoluteMagin.kt` (the boot manager, renamed **Absolution**), `EngineGraph`, `MaginVersion`, `Experimental`, `core/AppCheckInit`, `core/FirestoreErrorHandler`, `util/NetworkMonitor`, `TimeUtils`, `OrientationLock`, `PipController`, `NotificationHelper`.

## 2. Ops (5 files, ~1.6k lines)
**Full design:** `docs/OPS_ENGINE.md` (owner session tokens, engine health board, remote kill switches, owner push alerts, report-a-problem, moderation, release prompts).

**Role:** keep watch over the app and report to the owner.
- Telemetry, crash and native-exit reports, broadcasts and announcements.
- **Owner Console.**
- **Engine Packs (new):** publish settings for any engine remotely.
- **Updater (new):** checks GitHub Releases and installs the update.
- **Self-tests (new):** each engine checks itself at boot, and the results show in the console.
- **Operator (new):** MAGIN-X reads the telemetry and suggests fixes for the owner to approve.
- **Today:** `core/telemetry/*` (Telemetry, Announcements, OwnerAccess, SupabaseRpc), `ui/components/OwnerConsole`.

## 3. Settings (2 files, ~2.9k lines)
**Full design:** `docs/SETTINGS_ENGINE.md` (registry declared by each engine, encrypted Vault, owner remote defaults and locks, generated plain-name pages, search everything, quick settings, account sync).

**Role:** one registry for every setting.
- Each engine *declares* its settings, and the Settings screen and Owner Console build themselves from those declarations. Adding a toggle no longer needs new UI code.
- The 2,483-line `SettingsSheet` becomes generated pages: Appearance, MAGIN-X, Chat, Media, Voice and the rest.
- **Today:** `data/SettingsRepository`, `ui/components/SettingsSheet`.

## 4. Identity (8 files, ~3.2k lines)
**Full design:** `docs/IDENTITY_ENGINE.md` (Supabase Auth with the same Google button, real guest accounts, unique @handles, device keys for chat encryption, account deletion, owner two-lock).

**Role:** who you are.
- Google sign-in, guest mode, profile, avatar, chat ID and ranks.
- YouTube account link and sync.
- Owner passphrase.
- App Check.
- **Today:** `auth/AuthManager`, `YouTubeAuth`, `YouTubeAccountLink`, `YouTubeSyncModel`, `YouTubeSignInPage`, `ui/screens/AccountScreen`, `ProfileIdentitySheet`, `AccountProfileSheet`.

## 5. AbsoluteMagin: the UI engine (37 files, ~13.1k lines)
**The owner's core idea:** this one engine controls the entire UI. Edit it once and the whole app changes. Full design: `docs/ABSOLUTEMAGIN_UI_ENGINE.md` (Tokens → Kit → Blocks → Layouts).

**Role:** manager of every screen and activity, and home of the visual engines.
- **Navigator (new):** every screen, sheet and dialog becomes a named destination in one stack. This gives one Back behaviour everywhere, deep links from notifications, restoring where you were, and the Director or MAGIN-X opening any screen.
- **Layers (new):** fixed order on screen, bottom to top: screen → sheets → dialogs → mobs and cutscenes → MAGIN-X orb → toasts → Director. It has WebView safety built in.
- **Surfaces (new):** one component kit: `AbsScreen`, `AbsTopBar`, `AbsGlassCard`, `AbsBubble`, `AbsComposer`, `AbsSheet`, `AbsList`.
  - Every component is editable in the Director automatically, so the whole app becomes editable instead of 56 spots.
  - It ends the "1845" screens.
- **Feedback (new):** one queue for toasts, HUD banners, haptics and sounds.
- **Onboarding:** the welcome intro and the first-launch guide.
- **Theme · Transition · Animation · Text · Studio (Director):** these already exist.
  - **Animation also gains:** one motion clock and pausing animations that are off-screen.
  - **Per-screen performance meter.**
- **Today:**
  - Engines: `engine/theme`, `anim`, `transition`, `text`, `studio`, `ui`.
  - Theme files: `ui/theme/*`.
  - Kits: `GlassComponents`, `NeonAnimeKit`, `NeonHudComponents`, `CyberHudComponents`, `EdgeToEdgeDialog`, `ChromeToastOverlay`, `DraggableCornerButton`, `FirstLaunchGuideOverlay`, `WallpaperContrast`, `NarutoShuriken`, `ProgressUi`.
  - Screens: `RecallHomeScreen` (the shell), `auth/NeonInkWelcomeOverlay`.

## 6. MAGIN-X: all AI (35 files, ~11.4k lines)
**Full design:** `docs/MAGINX_ENGINE.md` (front door, queue, brain board, mind, memory, tools, vision, skills, threads, safety).

**Role:** the brain.
- **Cores:**
  - Online: g4f, Kilo, llm7, NVIDIA NIM, Bazaarlink, Groq.
  - On-device: Gemini Nano, offline LLM, Transformers.js.
  - One queue with priorities, inside the free limits.
- **Mind:** persona, emotion, thinking, actions and confirmations.
- **Vision:** images, GIFs and video frames.
- **Memory:** local and cloud.
- **Threads (new):** Google-style chat with a history drawer.
- **In chat:** the @ai agent, Referee, Vibe scanner, Roast meter, Instinct, Cheer and the effects.
- **Other:** mob brains, budgets, proactive briefing, emotion gauge.
- **Today:** `ai/*` (23 files), `engine/maginx`, `AiAssistantSheet`, `MaginAiPanels`, `MaginControlCards`, `MaginEmotionGauge`, `ProactiveBriefingCard`, `ui/chat/MaginReferee`, `VibeScanner`, `RoastMeter`, `MaginInstinct`, `MaginCheer`, `MaginFx`.

## 7. Chat (23 files, ~11k lines)
**Full design:** `docs/CHAT_ENGINE.md` (includes the privacy fix: messages are currently plain text on public MQTT brokers).

**Role:** talking to people.
- DMs and groups, the chat store, MQTT and WebSocket transport, and the Gun mesh for offline sync.
- **Absolutions:** Discord-style servers, rooms, members and RSVPs.
- **Discover people.**
- **Cheat codes** (`/nuke` and others), markdown, impact effects and the media sanitizer.
- **Redesign (new):** the Messages 2027 look (`MESSAGES_REDESIGN_PLAN.md`).
- **Today:** `chat/*`, `mesh/*`, `ui/abs/*`, `ui/screens/MessagesScreen`, `DiscoverUsersScreen`, `ui/chat/ChatNeonKit`, `ChatMarkdown`, `ChatImpact`, `CheatCodes`, `CheatSheet`, `MediaSanitizer`.

## 8. Media (15 files, ~8k lines)
**Full design:** `docs/MEDIA_ENGINE.md` (one image loader, Media3 video player, one safe YouTube host, one viewer, location removed from photos).

**Role:** everything you look at or send that isn't text.
- **Memes and GIFs:** KLIPY first, then GIPHY, then Imgflip, Openverse and Wikimedia, plus our library (`MEME_GIF_PLAN.md`).
- **Image search:** Google images, anime characters and the Pinterest-style preview.
- **Video:** aspect handling, fullscreen, picture-in-picture and the floating mini player.
- **YouTube:** the player and WebView safety.
- **Image tools:** bitmap editing and the artist overlays.
- **Today:** `data/MemeFeed`, `ui/chat/MemePickerSheet`, `ChatImages`, `GoogleImageSearchSheet`, `AnimeCharacterSearchSheet`, `PinterestPreviewDialog`, `FullscreenVideoDialog`, `FloatingMiniPlayer`, `ArtistStudioOverlays`, `ui/screens/YouTubeScreen`, `util/VideoAspect`, `BitmapStudioUtils`, `MediaPersistence`, `WebViewSafety`, `WebSearchUtils`.

## 9. Memory: the Recall vault (12 files, ~8.3k lines)
**Full design:** `docs/MEMORY_ENGINE.md` (one local database, media that follows you, full-text and MAGIN-X search, trash, Shadow Vault).

**Role:** the app's original heart.
- Saving memories (notes, photos, links, writings).
- Boards, moods, spaces and tags.
- The vault and its backup codec, and Supabase sync.
- **Today:** `data/RecallRepository`, `LocalVaultStore`, `model/MemoryModels`, `ui/screens/AddMemoryScreen`, `MemoriesScreen`, `SpacesScreen`, `MemoryCard`, `MemoryDetailSheet`, `QuickCaptureBar`, `VaultSheets`, `social/Vault`, `util/VaultBackupCodec`.

## 10. Planner (6 files, ~2.1k lines)
**Full design:** `docs/PLANNER_ENGINE.md` (real Android alarms that fire with the app closed, timers that survive, repeating reminders, morning briefing).

**Role:** your day.
- Reminders and the timeline.
- Alarms with sound.
- Daily goals and consistency streaks.
- The task timer.
- **Today:** `RemindersTimelineScreen`, `ReminderPickerDialog`, `DailyGoalComponents`, `DailyConsistencyCard`, `TaskTimerComponents`, `util/AlarmSoundPlayer`.

## 11. Storage (1 file today, grows)
**Full design:** `docs/STORAGE_ENGINE.md` (folders map, cache limits, one downloader, upload queue, Supabase buckets, encrypted backups, Android backup fix).

**Role:** space and saving.
- **Space meter** broken down by category.
- **One-tap Optimise:** removes duplicates, recompresses and clears stale caches.
- **Auto-cleanup** above a size cap.
- **Upload queue:** images, voice and files, with retry and pause on mobile data.
- **Chat media:** the `chat-media` Supabase bucket used by memes.
- **Today:** `engine/storage/StorageEngine`.

## 12. Voice (9 files, ~1.7k lines)
**Full design:** `docs/VOICE_ENGINE.md` (speak router + one cache, on-phone listening, MAGIN-X talk mode, real lip-sync, voice notes in DMs). ⚠ Groq free limits drop on 14 Dec 2026.

**Role:** speech.
- **Voice chain:** Edge, then Groq Orpheus, Kokoro and the neural voice.
- **Mob voice cast**, a voice queue and voice text clean-up.
- **Lip-sync (JawSync):** in the Experimental settings.
- **Today:** `voice/*`.

## 13. Sound (4 files, ~1.3k lines)
**Full design:** `docs/SOUND_ENGINE.md` (one mixer with buses, audio focus, voice ducking, royalty-free effects, haptic patterns).

**Role:** everything you hear that isn't speech.
- **Music engine:** mini music, pausing for media, resuming.
- **Procedural ambient mixer.**
- **Minecraft sound effects** (16 of them).
- **One mixer (new):** ducks the music under voices and videos.
- **Today:** `util/MaginMusicEngine`, `ProceduralAmbientMixer`, `ui/components/AmbientMixerDialog`, `ui/chat/MinecraftSounds`.

## 14. World (19 files, ~5.5k lines)
**Full design:** `docs/WORLD_ENGINE.md` (one shared 3D stage, real Quality Governor with thermal + 90/120 Hz, mobs as data, female Twin customiser, signed Siege moves, aura cues, seeded harness).

**Role:** the living chat world.
- **Mobs:** stage, director, chat views, context and logo.
- **Minecraft effects** and the World and Emotion Director.
- **Siege:** engine, director, lines, line bank, maths, Twin profile and chat log.
- **HUDs:** the GTA HUD (WASTED, MISSION PASSED), the Siege HUD and the Aura ledger.
- **AR mob battle.**
- **Today:** `siege/*`, `ui/chat/MobStage`, `MobDirector`, `MobChatViews`, `MobContext`, `MobLogo`, `MinecraftFx`, `WorldDirector`, `GtaHud`, `SiegeHud`, `AuraLedger`, `ArBattle`, plus the `assets/mobs3d`, `siege` and `ar` folders.

## 15. Cinema (7 files, ~1.5k lines)
**Full design:** `docs/CINEMA_ENGINE.md` (shot library + variants, colour grades, big line banks, lip-sync close-ups, Recap Reels, cutscenes in the Director, 76 MB film out of the APK).

**Role:** big moments.
- **Real-time 3D cutscenes:** director, lines and runtime.
- **Film player and trailer.**
- **MAGIN-X cinema.**
- **Today:** `ui/cinema/*`, `ui/chat/MaginCinema`, `engine/plugins` (the Cinema and Voice plug-in shells), plus the `assets/cinema`, `film` and `trailer` folders.

## 16. Arcade & Social (13 files, ~4.8k lines)
**Full design:** `docs/ARCADE_SOCIAL_ENGINE.md` (renamed games, one signed match service, one progress ledger on your account: XP/Aura/Gems, ranks and seasons, Barto's shop, Lounge safety, profiles).

**Role:** play together.
- **Arcade:** the GamePix feed, the arcade screen and dialog.
- **Games:** chat games, the hangout lounge and realtime relay.
- **Progress:** XP, ranks, social tokens, share cards, social cards and the codex.
- **Today:** `social/ArcadeCore`, `ChatGames`, `Lounge`, `Progress`, `SocialTokens`, `ShareCard`, `RealtimeRelay`, `data/GamePixFeed`, `ArcadeDialog`, `ArcadeScreen`, `HangoutLounge`, `SocialCards`, `CodexData`, plus the `assets/arcade` folder.

---

## Size today (lines of Kotlin)
| Engine | Files | Lines |
|---|---|---|
| AbsoluteMagin (UI) | 37 | 13,105 |
| MAGIN-X | 35 | 11,440 |
| Chat | 23 | 10,959 |
| Memory | 12 | 8,326 |
| Media | 15 | 8,032 |
| World | 19 | 5,466 |
| Arcade & Social | 13 | 4,797 |
| Identity | 8 | 3,246 |
| Settings | 2 | 2,928 |
| RecallViewModel (to split) | 1 | 2,833 |
| Planner | 6 | 2,127 |
| Voice | 9 | 1,700 |
| Ops | 5 | 1,609 |
| Core | 12 | 1,530 |
| Cinema | 7 | 1,483 |
| Sound | 4 | 1,289 |
| Storage | 1 | 108 |
| **Total** | **209** | **80,978** |

## How each engine is built (the same contract for all)
- **Basics:** an id, a version, what it depends on, and a lifecycle (install, start, pause, resume, stop, upgrade, migrate).
- **Health:** a heartbeat, a watchdog restart and a circuit breaker.
- **Checks and settings:** self-tests, declared settings and Engine Pack support.
- **Actions and state:** it receives actions only from Absolution's `dispatch` and publishes state that screens just display.
- **Resources:** internet, saving, background work and animation timing only through Core.

## Order of moving the code in (no big-bang rewrite)
1. **Core + Absolution rename, with Media** (the meme/GIF fix needs Net).
2. **AbsoluteMagin:** Navigator, Layers and Surfaces, plus the Director hide icon.
3. **Chat**, with the Messages redesign.
4. **MAGIN-X**, with threads.
5. **Memory + Planner**, which takes apart `RecallViewModel`.
6. **World + Cinema + Voice + Sound.**
7. **Identity, Settings, Ops, Arcade & Social, Storage.**

**Progress tracking:** the Engines panel shows a "% inside engines" number, from about 8% today to 95% or more.
