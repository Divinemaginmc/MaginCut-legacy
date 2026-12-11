# Voice engine: speak, listen, talk, lip-sync, voice notes (draft)

**Status: plan only, nothing built yet.**
Voice is engine 12 of 16 (`docs/ENGINES.md`). Today it is 9 files and about 1,700 lines in `voice/*`, plus `assets/mobs3d/voice.js` (298 lines: studio mastering and the jaw analyser).

**Owner decisions (3 Dec):**
- **MAGIN-X's voice: calm, wise sensei.** Slow and warm, with small dramatic pauses before the strange advice.
- **MAGIN-X reads its chat answers aloud automatically.** A **🤫 "Shhh" button** on the reply (and in the chat header) silences it instantly. Holding Shhh mutes auto-read until it's turned back on, and the choice is remembered.
- **Voice notes: 5 minutes max.**
- **The Speak router + one disk cache ships in v-2:2,** to protect the Groq budget before the 14 Dec cut.

## ⚠ Urgent: Groq's free plan is shrinking on 14 Dec 2026
- **What changes:** Groq has emailed that free limits drop to **10 requests/min and 100 requests/day on every model**. Chat models drop from 1,000/day. Whisper speech-to-text drops from 2,000/day to **100/day** and 2 hours of audio a day.
- **Shared by everyone:** limits are **per Groq account, not per user**. Every phone running the app shares the same 100/day.
- **Effect on Voice:** Orpheus was already 100/day, so no change there. Whisper can't be the main way to listen.
- **Effect on MAGIN-X:** its Groq brain loses about 90% of its free capacity. The MAGIN-X brain board (other free brains first, Groq for the best answers) becomes essential, not optional.
- **Source:** one report of Groq's 1 Dec email (klymentiev.com). The exact numbers must be checked in the Groq console's Limits page.

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Speaking** | A 6-step chain: **Groq Orpheus** (acted, emotional) → **Edge neural** → Pollinations → **Kokoro offline** (110 MB pack) → StreamElements/Polly → Android TTS | Works and sounds good. **But Edge and StreamElements are unofficial back doors.** Edge needs a reverse-engineered security token (`EdgeTtsDrm.kt`, 225 lines) that Microsoft can break at any time. There's no health dashboard showing which voices are working today. |
| **Lip-sync** | `voice.js` measures **loudness only**: louder means the jaw opens wider | Mouths flap rather than speak. There's no difference between "ooo", "eee" and "mmm". The New lip-sync flag (`LIPSYNC_V2`) exists but has no engine behind it. *(Your "Lipstick" item.)* |
| **Listening** | Only **Add Memory** uses the Google speech popup (`RecognizerIntent`) | **MAGIN-X can't hear you.** There's no mic in the MAGIN-X chat, no talk mode and no voice commands. |
| **MAGIN-X voice** | MAGIN-X only speaks short cheers (`MaginCheer` → voice queue) | Replies aren't read aloud. There's no live conversation like Google's AI app. |
| **Voice notes** | Only in the **Lounge** (AAC recorder) | **None in DMs or groups.** No waveform, speed control or transcript. |
| **Caches** | A memory cache plus Groq's own 40 MB disk cache | Edge, Kokoro and Polly clips are re-downloaded every time the app restarts. |
| **Keys** | Groq key in plain settings (`VoiceKeys`) | Goes into Android backup (fixed by the Storage backup rules in v-2:2), and should move to Core's encrypted store. |

## The design
```
Voice  (engine, managed by Absolution)
├─ Speak       text → speech router: health-checked chain, budgets, one disk cache
├─ Cast        every character's voice (12 mobs, MAGIN-X, female Player Twin, narrator)
├─ Listen      speech → text: on-phone first (free, unlimited), Groq Whisper for hard cases
├─ Talk        MAGIN-X live conversation: speak, it answers aloud, interrupt any time
├─ Lip-sync    real mouth shapes (visemes) from the voice, for mobs, cutscenes and the Twin
├─ Notes       voice notes in DMs, groups and Lounge: waveform, 1.5×/2×, transcript, encrypted
├─ Read aloud  messages, memories, the 7:30 briefing, long MAGIN-X answers
└─ Studio      mastering, FX presets, volume levelling (today's voice.js, kept)
```

### 1. Speak: one router instead of a fixed chain
- **The same voices, smarter order:** each voice engine reports its health (works, failing or benched) and remaining budget. The router picks the best *working* one for that line. A broken Edge endpoint costs nothing; it's skipped instantly.
- **Budget rules (Groq Orpheus 100/day for the whole app):**
  - Orpheus is kept for cutscenes, MAGIN-X replies and key battle lines.
  - Chatter uses Edge or Kokoro.
  - Cached lines never cost a request again.
- **One disk cache for every engine** (200 MB with a Storage limit, oldest removed first). Repeated lines play instantly after restarts too, which saves budget.
- **Backups for the unofficial back doors:**
  - If Edge breaks, the chain falls to Kokoro offline and the Android system voice automatically.
  - The Owner Console shows "Edge: down since 09:12".
  - **Kokoro offline is offered automatically on Wi-Fi** (110 MB, via the Storage downloader) so there's always a good voice.
- **Data Saver on:** offline voices are preferred.

### 2. Cast
- **One table of every character:** Orpheus voice, emotion tag, Edge voice, Kokoro voice, pitch, speed and FX. It's today's `VoiceCast`, moved to the AbsoluteMagin Kit so the owner can **change a character's voice in the Director without an update**.
- **The Player Twin stays female** (owner rule).
- **MAGIN-X's voice (owner: calm wise sensei):** calm, slow, warm, with small dramatic pauses before the strange advice.

### 3. Listen: speech to text
| Order | Engine | Cost | Use |
|---|---|---|---|
| 1 | **Android on-phone recogniser** (`SpeechRecognizer`, offline on most phones) | Free, unlimited, private | MAGIN-X mic, talk mode, voice commands, dictation everywhere |
| 2 | **Groq Whisper** (`whisper-large-v3-turbo`) | 100/day for the whole app after 14 Dec | Voice-note transcripts and noisy audio, when on-phone recognition fails. Budget-guarded. |
| 3 | No recogniser available | — | The mic shows "Voice typing isn't available on this phone" plus a link to install Google's speech services |
- **Mic button** in the MAGIN-X chat, the chat composer, Add Memory and search. Tap to talk, or hold to talk and release to send.
- **Live words** appear as you speak (partial results), with automatic punctuation.

### 4. Talk mode: MAGIN-X live conversation
- **A full-screen talk view** with the glowing MAGIN-X orb. It's like Google's AI app's live mode.
- **The loop:** you speak → on-phone recognition → MAGIN-X brain → the answer is **spoken while it's still being written** (sentence by sentence, so there's no long wait).
- **Interrupt any time:** start talking and MAGIN-X stops and listens.
- **Hands-free:** it keeps listening after each answer until you tap ✕ or say "stop".
- **Saved:** the conversation is stored as a normal MAGIN-X thread (with long-term memory on, per your decision).

### 5. Lip-sync ("Lipstick"): real mouth shapes
- **Mouth shapes (visemes):** **8 shapes**: rest, A, E, I, O, U, M/B/P (closed), F/V (teeth on lip).
- **How it works with every voice engine:**
  - **From the text:** the line is split into sounds (an English pronunciation dictionary plus simple rules). Each word is timed using the engine's word timings (Edge sends them) or by spreading it across the audio length.
  - **From the audio, live:** `voice.js` already analyses the sound. It's upgraded from "loudness" to **frequency bands**, which separate open vowels, closed lips and "s/f" sounds, and it corrects the timing in real time.
  - The two are blended for mouths that match the words *and* the audio.
- **Real-time and light:** it runs inside the 3D stage at 60 fps, just a few calculations per frame, with no video files (owner rule: real-time 3D, not MP4s).
- **Rollout:** behind the existing **Experimental → New lip-sync** flag first, then on by default once it looks right.

### 6. Voice notes (DMs, groups and Lounge)
- **Hold the mic in any chat to record.** Slide left to cancel, slide up to lock and record hands-free.
- **Waveform bubble** with play/pause, **1×, 1.5× and 2×** speed, and the "listened" state.
- **Transcript:** tap "Aa" to see the text (on-phone first, Groq Whisper if needed).
- **Small and private:**
  - Opus/AAC at voice quality, roughly 1 MB for 3 minutes.
  - **Encrypted on the phone** with the chat's key (the Chat privacy fix), then uploaded through the Storage Pool (`chat-media` on B2).
- **Max length:** 5 minutes.

### 7. Read aloud
- **MAGIN-X answers are read aloud automatically** (owner decision), with a **🤫 Shhh** tap to stop and a hold to mute auto-read.
- A **"Read aloud"** button on messages and memories.
- **The 7:30 morning briefing** can be spoken when you tap the notification (Planner).
- **Keeps playing** with the screen off, with media controls on the lock screen.

### 8. Studio (kept)
- Today's mastering, limiter and FX presets in `voice.js` stay.
- **Plus:** volume levelling across engines, so Orpheus, Edge and Kokoro play at the same loudness.

## Files
| Part | Today | Becomes |
|---|---|---|
| Speak router | `voice/NeuralVoice.kt` (fixed chain), `VoiceQueueManager.kt` | `voice/speak/*` (router, health, budgets, one disk cache on Storage) |
| Engines | `GroqTts.kt`, `EdgeTts.kt` + `EdgeTtsDrm.kt`, `KokoroVoiceCore.kt`, Pollinations/StreamElements | `voice/engines/*`, one adapter each (`synthesize/health/budget`) |
| Cast | `voice/VoiceCast.kt`, `VoiceSamples.kt` | Kit-driven cast table (editable in the Director) |
| Text clean-up | `voice/VoiceText.kt` | Kept, plus a pronunciation dictionary for lip-sync |
| Listen | `RecognizerIntent` in `AddMemoryScreen.kt` | `voice/listen/*` (on-phone recogniser + Groq Whisper) |
| Talk mode | — | `voice/talk/*` + a MAGIN-X talk view (AbsoluteMagin Blocks) |
| Lip-sync | `assets/mobs3d/voice.js` (loudness jaw), `Experimental.LIPSYNC_V2` | `voice/lipsync/*` (viseme timeline) + upgraded `voice.js` analyser |
| Voice notes | `social/Lounge.kt` recorder, `HangoutLounge.kt` list | `voice/notes/*` used by Chat and Lounge |
| Keys | `VoiceKeys` in plain settings | Core encrypted store |

## Order
1. **Speak router + one disk cache + health in the Owner Console.** This saves Groq budget straight away, which is important before 14 Dec.
2. **Listen:** a mic in the MAGIN-X chat and composer (on-phone recogniser).
3. **Voice notes in DMs and groups** (after the Chat privacy fix, because they're encrypted).
4. **Lip-sync v2** behind the Experimental flag.
5. **Talk mode** (live MAGIN-X conversation).
6. **Read aloud** + spoken briefing.

## Checks
- **Unit tests:**
  - The router skips benched engines; the budget split (cutscenes keep Orpheus when it's low).
  - The cache key and limit; text-to-viseme timing (word timing spread, total length matches the audio).
  - Voice-note length cap; the transcript falls back to Whisper only within budget.
- **Live tests:**
  - Turn off Wi-Fi: the mobs still talk (Kokoro or system voice).
  - In talk mode, interrupting stops MAGIN-X within half a second.
  - A voice note sent from phone A plays and transcribes on phone B.
  - Lip-sync: "mama", "fee" and "ooh" show clearly different mouths.
