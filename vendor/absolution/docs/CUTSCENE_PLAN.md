# 🎬 SIEGE CINEMA: plan (local only, nothing pushed)

> **REMOVED in v-2:7 (5 Dec 2026).** Minecraft mode (3D mobs, Siege, AR battle, cutscenes, cheat codes, World Director) was taken out of Absolution completely. This plan is kept only as history; nothing in it is built or planned any more.

Your ask: during a battle the chat disappears and a full 3D 9:16 cutscene plays. Examples:
Entity 303 hunts down and kills the Skeleton; a villain beats up your Player Twin when your HP drops.
The mobs actually talk, using Groq voices up to the free limit. Much better lip-sync.
Thousands of different cutscenes, with big moments plus lots of cutscenes for the mobs.

Your picks: **lip-sync** · **real-time 3D in the app** (no video files) · **big moments plus many mob cutscenes**.

Mockups to judge: `previews/cinema/` (images 1–6, listed at the end).

---

## 1. How a cutscene plays (the same flow every time)

| t | What you see |
|---|---|
| 0.00 s | The trigger fires (for example, Entity 303 enrages). The chat bubbles **dissolve into pixels**, and the composer and HUD slide away. |
| 0.30 s | Black letterbox bars slide in. The 3D WebView goes full-screen and opaque. |
| 0.30–0.6 s | **Establishing shot** of a real 3D set, not the chat screen. |
| 0.6 s → end | 3–5 shots cut to the action and the voice. Every line is spoken by Groq with lip-sync and subtitles. |
| end | A title card freezes on the last frame (for example, `ENTITY 303 · KILLS · SKELETON`). The chat **reassembles** with your scroll position and draft intact. |

* **Length:** big moments run 6–9 s. Mob cutscenes ("micro-cuts") run 2.5–4 s.
* **Tap anywhere to skip.** Skipping only affects your own phone.
* **Never cuts mid-sentence:** shots stretch to fit the actual length of the voice clip.
* **Keyboard rule:** if you're typing, the cutscene waits until you send, or shrinks into a corner picture-in-picture. Your draft is never lost.
* **Social EQ:** no cutscenes while the awkward / serious freeze is on.

## 2. The catalogue (why "thousands" is honest)

### Villain cutscenes (big moments, 6–9 s)

| # | Cutscene | Trigger | Moves |
|---|---|---|---|
| V1 | **Ambush arrival**: Herobrine's lightning splits the sky; Entity 303 glitches through the phone glass | battle starts | 6 |
| V2 | **Entity 303 kills the Skeleton**: the Skeleton gets 3 arrows off, then a red teleport slash and a bone pile | Entity 303 enrages (your "fight first, die later") | 8 |
| V3 | **Herobrine kills the Dragon**: lightning chains during the dragon's dive, it crashes, and the egg drops | Herobrine's Null Form | 8 |
| V4 | **Villain beats the Twin**: lightning grab and slam, uppercut, clone ambush, chokehold lift, block shatter… | **every 25% of HP you lose** | 12 per villain = 24 |
| V5 | **Double team**: both villains combo the Twin | both villains enraged and attacking together | 6 |
| V6 | **Transformation**: Null Form / Entity 303 rage, eyes burn, the set changes colour | a villain drops to half HP | 4 per villain |
| V7 | **Villain staggers**: a huge hit sends them flying, slow-mo, the attacker's roast text hits them in 3D | a SAVAGE or GODLIKE hit | 6 |
| V8 | **Twin knocked out / revive**: slow fall, then the Golem pulls the Twin back up | HP reaches 0 / revive | 4 + 4 |
| V9 | **Villain defeated**: a disintegration different for each villain | a villain's HP reaches 0 | 6 per villain |
| V10 | **MVP crowned**: the whole squad salutes, your name on the title card | battle won | 6 |
| V11 | **Forfeit escape**: the villains flee through a portal and threaten to return | forfeit | 4 |

### Mob cutscenes ("micro-cuts", 2.5–4 s), the "many cutscenes for the mobs"

Golem crate throw · Warden sonic boom from the Deep Dark · Wild Creeper kamikaze · Shades Creeper lowrider
drive-by · Allay shield block · Villager totem trade · Dragon dive beam · Skeleton headshot · Wolf bite ·
Twin Range Mode ultimate · MAGIN-X rally speech · ghost whisper from the bone pile / egg.
That's 12 kinds with about 6 moves each.

### How the combinations multiply
* **Base:** about 23 cutscene types × about 6 moves × **8 sets** × **5 skies/weather** × **14 camera templates** (3–5 shots each).
  * Sets: Nether fortress, End island, Deep Dark, village at dusk, ocean monument, desert temple, a skyscraper rooftop above the chat, and inside the phone (a void of floating chat bubbles).
  * Skies/weather: dusk, night storm, blood moon, snow, golden hour.
* That gives **more than 100,000 distinct cutscenes**, and every one has **new dialogue** written live by the mobs' own AI brains.
* Every cutscene runs from a **seed**, so all phones in the room see exactly the same cutscene at the same time.

### How many per battle (your "big moments but many cutscenes for the mobs")
* About **5–7 big cutscenes** plus **6–10 mob micro-cuts** per battle, which is about **2 minutes of cinema in a 15-minute battle**.
* The director keeps at least **20 s** between cutscenes, so the chat still breathes, and never repeats the same moves twice in one battle.
* **Settings → Cinema:** Off / Big moments + mobs (**default**) / Max.

## 3. The voices: Groq "as much as its limit"

* **One script call per cutscene.** A single Groq LLM call writes the whole exchange as JSON (2–4 lines, each mob in its own voice). That's cheaper and makes them actually talk to each other.
  * The brain hierarchy stays: Herobrine on deepseek-v3, Entity 303 on 70b, and so on.
  * The bank lines are the instant fallback.
* **Groq Orpheus TTS first** for every cutscene line, at the existing CINEMATIC priority. Cutscenes may spend the last requests of the day.
* **Disk cache:** a repeated line costs 0 requests. Already built in `GroqTts`.
* **🌙 Night pre-bake (bigger idea):** at the end of the day, any unused Groq budget pre-voices the most-used villain and mob lines into the cache. The free limit never goes to waste, and tomorrow's cutscenes start instantly.
* When the budget is gone, the backup voices keep each mob's character: Kokoro if downloaded, otherwise Edge. The Twin stays female.

**⚠️ Honest limit:**
* Groq's free TTS allows **about 100 clips per day per API key**. A full battle uses about 40–60 lines, so **about 2 full battles a day** get pure Groq voices before the cache and backups take over.
* The key is built into the APK, so **everyone using the app shares those ~100 clips**.
* For real users later: an optional "bring your own Groq key" field in Settings (free, 30 seconds to get).

## 4. Lip-sync v2 ("Lipstick more")

What exists today: the jaw opens with the voice loudness.

New:
* **Visemes:** the spoken text is turned into mouth shapes, timed across the real clip length.
  * The shapes: closed M/B/P, wide E/I, round O/U, open A, teeth F/V, rest.
  * They're blended with the live loudness, so the timing stays locked to the audio.
* **Voxel mouth plates:** every face with a mouth (Herobrine, Entity 303, Twin, MAGIN-X, villager, skeleton jaw, warden, dragon jaw) gets 6 pixel mouth shapes that swap on each sound.
* **Acting:** blinks, angry or worried brows, the head turns toward whoever it's talking to, nods on stressed words, breathing.
  * Villains lean in when threatening; the Twin flinches when hit.
* **Subtitles:** speaker colour, word-by-word highlight in time with the voice. Readable with sound off.
* This also upgrades **normal chat**: the mobs perched on the lane get the same mouths.

## 5. Tech (how it stays light and smooth on your phone)

* **Same WebView, same rigs:** a new `assets/cinema/cutscene.js` loads after `siege.js`.
  * No second WebView, no video files. The APK grows by about 60 KB of code.
* **Separate cinema camera and set:**
  * A perspective camera with lens moves (crane, orbit, dolly-zoom, crash zoom, handheld shake).
  * Sets are built from instanced voxel blocks (≤ 2,000 per set) and **built during the 0.3 s fade**.
* **60 fps budget:**
  * Pixel ratio capped at 1.25 during cutscenes, blob shadows instead of real shadows, fog.
  * Pooled particles and fake bloom from additive sprites.
  * Automatic quality drop if a frame takes longer than 20 ms.
* **Kotlin side:**
  * `ui/cinema/CutsceneDirector.kt` decides **when**: spacing, Social EQ, keyboard rule, the Settings level.
  * `SiegeEngine` publishes `{op:"cut", kind, seed, cast, lines}` through the existing room sync (`publishApply`).
  * `MessagesScreen` does the chat dissolve and reassemble.
* **Tests:**
  * A headless cutscene smoke test: every type × every set plays to the end without errors or leftover rigs.
  * A director unit test: spacing, no repeats, no cutscenes during awkward moments, the keyboard rule.

## 6. Bigger ideas (pick any; they're not in phase 1 unless you say so)

1. **🎞️ Director's Cut:** after a battle, the app re-plays that battle's cutscene seeds into a **30 s highlight reel**, recorded with the WebView's canvas recorder, and you share it as an MP4. Your group chat's war becomes a movie trailer.
2. **Your words become weapons:** the roast that did the damage flies as **3D block letters** and smashes into the villain's face in the cutscene, with the sender's name on it.
3. **Cinema Gallery:** every cutscene you've seen is saved by its seed into a collection.
   * **Legendary cuts (1%)**, for example the Dragon reborn from its egg, or Herobrine and Entity 303 turning on each other.
   * Collect them all; show rare ones off in Absolution HQ.
4. **Villains with memory across battles:** Herobrine opens the next ambush by quoting the roast that beat him last time. Each group chat builds its own story season.
5. **Squad cameos:** the human members appear as small voxel avatars cheering in the background of the MVP cutscene.

## 7. Build order (once you approve)

| Phase | What | Time on my side |
|---|---|---|
| 1 | Cutscene engine: camera, 8 sets, shot grammar, chat dissolve, skip, room sync | ~1 h |
| 2 | V2 Skeleton kill, V3 Dragon kill, V4 beat the Twin (24 moves), V1 ambush, V9 defeat | ~45 min |
| 3 | Mob micro-cuts (12 kinds) + V5–V8, V10, V11 | ~45 min |
| 4 | One Groq script call per cutscene, TTS priority, night pre-bake | ~30 min |
| 5 | Lip-sync v2 + subtitles (cutscenes and chat) | ~30 min |
| 6 | Tests + **real frames rendered from the engine** for you to judge | ~30 min |

**Total: about 3.5–4 hours.** Still local only, and nothing is pushed until you say **Go**.

## Mockups (`previews/cinema/`)
1. `1-chat-dissolves.png`: the transition (bubbles turn to pixels, letterbox, the 3D set appears).
2. `2-e303-kills-skeleton.png`: V2, the red teleport slash in the Deep Dark.
3. `3-villain-beats-twin.png`: V4, Herobrine's lightning slam on the Twin, the HP bar cracking.
4. `4-warden-sonic-boom.png`: a mob micro-cut.
5. `5-herobrine-kills-dragon.png`: V3 over the End island.
6. `6-lipsync-closeup.png`: lip-sync v2 close-up with word-by-word subtitles.
