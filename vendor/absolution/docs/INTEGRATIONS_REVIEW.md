# Free integrations review (/serious discussion, 3 Dec)

**Status: discussion only, nothing built.**

**Source:** the owner's screenshots of a Google AI list of "free, zero-key" integrations (16 screenshots).

**How each one was judged:**
1. Does it fit an engine we already designed?
2. Is it really free, with no card, and does it still work in 2026?
3. Does it work on Kenyan mobile networks?
4. What does it cost in APK size, battery and privacy?
5. Can it be done natively (Kotlin), which is lighter than a WebView library?

**Rule for everything adopted:**
- Load lazily: only when that feature is opened.
- Go through Core Net: allowlist, budgets, offline queue.
- Follow Data Saver.
- Show attribution where the licence asks for it.

## ✅ Adopt (best value)
| # | Integration | What it gives Absolution | Engine | Notes |
|---|---|---|---|---|
| 1 | **Open Trivia DB** | Thousands of free trivia questions for `/trivia` and the arcade Speed Trivia, **without spending Groq** | Arcade & Social | Free, no key; CC BY-SA, so show "Questions: Open Trivia DB". Removes the Minecraft questions. |
| 2 | **Open-Meteo** | Weather in the **7:30 morning briefing**, plus MAGIN-X weather answers | Planner, MAGIN-X | Free, no key, for non-commercial use. Uses the city only, never exact location. |
| 3 | **On-device translation** (Google ML Kit, natively instead of LibreTranslate) | "Translate" on any message, including Swahili ↔ English, **offline** | Chat | Free, about 30 MB per language, downloaded on demand. The public LibreTranslate now needs a key; MyMemory has daily limits. |
| 4 | **QR codes** (ZXing / ML Kit scanner) | Add a friend or join a room by scanning, fully offline | Identity, Social | Tiny. Pairs with Discover people. |
| 5 | **Fingerprint / face lock** (Android BiometricPrompt, natively instead of WebAuthn) | Lock the app, private chats or the Memory vault | Identity, Settings | Built into Android; no server. |
| 6 | **Lottie** (lottie-compose) | Animated stickers, level-up and MVP bursts, aura badges ("crispy hot", tiny files) | AbsoluteMagin | Small library; thousands of free animations. Use only the free ones whose licence allows it. |
| 7 | **Kenney + Quaternius 3D packs** (CC0) | Props, sets and arenas for cutscenes and Siege (towers, crates, cars, ruins), restyled to our blocky look | World, Cinema | CC0, so no credit needed. **Bundled in the app, not loaded live.** Only the pieces we use, to keep the APK small. |
| 8 | **three.js postprocessing** | Bloom, colour grade, vignette and impact flash for the Cinema "look" | Cinema | We already use three.js. On S/A tiers only (World Governor). |
| 9 | **nekos.best** (SFW anime reactions) | `/hug @user`, `/pat`, `/dance`, `/highfive` as animated reactions in chat | Media, Chat | No key. Use **nekos.best only**: waifu.pics has adult endpoints, so no. Verify rate limits before building. |
| 10 | **Watch / listen together** (our own Lounge sync, no Plyr/PeerJS needed) | Play a YouTube video or song in sync **inside any chat**, with floating reactions | Arcade & Social, Media | Reuses the Lounge "now playing" code that already works. |
| 11 | **Media3 Transformer** (natively instead of FFmpeg.wasm) | Trim videos, compress, make a GIF from a clip, extract audio, all on the phone | Media, Storage | Free Google library. FFmpeg.wasm is about 30 MB and slow on phones. |
| 12 | **Voice-note waveforms** (natively instead of WaveSurfer.js) | WhatsApp-style waveforms with tap-to-seek | Voice | Already in the Voice plan; it's drawn in Compose, so no WebView. |
| 13 | **Wikipedia REST** | MAGIN-X fact-check answers with a source, no key | MAGIN-X | Saves Groq calls. |

## 🟡 Later / maybe
| Integration | Why later |
|---|---|
| **MediaPipe face and hand tracking** | Great for an **"Aura selfie" camera**: Vael's crown or Nyxara's wings on your head, or a hand gesture that casts aura in AR battles. Models are a few MB, downloaded on demand. It's a new feature, so it comes after v-2:2. |
| **cannon-es physics** | Rattles falling apart, Ruckus explosions knocking things over, ragdoll defeats. Small (about 100 KB). Only once the World shared stage exists. |
| **NippleJS joystick** | Only if we add a free-roam mode (walking your Twin around the Siege world). |
| **Leaflet + OpenStreetMap** | "Share my location" pins in chat. Privacy first (we strip location by default), and the OSM tile servers don't allow heavy app use, so another free tile source is needed. |
| **Drawing together** (Excalidraw-style) | A light native doodle canvas synced over our relay. Excalidraw itself is heavy in a WebView, and tldraw needs a licence or watermark. |
| **Phaser.js** | It could speed up building the new arcade games (Glitch Dash, Bone Toss, Gem Match) but adds about 1 MB. Our own canvas kit (160 KB) may be enough. |
| **PeerJS / Trystero (phone-to-phone)** | Only as a **speed boost for live games** (Air Hockey latency), with fallback to our relay. Many mobile networks (shared IPs) block direct phone-to-phone links unless there's a relay (TURN) server, and free ones are rare. **Not for chat.** |
| **Voice/video calls** | A big feature. Needs a TURN relay to work on mobile data. Possible later via self-hosting or a free tier; it gets its own plan. |
| **Jikan** (anime data), **DictionaryAPI.dev** | Nice for MAGIN-X ("what anime is like X", "define Y"). Low priority. |

## ❌ No (and why)
| Integration | Reason |
|---|---|
| **Babylon.js / PlayCanvas** | They'd mean **rewriting the whole 3D world** (mobs.js alone is about 4,000 lines on three.js). three.js + postprocessing gives the same "console" look. |
| **Jitsi Meet (meet.jit.si) embedded** | **Embedded calls on the free public server disconnect after 5 minutes** (since 2023), and since 9 Oct 2026 meetings there are capped at 95 minutes. Jitsi's own embedding service (JaaS) is free only up to 25 users a month. |
| **ntfy.sh** | Public topics can be read by anyone who guesses the name. **Firebase Cloud Messaging is free and native** and is already in the Ops plan. Reminders use exact alarms, not push. |
| **Pintura** | **Paid** commercial licence. A native crop/filter/draw/text editor instead (Media). |
| **CamanJS** | Abandoned. Native filters instead. |
| **FFmpeg.wasm, RecordRTC** | Too big and slow; Media3 Transformer and the phone's own recorder do the same natively. |
| **"Free AI" proxies** (DevToolBox, Requesty free models) | Unknown companies would see users' chats. We already have Groq, NVIDIA, Pollinations, offline Transformers.js and the Android voices. |
| **LibreTranslate public server** | Now needs a paid key. ML Kit on-device translation instead. |
| **Quotable / ZenQuotes** | Unreliable or need attribution, and MAGIN-X's strange advice is better than generic quotes. |
| **waifu.pics** | Has adult endpoints. nekos.best instead. |
| **FreeToGame** | PC games; useless on a phone. |
| **CoinGecko** | Crypto tickers don't fit the app. (Only if you want a crypto card in MAGIN-X.) |
| **model-viewer** | We already have three.js. |
| **Web Share / Vibrate / Wake Lock / Web Crypto** | Already done **natively** (Android share sheet, haptics, keep-screen-on, Keystore and AES-GCM in the Chat E2E plan). The native versions are stronger than WebView ones. |
| **webConnect.js / MiroTalk P2P** | Need our own server to be reliable; same problem as calls. |

## Reality check on "no hard cap on integrations"
- **True, technically.** But every integration adds APK size, permissions, battery use, privacy risk and one more thing that can break when its owner changes the rules (Tenor died in June 2026; Jitsi added limits).
- **Our safety net:** everything goes through **Core Net** (allowlist + budgets + offline fallback) and **Ops remote switches**, so a broken or changed service can be **turned off remotely** without an app update.

## Proposed placement
- **v-2:2: unchanged.** Too big already; no new integrations.
- **v-2:4 "Free power pack":** Open Trivia DB, Open-Meteo briefing, ML Kit translate, QR add-friend, biometric lock, Lottie stickers, nekos.best reactions, Wikipedia facts.
- **Then:**
  - with the World/Cinema work: Kenney/Quaternius props, postprocessing, watch-together;
  - with the Media work: Media3 Transformer editor, waveforms;
  - later: MediaPipe Aura selfie, physics.
