# Absolution v-2:2: build checklist (GO given 3 Dec) — SHIPPED as build #151

This list is checked after every batch. ☐ = to do, ◐ = in progress, ☑ = done and built green in CI.
Nothing is ticked ☑ until a CI build passes.

## v-2:2 scope
| # | Item | Engine | Plan doc | State |
|---|---|---|---|---|
| 1 | Memes/GIFs: KLIPY + GIPHY + Imgflip + Openverse, Reddit removed, send what was shown, real paging (no false "end"), tap-to-retry bubbles, MAGIN-X image search off Reddit, "Search KLIPY" / "Powered by GIPHY" | Media/Chat | MEME_GIF_PLAN | ☑ (#151) |
| 2 | Storage: real backup rules + no-backup folder (keys, tokens, caches excluded) | Storage | STORAGE_ENGINE | ☑ (#151) |
| 3 | Vault: API keys + owner flag encrypted with Android Keystore (AES-GCM), migration from plain prefs | Settings | SETTINGS_ENGINE §2 | ☑ (#151) |
| 4 | Film out of the APK: CI stops bundling; downloaded on first launch on Wi-Fi; real-time trailer meanwhile | Cinema | CINEMA_ENGINE §8 | ☑ (#151) |
| 5 | Sound: audio focus, pause on headphones unplugged, duck music under voices | Sound | SOUND_ENGINE | ☑ (#151) |
| 6 | World Governor: real tier detection (RAM/GPU/cores), thermal throttle, 90/120 Hz request | World | WORLD_ENGINE §2 | ☑ (#151) |
| 7 | Planner: reminders/alarms fire when the app is closed (exact alarms + boot restore) | Planner | PLANNER_ENGINE | ☑ (#151) |
| 8 | Voice: one speak router + one disk cache for every TTS clip (before Groq cut 14 Dec) | Voice | VOICE_ENGINE | ☑ (#151) |
| 9 | Director: hide completely, small toggle icon; Screens tab (drafts compiled) | AbsoluteMagin | DIRECTOR_HIDE_PLAN | ☑ (#151) |
| 10 | Account deletion (Settings → Account) | Identity | IDENTITY_ENGINE | ☑ (#151) |
| 11 | Ops: owner session token (no plain passphrase in prefs) + remote switches (`app_config`) | Ops | OPS_ENGINE | ☑ (#151) |
| 12 | Lounge safety: report, mute, block, slow mode, new-account wait, owner time-outs | Arcade & Social | ARCADE_SOCIAL_ENGINE §7 | ☑ (#151) |
| 13 | Settings entries: Report a problem (→ Owner Console), Data Saver, Smoothness, Updates | Settings/Ops | SETTINGS_ENGINE | ☑ (#151) |
| 14 | Media: strip GPS/EXIF from sent photos by default; no auto-play | Media | MEDIA_ENGINE | ☑ (#151) |
| 15 | Core Net: one allowlist + per-API budgets (Groq, NVIDIA, KLIPY, GIPHY) | Core | CORE_ENGINE | ☑ (#151) |
| 16 | Chat privacy: E2E (ECDH + AES-GCM room keys, signing, hashed topics), backward compatible | Chat | CHAT_ENGINE | ☑ (#151) |
| 17 | Version bump to v-2:2 + What's new | Ops | — | ☑ (#151) |

## Where each item lives (v-2:2)
| # | Files |
|---|---|
| 1 | `data/MemeFeed.kt`, `ui/chat/MemePickerSheet.kt`, `ui/screens/MessagesScreen.kt`, `ui/chat/ChatNeonKit.kt` |
| 2 | `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` |
| 3 | `engine/settings/Vault.kt` (+ AiKeyStore, GroqTts, OwnerAccess) |
| 4 | `engine/cinema/FilmStore.kt`, `ui/cinema/{Trailer,FilmPlayer}.kt`, CI "Publish film" step |
| 5 | `engine/sound/SoundFocus.kt`, `util/MaginMusicEngine.kt`, `voice/VoiceQueueManager.kt`, `social/Lounge.kt` |
| 6 | `engine/anim/AnimationEngine.kt` (thermal + Hz), `assets/mobs3d/mobs.js` BOOT_TIER, `ui/chat/MobStage.kt` |
| 7 | `engine/planner/ReminderScheduler.kt` (+ snooze kept across sync), `ui/RecallViewModel.kt`, Manifest receivers |
| 8 | `voice/NeuralVoice.kt` (`VoiceDiskCache`) |
| 9 | `engine/studio/{StudioEngine,StudioModel,TimelineEditor}.kt` (`DirectorFab`, `DirectorFabButton`) |
| 10 | `engine/identity/AccountDeletion.kt`, `engine/settings/EssentialsPanel.kt` (`DeleteAccountButton`), Settings → Account |
| 11 | `core/telemetry/OwnerAccess.kt`, `engine/ops/RemoteConfig.kt`, `ui/components/OwnerConsoleV22.kt` (Reports + Control tabs) |
| 12 | `engine/social/LoungeSafety.kt`, `social/Lounge.kt`, `ui/components/HangoutLounge.kt` |
| 13 | `engine/settings/EssentialsPanel.kt` (Settings → "Help, privacy & data"), `engine/ops/Reports.kt` |
| 14 | `engine/media/MediaPrivacy.kt`, `engine/settings/MediaPrefs.kt`, `ui/chat/MediaSanitizer.kt`, `ui/chat/ChatImages.kt` |
| 15 | `core/net/NetGuard.kt` (GroqTts + MemeFeed interceptors, NvidiaNimClient check) |
| 16 | `chat/ChatCrypto.kt`, `chat/ChatEngine.kt` (seal in `publishMessage`, open in `handleIncoming`, `pk` on user cards) |
| 17 | `version.properties` (minor=2), `engine/ops/WhatsNew.kt` |

Tests: `MemeFeedTest`, `VaultTest`, `V22EnginesTest`, `ChatCryptoTest`.

**Honest limits:** rooms are encrypted only after the owner turns on `chat.room_e2e` (older phones can't read them), and a public room's key can be derived by anyone who knows its name. Topics are not hashed yet (it would cut off phones still on v-2:1); planned for v-2:4 with dual subscribe.

## After v-2:2 (not forgotten) — full audited list: `docs/NOT_BUILT.md`
- **v-2:4 "Free power pack"** (INTEGRATIONS_REVIEW): Open Trivia DB, Open-Meteo briefing, ML Kit translate, QR add-friend, biometric lock, Lottie, nekos.best, Wikipedia.
- **Cast rename** (WORLD_ENGINE): names, looks, line bank wiring (`assets/cinema/lines/bank_v1.json`), arcade game names, trivia.
- **MAGIN-X:** threads chat (MAGINX_CHAT_PLAN), Mentor mood default, long-term memory on, auto-read + Shhh.
- **Messages redesign** (2027 look, rings, white wallpaper).
- **AbsoluteMagin:** Tokens/Kit; generated Settings pages + search everything; settings sync.
- **Memory:** vault and uploads (Storage Pool, Telegram Mode B, weekly backup).
- **Identity:** sign-in migration (Supabase `signInWithIdToken`), pick your @username.
- **World/Cinema:** shared stage, signed Siege moves, seeded harness, shot library, Recap Reels, Twin customiser.
- **Arcade & Social:** progress on account, signed results, seasons, Barto's shop, new games, GamePix sid `L2161` (shipped in v-2:3).
- **Sound:** background play + lock-screen controls, mood music + phonk.
- **Planner:** 7:30 briefing, widget.
- **Voice:** mic, notes (5 min), lip-sync v2, Talk mode.
