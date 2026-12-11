# Memes and GIFs: plan (v-2:2)

**Status: plan only, nothing built yet.**

## Goal
- Memes and GIFs that always load.
- Plenty of them, and they move.
- What you tap is exactly what gets sent.
- MAGIN-X can always see them.
- No Reddit.

## Why it's broken today
1. **Reddit blocks the app.**
   - Every feed comes from Reddit, either directly or through meme-api.com, which is just a copy of Reddit.
   - Reddit limits apps that aren't logged in, so most requests return nothing.
   - After 3 empty batches the picker says "You've reached the end", and you only ever see about 5 memes.
2. **You see one picture, the app sends another.**
   - The picker shows Reddit's small preview, but tapping sends the *original* link (`send(meme.url)` in `MessagesScreen.kt`).
   - That original is often huge, expired or blocked, so the bubble is blank.
   - MAGIN-X then fetches the same dead link and says "Couldn't load the image".
3. **Tenor can't be the backup.** Its GIF API was shut down on 30 June 2026.

## New sources (all free)

| Source | What it gives | Key? | Rules we must follow |
| --- | --- | --- | --- |
| **KLIPY** (main) | Trending and search for GIFs, memes and stickers, plus categories | Free key. Test key: 100 calls an hour. Unlimited key is free on request. | Calls come from the phone. Media loads from KLIPY's servers, no copies. The search box says "Search KLIPY". |
| **GIPHY** (backup) | Trending and search for GIFs and stickers | Free beta key: 100 calls an hour, 1,000 a day. The unlimited key is paid. | Calls come from the phone. Media loads from GIPHY's servers. Show "Powered by GIPHY". |
| **Imgflip** | About 100 classic meme templates | No key | Images come from `i.imgflip.com`. |
| **Openverse and Wikimedia Commons** | Free-licence images and GIFs, used as a search fallback | No key | Small limits without a key, so they're only a fallback. |
| **Absolution library** (our Supabase) | "Hot in Absolution": what people here actually send | n/a | Stores links and KLIPY ids only, never copies of KLIPY or GIPHY files. |

**Removed completely:** the Reddit fetches, meme-api.com, the "Reddit's being mid" excuse, and Tenor. Old messages with Reddit links still show as pictures where they still load.

**Categories:**
- Trending (KLIPY GIFs and memes)
- Hot in Absolution (our library)
- Classics (Imgflip)
- Gaming, Anime, Reactions and Dank (KLIPY searches)
- Stickers (KLIPY / GIPHY)

## Steps

### 1. Send what you saw
- Tapping sends the exact image that was on screen:
  - For KLIPY or GIPHY items, their stable media link, at a size that fits the bubble.
  - For other sources, if the link isn't on a known stable server, the app uploads the copy it already loaded to our Supabase storage (`chat-media` bucket) and sends that link.
- The bubble never stays a dark box. If an image fails, it shows a "tap to retry" placeholder with the meme's title.
- **MAGIN-X:**
  - Reads the same image, from the phone's cache first.
  - Also gets the meme's title, so it can still react if the picture fails.
  - Never blames a source.

### 2. Remove Reddit
- Delete the Reddit and meme-api code in `data/MemeFeed.kt`.
- Delete the Reddit-only rules in `ui/chat/ChatNeonKit.kt` and `ai/magin/MaginVision.kt`.
- Keep showing old messages.

### 3. New feed engine
- One `MemeSource` interface, with KLIPY, GIPHY, Imgflip, Openverse, Wikimedia and Library behind it.
- **Order:** KLIPY first. If KLIPY fails or hits its limit, the app switches to GIPHY on its own, then to the no-key sources.
- **Paging:** each source keeps its own page or offset. "The end" only shows when *every* source has run out, not after 3 empty tries.
- **Fast first screen:**
  - The last screen of each category is saved on the phone and appears instantly, with fresh items streaming in.
  - Pages are cached for 30 minutes to save calls. 100 calls an hour is shared by every user, so this matters until KLIPY grants the unlimited key.
- **Search:** debounced, KLIPY first, then GIPHY, then our library, then Openverse and Wikimedia.
- **Safety:**
  - Strictest content filter on every source.
  - KLIPY ads switched off.
  - Only known media servers are accepted.

### 4. GIFs that move, light on the phone
- The grid uses KLIPY and GIPHY's small preview versions and only animates the tiles you can see.
- The chat bubble plays the GIF.
- MAGIN-X reads GIFs as a frame strip (this already exists).

### 5. Absolution library ("Hot in Absolution")
- **Storage:** a Supabase table `meme_library` with link, preview, type, tags, source, size and send count.
- **Filled by:** every meme someone sends, plus the Imgflip classics as a starting set.
- **Owner Console:** pin or hide items (owner passphrase).

### 6. Self-check, so you don't have to tell me
- **Unit tests:**
  - Reading each source's response, using saved sample replies.
  - The fallback order.
  - The rule that "the end" waits for every source.
  - The allowed-server list.
- **Daily GitHub check:** calls each source once and fails loudly if one breaks, so I'd see it before you do.
- **Landmarks:** a `⚑ LANDMARK` tag on each entry point, and `docs/LANDMARKS.md` updated.

## What I need from you before building
1. **KLIPY key:**
   - Sign in at partner.klipy.com → API Keys → create an app (Android).
   - Keep ads **off**.
   - Request **Production access**. It's free and removes the 100 calls an hour limit.
2. **GIPHY key:**
   - Sign in at developers.giphy.com → Create an API Key (choose API, Android).
   - The free beta key is enough as a backup.
3. Paste both keys in chat, like the Groq key. They go in `.env.example` and the build, never in commit messages.

**Without the keys:** the plan still works with Imgflip, Openverse, Wikimedia and our library, but with far fewer trending GIFs.
