# Absolution: landmarks

**Read this first, every session.** It shows where each feature lives, what has already broken (so it doesn't break again), and what the owner has asked for more than once.
Paths are relative to `app/src/main/java/com/example/`. Line numbers drift; search for the symbol name.
In the code, entry points will carry a `⚑ LANDMARK: <name>` comment (added feature by feature), so `grep -rn "⚑ LANDMARK"` lists them all.

---

## 1. Feature map

**Engine tree:** see `docs/ENGINES.md`. Absolution is the main engine with 16 engines; every file is mapped (`python3 tools/engine_map.py`).

### Chat, memes and GIFs
| What | Where |
| --- | --- |
| Meme / GIF picker sheet (grid, categories, search, infinite scroll) | `ui/chat/MemePickerSheet.kt` · `MemePickerSheet()` |
| GIF API keys (KLIPY main, GIPHY backup) | `.env.example` → BuildConfig via the Secrets Gradle plugin |
| Meme sources (today: Reddit + meme-api, Imgflip, Openverse; being replaced, see `docs/MEME_GIF_PLAN.md`) | `data/MemeFeed.kt` · `MemeFeed` |
| What happens when you tap a meme (sends `meme.url`) | `ui/screens/MessagesScreen.kt` · `MemePickerSheet(onSend = …)` near the end of `MessagesScreen` |
| Image loader for the chat (Coil, many connections, thumbnails) | `ui/chat/ChatImages.kt` · `ChatImages` |
| "Is this message a picture?" (URL rules) | `ui/chat/ChatNeonKit.kt` · `isImageMessage()`, `isVideoLink()` |
| Chat bubble drawing a picture message | `ui/screens/MessagesScreen.kt` · `val image = token != null \|\| isImageMessage(message.text)` |
| Chat engine (threads, MAGIN id, sending) | `chat/ChatEngine.kt` |
| Vault (saved memes and drops) | `social/Vault.kt` |

### MAGIN-X (AI)
| What | Where |
| --- | --- |
| MAGIN-X brain / routing | `ai/magin/MaginX.kt`, `ai/magin/MaginOnlineCore.kt`, `ai/AiTaskRouter.kt` |
| MAGIN-X chat panel (today: one conversation; planned Google-style threads, see `docs/MAGINX_CHAT_PLAN.md`) | `ui/components/AiAssistantSheet.kt`; messages in `ui/RecallViewModel.kt` · `assistantMessages`, `askAssistant()` |
| MAGIN-X "eyes": turns an image / GIF / video into frames | `ai/magin/MaginVision.kt` · `MaginVision.load()` |
| MAGIN-X replying in chat, with the picture | `ai/magin/MaginChatAgent.kt`; `ui/screens/MessagesScreen.kt` (`MaginVision.isVisual(last.text)`) |
| Referee, vibe, roast, instinct | `ui/chat/MaginReferee.kt`, `VibeScanner.kt`, `RoastMeter.kt`, `MaginInstinct.kt` |
| NVIDIA daily cap ("Credit Guard") | `ai/magin/NvidiaBudget.kt`; card in `ui/components/MaginControlCards.kt` |
| Mob brains (cheap models for mobs) | `ai/brains/MobBrainRouter.kt` |

### Screens, YouTube and sign-in
| What | Where |
| --- | --- |
| Home and tabs (tab transition, WebView-safe switch) | `ui/screens/RecallHomeScreen.kt` · `RecallHomeScreen()`, the `tab_switch` AnimatedContent |
| YouTube tab (WebView, Sync chip, Star button) | `ui/screens/YouTubeScreen.kt` · `YouTubeScreen()` |
| Sync YouTube page (native, 3 steps) | `auth/YouTubeSignInPage.kt`; step logic in `auth/YouTubeSyncModel.kt` |
| YouTube token and playlists | `auth/YouTubeAuth.kt`; WebView session link in `auth/YouTubeAccountLink.kt` |
| App Google sign-in (Credential Manager) | `auth/AuthManager.kt` · `onGoogleSignInClicked()`, `GoogleSignInButton()`, `AuthScreen()` |
| WebView safety helpers | `util/WebViewSafety.kt` |
| Settings sheet (Director tile, Transition Studio, Experimental) | `ui/components/SettingsSheet.kt` |
| Owner Console and passphrase | `ui/components/OwnerConsole.kt` · `OwnerUnlockDialog()`; `core/telemetry/OwnerAccess.kt` |

### Engines (AbsoluteMagin)
| What | Where |
| --- | --- |
| Root and engine graph, version label | `engine/AbsoluteMagin.kt`, `engine/EngineGraph.kt`, `engine/MaginVersion.kt`; `version.properties` |
| Theme engine (palettes, Deluxe default) | `engine/theme/ThemeEngine.kt` |
| Animation engine (tiers, motion scale) | `engine/anim/AnimationEngine.kt` |
| Transition Studio (17 transitions, presets, editor) | `engine/transition/TransitionEngine.kt`, `TransitionModel.kt`, `TransitionStudio.kt`, `TransitionFx.kt` |
| Text engine (intros, loops) | `engine/text/` (`TextEffectModel.kt`, `AbsText`) |
| Director: data model, timeline maths, keyframes, codec | `engine/studio/StudioModel.kt` (`ElementStyle`, `StudioTimeline`, `StudioCodec`) |
| Director: state, undo, publish, playhead, sound cues | `engine/studio/StudioEngine.kt` |
| Director: CapCut-style timeline editor UI | `engine/studio/TimelineEditor.kt` |
| Director: shared panels and helpers (internal) | `engine/studio/StudioOverlay.kt` |
| Director: how an element applies its style in the app | `engine/studio/Editable.kt` · `Modifier.absEditable()`, `EditableText()` |
| Director: switch screens while editing (Screens tool; planned: hide completely + small draggable icon, see `docs/DIRECTOR_HIDE_PLAN.md`) | `engine/studio/TimelineEditor.kt` · `ScreensSheet()`, `UseAppPill()`; `StudioEngine.jumpTo()` → collected in `RecallHomeScreen` (`StudioEngine.jump`) |
| Director: Settings panel | `engine/studio/DirectorPanel.kt` (note: `ui/chat/WorldDirector.kt` also has a `DirectorPanel`; different thing) |

### Games, cinema, sound, backend
| What | Where |
| --- | --- |
| Siege | `siege/SiegeEngine.kt`; HUD `ui/chat/SiegeHud.kt` |
| Cutscenes | `ui/cinema/CutsceneDirector.kt`, `CutsceneLines.kt`; harness `tools/mobs3d-harness/` |
| Sounds (16 `Sfx`) | `ui/chat/MinecraftSounds.kt`; muted check `ChatFxPrefs.sound()` in `ui/chat/ChatNeonKit.kt` |
| Telemetry, crash and native-exit reports | `core/telemetry/Telemetry.kt`; RPC client `core/telemetry/SupabaseRpc.kt` |
| Supabase project | `ykutypzblaanhvxzrmar` (eu-central-1): `report_crash`, `track_events`, `memory_vault_*`, `admin_*`, `studio_pack_get`, `admin_studio_publish` |

---

## 2. Known traps (each one has bitten before)

**Web and media**
- **WebView:** never put a clip, shaped clip, blur or alpha `graphicsLayer` on a Compose subtree that hosts a WebView. It kills the app natively, with no Kotlin crash report. This was the YouTube crash on #147. Use `absTransition(…, webSafe = true)`.
- **Google sign-in:** it refuses embedded WebViews (user agents with "; wv"). Use Credential Manager or the native consent sheet, with the browser as a fallback.
- **Reddit:** blocks or limits app requests that aren't logged in (since 2023). meme-api.com is just a Reddit copy, so it fails the same way. This is why only about 5 memes showed, and why sent memes came out blank. **Don't use Reddit.**
- **Tenor:** its GIF API was shut down on 30 June 2026. Don't use it.
- **KLIPY and GIPHY rules:** calls must come from the phone, media must load from their own servers, no copying their files, and their attribution must be shown. Free keys allow 100 calls an hour.
- **Two image pipelines:** chat uses `ChatImages.loader()`, while about 20 other files use Coil's default loader, so GIFs only animate where the chat loader is used. Until the Media engine replaces both, pass `ChatImages.loader(context)` wherever GIFs must move.
- **Location removal isn't guaranteed:** nothing explicitly strips location (EXIF GPS) from photos. Some paths re-encode, which drops it by accident, but not all paths do. Planned fix in `docs/MEDIA_ENGINE.md` §6.
- **Memory photos and videos never reach the cloud:** only their on-phone file path is saved, so they're missing after a reinstall or on a new phone. Guest memories are one big JSON string in DataStore (`LocalVaultStore`). Fixes are planned in `docs/MEMORY_ENGINE.md`.
- **Reminders only fire while the app is open:** a 10-second loop in `RecallViewModel.startReminderMonitor`, with no AlarmManager. Overdue reminders re-ring after every restart (`notifiedReminderIds` is kept only in memory). Timers stop if the app is killed. Fix planned in `docs/PLANNER_ENGINE.md`.
- **Sync backend decision:** Supabase, not Firebase. Firebase Storage needs the paid Blaze plan since Feb 2026, and Firestore has a 50k reads/day free cap. See `docs/MEMORY_ENGINE.md`.
- **Android auto-backup is the unedited sample.** `allowBackup=true` backs up everything, but big models and voice packs in `filesDir` push it over the 25 MB cloud limit, so the backup silently fails. Where it fits, plain-prefs API keys go to Google Drive. Fix planned in `docs/STORAGE_ENGINE.md` §6.
- **Picked profile photos are saved as `content://` links** (`RecallRepository` avatarUri), which work only on that phone. Fix: upload to the `avatars` bucket (`docs/STORAGE_ENGINE.md`).
- **Storage Pool (planned):** router + Supabase manifest over Supabase / Backblaze B2 / Google Drive app folder / Telegram. Route by purpose (never random), keep 2 copies of important files, no provider keys in the APK. See `docs/STORAGE_ENGINE.md`.
- **⚠ Groq free plan drops on 14 Dec 2026** (reported from Groq's 1 Dec email): 10 RPM / **100 requests a day on every model**, Whisper 100 a day. Limits are per org, so shared by ALL users. MAGIN-X must lean on the brain board; Voice uses the on-phone recogniser. See `docs/VOICE_ENGINE.md`.
- **Lip-sync today is loudness-only** (`assets/mobs3d/voice.js` `getActiveSpeakerAmplitude`). The `LIPSYNC_V2` flag has no engine behind it. **Edge TTS uses a reverse-engineered token** (`voice/EdgeTtsDrm.kt`) and can break at any time.
- **Storage owner decisions (3 Dec):** Pool yes, Telegram Mode B (Worker proxy), 2 copies, compress-without-quality-loss skill, weekly backup ON with zstd high compression, 500 MB per person (200 MB later), backup-rules fix in v-2:2.
- **Voice owner decisions (3 Dec):** MAGIN-X voice is a calm wise sensei; answers are auto-read with a 🤫 Shhh tap to silence; voice notes 5 min max; the Speak router + disk cache go in v-2:2.
- **Identity gaps:** Supabase can't tell who the user is (public key only; sign-in is Firebase Auth). The chat id is a random per-install `abs_` + 8 chars (`SettingsRepository.getOrCreateAbsUid` :431), so a reinstall gives a new identity. The MAGIN-X memory key is derived from uid + email (`MaginMemoryCloud`). **No in-app account deletion (Google Play rule).** See `docs/IDENTITY_ENGINE.md`.
- **Identity owner decisions (3 Dec):** users must pick their own @username (no auto names); anyone can message by default; owner two-lock OK (owner gives the account later); account deletion in v-2:2.
- **Messages 2027 (v-2:6):** kit `ui/chat/Chat2027.kt` (`Msg27`, `StoryAvatar`, `messagesWallpaper`, `GlassChip`, `ChatGrouping`) · `MessagesScreen.kt` keeps its `Sky` names but they now point at `Msg27` tokens · wallpaper pref `ChatFxPrefs.whiteWallpaper` · thread header ⋯ menu, folding strip, composer all in `ChatThread` · tests `Messages2027Test`. Trap: the mobs read bubble bounds, so MAGIN-X "plain" answers still go through the bubble Box (just without a background).
- **MAGIN-X threads (v-2:5):** store `ai/magin/MaginThreads.kt` (`filesDir/magin_threads/index.json` + `<id>.json`) · session `ai/magin/MaginThreadSession.kt` (watches `RecallViewModel._assistantMessages`, saves 0.4 s after a change, never bumps a thread just for opening it) · UI host `ui/components/AiAssistantSheet.kt` + `ui/maginx/{MaginXScreen,MaginXComposer,MaginXDrawer,MaginXBlocks}.kt` · tests `MaginThreadsTest`. Trap: thread switching is refused while MAGIN-X is replying (replies append to the open thread).
- **Unique @handles (v-2:4):** `engine/identity/Handles.kt` (rules mirror SQL `handle_ok`, per-install secret, `ensure()` at launch) + `HandlePicker.kt` (gate in `MainActivity` before What's New) · server `supabase/migrations/20261203_v2_4_handles.sql` (`app_handles`, `handle_check`, `handle_claim`, `handle_release_mine`, `admin_handles`, `admin_handle_release`) · Owner Console → Handles tab (`OwnerConsoleV22.HandlesTab`) · profile edits go through `RecallViewModel.updateShinobiHandle`.
- **Cast names (v-2:4):** display names only (`VoiceCast.displayName`, strings, JS titles); internal ids unchanged (`herobrine`, `e303`, `dragon`…). New names are `/summon` aliases in `CheatCodes.MOB` + `NAT_SUMMON`.
- **Sound gaps:** zero audio-focus code, so the app's music plays over Spotify and calls; voices don't duck music. `res/raw` doesn't exist, so all 16 chat effects are the synth fallback (`MinecraftSounds.kt`). Never add real Minecraft sound files (copyright). See `docs/SOUND_ENGINE.md`.
- **Sound owner decisions (3 Dec):** focus/ducking in v-2:2; music keeps playing in the background with lock-screen controls; auto mood ON + procedural phonk tracks with 5–8 s 'aura drops' on big moments (never sampled from real songs).
- **⚠ The owner passphrase is stored in plain prefs** (`core/telemetry/OwnerAccess.kt` login → `absolution_owner`/`k`) and sent with every admin RPC. Combined with the sample backup rules, it can reach Google Drive backups. The fix (session tokens) is in `docs/OPS_ENGINE.md` §1 and is proposed for v-2:2.
- **Ops owner decisions (3 Dec):** session-token fix and remote switches in v-2:2; in-app updater YES; Report a problem is a Settings entry only (no shake), going to the Owner Console.
- **World gaps:** `LOW_END = cores < 6` (`assets/mobs3d/mobs.js` :59) treats nearly every phone as high-end (soft shadows + antialiasing on mid phones). No thermal checks, no 90/120 Hz request. 3 separate three.js web views (mobs/AR/trailer). Siege referee moves are unsigned plain MQTT. The harness is flaky from 33 `Math.random` calls. Mob names are Minecraft trademarks (models are original). See `docs/WORLD_ENGINE.md`.
- **World owner decisions (3 Dec):** rename the Minecraft cast: Herobrine→**Vael**, Entity 303→**Razz**, Ender Dragon→**Nyxara**, Skeleton→**Rattles**, Warden→**Thrum**, Iron Golem→**Ferro**, Sunglasses Creeper→**Slick**, Wild Creeper→**Ruckus**, Villager→**Barto**, Allay→**Lumi**. Internal ids stay as aliases. Governor + 90/120 Hz in v-2:2. Twin customiser order: aura colour/pose → palette → hair/outfits → accessories.
- **⚠ The trailer film (76 MB, release `absolution-film-v2`) is bundled into `res/raw` by CI** (`build-apk.yml` :213), which makes every APK about 76 MB bigger. The plan is to download it on first launch (`docs/CINEMA_ENGINE.md` §8). There are 23 cutscene kinds in `assets/cinema/cutscene.js` (`CUTS.*`).
- **Cinema owner decisions (3 Dec):** the film comes out of the APK in v-2:2; line bank is `assets/cinema/lines/bank_v1.json` (v-2:4: 880 lines, 40 per kind, checked by `tools/cinema/check_bank.py`, loaded by `engine/cinema/LineBank.kt` into `CutsceneLines.script`); Recap Reels get a watermark and end card.
- **Settings gaps:** a DataStore (52 keys) plus about 39 loose SharedPreferences files; ⚠ AI keys in plain prefs (`ai/AiKeyStore.kt`, `magin_ai_keys`); more settings hidden in `MaginControlCards.kt` and `MaginCoreSettingsSheet` (`MaginAiPanels.kt:437`); search covers branch titles only (`SettingsSheet.kt:343`). Plan: `docs/SETTINGS_ENGINE.md`.
- **Settings owner decisions (3 Dec):** Vault in v-2:2; Users list goes to Messages → Discover people; settings sync ON; plain names, Codex to Help → About.
- **Arcade & Social gaps:** XP only on the phone (`social/Progress.kt`, prefs `absolution_progress`); Aura built from chat messages (`ui/chat/AuraLedger.kt`), so it can be forged; GamePix sid is now `L2161` (`GamePixFeed.SID`, `data/GamePixFeed.kt:51`; first-page cache key includes the sid); the Lounge has no report/mute/moderation (`social/Lounge.kt`); old names in `ArcadeGames.ALL` (`social/ArcadeCore.kt:41`) and trivia `BANK` (`social/ChatGames.kt`). Plan: `docs/ARCADE_SOCIAL_ENGINE.md`.
- **Arcade owner decisions (3 Dec):** Lounge safety in v-2:2; Gems only, no real money; GamePix sid = `L2161` (property "L2161 - absolution", domain https://absolutionapp.vercel.app, ads.txt at `site/public/ads.txt`).
- **GO for v-2:2 given 3 Dec** ("yes to every thing"), plus a /serious review of free integrations in `docs/INTEGRATIONS_REVIEW.md` (v-2:2 unchanged; "Free power pack" proposed for v-2:4 (v-2:3 became the frosted-glass + presets + GamePix sid build)).
- **⚠ Git after a sandbox restore:** HEAD can come back at the base commit `cefb5d9` while the files are at the branch tip. Run `git fetch origin arena/8ec9ab3f-manux && git reset FETCH_HEAD` (mixed; files untouched) before committing.
- **Keys by design:** CI copies `.env.example` to `.env` (`build-apk.yml` :160–190) because `gh secret set` returns 403, so the committed `.env.example` already ships the NVIDIA, Groq and Pollinations keys; KLIPY and GIPHY are uncommitted additions. The repo is **private**, so keeping them there is acceptable; the keys ship inside the APK anyway. **Keep this mechanism; don't move the keys out** (that would break CI).
- **v-2:2 Help, privacy & data page:** `engine/settings/EssentialsPanel.kt` (Settings tile `HELP_DATA`): Report a problem, Data Saver, strip location, Smoothness, Reminders exact-alarm hint, film download, Updates, Delete account.
- **Account deletion:** `engine/identity/AccountDeletion.kt` (`delete_my_data` RPC → Firebase `user.delete()` → `clearApplicationUserData`).
- **Owner Console v-2:2 tabs:** `ui/components/OwnerConsoleV22.kt` (`ReportsTab` with Lounge 1 h / 24 h / ban / remove; `ControlTab` remote switches, slow mode, announce update, end sessions).
- **Net allowlist + budgets:** `core/net/NetGuard.kt` (`budget.<api>` remote overrides).
- **Chat E2E:** `chat/ChatCrypto.kt` (ECDH P-256 + HKDF + AES-GCM + ECDSA; `chat.room_e2e` switch).
- **What's new:** `engine/ops/WhatsNew.kt` (`NOTES` per version), shown from MainActivity.
- **Director icon:** `DirectorFab` (StudioModel) + `DirectorFabButton` (TimelineEditor, long-press via timeout).
- **Lounge safety:** `engine/social/LoungeSafety.kt`; reminders snooze: `ReminderScheduler.addSnooze`.
- **Wallpaper presets (fixed after v-2:2):** `BackdropMode.DELUXE_GLOW` is its own choice (default). Before, `AtmosphericBackdrop` (`ui/components/GlassComponents.kt`) swapped CapCut Sky / Clean Studio for the Deluxe glow whenever the theme was Deluxe, so those presets did nothing. Pairing rules `themeForBackdrop` / `backdropForTheme` (bottom of `data/SettingsRepository.kt`): CapCut Sky = white Absolution (switches dark themes to Clean Light); Deluxe Glow switches to Deluxe; Deluxe theme turns the sky into the glow. One-time flag `deluxe_glow_backdrop_v1` keeps everyone's current look. Test: `BackdropPairingTest`.
- **Frosted glass (v-2:3):** Deluxe = pure frosted glass. Material: `engine/theme/FrostedGlass.kt` (`Modifier.frostedGlass`, `LocalFrostedGlass` provided by `RecallTheme` when Deluxe). Used by `GlassSurface`, `CyberHudFrameCard` (no HUD ticks in glass mode), `FloatingGlassNavBar` tiles (no shadow under glass). `DeluxeBackdrop` = field + soft orbs + sheen (grid/brackets/blades removed). `deluxeColorScheme` surfaces = glass base frosted toward white, kept OPAQUE because screens re-alpha them (`.copy(alpha = 0.84f)`) and dialogs/sheets must stay readable. White text on glass >= 4.5:1 on all 3 palettes.
- **Send what was shown:** the picker displays a preview image. Sending a *different* URL (the original) is what produced blank bubbles.

- **Chat privacy:** the MQTT copy of messages is plain JSON on public brokers (`broker.emqx.io`, `test.mosquitto.org`), so anyone subscribing to `app_chat_v1/#` can read it. Only the Gun mesh copy is encrypted. The fix is planned in `docs/CHAT_ENGINE.md`. Never add new plain-text chat payloads.

**Build and CI**
- **Gradle `.kts`:** no fully-qualified `java.util.*` / `java.text.*`; import them at the top.
- **Compose:** inside `coroutineScope`, don't call fully-qualified `kotlinx.coroutines.launch {}`; import it.
- **Same-package name clash:** a `private` top-level function clashes with an `internal` one of the same name in the same package. That broke #148 (`inkOn` in `engine/studio`).
- **Changed defaults:** check `app/src/test/.../ExampleRobolectricTest.kt`, which asserts some defaults (for example DELUXE).
- **CI errors:** `gh run view --log-failed` fails with EOF. Read the check-run annotations instead (see section 3).
- **Local Kotlin compiler:** it can't compile Compose or Android code, only the pure model files and unit tests. CI is the real compile check.
- **Canvas:** `drawText` with a negative width throws, so clamp it.

**Crash reporting**
- Native crashes (WebView, RenderThread) never reach `app_crashes` through the Kotlin handler.
- Since v-2:1 they are reported on Android 11+ through `ApplicationExitInfo`, with the last screen.

---

## 3. Build, test and release

1. **Unit tests (local):** compile the pure model files and the tests with `kotlinc`, then run `RunnerKt` (see the session notes). Expect "ALL PASS".
2. **Harnesses:** `node tools/mobs3d-harness/cinema-test.js` and `quality-test.js`.
3. **Commit:** check the staged diff for keys (`gsk_`, `sk_Wsx`). Keys never go in commit messages.
4. **Build:** `gh workflow run build-apk.yml --ref <branch>`. The release appears as `apk-build-<run number>`.
5. **When CI fails:** `gh api repos/jevibeapexer/Manux/check-runs/<job>/annotations`.

---

## 4. Things the owner has asked for more than once

- **AbsoluteMagin controls the entire UI: edit once, change everywhere** (Tokens → Kit → Blocks → Layouts, no raw colours or sizes in screens). Plan: `docs/ABSOLUTEMAGIN_UI_ENGINE.md`.
- **Messages must match the 2027 Deluxe look** ("the app looks 2027, this looks 1845"): no old Sky palette, no outlined bubbles, white default chat wallpaper. Plan: `docs/MESSAGES_REDESIGN_PLAN.md`.
- **MAGIN-X chat should look like Google's AI chat, with threads** (history drawer, "What's on your mind?", Ask-anything composer with ＋ / mic / lens / send). Plan: `docs/MAGINX_CHAT_PLAN.md`.
- **MAGIN-X default mood is the Absurd Mentor** ("to avoid a bad day, wake up at night"); long-term memory is on by default and saved in detail. Spec: `docs/MAGINX_ENGINE.md` §4b and §5.
- **Memes and GIFs must just work:** plenty of them, instant, they move, they never come out blank, MAGIN-X can see them, and no Reddit.
- **The editor looks like CapCut**, with a timeline and tracks. A floating overlay is not what was wanted.
- **Design:** Deluxe liquid-glass is the default theme. No blueprint or infographic mockups; use cinematic renders based on the owner's reference images.
- **Animations must be "crispy":** 60–120 Hz, light on battery.
- **Characters:** the Player Twin is female. The whole mob army stays visible; the Dragon and Skeleton fight first.
- **Versioning:** "Absolution v-M:m" plus the date. Major +1 for a whole-app change, minor +1 for features.
- **Shipping:** plan first; build and ship only on "Go". Don't ship partial work.
- **Groq:** it's free, so use it up to its limit.
