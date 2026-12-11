# Everything planned but NOT built yet (audit after v-2:3 / build #152, updated for v-2:7)

Checked against the code, not just the docs. ✗ = not built at all. ◐ = partly there (what's missing is written).
When something here ships, move it to the release checklist and delete it from this file.

## ✅ Shipped in v-2:7 (5 Dec 2026, the last update before the break)
- **Minecraft mode removed completely:** 3D mobs, Siege, AR mob battle, cutscenes + line banks, cheat codes, the 12 Brains, World Director, mob voices in Settings, GTA HUD. Chat effects (impacts, sounds, haptics), the referee, MAGIN-X's voice and the trailer stay. CameraX left the APK with the AR battle.
- **A10 Morning briefing at 7:30, on by default:** daily notification with today's reminders + the vault summary; switch in Settings → Alarms; "Stop daily briefing" button on the notification; survives reboots.
- **A11 Home-screen widget:** "Absolution · Today" shows the next 3 reminders; tap opens the app.
- **A29 (part) Admin app:** new **Absolution Admin** APK (`Admin-build-N.apk` in every release), a connector to the owner console web page: stays signed in, pull to refresh, file pickers, CSV export saved to the phone, clipboard, offline screen. Not published on the public site.
- Obsolete with Minecraft mode (deleted from the lists below): A23 mob cutscenes, A24 lip-sync for mobs, World (signed Siege moves, Twin, Siege phase 4/5), Cinema cutscenes in the Director.

## ✅ Shipped in v-2:6
- **A2 Messages redesign:** white default wallpaper (switch in chat ⋯), story rings, borderless rows, compact chat-ID chip, slim header with a ⋯ menu, folding referee strip, gradient / white-glass bubbles with one time per group, full-width MAGIN-X answers in its DM, ＋ / glass box / mic⇄send composer. Still open (small): row swipes (pin/mute/archive), pull-down search, MAGIN-X threads inside the DM, shared-element open animation, ＋ photo/camera/files/memories.

## ✅ Shipped in v-2:5
- **A1 MAGIN-X like Google's AI app, with threads:** saved chats (drawer: New chat, search incl. message text, Pinned / Today / Yesterday / Previous 7 days / Previous 30 days / Older / Archived), Groq titles with a first-6-words fallback, long-press Rename · Pin · Share · Delete, swipe to delete with Undo, 200-chat cap; graphite canvas, "What's on your mind?", 4 suggestion chips, composer with ＋ / mic / Lens / send, full-width answers with headings, lists, code and tables, Copy · Share · Save · Regenerate · 👍👎. Still open (small): ＋ attachments beyond photo/video/camera, live mic waveform, thread cloud backup, lazy-load for very long chats.

## ✅ Shipped in v-2:4
- **GIF excuse bug (was C):** big GIFs timed out (8 s + full-size frame decoding), then the fallback prompt told MAGIN-X "you couldn't load it", so it invented "Reddit's CDN ghosted me". Now: 15 s, frames only for GIFs ≤ 5 MB (drawn at ≤ 512 px), first frame otherwise, retry with the picker's preview image, and the fallback passes the meme title and forbids excuses.
- **A3 Cast rename:** every name people see or the AI reads (chat, cheat codes, siege, cutscene titles, arcade, voices, trailer, mob logos). Internal ids stay (`herobrine`, `e303`…), so saved battles keep working. Old names still work as `/summon` aliases. Real Minecraft trivia questions keep the real names on purpose.
- **A4 Pick your own @handle:** unique on the server (`app_handles`, atomic claim, per-install secret, 180-day expiry), forced at launch for `Shadow_01`/invalid/taken, live "taken → try @x" check, profile edits go through the same check, Owner Console → Handles (search + release), account deletion frees the name.
- **A9 Cinema line banks:** 880 lines, 40 for every cutscene kind (`tools/cinema/batch2_lines.py`, checked by `check_bank.py`). Also fixed: the bank file was never loaded by the app; now `engine/cinema/LineBank` feeds every cutscene, so lines keep coming after Groq's 14 Dec free-plan cut.

## A. Things you asked for directly that are still not built (highest priority)
| # | Your ask | State | Plan doc |
|---|---|---|---|
| A5 | MAGIN-X default mood **"Mentor giving strange advice"** (absurd sensei) | ✗ | MAGINX_ENGINE §4b |
| A6 | MAGIN-X **long-term memory on by default, saved in detail** | ✗ (memory exists, not the detailed always-on version) | MAGINX_ENGINE §5 |
| A7 | MAGIN-X **auto-reads answers** in a calm sensei voice; **🤫 Shhh** tap = silence, hold = mute auto-read | ✗ | VOICE_ENGINE |
| A8 | **Director: switch to and edit other tabs** while editing (hiding to a small icon is done) | ✗ | DIRECTOR_HIDE_PLAN |
| A12 | **Music keeps playing in background + lock-screen controls** | ✗ (no MediaSession) | SOUND_ENGINE §4 |
| A13 | **Auto mood music + phonk for aura moments** | ✗ (phonk only exists as a Lounge radio station) | SOUND_ENGINE §4b |
| A14 | **Storage Pool**, Telegram Mode B (bot behind a Worker), 2 copies of important files, lossless compression | ✗ | STORAGE_ENGINE |
| A15 | **Weekly cloud backup ON by default**, high compression | ✗ | STORAGE_ENGINE §5 |
| A16 | **Uploads limit per person** (500 MB, later 200 MB) | ✗ | STORAGE_ENGINE |
| A17 | **Settings sync ON by default** | ✗ | SETTINGS_ENGINE §7 |
| A18 | **Settings pages with plain names** (Account, Look, MAGIN-X, Chats, … Owner 🔑), Codex → Help → About | ✗ | SETTINGS_ENGINE §4 |
| A19 | **Users list moves to Messages → Discover people** | ✗ | SETTINGS_ENGINE |
| A20 | **Recap Reels** with watermark + end card | ✗ | CINEMA_ENGINE §6 |
| A21 | **Barto's shop** (earned Gems only, never real money), ranks, seasons | ✗ | ARCADE_SOCIAL_ENGINE §6 |
| A22 | **Voice notes up to 5 min** in DMs/groups | ✗ | VOICE_ENGINE §3 |
| A25 | **Launcher icon refresh + live (animated) logo** | ✗ | ABSOLUTEMAGIN_PLAN phase 8 |
| A26 | **Architecture: no code outside the 16 engines; AbsoluteMagin holds all UI; UI changes in one place** | ◐ engines exist; most screens still raw (≈1,023 raw colours) | ABSOLUTEMAGIN_UI_ENGINE, ENGINES |
| A27 | **Director edits the intro (welcome) screen**, **changes element shapes**, and **replaces elements with entirely new ones** (3 Dec) | ✗ | plan to write: DIRECTOR_PLUS_PLAN |
| A28 | **Transition Studio out of Settings** (3 Dec: "why is it there") | ✗ | goes into the Director (owner) |
| A29 | **More admin features** (3 Dec) | ◐ Owner Console → Handles (v-2:4), web admin console, Absolution Admin app (v-2:7); rest to plan | plan to write: ADMIN_PLAN |
| A30 | **Watch tab** (SnapTube-like): YouTube + TikTok by default, Instagram after sign-in, AI picks from all of them (3 Dec, "plan it") | ✗ plan only until approved | plan to write: WATCH_TAB_PLAN |

### MAGIN X side app (v-1:0 shipped 3 Dec; still missing)
- Remote (control PC) and Scheduled tasks: drawer rows show "Soon".
- Real Google sign-in (GitHub sign-in and cloud sync of chats shipped in builds #198 and earlier).
- Compare/Arena mode, Openverse media + Sound & Voice tabs, premium studio (owner-only gateway).
- Voice waveform / Gemini Live voice; share-chat links; shared `:magin-core` with Absolution.

## B. Engine plans not built (by engine)
- **MAGIN-X:** one front door `MaginX.run(task)`; priority queue for free limits; brain board in Owner Console; tools (MAGIN-X *does* things); mic in the MAGIN-X chat; **Talk mode**.
- **Core:** Scheduler + Jobs (work that survives closing); Clock; Guard / Device / Bus; build check that blocks stray HTTP clients / prefs / threads outside Core.
- **Chat:** transport on Core Net + offline queue + one timeline; Absolutions roles, private servers, moderation; **hashed topics**; sealing of receipts / reactions / deletes / `sendAsMagin`; room encryption is still off (`chat.room_e2e`).
- **Identity:** Supabase Auth sign-in (Firebase retired) + guest + link; uploaded avatars; devices list + remote sign-out; download my data; new random MAGIN-X memory key.
- **Memory:** vault database (ends the JSON storage); **memory photos survive reinstall** (media upload); full-text + smart search; sync moved to Supabase (+ trash, conflict history); screens rebuilt, pins, boards, bulk select, voice notes.
- **Media:** one search box for all visuals; one image loader; one full-screen viewer; **Media3 video player**; one safe YouTube host.
- **Storage:** folders map + cache limits; uploads queue; one downloader + Models screen; full encrypted backup; Space screen + **Optimise** button.
- **Settings:** registry (engines declare settings); generated pages; **search everything**; owner remote defaults/locks; quick settings in context; undo / reset.
- **Ops:** engine health tiles; owner push alerts + daily digest; release prompt / minimum version enforcement / staged rollout.
- **Planner:** timers that survive closing; repeating reminders + natural-language entry; timeline & goals rebuild, streak freeze, weekly review; quiet hours.
- **Sound:** one mixer with buses + volume sliders; royalty-free effect pack; haptic patterns; crossfades, new ambience scenes, sleep timer.
- **Voice:** read aloud + spoken briefing.
- **Cinema:** look pass for the trailer (grades, rim light, impact frames).
- **Arcade & Social:** progress on your account (`player_progress`, `award()`); signed results; Arcade search / favourites / recent; new games (Glitch Dash, Bone Toss, Gem Match, `/wyr`, `/emoji`, `/duel`); Lounge signed messages.
- **AbsoluteMagin:** Tokens + 30-part Kit; screens moved onto it; Experimental items (AGSL shaders, cube / page-curl, engine debug panel).
- **Performance pass (phase 7):** baseline profile, R8, WebView pausing, image cache.
- **"Free power pack" (version not fixed yet):** Open Trivia DB, Open-Meteo briefing, ML Kit translate, QR add-friend, biometric lock, Lottie, nekos.best, Wikipedia facts.

## C. Bugs / loose ends found
- Film `manifest.json` URL never verified on a phone.
- Nothing has been tested on a real phone by me (only CI compile + unit tests).

## D. Decisions still waiting on you
Public APK hosting · contact email for the privacy page · guest storage bucket · enforcement strictness · Engine Packs · MAGIN-X operator mode · "those ring" (what it means) · white wallpaper scope · voice pack download on Wi-Fi only · Talk mode default · line bank batch 3 (more speakers per kind?).

## Already built (for reference, not on this list)
v-2:0 phases 1–4, v-2:1 phase 5, v-2:2's 17 items (memes, E2E DMs, reminders, sound focus, Vault, film out of APK, Governor, Director hide, account deletion, Ops switches, Lounge safety, media privacy, NetGuard…), v-2:3 (frosted glass, wallpaper presets, GamePix sid). Perf HUD and the 🧠 Brains drawer exist.
