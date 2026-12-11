# MAGIN X: free integrations, wave 2 (v-1:3)

The owner's list (4 Dec 2026) had 100 app integrations, 100 Android libraries and some free storage providers.
The rule for this wave: **free, open source or open data, no API key, no credit card, no complex verification.**
Everything below runs on the phone, straight from the free public API. No MAGIN X server sits in between.

Every plugin switches on by itself when a message needs it (see `MoreTools.detect`, unit-tested in
`MaginXLogicTest.moreToolsDetectTheRightPlugin`). Each one can be turned off in **Plugins**. CI checks every service
on every build (`tools/maginx_probe.py`, under the "more plugins" annotation).

MAGIN X now has **56 live plugins**: 17 from builds 176/177 plus the 39 below.

## ✅ Built in v-1:3

| Category | Plugin | Free source | Try |
|---|---|---|---|
| Games & fun | Pokédex (stats, evolutions, official art) | PokéAPI | "Pokemon Gengar" |
| | Trivia quiz (one question at a time, keeps score) | Open Trivia DB | "Quiz me on anime trivia" |
| | Jokes (safe mode) | JokeAPI | "Tell me a programming joke" |
| | Quotes | ZenQuotes | "Motivational quote" |
| | Free games right now + best free-to-play | GamerPower, FreeToGame | "Free games on Epic right now" |
| | Game deals (cheapest price, lowest ever) | CheapShark | "Cheapest price for Elden Ring on PC" |
| | Chess (daily puzzle, player ratings) | Lichess, Chess.com public API | "Daily chess puzzle" |
| | D&D 5e (spells, monsters, classes) | D&D 5e SRD API | "D&D spell fireball" |
| | **Meme maker**: real captioned meme images | Memegen | "Make a meme about Monday mornings" |
| Music, TV & anime | Anime charts (trending, this season, top, upcoming) | AniList GraphQL | "Trending anime this season" |
| | TV shows (next/last episode, schedule) | TVMaze | "When is the next episode of The Boys?" |
| | Music (who sings it, albums, previews, covers) | iTunes Search | "Latest album by Taylor Swift" |
| | Video links (title, channel, thumbnail) | YouTube/TikTok oEmbed, noembed | paste a YouTube link |
| Learning & science | Free e-books (70,000+ public domain) | Project Gutenberg (Gutendex) | "Free ebook of Pride and Prejudice" |
| | Research papers | arXiv | "Research papers on large language models" |
| | Citations from a DOI | Crossref | "Cite 10.1038/nature14539" |
| | Astronomy picture of the day | NASA APOD (API, falls back to NASA's page) | "Astronomy picture of the day" |
| | Rocket launches | Launch Library 2 | "Next SpaceX launch" |
| | Exact calculator, units, derivatives | math.js | "Calculate 2^64 / 7", "15% of 2400" |
| Writing tools | Grammar check (30+ languages) | LanguageTool | "Check grammar: …" |
| | Translator (second opinion) | MyMemory | "Translate good morning to Japanese" |
| | Rhymes & synonyms (raps, roasts) | Datamuse | "Words that rhyme with fire" |
| World & places | Countries (bundled table, works offline, plus live population) | world-countries data (ODbL), World Bank | "Capital of Japan" |
| | World clock, sunrise/sunset | Open-Meteo | "What time is it in Tokyo?" |
| | Earthquakes | USGS | "Recent earthquakes in Japan" |
| | Places + map link | OpenStreetMap Nominatim | "Coordinates of the Eiffel Tower" |
| | Distance & driving route | OSRM + OpenStreetMap | "Distance from Osaka to Tokyo" |
| Food & fitness | Recipes + cocktails (with photos) | TheMealDB, TheCocktailDB | "Recipe for chicken teriyaki" |
| | Nutrition facts / barcodes | Open Food Facts (search-a-licious, old search as fallback) | "Calories in Nutella" |
| | Workouts by muscle | wger | "Exercises for chest" |
| Faith | Quran (ayah or short surah, Arabic + Sahih Intl.) | Al Quran Cloud | "Quran 2:255", "Surah Ikhlas" |
| | Bible (verse or psalm, WEB) | bible-api.com | "John 3:16", "Psalm 23" |
| | Prayer times + Hijri date | Aladhan | "Prayer times in Istanbul" |
| Developer tools | DNS lookup (A, MX, TXT, DMARC…) | Cloudflare DNS-over-HTTPS | "DNS records for github.com" |
| | IP lookup + open ports | GeoJS, Shodan InternetDB | "What's my IP?" |
| | **QR codes** drawn in the chat | QRServer | "Make a QR code for https://…" |
| | **Charts** drawn in the chat | QuickChart | "Bar chart of sales: Jan 10, Feb 14, Mar 9" |
| | **Avatars** | DiceBear, RoboHash | "Make an avatar for Magin" |
| Live data | Bitcoin fees, block height, mempool | mempool.space | "Bitcoin fees right now" |

**Images in answers:** plugins that produce a picture (memes, QR codes, charts, avatars, APOD, Pokémon art, recipe
photos, album covers) make the model write `![alt](https://…)` on its own line. The chat now draws these inline.
Tap one to open it full size. Voice replies skip image links.

## 🔌 Your own AI router: 9Router

[9Router](https://github.com/decolua/9router) is a free, open-source, OpenAI-compatible router (40+ providers,
auto-fallback). MAGIN X can use it as an engine:

1. Start 9Router (`npx 9router` in Termux on the phone, or on a PC). Dashboard: `http://127.0.0.1:20128/dashboard`.
2. **Change the dashboard password** (default `123456`), connect at least one provider, then
   API Keys → Create Key → name it `MAGIN X`.
3. MAGIN X → Settings → Connect → **9Router** → address `http://127.0.0.1:20128/v1` (same phone) or the PC's
   Tailscale `https://….ts.net` address → paste the key → **Find models** → tap a model → Save.
4. Once set up it answers first in Auto (the free engines stay as fallback), or pin it under Engine.

Address, key and model live only on the phone. Plain `http://` is allowed only for 127.0.0.1, localhost,
10.0.2.2 and `*.ts.net`; everything else stays HTTPS-only.

## ⏸️ Not built, and why

| From the list | Why not (yet) |
|---|---|
| AI/voice APIs that need a key (OpenAI, ElevenLabs, Deepgram, AssemblyAI, Replicate, Stability…) | They need an account and a key, and most are paid. A key in an APK is public. These wait for the edge proxy (keys stay on the server). |
| Spotify / YouTube Data / TMDB / Twitch / Discord APIs | They need OAuth or a developer key. iTunes, oEmbed, TVMaze and AniList cover the same questions with no key. |
| Google Maps / Mapbox / HERE | They need a key and billing. OpenStreetMap (Nominatim + OSRM) is used instead. |
| Finance APIs (Alpha Vantage, Finnhub, Polygon…) | They need a key. Crypto (CoinGecko), currency and Bitcoin network data are keyless and already live. |
| Firebase / Supabase / Appwrite as new backends | MAGIN X already has a backend (Supabase: login, chat sync, HD images). A second one adds risk and nothing new. |
| Free storage providers (extra cloud buckets) | Chats already sync to Supabase. Drive/Dropbox export is still waiting on your decision about tool calling and Drive. |
| Heavy on-device libraries (TensorFlow Lite, ML Kit models, Vosk, Whisper.cpp, MediaPipe) | Each adds 20–150 MB to a 22 MB app. They come back as optional downloads if a feature really needs offline AI. |
| ExoPlayer/Media3, Lottie, Room, WorkManager, other UI libraries | They aren't integrations. They get added when a feature needs them (Coil and OkHttp are already used). |
| Anything with "free tier, card required" | This wave rules them out. |

Nominatim (OpenStreetMap) allows at most 1 request per second per app. MAGIN X sends one only when a message asks
about a place, and identifies itself in the User-Agent, as the usage policy requires.

REST Countries retired its free v3.1 API in 2026; the new version needs a key. So country facts now come from a
62 KB table bundled in the app (`maginx/src/main/resources/maginx/countries.tsv`). The data is from
[world-countries](https://github.com/mledoze/countries) by Mohammed Le Doze, under the ODbL 1.0 licence. Population
comes live from the World Bank API, which needs no key.
