# 🎙️ MaginNeuralVoice: plan for the Studio Neural Voice Engine

**Plan v1.** It goes with `SIEGE_PLAN.md` and covers your two voice prompts, checked against the
real code and the real state of each service as of Dec 1, 2026. Nothing is implemented yet.

---

## 0. Reality check

| Prompt says | Reality | Plan |
|---|---|---|
| Rip out `window.speechSynthesis` | The app doesn't use it. The robotic voice is **Android `TextToSpeech`** in `MaginCheer.kt` (cheers); no JS file speaks | Replace `MaginCheer`'s TTS + add the new engine for all characters. Android TTS stays only as the very last fallback (or Off) |
| Keyless Edge Neural WebSocket (`speech.platform.bing.com`) | **Works, but it's unofficial.** Microsoft protects it with a rotating `Sec-MS-GEC` token; the open-source client (`rany2/edge-tts`, v7.4.2 released **yesterday**) now needs ~600 lines of custom hashing to stay compatible. It breaks whenever Microsoft changes it | **Don't put the protocol in the APK.** Run it in a tiny **Vercel function** `/api/voice` (npm `msedge-tts` 2.1.1 / `edge-tts-universal`). When Microsoft changes something, we redeploy in minutes and no app update is needed |
| `travisvn` / StreamElements endpoints | `travisvn/openai-edge-tts` is a *self-hosted* project, not a public endpoint. StreamElements uses Amazon Polly voices and has no Edge voices or SSML control | Not used. Our own `/api/voice` is the "travisvn-style" server |
| Edge SSML styles | The read-aloud endpoint supports **rate / pitch / volume** prosody, but not Azure's `express-as` emotion styles | Cadence and emotion come from prosody per line + text shaping + Web Audio FX |
| Offline Kokoro-82M (q8) via transformers.js | Real and keyless: `kokoro-js` 1.2.1 + `@huggingface/transformers` 4.3.2. Model ≈ **92 MB** download from Hugging Face (once, then cached); voice packs are **0.5 MB each** (can be bundled). **Catch:** Kokoro's best voices are female (Heart **A**, Bella **A-**, Nicole/Emma **B-**); male voices top out at **C+** (Michael, Fenrir, Puck) / C (George, Fable). Speed on weak phones ≈ 1–3× real-time | Kokoro is the offline tier for *dynamic* lines, as an opt-in Wi-Fi download. Plus a bigger win, the **Voice Bank** (§3): pre-rendered Edge voices bundled in the APK, so most lines are instant, offline and studio quality |
| "-1 octave sub-bass via OscillatorNode envelope follower" | An oscillator following loudness gives a rumble but doesn't follow the pitch, so it sounds like a hum, not a deeper voice | Do both: a real **−12 semitone pitch-shift layer** (AudioWorklet granular shifter, low-passed, mixed at −14 dB) + an envelope-following **sub rumble** for impact |
| "Mob & Villain Brains drawer" | Doesn't exist yet (it's planned in SIEGE §4) | Build it as part of this: character cards + 🎙️ Voice Preview + status (alive / 💀 slain) |
| Jaw sync for every character | Only 2 rigs in `voxkit.js` have a hinged jaw | Add jaws to every rig; Allay/Creepers get mouth-glow / face-pulse instead |
| Legal | Edge read-aloud is meant for the Edge browser. Heavy use from an app violates the spirit of Microsoft's terms and they could block it | Fine for a hobby / friends app. **Exit ramp:** the *same voice names* exist on Azure Speech (free tier 500k chars/month, key stored on the server, never in the app), so switching is a one-line server change |

---

## 1. Architecture

```
            ┌──────────────── Phone ────────────────┐            ┌──── Vercel ────┐
 line ─► VoiceText.clean() ─► VoiceRouter ──online──────────────► /api/voice      │
 (who,   (emoji/markdown/     │  1 Memory cache (Map, LRU 40 MB)  │  msedge-tts     │──► Edge Neural
  text,   slang, numbers,     │  2 Disk cache (hash → .mp3)      │  SSML prosody    │
  emotion) pauses, lexicon)   │  3 Voice Bank (bundled .opus)   │  CDN cache 30 d  │
                              │  4 /api/voice (Edge neural)      └─────────────────┘
                              │  5 Kokoro-82M offline (opt-in)
                              │  6 Android TTS (last resort / off)
                              ▼
                     VoiceQueueManager ─► Web Audio chain (per character) ─► AnalyserNode ─► jaw/face sync
                                                    └─► ducks music & SFX (sidechain)
```

- Lives in the **mob WebView** (`assets/voice/magin-neural-voice.js`), so audio, FX and 3D jaw sync
  share one clock. Kotlin side: `MaginVoice.kt` (routing, disk cache, network, settings, bridge).
- **Cache key** = `sha1(voiceId | prosody | cleanedText)`.
- **Prefetch:** while line N plays, line N+1 is already being synthesised, so back-and-forth banter
  has no gaps.

---

## 2. Natural speech formatting (`VoiceText.clean`)

Steps, in order:
1. Strip `[ACTION:…]`, `<tags>`, markdown (`* _ # > ~ \``), URLs ("link"), emoji (mapped emoji →
   words where it helps: 💀 → "dead", 🔥 → "fire", others dropped).
2. **Lexicon** (pronunciation): `MAGIN-X` → *"Magin X"*, `303` → *"three-oh-three"*,
   `Herobrine`, `Absolution` and user names (learned, editable).
3. **Slang and acronyms**: idk → I don't know · fr → for real · ngl → not gonna lie · tbh → to be
   honest · smh → shaking my head · imo → in my opinion · rn → right now · lmao/lol → *(a short
   laugh token "heh" / skip)* · w → W ("dub") · gg → good game · ez → easy · ong → on god ·
   bruh → bruh ✓ (kept). Full table: ~150 entries, unit-tested.
4. Numbers, money, times and `x2` → words. ALL CAPS words → emphasis (rate −5 %, volume +10 %).
5. **Pauses:** `…` → long pause, `—` → medium, new clause after "but/so/and then" → comma; max 2
   sentences per line for snappy delivery.
6. Per-character **cadence** (§4) via SSML prosody: rate, pitch and volume per line, plus
   sentence-level breaks.

---

## 3. 🗃️ The Voice Bank: instant and offline at studio quality

The biggest upgrade beyond your prompt. Most of what characters say is **known in advance**:
cheers, catchphrases, ambush lines, slain/forfeit lines, grade callouts (CAP! SAVAGE! GODLIKE!),
and the SIEGE line banks.

- A **GitHub Actions job** renders every known line with the exact Edge voice + prosody + text
  cleaning (CI runners can reach Microsoft; the app never has to).
- Encoded as **Opus 32 kbps mono** (≈ 6–10 KB per line) → ~600 lines ≈ **5 MB** in the APK.
- Result: **0 ms latency, works offline, real human voices** for ~80 % of everything spoken.
  Studio FX are still applied live, so it sounds identical to streamed lines.
- AI-generated (dynamic) lines go online to `/api/voice`. Offline, they use Kokoro if downloaded,
  or else the closest Voice Bank line (by intent) is used instead.
- **Room sharing (optional):** dynamic lines uploaded to Supabase Storage by hash, so other phones
  in the chat fetch the same MP3 instead of re-synthesising.

---

## 4. Per-character voice profiles (`CHARACTER_VOICE_PROFILES`)

| Character | Edge Neural (online + bank) | Cadence (SSML) | Kokoro offline | FX chain |
|---|---|---|---|---|
| **MAGIN-X** (villain mastermind) | `en-US-ChristopherNeural` | rate −6 %, pitch −4 Hz, deliberate pauses | `am_michael` (speed 0.95) | **Godlike**: warm EQ 160 Hz, dark-cavern stereo reverb (2.8 s), −1 oct layer −14 dB, sub rumble |
| **Herobrine** | `en-GB-RyanNeural` | rate −15 %, pitch −8 Hz, ≤ 6-word lines, long breaths | `bm_george` (0.88) | **Godlike** + ghostly whisper double (+7 ms, high-passed, −20 dB) |
| **Entity 303** | `en-US-AndrewNeural` | rate +12 %, pitch +2 Hz, clipped | `am_puck` (1.1) | **Menace**: 4 kHz presence +4 dB, tight slapback 95 ms, light saturation |
| **Player Twin** | `en-US-GuyNeural` | rate +5 %, upbeat | `am_fenrir` (1.05) | **Hero**: clean bright EQ, short plate reverb, megaphone burst on "Range Mode" lines |
| **Warden** | `en-US-EricNeural` | rate −20 %, pitch −12 Hz | `am_onyx` (0.85) | **Godlike** (darker, 3.5 s cave) + heartbeat sub thump between words |
| **Skeleton** | `en-AU-WilliamNeural` | rate +8 %, rattly, laugh tokens | `bm_lewis` (1.05) | Bony: 2.5 kHz band boost, tiny comb "rattle", dry |
| **Sunglasses Creeper** | `en-US-SteffanNeural` | rate −8 %, laid-back, drawn-out vowels | `am_echo` (0.95) | Lowrider: warm radio band + vinyl-ish saturation, short room |
| **Wild Creeper** | `en-US-RogerNeural` | rate +15 %, erratic pitch ±, hiss on "s" | `am_liam` (1.15) | Chaos: fuse-hiss bed, random micro-pitch wobble, tight room |
| **Villager** | `en-IE-ConnorNeural` | rate −4 %, rising question endings, "Hrmm" tokens | `bm_daniel` (1.0) | Nasal: 1.2 kHz formant boost, low cut 200 Hz, wooden room |
| **Iron Golem** | `en-ZA-LukeNeural` | rate −12 %, slow and gentle | `bm_fable` (0.9) | Metal: resonant 400 Hz + 1.8 kHz comb, big hall, sub thump on stresses |
| **Allay** | `en-US-EmmaNeural` | rate +6 %, pitch +12 Hz, sing-song | `af_heart` (1.05) | Magic: airy 10 kHz shelf, stereo chorus + **octave-up shimmer** reverb, sparkle chime tails |
| **Ender Dragon** | `en-GB-SoniaNeural` | rate −18 %, pitch −10 Hz, regal | `bf_emma` (0.85) | Ancient: chorus + −3 semitone layer + growl waveshaper (subtle), huge hall |
| **Narrator** (banners, recaps) | `en-US-ChristopherNeural` (alt prosody) | slow, epic | `am_michael` | Trailer voice: compression, wide reverb |

*Voice availability is verified at build time by the CI job (voice list fetch). If Microsoft
removes a voice, the job fails loudly and the profile falls back to the nearest voice.*

---

## 5. Web Audio studio mastering

**Shared master (every line):** high-pass 80 Hz → warmth peak 180 Hz +2.5 dB → presence 3.5 kHz
+3 dB → de-esser (6.5 kHz band compressor) → `DynamicsCompressor` (3:1, soft knee) → soft limiter
(−1 dBFS) → per-line **loudness normalisation** (RMS measured on decode), so every character sits
at the same loudness on phone speakers.

**Character modules** (pluggable, presets in §4):
- `cavernReverb(seconds, darkness)`: procedural stereo impulse response (decorrelated noise ×
  exponential decay, low-passed), with no audio files needed.
- `octaveDown(mix)`: AudioWorklet granular pitch shifter (−12 st) → low-pass 350 Hz → mix.
- `subRumble(depth)`: envelope follower (Analyser RMS) drives a 45–55 Hz sine + 808-style saturation.
- `slapback(ms, fb)`, `chorus(rate, depth)`, `shimmer(octaveUp, decay)`, `formant(freq, q, gain)`,
  `comb(freq)`, `waveshaper(curve)`, `whisperDouble()`, `radioBand()`.
- **Spatial:** stereo pan follows the character's screen X (villain on the left → voice on the
  left), plus a slight distance roll-off.
- **Ducking:** while a voice plays, the siege score and SFX drop −8 dB with a 60 ms attack /
  400 ms release.
- **Speaker safety:** the phone speaker can't reproduce < 120 Hz, so sub layers get a harmonic
  exciter that adds 2nd/3rd harmonics. The "boom" is felt even on tiny speakers. Headphones get the
  full sub.

**Quality Governor tie-in:** on tier C phones the AudioWorklet octave layer is replaced by a cheap
filter-based darkening, and reverbs shorten, so the voice never stutters the 3D scene.

---

## 6. VoiceQueueManager: banter without talking over each other

- **Strictly sequential**, with natural gaps of 150–300 ms (shorter in heated exchanges, longer for
  dramatic beats).
- **Priorities:** ambush/forfeit cinematics > direct replies to the user > banter > cheers/ambient.
  A higher priority can cut a lower one off with a 120 ms fade ("—").
- **Stale-line rule:** lines older than 6 s that haven't started are dropped (chat moved on).
- **Prefetch next** while the current line plays; if the next isn't ready in 1.2 s, skip to the one
  after (never dead air).
- **Dialogue scripts:** the SIEGE Director call returns ordered lines
  (`E303 taunt → Twin clapback → MAGIN-X laughs`), which are queued atomically.
- **Jaw / face sync:** an `AnalyserNode` per active voice gives RMS every frame → jaw angle
  (`0–0.6 rad`, attack 30 ms / release 90 ms) + subtle head bob. Allay's mouth-glow, Creepers' face
  pulse, the Dragon's jaw + throat glow, Herobrine's eye flare on stressed syllables.
- **Subtitles:** a floating speech plate above the speaker with the line, word-highlight synced to
  audio time, for silent mode and accessibility.
- Respects **silent mode / media volume / Do Not Disturb**; pauses when the app is in the
  background; a single global "🔇 Voices" toggle.

---

## 7. 🧠 Mob & Villain Brains drawer + 🎙️ Voice Audition Dock

A drawer from the chat header (and Settings):
- A card per character: 3D portrait (live mini-render), name, role, brain/provider badge, status
  (**alive / 💀 slain by …**, from SIEGE).
- **🎙️ Voice Preview**: plays that character's signature line through the full FX chain, with the
  jaw animating on the card.
- **Per-character controls:** volume, mute, FX intensity (Clean ↔ Cinematic), "say something"
  (generates a fresh AI line in character).
- **Offline voices:** "Download offline voices (92 MB, Wi-Fi)" with progress, size and delete.
- **Pronunciation editor:** fix how a name is said ("Magin" → "MAY-jin"), applied everywhere.
- **Voice test strip:** plays a short 4-character banter to show the queue + panning.

---

## 8. Delivery phases

| Phase | Scope | Done when |
|---|---|---|
| **V1** | `/api/voice` on Vercel (Edge, prosody, CDN cache); `VoiceText.clean` + lexicon + tests; JS engine with master chain; memory + disk cache; queue; replace `MaginCheer` TTS | MAGIN-X cheers speak in a natural human voice; repeated lines are instant |
| **V2** | All 12 profiles + character FX modules (cavern, octave worklet, slapback, chorus/shimmer…); jaw sync for every rig; spatial pan + ducking | Each character is instantly recognisable with eyes closed |
| **V3** | Voice Bank CI job (~600 lines → bundled Opus); Brains drawer + Voice Preview dock + pronunciation editor | Every preview button works offline, instantly |
| **V4** | Kokoro-82M offline (opt-in download, per-character voice + speed); Supabase room voice cache; subtitles with word highlight | Airplane mode: dynamic lines still speak in human voices |

V1 and V2 slot into SIEGE phase 1–3, so the ambush gets voiced villains from day one.

---

## 9. Decisions needed from you

1. **How is "MAGIN" pronounced?** "MAY-jin", "MAH-jin", "MAG-in" or "Magic without the c"?
2. **OK to run the voice server on Vercel** (next to your owner dashboard), given it uses
   Microsoft's unofficial read-aloud service? The Azure switch stays ready if it ever gets blocked.
3. **Offline voices:** OK as an optional 92 MB Wi-Fi download (male offline voices are noticeably
   weaker than online ones)? The bundled Voice Bank (~5 MB) covers most lines offline anyway.
4. **Voices on by default**, or off until the user turns them on? (They can be loud in a classroom.)
5. **Build order:** voices first, SIEGE phase 1 first, or both together (my pick: SIEGE phase 1 +
   voice V1 in the same build, so the first ambush already talks)?
