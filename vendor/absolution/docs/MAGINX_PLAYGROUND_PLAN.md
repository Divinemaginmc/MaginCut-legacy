# MAGIN X: AI playground side app (plan, 3 Dec)

**Status: plan only, nothing built.** This is a separate side app, not part of the main Absolution build.

## What it is
- **The idea:** a pro AI playground on your phone.
  - Pick any of the advanced free models.
  - Tune them, compare them side by side, and see the speed and the thinking.
  - Make images and voice, and save everything.
- **Look:** the same calm graphite look as the new MAGIN-X screen (v-2:5).
- **Name:** MAGIN X, by Absolute Magin.

## How it sits next to Absolution (recommended)
- **Same repo, separate app:**
  - a new Gradle module `:maginx` with its own app id `com.absolute.maginx`
  - its own icon, version line ("MAGIN X v-1:0") and APK (`MAGIN-X-build-N.apk`)
  - it never touches Absolution's build or releases
- **Shared brain:** a new library module `:magin-core`, moved out of `app/`:
  - `MaginOnlineCore` (provider racing and streaming)
  - `NetGuard` (budgets)
  - `MaginThreads` and `MaginThreadSession` (saved chats)
  - `MaginXBlocks` (markdown)
  - the MAGIN-X UI kit
  - Both apps use this module, so an improvement in one helps both.
- **Gateway:** `magin-gateway`, a Supabase Edge Function or Vercel function.
  - It holds the keyed providers (Groq, NVIDIA), so keys never ship inside the APK.
  - It does per-device quotas, a live model list (remote switch) and usage stats for the Owner Console.
  - The keyless providers (Kilo, LLM7, Pollinations) are called straight from the phone. They limit by IP, so each phone gets its own share.
- **Bring your own key (optional):** power users paste their own Groq, NVIDIA, OpenRouter or Gemini key.
  - It's stored encrypted on the phone and used directly, with no shared limits.

## Features by phase
**P0 Setup (first build)**
- Modules, branding, splash, the CI job for the second APK, and the gateway with quotas.

**P1 Playground chat**
- **Model picker:** grouped as ⚡ Fast · 🧠 Reasoning · 👁 Vision · 💻 Code, with a provider badge and a live "up / busy" status.
- **Settings panel:**
  - system prompt, temperature, top-p, max tokens and stop words
  - JSON mode and a reasoning on/off switch
- **Live stats on every answer:** time to first token, tokens per second, token count and the model that answered.
- **Thinking view:** the reasoning trace in a collapsible block (DeepSeek-R1, Qwen, Nemotron style).
- **Saved chats:** threads (from v-2:5), with Regenerate, "Retry with another model", copy code and rendered markdown.

**P2 Compare and Arena**
- **Compare:** 2–4 models answer the same prompt in parallel columns, with stats.
- **Blind Arena:** two hidden models answer and you vote. The names show after the vote.
  - This feeds a personal leaderboard and a global one in Supabase.

**P3 Media studio**
- **Vision:** add a photo, screenshot or video frames, and ask about it.
- **Image generation:** Pollinations FLUX and NVIDIA image models, with style presets, a size option, a seed and Save.
- **Voice:**
  - mic in
  - spoken answers (Groq Orpheus, Edge TTS)
  - Talk mode

**P4 Builder tools**
- **Prompt library:** presets and favourites, and `{variables}` in prompts.
- **Structured output tester:** paste a JSON schema and check that the model's reply matches it.
- **Tool calling sandbox:** fake tools and a call log.
- **"Get code":** the current settings as curl, Kotlin, JS or Python.
- **Export and share:** a chat as Markdown or as an image card.

**P5 Extras (later)**
- web-search agent mode
- PDF / file questions
- usage dashboard in the Owner Console
- home-screen widget "Ask MAGIN X"

## Models (all free; limits must be re-checked when building, they change often)
| Source | Kind | Notes |
| --- | --- | --- |
| Kilo Gateway, LLM7 | many free chat models, keyless | already used by MAGIN-X; limit by IP |
| Pollinations | text, image, voice | keyless tier plus our small key |
| NVIDIA NIM | big open models (DeepSeek, Llama, Qwen, Nemotron, vision) | free key, about 40 requests/min; via the gateway |
| Groq | the fastest inference | **from 14 Dec the free plan is 10 requests/min and 100 requests/day per org**, so it can't be the shared default; via the gateway or your own key |
| OpenRouter / Gemini free tiers | extra big models | only with your own key |

## Option: Puter.js as the "advanced models" engine (researched 3 Dec)
- **What Puter.js gives us:**
  - `puter.ai.chat()`: 500+ models (OpenAI, Claude, Gemini, Grok, Mistral, OpenRouter…).
  - Chat options: stream, temperature, max_tokens, reasoning_effort/thinking, tools + toolChoice, outputFormat (JSON schema), stopSequences, provider pin, AbortSignal.
  - Model lists: `puter.ai.listModels()` and `listModelProviders()`.
- **User-Pays model:**
  - Each user signs in with their own Puter account and spends their own free monthly allowance.
  - When it runs out, Puter asks the user to upgrade.
  - The developer pays $0 and needs no keys or server.
  - **It is not unlimited for users.**
- **It's JavaScript only:**
  - Android needs a hidden bridge WebView: a local HTML page loads `js.puter.com/v2/` and passes streamed chunks to Kotlin through a JavascriptInterface.
  - A web app (Vercel) uses it directly.
- **Sign-in:**
  - `puter.auth.signIn()` is a website popup (window.open).
  - In a WebView we must host the popup ourselves (onCreateWindow + a child WebView, shared CookieManager).
  - Google login may refuse WebViews, so users would sign in with a Puter email or username.
  - Must be tested on a real phone; other open-source apps (FoodLens, TriMind) report the same blocker.
- **Fit:**
  - **MAGIN X:** a "Pro lane" (sign in with Puter: GPT, Claude, Gemini, Grok, reasoning, tools, JSON).
  - Plus our "Free lane" (Kilo, LLM7, Pollinations, no sign-in) and bring-your-own-key.
  - With Puter, the keyed gateway becomes optional, so P0 gets smaller.
- **Absolution (later):** an optional "Pro brain" source; never required.
- **Risks:**
  - third-party dependency
  - prompts go to Puter
  - the SDK loads from a CDN at runtime
  - the allowance size can change

## Owner decisions and new keys (3 Dec)
- **Puter.js is owner only:** a hidden "Owner lane" in MAGIN X, never offered to normal users.
- **New keyed providers** (keys in `.env.example`; to be served via the gateway so they never ship in the APK):

| Provider | Base URL | Free models | Free limit |
| --- | --- | --- | --- |
| Runcrate | `https://api.runcrate.ai/v1` | DeepSeek V4.1 Flash, GLM 5.3, GLM 5.3 Flash, gpt-oss 120B, Qwen3.8 Flash | weekly allowance, resets Monday, size not published; keep Extra usage OFF so it never charges |
| Plugsky | `https://api.plugsky.com/v1` | plugsky-micro, plugsky-lite (vision) | 100 requests + 50K tokens/day, 1 at a time, 2K output |
| JSON2Video | `https://api.json2video.com/v2/movies` (x-api-key) | video render from JSON (scenes, text, images, voice-over, subtitles) | 600 one-time credits = 10 min total, ≤60 s per video, watermark, non-commercial |

- **Where they fit:**
  - Runcrate becomes the main "advanced free" lane: big reasoning models with 1M context.
  - Plugsky is a small fast backup and a vision backup.
  - JSON2Video powers a "🎬 Make a video" tool in MAGIN X: the AI writes the script, then JSON2Video renders it.
    - Owner only, until a paid plan exists, because the free credits are tiny and one-time.

## Owner's fallback spec (3 Dec, 19:30), checked and adapted
**Chat chain (in this order; a small badge under each reply shows who answered; the model/gateway can be picked manually in settings):**
1. **Gemini** (Google AI Studio key)
   - Only the free models: `gemini-3.8-flash`, then `gemini-3.5-flash-lite`, then `gemini-4-hydrogen`.
   - The owner's "activate billing" error comes from picking a paid model: Pro, Gemini 4 Argon/Carbon, or the Nano Banana image models.
   - **Google Search grounding is NOT free on Gemini 3.x/4 text models**, so "Live search" uses the fallback below.
2. **GrexLabs**
   - `https://api.grexlabs.in/v1/chat/completions`, keyless, using only `:free` / `auto:free` models (21 open-weight models).
   - `gpt-4o-mini` anonymously **no longer works** (closed models now return 401).
3. **g4f.dev (GPT4Free):** unofficial relay of other vendors' models; its `/v1` now needs a key; may break or log prompts.
   - **Owner-only / experimental**, never the default for users.
4. **Pollinations text** (our key), then the existing keyless Kilo / LLM7 / Runcrate / Plugsky.

**Images:**
- Pollinations (our key, `nologo`, seed) first; Cloudflare FLUX (once a key exists) second; g4f `flux` as an owner-only last try.
- Aspect buttons 1:1 / 16:9 / 9:16, Regenerate, one-tap Download (Android MediaStore).

**Media tab:** a toggle between AI Generate and Web Search.
- Web Search uses **Openverse** (`api.openverse.org/v1/images/`): no key; 20 requests/min, 200/day, 20 results per page; show the licence and attribution.

**Sound & Voice tab:**
- Openverse audio search (`/v1/audio/`: Freesound, Jamendo, Wikimedia), with an inline player.
- **Speak** on every answer, with backups in this order: Pollinations audio (voice nova), then VoiceAct (3,000 characters/month free), then Groq Orpheus / Edge TTS, then Android TextToSpeech.

**Design:** dark, thumb-friendly; fast loading states; Retry buttons; local chat history.
- Android uses Room/DataStore instead of localStorage.

**Main app too:** add Gemini free, GrexLabs `:free`, Runcrate and Openverse into `MaginOnlineCore` and the media pickers. This happens after MAGIN X P1, as an Absolution minor release.

**Paid / owner-only premium studio:**
- Kie.ai (80 test credits)
- WaveSpeedAI ($1 trial if eligible; Bronze = 5 per minute)
- fal.ai ($0 balance; 15 free daily Sandbox generations on its website only)
- JSON2Video (600 credits)

## Safety and rules
- No keys in the APK, and none in commit messages.
- Per-device daily quotas on the gateway.
- Report button for bad outputs (reports go to the Owner Console).
- Image prompts pass the providers' safety filters.
- Chats stay on the phone unless cloud backup is switched on.

## What's needed from the owner
1. Platform: Android app (recommended), web app on Vercel, or both.
2. Who uses it: just you, friends, or public. This sets quotas and whether Play Store rules apply.
3. Allow bring-your-own-key: yes or no.
4. Name: "MAGIN X" (recommended "MAGIN X Lab", so it isn't confused with MAGIN-X inside Absolution).
5. Sign-in: none, or the same account as Absolution (needed for the global Arena leaderboard and cloud backup).
6. Go for P0 + P1 as the first build.

---

## ChatGPT-style UI build — v-1:0 (3 Dec, "plan and begin build right away")

Module `:maginx` (appId `com.absolute.maginx`, label "MAGIN X v-1:0"). Copies ChatGPT's **layout, flows and
features** from the owner's screenshots, with **our own name and orb logo** (no OpenAI name or logo).

| Screen | What's built |
|---|---|
| Splash → Welcome | Black splash with the orb; Get started / Log in or sign up (asks your name) / Skip; legal line |
| Home | ☰ pill · centre **✦ Personality pill** (replaces "Get Plus") · new-chat icon; "What's on your mind?" + 3 emoji suggestions per personality |
| Composer | ＋ · "Ask MAGIN X" · mic (dictation) · blue voice button → send ↑ when typing → stop ■ while streaming; personality chip + Search / Image / Think-longer chips |
| ＋ sheet | Camera · Photos · Files tiles; Create image, Web search, Think longer, Personality |
| Answers | Streaming Markdown (headings, lists, tables, code with Copy), folded "Reasoned" panel, source chips, Copy / Read aloud / 👍 / 👎 / Regenerate / Share, engine badge + seconds, Retry on failure |
| Drawer | Search chats · Images · Library · Customize · Projects · Explore · Plugins · Remote (Soon) · Scheduled (Soon) · project list · chats (long-press: Rename / Pin / Move to project / Delete) · avatar → Settings · blue **Chat** button |
| Images | Generated result + Download / Regenerate / Share · Trending / Templates grid (live previews) · "Describe an image" composer · 1:1 / 16:9 / 9:16 · My images |
| Library | Suggested / Favorites / All grid of images and files; long-press: favourite, ask about it, share, delete |
| Customize | Plugins · Memory · Personality · Custom instructions · Connect |
| Plugins | Store page: Web Search, Image Creator, Voice Replies, Memory, Think Longer (toggle) + Dictation, File Reader, Vision (built in) |
| Projects | Emoji + name + instructions applied to every chat in the project; new chat in project |
| Memory | "Remember that…" saves automatically ("Memory updated"), manual add/delete/clear, on/off |
| Settings | Profile, personalization, AI engine, think longer, read aloud, delete all chats, about |
| Voice mode | Big pulsing orb; tap → talk → answer read aloud → tap to reply |

**Personalities:** MAGIN X (default) · Mentor (strange-but-wise sensei) · Roast (savage, never cruel) · Psychology
(CBT-style listener + crisis safety line + "not therapy" disclaimer) · Learning (tutor + mini-quiz) · Web Search
(always searches, cites [n]) · Coder · Storyteller. Switch from the top pill, the composer chip, ＋ sheet, Explore,
or set the default in Customize → Personality. Each has its own prompt, temperature and starter ideas.

**Engines (Auto, in order):** Gemini (free Flash models, needs GEMINI key) → GrexLabs `auto:free` (keyless) →
Runcrate (free models) → Groq → OpenRouter `:free` (user key) → Kilo (keyless) → LLM7 (keyless) → Plugsky →
Pollinations (keyless). A failing engine is skipped for 45 s. The user can pin one in Connect and paste their own keys
(stored only on the phone). Paid/premium keys (fal, Kie, WaveSpeed, JSON2Video, VoiceAct) are **excluded from this
APK** by the secrets ignore list.
**Search:** DuckDuckGo Instant Answers + Wikipedia (keyless), injected as numbered sources.
**Images:** Pollinations FLUX (our key → public endpoint). **Voice:** Android speech recognizer + Android TTS.
**Storage:** chats are JSON files in app storage; projects, memories and settings in preferences; images and files in app folders.

**CI:** `MAGIN X - test, build, sign, publish` runs after the Absolution APK is published, with `continue-on-error`.
It publishes `MAGINX-build-N.apk` into the same `apk-build-N` release.

**Next (v-1:1+):** Remote and Scheduled tasks, Compare/Arena (P2), Openverse media and audio tab (P3), cloud sync of
chats (Supabase), real Google sign-in, voice waveform, Gemini Live voice, share chat link, shared `:magin-core` with Absolution.

## Planned (awaiting "Go"): Core identity, Pledge, Frag Crew, chat backup

**Core identity (always loaded, hard-coded, cannot be deleted from the phone)**
- New `ai/CoreIdentity.kt`: creator line ("Created by Absolute Magin. Engineered to perfection."), the 7-point MAGIN X
  Pledge, a per-personality professional standard (Psychology fully serious: no jokes, sarcasm or emoji, safety check
  every reply), and the rule order Safety > Truth > Pledge > Playbook > User style.
- Built-in memory "Frag Crew": Fragsspeed = Emmanuel, Fragstrenght = Rolent, Fragstrenght Fragspeed = true name
  Unknown (never invented). Alias matching for spellings; "What would X do?" and "answer like X" supported.
- `PromptBuilder.system()` prepends the CoreIdentity block before `persona.prompt`. Unit tests check that the creator
  and crew are present in every persona and that the third member's name is never filled in.
- Source text: `docs/maginx_knowledge/00_CORE_IDENTITY.md` (also on the owner's Google Drive).

**Chat backup (chats are text + images + video files under filesDir/threads, images, library, photos)**
1. Automatic: turn on Android Auto Backup (`allowBackup=true` + `data_extraction_rules.xml`/`backup_rules.xml`
   including threads/, memories, projects and settings). Google backs it up to the user's own Google Drive (about once a
   day on Wi-Fi while charging, 25 MB per app, free, no login and no keys in the app) and restores it on reinstall or a
   new phone. Large media is excluded from the automatic backup to stay under 25 MB.
2. Manual: Settings → "Back up chats now" makes one `.zip` (chats JSON + images + videos) and opens Android's Save
   dialog, so the user can choose Google Drive, Dropbox or the phone. "Restore from backup" picks the zip and merges it.
   Optional reminder: "Last backup: 3 days ago".
3. Later (optional): one-tap Google sign-in to sync to Drive automatically. Needs a Google Cloud OAuth client and the
   release-key SHA-1, so this comes after the release keystore exists.

## v-1:1 build ("Go", 4 Dec): what shipped
- **Brain:** `ai/Core.kt` (creator "Absolute Magin · Engineered to perfection", the 7-point Pledge, per-personality
  standard, Frag Crew built-in memory, safety override) is prepended to every system prompt. The default MAGIN X is
  now a fun, warm "AI bestie" with a dynamic personality: "be a pirate / talk like Shakespeare / act like Fragsspeed"
  switches the vibe for the whole chat (🎭 chip above the composer; tap ✕ or say "be normal" to stop).
- **Personalities:** Roast → **Roast Mentor** (ROAST → TURN → WISDOM → MOVE) with a Mild / Spicy / Savage heat picker;
  Psychology rewritten as fully serious with the counselling loop, techniques and Kenyan crisis lines.
- **Knowledge packs:** `assets/knowledge/{psychology,roast}.md`; `ai/Knowledge.kt` picks the 2 most relevant sections
  per message (retrieval, not training).
- **Safety:** crisis words (English + Swahili) force the safety override in every personality and show a help card
  with tap-to-dial 999 / 1199 / Befrienders.
- **Automatic memory:** name, "call me", age, city, from, favourites, birthday, occupation.
- **Engines:** parallel racing (next engine starts after 6 s without a token or on failure; first token wins;
  25 s first-token limit, 60 s in Think longer; 150 s total). Connect → **Test all engines** shows ✅/❌ and speed.
- **Images:** 60 templates in Trending / Templates / Styles, every tile has a gradient + emoji fallback, previews bundled
  by CI (`tools/maginx_previews.py`, step "MAGIN X - template previews") and filled on the phone one at a time;
  template sheet with editable prompt, 4 aspect ratios and Create. Image generation: 90 s timeout, one retry.
- **Fixes:** the Image chip turns off after sending and Search returns to the default; the fake "Log in" button is removed.
- **Backup:** Android Auto Backup on (chats + settings to the user's Google account); Settings → Backup → "Back up chats
  now" (.zip to Drive / Dropbox / phone) and "Restore from backup".
- **Crash log:** the last crash is saved and shown once in Settings with "copy report".
