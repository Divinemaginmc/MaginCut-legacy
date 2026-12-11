# Arcade & Social engine: games, progress, lounge, cards (draft)

**Status: plan only, nothing built yet.**
Arcade & Social is engine 16 of 16 (`docs/ENGINES.md`). Today it is 13 Kotlin files, about 4,800 lines:
- `social/`: ArcadeCore, ChatGames, Lounge, Progress, SocialTokens, ShareCard, RealtimeRelay;
- `data/GamePixFeed`;
- `ui/components/`: ArcadeDialog, ArcadeScreen, HangoutLounge, SocialCards, CodexData;
- plus `assets/arcade/` (160 KB: `arcade.js`, `index.html`, font).

**Owner rules that touch it:**
- **Keep every feature.**
- **Original names, no Minecraft names** (World rename).
- **Look:** 2027 Deluxe liquid glass; "crispy hot" animation.
- **Behaviour:** Data Saver only changes things when it's on; no auto-play.
- **Names and access:** users pick their own @username; anyone can message.
- **Settings:** the Users list moves to Messages → Discover people (Settings decision). The Codex moves to Help → About.

## Owner decisions (3 Dec)
- **Lounge safety (report, mute, block, slow mode, owner time-outs): YES, in v-2:2.**
- **Barto's shop: earned Gems only, never real money.**
- **GamePix publisher id:** the owner has an Xsolla ID account (GamePix is part of Xsolla) but doesn't know where the id is. Steps sent:
  - sign in at partners.gamepix.com as a **Publisher**;
  - add the app as a property;
  - copy the `sid=` value from the feed/integration link.
  - Until then, `sid=1` stays.

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Our own games** | **7 live multiplayer games** in `assets/arcade` (Reflex Duel, Neon Tic-Tac-Toe, Speed Trivia, Air Hockey, Arena Survival, Flappy Race, Beam Clash). Live lobby, vs bot, pass-and-play on one phone, full-screen host | Good. Three names still say "Ender", "Warden" or "Ender Dragon". |
| **Game catalogue** | **GamePix feed: 16,000+ web games**, 96 per page, first page cached | The feed uses `sid=1`. Each publisher normally gets their own id, so play tracking (and any revenue share) isn't tied to Absolution. The games are third-party and come with their own ads. No favourites, no "recently played", no categories or search in the app. |
| **Chat games** | `/trivia` (first correct answer: +50 XP) and `/roastbattle @user` (3 rounds, MAGIN-X judges, +150 Aura), refereed by the phone that started it | The trivia bank has Minecraft questions. Only 2 games. |
| **⚠ Progress** | **XP** (levels 1–100) is stored only on the phone (`absolution_progress`). **Aura** is a per-chat ledger built from chat messages | **Reinstall and your level is gone.** Anyone can edit the phone's file or send a fake "+500 Aura" message. There are two currencies plus Barto's "aura gems", with no clear meaning for each. |
| **⚠ Match results and cards** | Results and rich cards (`⟦ABX:…⟧` tokens) ride inside **plain chat text** | Anyone can forge a victory card or a match result. Same problem as unsigned Siege moves. |
| **⚠ Lounge** | One global room for everyone: synced YouTube/radio "now playing", 15-second push-to-talk voice notes, listener count. It runs on **public MQTT + Supabase Broadcast** | No report, mute, block or slow mode. Voice notes are sent unencrypted to anyone listening. The owner has no moderation tools. |
| **Share cards** | 1080×1350 PNG cards (roast, leaderboard, victory) with the "Absolution • Powered by MAGIN-X" footer | Good. Keep, and add the new cast art. |
| **Discover people** | The "Users" tab inside Settings | It's moving to Messages (decided). It needs profiles that show rank, badges and the Twin. |

## The design
```
Arcade & Social  (engine, managed by Absolution)
├─ Arcade      our 7 games (renamed) + new ones; GamePix catalogue with search, categories, favourites, recent
├─ Match       one match service: lobby / vs bot / pass-and-play; seeded; SIGNED results; rematch
├─ ChatGames   /trivia, /roastbattle + new: /wyr (would you rather), /emoji (guess the film), /duel (aura duel)
├─ Progress    ONE ledger on your account: XP = level, Aura = fame, Gems = what you spend
├─ Ranks       original rank names, monthly seasons, badges, season rewards (Twin cosmetics)
├─ Shop        Barto's shop: spend Gems on Twin outfits, chat themes, card frames (no real money)
├─ Lounge      global hangout + safety: report, mute, block, slow mode, owner moderation
├─ Profiles    Discover people: @username, rank, badges, Twin preview, mutual chats
└─ Cards       share cards (kept) + Recap Reels hand-off (Cinema), all signed
```

### 1. Arcade
- **Our games get original names:**
  - Ender Reflex Duel → **Void Eye Reflex**
  - Warden Arena Survival → **Thrum's Echo Arena**
  - Ender Dragon Flappy Race → **Nyxara Sky Race**
  - Beam Clash colours → **Void Violet vs Echo Cyan**
- **New own games, light and offline-capable:**
  - **Razz Glitch Dash**, an endless runner;
  - **Rattles Bone Toss**, aim and bounce;
  - **Barto's Gem Match**, a match-3 that earns Gems.
- **The GamePix catalogue:**
  - Your **own publisher id** instead of `sid=1`.
  - Search, categories, ❤ favourites, recently played, "play with a friend" (sends a card in chat).
- **Data Saver:** when it's on, the catalogue shows a tap-to-load notice and our own games are pushed to the top (they're tiny and offline).

### 2. Match: one service for every game
- **One match service:** lobby, vs bot and pass-and-play all run through it. Every match has a **seed**, so the bot and the obstacles are the same on every phone and replays are possible.
- **Signed results:** the result is **signed by both players' phones** (the same signing as Siege moves), and the progress server only accepts signed results.
- **Rematch:** one tap, and you keep the same lobby.

### 3. Chat games
- **Kept:** `/trivia` (the bank rewritten with no Minecraft questions, plus fresh questions from MAGIN-X within the Groq budget) and `/roastbattle`.
- **New:**
  - `/wyr`, would you rather: everyone votes, MAGIN-X comments with strange advice.
  - `/emoji`, guess the film or song from emojis.
  - `/duel @user`, an aura duel: a 10-second rapid tap with a phonk drop on the win.

### 4. Progress: one clear ledger, on your account
| Currency | What it means | How you get it | What it does |
|---|---|---|---|
| **XP** | Your level (1–100) | Chatting (capped), games, battles | Unlocks ranks and features |
| **Aura** | Your fame | Roasts, battles, MVP, duels | Leaderboards, seasons, the aura glow |
| **Gems** | Money you spend | Season rewards, Gem Match, MVP | Barto's shop |

- **Stored on your account in Supabase:**
  - One `player_progress` row per person; you can only read your own, plus public ranks.
  - Points are added through a server function (`award`) with **daily caps and signed results only**. Editing the phone file does nothing.
- **Migration:** your current XP and Aura move to your account once (capped, so nobody imports 9,999,999).

### 5. Ranks and seasons
- **Original rank names:** Spark → Ember → Blade → Storm → Aura Knight → Void Walker → Null Legend.
- **Seasons:**
  - **Monthly seasons:** season Aura resets and lifetime Aura stays.
  - The top 3 per chat and top 100 overall get a badge plus a **Twin cosmetic**, which ties into the Twin customiser (accessories unlocked by rank).
- **Badges:** first MVP, 10 roast wins, trivia streak, and so on, shown on profiles.

### 6. Barto's shop
- **Spend Gems on:** Twin outfits and accessories, chat bubble themes, share-card frames, cutscene victory poses.
- **No real money.** Only earned Gems.
- **Rotating daily deals,** with Barto's lines ("Hrmm, ten percent off. Maybe five.").

### 7. Lounge, now safe
- **Kept:** synced YouTube/radio, push-to-talk and the listener count.
- **Safety tools:**
  - **Report** (goes to the Owner Console inbox), **mute** and **block**.
  - **Slow mode** when it's busy, and a new-account wait (5 minutes before you can talk).
- **Owner moderation:** remove a voice note, time someone out for 1h or 24h, or ban, from the Owner Console.
- **Signed messages**, so nobody can pretend to be someone else.

### 8. Profiles (Discover people in Messages)
- **What's shown:** @username, rank, badges, season Aura, a **live Twin preview**, mutual chats, and the button "Message" or "Play".

### 9. Cards
- **Share cards are kept** and get the new cast art.
- **Recap Reels** (Cinema) use the same share sheet.
- **In-chat cards are signed;** a forged card shows "⚠ not verified".

## Files
| Part | Today | Becomes |
|---|---|---|
| Arcade | `social/ArcadeCore.kt` (catalogue, net, hub), `ui/components/ArcadeDialog.kt`, `ArcadeScreen.kt`, `assets/arcade/*`, `data/GamePixFeed.kt` | `engine/arcade/*` (Catalogue, Match, Host) + `assets/arcade/` |
| Chat games | `social/ChatGames.kt` | `engine/arcade/chatgames/*` + a question bank in Engine Packs |
| Progress | `social/Progress.kt` (local XP), `ui/chat/AuraLedger.kt` (Aura) | `engine/social/Progress.kt` + Supabase `player_progress`, `award()` RPC, `seasons` |
| Lounge | `social/Lounge.kt`, `ui/components/HangoutLounge.kt`, `social/RealtimeRelay.kt` | `engine/social/lounge/*` + moderation (Ops) |
| Cards | `social/SocialTokens.kt`, `ShareCard.kt`, `ui/components/SocialCards.kt` | `engine/social/cards/*` (signed tokens) |
| Codex | `ui/components/CodexData.kt` | Settings → Help → About |

## Order
1. **Renames:** games, trivia, the "Ender Chest" card, together with the cast rename.
2. **Lounge safety:** report, mute, block, slow mode, owner time-outs. Small, and it protects people. **Suggested for v-2:2.**
3. **Progress on your account** (`player_progress`, `award()`, migration).
4. **Signed match results and cards** (shared signing with Siege).
5. **Arcade polish:** your GamePix id, search, favourites, recent, Data Saver.
6. **Ranks, seasons, badges, Barto's shop.**
7. **New games:** Glitch Dash, Bone Toss, Gem Match, `/wyr`, `/emoji`, `/duel`.

## Checks
- **Unit tests:**
  - The award caps hold; an unsigned or forged result is rejected; migration is capped.
  - The seeded match gives the same bot moves on two runs.
  - Season reset keeps lifetime Aura.
  - Renamed titles contain no old names.
- **Live tests:**
  - Reinstall and sign in: level and Aura come back.
  - Edit the local file: nothing changes.
  - In the Lounge, report a voice note and it appears in the Owner Console; a timed-out user can't talk.
  - Play Air Hockey pass-and-play, then rematch.
